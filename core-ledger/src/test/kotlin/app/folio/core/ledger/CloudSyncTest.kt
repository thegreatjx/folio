package app.folio.core.ledger

import app.folio.core.ledger.sync.CloudProtocol
import app.folio.core.ledger.sync.CloudBackupProvider
import app.folio.core.ledger.sync.CloudSyncConfig
import app.folio.core.ledger.sync.CloudSyncException
import app.folio.core.ledger.sync.CloudSyncPaths
import app.folio.core.ledger.sync.CloudConnectionCheckResult
import app.folio.core.ledger.sync.RemoteObjectMeta
import app.folio.core.ledger.sync.S3BackupProvider
import app.folio.core.ledger.sync.S3SigV4Signer
import app.folio.core.ledger.sync.SnapshotZipCodec
import app.folio.core.ledger.sync.WebDavBackupProvider
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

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
    fun secondLevelHistoryPathsDoNotOverwriteSameDayBackups() {
        val morning = LocalDateTime.of(2026, 12, 23, 9, 30, 15)
        val evening = LocalDateTime.of(2026, 12, 23, 21, 45, 59)
        assertEquals("shili/history/20261223_093015.zip", CloudSyncPaths.historyPath("shili", morning, encrypted = false))
        assertEquals("shili/history/20261223_214559.zip", CloudSyncPaths.historyPath("shili", evening, encrypted = false))
        assertEquals("my/ledger/history/20261223_093015.enc", CloudSyncPaths.historyPath("/my/ledger/", morning, encrypted = true))
        assertFalse(
            CloudSyncPaths.historyPath("shili", morning, encrypted = false) ==
                CloudSyncPaths.historyPath("shili", evening, encrypted = false),
        )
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
        assertEquals(listOf("shili/history/20261223_093015.zip", "shili/latest.zip"), uploaded)
        assertEquals("shili/latest.zip", result.latestPath)
        assertEquals("shili/history/20261223_093015.zip", result.historyPath)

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
}
