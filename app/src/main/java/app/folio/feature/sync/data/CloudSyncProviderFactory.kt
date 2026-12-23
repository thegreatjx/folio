package app.folio.feature.sync.data

import app.folio.core.ledger.sync.CloudBackupProvider
import app.folio.core.ledger.sync.CloudProtocol
import app.folio.core.ledger.sync.CloudSyncConfig
import app.folio.core.ledger.sync.S3BackupProvider
import app.folio.core.ledger.sync.WebDavBackupProvider

object CloudSyncProviderFactory {
    fun create(config: CloudSyncConfig): CloudBackupProvider = when (config.protocol) {
        CloudProtocol.WEBDAV -> WebDavBackupProvider(
            baseUrl = config.webDavUrl,
            username = config.webDavUsername,
            password = config.webDavPassword,
        )
        CloudProtocol.S3 -> S3BackupProvider(
            endpoint = config.s3Endpoint,
            bucket = config.s3Bucket,
            region = config.s3Region,
            accessKeyId = config.s3AccessKeyId,
            secretAccessKey = config.s3SecretAccessKey,
            pathStyle = config.s3PathStyle,
        )
    }
}
