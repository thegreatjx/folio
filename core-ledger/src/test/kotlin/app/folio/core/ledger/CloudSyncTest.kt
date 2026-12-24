package app.folio.core.ledger

import app.folio.core.ledger.sync.BoundedIo
import app.folio.core.ledger.sync.CloudBackupProvider
import app.folio.core.ledger.sync.CloudConnectionCheckResult
import app.folio.core.ledger.sync.CloudProtocol
import app.folio.core.ledger.sync.CloudSyncConfig
import app.folio.core.ledger.sync.CloudSyncException
import app.folio.core.ledger.sync.CloudSyncPaths
import app.folio.core.ledger.sync.PayloadTooLargeException
import app.folio.core.ledger.sync.RemoteObjectMeta
import app.folio.core.ledger.sync.S3BackupProvider
import app.folio.core.ledger.sync.S3SigV4Signer
import app.folio.core.ledger.sync.SnapshotZipCodec
import app.folio.core.ledger.sync.WebDavBackupProvider
import app.folio.core.ledger.transfer.XlsxStreamReader
import app.folio.core.ledger.transfer.ZipBillExtractor
import app.folio.core.ledger.transfer.ZipExtractResult
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CloudSyncTest {

    @Test
    fun pathsSwitchBetweenPlainZipAndEncryptedEnc() {
        val date = LocalDate.of(2026, 12, 23)
        assertEquals("shili/latest.zip", CloudSyncPaths.latestPath("shili", encrypted = false))
        assertEquals("shili/history/2026-12-23.zip", CloudSyncPaths.historyPath("shili", date, encrypted = false))
        assertEquals("shili/latest.enc", CloudSyncPaths.latestPath("shili", encrypted = true))
        assertEquals("shili/history/2026-12-23.enc", CloudSyncPaths.historyPath("shili", date, encrypted = true))
        assertEquals("my/ledger/latest.zip", CloudSyncPaths.latestPath("/my/ledger/", encrypted = false))
        assertEquals("shili/latest.json", CloudSyncPaths.latestJsonFallbackPath("shili"))
    }

    @Test
    fun secondLevelHistoryPathsDoNotOverwriteSameDayOrSameSecondBackups() {
        val morning = LocalDateTime.of(2026, 12, 23, 9, 30, 15, 123_000_000)
        val evening = LocalDateTime.of(2026, 12, 23, 21, 45, 59, 456_000_000)
        val first = CloudSyncPaths.historyPath("shili", morning, encrypted = false)
        val second = CloudSyncPaths.historyPath("shili", morning, encrypted = false)
        val eveningPath = CloudSyncPaths.historyPath("shili", evening, encrypted = false)
        val encPath = CloudSyncPaths.historyPath("/my/ledger/", morning, encrypted = true)

        assertTrue(Regex("^shili/history/20261223_093015_123_[0-9a-f]{6}\\.zip$").matches(first))
        assertTrue(Regex("^shili/history/20261223_093015_123_[0-9a-f]{6}\\.zip$").matches(second))
        assertTrue(Regex("^shili/history/20261223_214559_456_[0-9a-f]{6}\\.zip$").matches(eveningPath))
        assertTrue(Regex("^my/ledger/history/20261223_093015_123_[0-9a-f]{6}\\.enc$").matches(encPath))
        assertNotEquals(first, second)
        assertNotEquals(first, eveningPath)
        assertEquals(
            "shili/history/2026-12-23.zip",
            CloudSyncPaths.historyPath("shili", LocalDate.of(2026, 12, 23), encrypted = false),
        )
    }

    @Test
    fun remoteObjectMetaFingerprintPrefersEtagThenFallsBackToSizeAndTime() {
        assertEquals(
            "etag-123",
            RemoteObjectMeta("shili/latest.zip", contentLength = 10L, lastModified = "yesterday", etag = " etag-123 ").fingerprint,
        )
        assertEquals(
            "Mon, 23 Dec 2026 01:30:00 GMT|2048",
            RemoteObjectMeta("shili/latest.zip", contentLength = 2048L, lastModified = " Mon, 23 Dec 2026 01:30:00 GMT ").fingerprint,
        )
        assertEquals("2048", RemoteObjectMeta("shili/latest.zip", contentLength = 2048L).fingerprint)
        assertEquals("Mon, 23 Dec 2026", RemoteObjectMeta("shili/latest.zip", lastModified = "Mon, 23 Dec 2026").fingerprint)
        assertNull(RemoteObjectMeta("shili/latest.zip").fingerprint)
        assertNull(RemoteObjectMeta("shili/latest.zip", etag = "   ", lastModified = "  ").fingerprint)
    }

    @Test
    fun uploadSnapshotWritesHistoryBeforeLatest() {
        val uploaded = ArrayList<String>()
        val provider = object : CloudBackupProvider {
            override val protocol: CloudProtocol = CloudProtocol.WEBDAV
            override fun testConnection(): CloudConnectionCheckResult = CloudConnectionCheckResult(true, "ok")
            override fun uploadObject(path: String, data: ByteArray, contentType: String) {
                uploaded.add(path)
            }
            override fun downloadObject(path: String): ByteArray? = null
            override fun headObject(path: String): RemoteObjectMeta? = null
        }

        val dateTime = LocalDateTime.of(2026, 12, 23, 9, 30, 15)
        val result = provider.uploadSnapshot("shili", dateTime, encrypted = false, payload = byteArrayOf(1, 2, 3))
        assertEquals(2, uploaded.size)
        assertTrue(Regex("^shili/history/20261223_093015_000_[0-9a-f]{6}\\.zip$").matches(uploaded[0]))
        assertEquals("shili/latest.zip", uploaded[1])
        assertEquals("shili/latest.zip", result.latestPath)
        assertEquals(uploaded[0], result.historyPath)

        uploaded.clear()
        val legacy = provider.uploadSnapshot("shili", LocalDate.of(2026, 12, 23), encrypted = true, payload = byteArrayOf(4))
        assertEquals(listOf("shili/history/2026-12-23.enc", "shili/latest.enc"), uploaded)
        assertEquals("shili/latest.enc", legacy.latestPath)
    }

    @Test
    fun configToStringMasksCredentialsAndSecrets() {
        val cfg = CloudSyncConfig(
            protocol = CloudProtocol.S3,
            webDavPassword = "super-secret-dav-pass",
            s3Endpoint = "cos.ap-shanghai.myqcloud.com",
            s3Bucket = "shili-1250000000",
            s3AccessKeyId = "AKID_SUPER_SECRET",
            s3SecretAccessKey = "SECRET_KEY_VALUE",
            encryptionEnabled = true,
            encryptionPassphrase = "my-enc-password",
        )
        val text = cfg.toString()
        assertFalse(text.contains("super-secret-dav-pass"))
        assertFalse(text.contains("AKID_SUPER_SECRET"))
        assertFalse(text.contains("SECRET_KEY_VALUE"))
        assertFalse(text.contains("my-enc-password"))
        assertTrue(text.contains("credentials=***"))
    }

    @Test
    fun snapshotZipCodecProducesReadablePlainJsonZipAndAcceptsRawJson() {
        val originalJson = """{"formatVersion":1,"note":"午饭 25 元"}""".toByteArray(StandardCharsets.UTF_8)
        val zipped = SnapshotZipCodec.packPlainZip(originalJson)
        assertTrue(SnapshotZipCodec.looksLikeZip(zipped))
        val unpacked = SnapshotZipCodec.unpackToJsonBytes(zipped)
        assertArrayEquals(originalJson, unpacked)

        // Raw JSON fallback compatibility
        assertFalse(SnapshotZipCodec.looksLikeZip(originalJson))
        assertArrayEquals(originalJson, SnapshotZipCodec.unpackToJsonBytes(originalJson))
    }

    @Test
    fun s3SigV4ParsesTencentCosVirtualHostedAndPathStyleUrls() {
        val cosVirtual = S3SigV4Signer.parseEndpoint("cos.ap-shanghai.myqcloud.com", "shili-125000", pathStyle = false)
        assertEquals("shili-125000.cos.ap-shanghai.myqcloud.com", cosVirtual.hostHeader)
        assertEquals("https://shili-125000.cos.ap-shanghai.myqcloud.com", cosVirtual.objectUrlPrefix)

        // Already contains bucket prefix -> do not duplicate
        val cosAlready = S3SigV4Signer.parseEndpoint("https://shili-125000.cos.ap-shanghai.myqcloud.com", "shili-125000", pathStyle = false)
        assertEquals("shili-125000.cos.ap-shanghai.myqcloud.com", cosAlready.hostHeader)

        val minioPath = S3SigV4Signer.parseEndpoint("http://127.0.0.1:9000", "shili", pathStyle = true)
        assertEquals("127.0.0.1:9000", minioPath.hostHeader)
        assertEquals("http://127.0.0.1:9000/shili", minioPath.objectUrlPrefix)
    }

    @Test
    fun s3SigV4MatchesDeterministicCanonicalSignatureStructure() {
        val spec = S3SigV4Signer.parseEndpoint("https://s3.amazonaws.com", "examplebucket", pathStyle = false)
        val signed = S3SigV4Signer.signRequest(
            method = "GET",
            endpointSpec = spec,
            objectKey = "shili/中文 快照.zip",
            queryParams = mapOf("max-keys" to "1", "list-type" to "2"),
            accessKeyId = "AKIAIOSFODNN7EXAMPLE",
            secretAccessKey = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY",
            region = "us-east-1",
            now = Instant.parse("2026-12-23T01:30:00Z"),
        )
        assertTrue(signed.url.contains("https://examplebucket.s3.amazonaws.com/shili/%E4%B8%AD%E6%96%87%20%E5%BF%AB%E7%85%A7.zip"))
        assertTrue(signed.url.endsWith("?list-type=2&max-keys=1"))
        val auth = signed.headers["Authorization"].orEmpty()
        assertTrue(auth.startsWith("AWS4-HMAC-SHA256 Credential=AKIAIOSFODNN7EXAMPLE/20261223/us-east-1/s3/aws4_request"))
        assertTrue(auth.contains("SignedHeaders=host;x-amz-content-sha256;x-amz-date"))
        assertEquals("20261223T013000Z", signed.headers["x-amz-date"])

        // Official AWS SigV4 test vector check for signing key derivation
        val derivedKey = S3SigV4Signer.deriveSigningKey(
            secretKey = "wJalrXUtnFEMI/K7MDENG+bPxRfiCYEXAMPLEKEY",
            dateStamp = "20150830",
            region = "us-east-1",
            service = "iam",
        )
        val hex = derivedKey.joinToString("") { "%02x".format(it) }
        assertEquals("c4afb1cc5771d871763a393e44b703571b55cc28424d1a5e86da6ed3c154a4b9", hex)
    }

    @Test
    fun webDavProviderEndToEndWithLocalHttpServer() {
        val store = ConcurrentHashMap<String, ByteArray>()
        val createdDirs = ConcurrentHashMap.newKeySet<String>()
        val expectedAuth = "Basic " + Base64.getEncoder().encodeToString("alice:app-pass".toByteArray())

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/dav") { ex ->
            val auth = ex.requestHeaders.getFirst("Authorization")
            if (auth != expectedAuth) {
                ex.sendResponseHeaders(401, -1)
                ex.close()
                return@createContext
            }
            val path = ex.requestURI.path
            when (ex.requestMethod) {
                "OPTIONS" -> {
                    ex.responseHeaders.add("DAV", "1, 2")
                    ex.sendResponseHeaders(200, -1)
                }
                "MKCOL" -> {
                    createdDirs.add(path)
                    ex.sendResponseHeaders(201, -1)
                }
                "PUT" -> {
                    store[path] = ex.requestBody.readBytes()
                    ex.sendResponseHeaders(201, -1)
                }
                "GET" -> {
                    val data = store[path]
                    if (data == null) {
                        ex.sendResponseHeaders(404, -1)
                    } else {
                        ex.sendResponseHeaders(200, data.size.toLong())
                        ex.responseBody.use { it.write(data) }
                    }
                }
                "HEAD" -> {
                    val data = store[path]
                    if (data == null) {
                        ex.sendResponseHeaders(404, -1)
                    } else {
                        ex.responseHeaders.add("Content-Length", data.size.toString())
                        ex.sendResponseHeaders(200, -1)
                    }
                }
                else -> ex.sendResponseHeaders(405, -1)
            }
            ex.close()
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}/dav"
            val bad = WebDavBackupProvider(baseUrl, "alice", "wrong")
            assertFalse(bad.testConnection().ok)

            val provider = WebDavBackupProvider(baseUrl, "alice", "app-pass")
            assertTrue(provider.testConnection().ok)

            val json = """{"ledger":"拾厘","tx":42}""".toByteArray(StandardCharsets.UTF_8)
            val zipPayload = SnapshotZipCodec.packPlainZip(json)
            val date = LocalDate.of(2026, 12, 23)

            val up = provider.uploadSnapshot("shili", date, encrypted = false, payload = zipPayload)
            assertEquals("shili/latest.zip", up.latestPath)
            assertEquals("shili/history/2026-12-23.zip", up.historyPath)
            assertTrue(createdDirs.contains("/dav/shili/"))
            assertTrue(createdDirs.contains("/dav/shili/history/"))

            val down = provider.downloadLatest("shili", encrypted = false)
            assertNotNull(down)
            assertArrayEquals(json, SnapshotZipCodec.unpackToJsonBytes(down!!.payload))
            assertNull(provider.downloadLatest("shili", encrypted = true))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun s3ProviderEndToEndWithLocalHttpServerAndErrorTranslation() {
        val store = ConcurrentHashMap<String, ByteArray>()
        var forceForbiddenPathStyle = false

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val auth = ex.requestHeaders.getFirst("Authorization").orEmpty()
            val shaHeader = ex.requestHeaders.getFirst("x-amz-content-sha256").orEmpty()
            if (!auth.startsWith("AWS4-HMAC-SHA256 ") || shaHeader.length != 64) {
                ex.sendResponseHeaders(403, -1)
                ex.close()
                return@createContext
            }
            if (forceForbiddenPathStyle) {
                val xml = "<Error><Code>PathStyleDomainForbidden</Code><Message>Use virtual hosted style</Message></Error>"
                    .toByteArray(StandardCharsets.UTF_8)
                ex.sendResponseHeaders(403, xml.size.toLong())
                ex.responseBody.use { it.write(xml) }
                ex.close()
                return@createContext
            }
            val key = ex.requestURI.path
            when (ex.requestMethod) {
                "GET" -> {
                    if (ex.requestURI.query?.contains("list-type=2") == true) {
                        val xml = "<ListBucketResult/>".toByteArray(StandardCharsets.UTF_8)
                        ex.sendResponseHeaders(200, xml.size.toLong())
                        ex.responseBody.use { it.write(xml) }
                    } else {
                        val data = store[key]
                        if (data == null) ex.sendResponseHeaders(404, -1)
                        else {
                            ex.sendResponseHeaders(200, data.size.toLong())
                            ex.responseBody.use { it.write(data) }
                        }
                    }
                }
                "PUT" -> {
                    store[key] = ex.requestBody.readBytes()
                    ex.sendResponseHeaders(200, -1)
                }
                "HEAD" -> {
                    val data = store[key]
                    if (data == null) ex.sendResponseHeaders(404, -1)
                    else {
                        ex.responseHeaders.add("Content-Length", data.size.toString())
                        ex.sendResponseHeaders(200, -1)
                    }
                }
                else -> ex.sendResponseHeaders(405, -1)
            }
            ex.close()
        }
        server.start()
        try {
            val endpoint = "http://127.0.0.1:${server.address.port}"
            val provider = S3BackupProvider(
                endpoint = endpoint,
                bucket = "shili-bucket",
                region = "ap-shanghai",
                accessKeyId = "AKIDTEST",
                secretAccessKey = "SECRETTEST",
                pathStyle = true,
            )
            assertTrue(provider.testConnection().ok)

            val encPayload = byteArrayOf(0x46, 0x4F, 0x4C, 0x31, 1, 2, 3, 4)
            val date = LocalDate.of(2026, 12, 23)
            val up = provider.uploadSnapshot("shili", date, encrypted = true, payload = encPayload)
            assertEquals("shili/latest.enc", up.latestPath)
            assertEquals("shili/history/2026-12-23.enc", up.historyPath)

            val down = provider.downloadLatest("shili", encrypted = true)
            assertNotNull(down)
            assertArrayEquals(encPayload, down!!.payload)

            // Verify COS PathStyleDomainForbidden translation
            forceForbiddenPathStyle = true
            val failedCheck = provider.testConnection()
            assertFalse(failedCheck.ok)
            assertTrue(failedCheck.message.contains("Path-Style"))

            try {
                provider.uploadObject("shili/test.zip", byteArrayOf(1), "application/zip")
                fail("Expected CloudSyncException")
            } catch (e: CloudSyncException) {
                assertEquals(403, e.httpStatus)
                assertTrue(e.userMessage.contains("Path-Style"))
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun s3HeadObjectReturnsNullOnlyOn404AndThrowsOnErrorsOrNetworkFailure() {
        var headStatus = 404
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            if (ex.requestMethod == "HEAD") {
                ex.sendResponseHeaders(headStatus, -1)
            } else {
                ex.sendResponseHeaders(405, -1)
            }
            ex.close()
        }
        server.start()
        val endpoint = "http://127.0.0.1:${server.address.port}"
        val provider = S3BackupProvider(
            endpoint = endpoint,
            bucket = "shili-bucket",
            region = "ap-shanghai",
            accessKeyId = "AKIDTEST",
            secretAccessKey = "SECRETTEST",
            pathStyle = true,
        )
        try {
            assertNull(provider.headObject("shili/latest.zip"))

            for (errCode in listOf(401, 403, 500, 503)) {
                headStatus = errCode
                try {
                    provider.headObject("shili/latest.zip")
                    fail("Expected CloudSyncException for HTTP $errCode")
                } catch (e: CloudSyncException) {
                    assertEquals(errCode, e.httpStatus)
                }
            }
        } finally {
            server.stop(0)
        }

        val closedPort = ServerSocket(0).use { it.localPort }
        val unreachable = S3BackupProvider(
            endpoint = "http://127.0.0.1:$closedPort",
            bucket = "shili-bucket",
            region = "ap-shanghai",
            accessKeyId = "AKIDTEST",
            secretAccessKey = "SECRETTEST",
            pathStyle = true,
            connectTimeoutMs = 1_500,
            readTimeoutMs = 1_500,
        )
        try {
            unreachable.headObject("shili/latest.zip")
            fail("Expected network CloudSyncException")
        } catch (e: CloudSyncException) {
            assertNull(e.httpStatus)
        }
    }

    @Test
    fun webDavHeadObjectReturnsNullOn404FallsBackToPropfindOn405AndThrowsOnErrors() {
        var headStatus = 405
        var propfindStatus = 207
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/dav") { ex ->
            when (ex.requestMethod) {
                "HEAD" -> ex.sendResponseHeaders(headStatus, -1)
                "PROPFIND" -> {
                    if (propfindStatus == 207) {
                        val body = """
                            <?xml version="1.0" encoding="utf-8"?>
                            <D:multistatus xmlns:D="DAV:">
                              <D:response>
                                <D:propstat>
                                  <D:prop>
                                    <D:getetag>"etag-dav-1"</D:getetag>
                                    <D:getcontentlength>512</D:getcontentlength>
                                    <D:getlastmodified>Wed, 23 Dec 2026 10:00:00 GMT</D:getlastmodified>
                                  </D:prop>
                                  <D:status>HTTP/1.1 200 OK</D:status>
                                </D:propstat>
                              </D:response>
                            </D:multistatus>
                        """.trimIndent().toByteArray(StandardCharsets.UTF_8)
                        ex.sendResponseHeaders(207, body.size.toLong())
                        ex.responseBody.use { it.write(body) }
                    } else {
                        ex.sendResponseHeaders(propfindStatus, -1)
                    }
                }
                else -> ex.sendResponseHeaders(405, -1)
            }
            ex.close()
        }
        server.start()
        try {
            val provider = WebDavBackupProvider("http://127.0.0.1:${server.address.port}/dav", "alice", "pass")

            val probed = provider.headObject("shili/latest.zip")
            assertNotNull(probed)
            assertEquals("\"etag-dav-1\"", probed!!.etag)
            assertEquals(512L, probed.contentLength)
            assertEquals("Wed, 23 Dec 2026 10:00:00 GMT", probed.lastModified)

            propfindStatus = 404
            assertNull(provider.headObject("shili/latest.zip"))

            propfindStatus = 500
            try {
                provider.headObject("shili/latest.zip")
                fail("Expected CloudSyncException on PROPFIND 500")
            } catch (e: CloudSyncException) {
                assertEquals(500, e.httpStatus)
            }

            headStatus = 404
            assertNull(provider.headObject("shili/latest.zip"))

            for (errCode in listOf(401, 403, 502)) {
                headStatus = errCode
                try {
                    provider.headObject("shili/latest.zip")
                    fail("Expected CloudSyncException on HEAD $errCode")
                } catch (e: CloudSyncException) {
                    assertEquals(errCode, e.httpStatus)
                }
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun boundedIoAndCodecsAndDownloadsRejectOversizedPayloads() {
        val sample = ByteArray(1024) { 'a'.code.toByte() }
        assertArrayEquals(sample, BoundedIo.readBytesLimited(ByteArrayInputStream(sample), 1024L))
        try {
            BoundedIo.readBytesLimited(ByteArrayInputStream(sample), 512L)
            fail("Expected PayloadTooLargeException")
        } catch (_: PayloadTooLargeException) {
        }

        val zippedSnapshot = SnapshotZipCodec.packPlainZip(sample)
        try {
            SnapshotZipCodec.unpackToJsonBytes(zippedSnapshot, maxBytes = 256L)
            fail("Expected PayloadTooLargeException from SnapshotZipCodec")
        } catch (_: PayloadTooLargeException) {
        }

        val billZipBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("bill.csv"))
                zos.write(sample)
                zos.closeEntry()
            }
        }.toByteArray()
        val cdTooLarge = ZipBillExtractor.extractFirstBillFile(billZipBytes, password = null, maxEntryBytes = 256L)
        assertTrue(cdTooLarge is ZipExtractResult.Failure)
        val fallbackTooLarge = ZipBillExtractor.extractFallback(billZipBytes, maxEntryBytes = 256L)
        assertTrue(fallbackTooLarge is ZipExtractResult.Failure)

        val xlsxBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
                zos.write("<worksheet><sheetData>${" ".repeat(600)}</sheetData></worksheet>".toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }
        }.toByteArray()
        try {
            XlsxStreamReader.readFirstSheet(xlsxBytes, maxEntryBytes = 256L)
            fail("Expected PayloadTooLargeException from XlsxStreamReader")
        } catch (_: PayloadTooLargeException) {
        }

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            ex.sendResponseHeaders(200, sample.size.toLong())
            ex.responseBody.use { it.write(sample) }
            ex.close()
        }
        server.start()
        try {
            val s3 = S3BackupProvider(
                endpoint = "http://127.0.0.1:${server.address.port}",
                bucket = "shili-bucket",
                region = "ap-shanghai",
                accessKeyId = "AK",
                secretAccessKey = "SK",
                pathStyle = true,
                maxDownloadBytes = 256L,
            )
            try {
                s3.downloadObject("shili/latest.zip")
                fail("Expected S3 download limit error")
            } catch (e: CloudSyncException) {
                assertTrue(e.cause is PayloadTooLargeException)
            }

            val dav = WebDavBackupProvider(
                baseUrl = "http://127.0.0.1:${server.address.port}/dav",
                username = "u",
                password = "p",
                maxDownloadBytes = 256L,
            )
            try {
                dav.downloadObject("shili/latest.zip")
                fail("Expected WebDAV download limit error")
            } catch (e: CloudSyncException) {
                assertTrue(e.cause is PayloadTooLargeException)
            }
        } finally {
            server.stop(0)
        }
    }
}
