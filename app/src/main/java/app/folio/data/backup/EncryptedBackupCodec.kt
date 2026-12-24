package app.folio.data.backup

import app.folio.data.db.AccountEntity
import app.folio.data.db.BudgetEntity
import app.folio.data.db.CategoryRuleEntity
import app.folio.data.db.LedgerEntity
import app.folio.data.db.PostingEntity
import app.folio.data.db.QuickTemplateEntity
import app.folio.data.db.ReconciliationEntity
import app.folio.data.db.RecurringRuleEntity
import app.folio.data.db.TagEntity
import app.folio.data.db.TransactionEntity
import app.folio.data.db.TransactionTagEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class BackupSnapshot(
    val formatVersion: Int = 1,
    val exportedAt: Long,
    val ledgers: List<LedgerEntity>,
    val accounts: List<AccountEntity>,
    val transactions: List<TransactionEntity>,
    val postings: List<PostingEntity>,
    val budgets: List<BudgetEntity>,
    val reconciliations: List<ReconciliationEntity>,
    val categoryRules: List<CategoryRuleEntity> = emptyList(),
    val quickTemplates: List<QuickTemplateEntity> = emptyList(),
    val recurringRules: List<RecurringRuleEntity> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
    val transactionTags: List<TransactionTagEntity> = emptyList(),
)

object EncryptedBackupCodec {
    private val MAGIC = byteArrayOf('F'.code.toByte(), 'O'.code.toByte(), 'L'.code.toByte(), '1'.code.toByte())
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val PBKDF2_ITERATIONS = 120_000
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encrypt(snapshot: BackupSnapshot, passphrase: String): ByteArray {
        require(passphrase.length >= 4) { "备份密码至少需要 4 位字符" }
        val plaintext = json.encodeToString(snapshot).toByteArray(Charsets.UTF_8)
        val rng = SecureRandom()
        val salt = ByteArray(SALT_LEN).also(rng::nextBytes)
        val iv = ByteArray(IV_LEN).also(rng::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, deriveKey(passphrase, salt), GCMParameterSpec(128, iv))
            updateAAD(MAGIC)
        }
        val ciphertext = cipher.doFinal(plaintext)
        return ByteArrayOutputStream(MAGIC.size + SALT_LEN + IV_LEN + ciphertext.size).apply {
            write(MAGIC); write(salt); write(iv); write(ciphertext)
        }.toByteArray()
    }

    fun decrypt(blob: ByteArray, passphrase: String): BackupSnapshot {
        require(blob.size > MAGIC.size + SALT_LEN + IV_LEN + 16) { "备份文件格式无效或已损坏" }
        val buf = ByteBuffer.wrap(blob)
        val magic = ByteArray(MAGIC.size).also(buf::get)
        require(magic.contentEquals(MAGIC)) { "不是有效的拾厘加密备份文件" }
        val salt = ByteArray(SALT_LEN).also(buf::get)
        val iv = ByteArray(IV_LEN).also(buf::get)
        val ciphertext = ByteArray(buf.remaining()).also(buf::get)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, deriveKey(passphrase, salt), GCMParameterSpec(128, iv))
            updateAAD(MAGIC)
        }
        val plaintext = try {
            cipher.doFinal(ciphertext)
        } catch (_: Exception) {
            throw IllegalArgumentException("密码错误或备份文件已被篡改")
        }
        return json.decodeFromString(String(plaintext, Charsets.UTF_8))
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }
}
