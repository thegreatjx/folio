package app.folio.feature.transfer.data

import androidx.room.withTransaction
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.DraftTransaction
import app.folio.core.ledger.HlcClock
import app.folio.core.ledger.LedgerEngine
import app.folio.core.ledger.LedgerValidationException
import app.folio.core.ledger.Money
import app.folio.core.ledger.ParserAccountHint
import app.folio.core.ledger.ParserCategoryHint
import app.folio.core.ledger.ParserCategoryRule
import app.folio.core.ledger.PaymentChannel
import app.folio.core.ledger.TransactionKind
import app.folio.core.ledger.sync.BoundedIo
import app.folio.core.ledger.sync.PayloadTooLargeException
import app.folio.core.ledger.transfer.BillColumnMapping
import app.folio.core.ledger.transfer.BillDateAndMoneyParser
import app.folio.core.ledger.transfer.BillImportContext
import app.folio.core.ledger.transfer.BillImportParser
import app.folio.core.ledger.transfer.BillImportResult
import app.folio.core.ledger.transfer.CsvCodec
import app.folio.core.ledger.transfer.DefaultBillImportParser
import app.folio.core.ledger.transfer.ExportCsvRow
import app.folio.core.ledger.transfer.ImportedTxDirection
import app.folio.core.ledger.transfer.ParsedImportRow
import app.folio.core.ledger.transfer.RawBillTable
import app.folio.data.backup.SnapshotRestoreHelper
import app.folio.data.db.FolioDatabase
import app.folio.data.db.PostingEntity
import app.folio.data.db.SeedData
import app.folio.data.db.TransactionEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.ZoneId

class BillTransferRepository(
    private val db: FolioDatabase,
    private val parser: BillImportParser = DefaultBillImportParser(AndroidXmlPullReader()),
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) {
    private val dao = db.dao()
    private val plainJson = Json { prettyPrint = true; encodeDefaults = true; ignoreUnknownKeys = true }

    suspend fun exportPlainCsv(ledgerId: String = SeedData.DEFAULT_LEDGER_ID): ByteArray {
        val accounts = dao.dumpAccounts().filter { it.ledgerId == ledgerId && it.deletedAt == null }.associateBy { it.id }
        val txs = dao.dumpTransactions()
            .filter { it.ledgerId == ledgerId && it.deletedAt == null }
            .sortedByDescending { it.occurredAt }
        val postingsByTx = dao.dumpPostings().groupBy { it.transactionId }

        val rows = txs.map { tx ->
            val kind = runCatching { TransactionKind.valueOf(tx.txKind) }.getOrDefault(TransactionKind.EXPENSE)
            val channel = runCatching { PaymentChannel.valueOf(tx.paymentChannel) }.getOrDefault(PaymentChannel.NONE)
            val ps = postingsByTx[tx.id].orEmpty()
            val expP = ps.firstOrNull { accounts[it.accountId]?.accountType == AccountType.EXPENSE.name }
            val incP = ps.firstOrNull { accounts[it.accountId]?.accountType == AccountType.INCOME.name }
            val outP = ps.firstOrNull {
                val t = accounts[it.accountId]?.accountType
                (t == AccountType.ASSET.name || t == AccountType.LIABILITY.name) && it.amountMinor < 0L
            }
            val inP = ps.firstOrNull {
                val t = accounts[it.accountId]?.accountType
                (t == AccountType.ASSET.name || t == AccountType.LIABILITY.name) && it.amountMinor > 0L
            }
            val amountMinor = when (kind) {
                TransactionKind.EXPENSE, TransactionKind.AA_SPLIT -> kotlin.math.abs(expP?.amountMinor ?: outP?.amountMinor ?: 0L)
                TransactionKind.INCOME -> kotlin.math.abs(incP?.amountMinor ?: inP?.amountMinor ?: 0L)
                TransactionKind.REFUND -> kotlin.math.abs(inP?.amountMinor ?: expP?.amountMinor ?: 0L)
                else -> kotlin.math.abs(outP?.amountMinor ?: inP?.amountMinor ?: 0L)
            }
            val catEntity = expP?.let { accounts[it.accountId] } ?: incP?.let { accounts[it.accountId] }
            val parentCatName = catEntity?.parentId?.let { accounts[it]?.name }
            val categoryName = when {
                catEntity == null -> ""
                !parentCatName.isNullOrBlank() -> "$parentCatName/${catEntity.name}"
                else -> catEntity.name
            }
            val fromName = outP?.let { accounts[it.accountId]?.name } ?: inP?.let { accounts[it.accountId]?.name }.orEmpty()
            val toName = if (kind == TransactionKind.TRANSFER || kind == TransactionKind.REPAYMENT) {
                inP?.let { accounts[it.accountId]?.name }.orEmpty()
            } else ""

            ExportCsvRow(
                dateTime = BillDateAndMoneyParser.formatExportDateTime(tx.occurredAt, zoneId),
                kindLabel = kind.label,
                amount = Money(amountMinor).format(showSign = false, symbol = "", withGrouping = false),
                category = categoryName,
                account = fromName,
                toAccount = toName,
                payee = tx.payee.orEmpty(),
                note = tx.note.orEmpty(),
                channel = if (channel == PaymentChannel.NONE) "" else channel.label,
                externalId = tx.externalId ?: tx.id,
            )
        }
        return CsvCodec.encodeExportCsv(rows)
    }

    suspend fun exportPlainJson(): ByteArray {
        val snapshot = SnapshotRestoreHelper.captureSnapshot(db)
        return plainJson.encodeToString(snapshot).toByteArray(Charsets.UTF_8)
    }

    suspend fun inspectImportFile(
        fileName: String,
        bytes: ByteArray,
        password: String?,
        defaultAccountId: String?,
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
    ): BillImportResult {
        if (bytes.size.toLong() > BoundedIo.MAX_BILL_IMPORT_BYTES) {
            throw PayloadTooLargeException(
                BoundedIo.MAX_BILL_IMPORT_BYTES,
                BoundedIo.limitExceededMessage(BoundedIo.MAX_BILL_IMPORT_BYTES, "账单文件"),
            )
        }
        val ctx = buildImportContext(ledgerId, defaultAccountId)
        return parser.inspectAndParse(fileName, bytes, password, ctx)
    }

    suspend fun applyColumnMapping(
        fileName: String,
        table: RawBillTable,
        mapping: BillColumnMapping,
        defaultAccountId: String?,
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
    ): BillImportResult {
        val ctx = buildImportContext(ledgerId, defaultAccountId)
        return parser.parseWithMapping(fileName, table, mapping, ctx)
    }

    suspend fun commitImportedRows(
        rows: List<ParsedImportRow>,
        defaultAccountId: String?,
        skipDuplicates: Boolean = true,
        autoZeroBalance: Boolean = false,
        ledgerId: String = SeedData.DEFAULT_LEDGER_ID,
    ): Int {
        val ctx = buildImportContext(ledgerId, defaultAccountId)
        val drafts = DefaultBillImportParser.buildDrafts(rows, ctx, skipDuplicates)
        if (drafts.isEmpty()) return 0
        val neededIds = drafts.flatMapTo(HashSet()) { d -> d.postings.map { it.accountId } }
        val foundIds = dao.findAccountIdsInLedger(ledgerId, neededIds.toList()).toHashSet()
        val foreignIds = neededIds.filter { it !in foundIds }
        if (foreignIds.isNotEmpty()) {
            throw LedgerValidationException("导入分录包含不属于当前账本的账户：${foreignIds.joinToString()}")
        }
        val hlc = HlcClock.now()
        val batch = drafts.map { toDbEntities(it, hlc) }
        db.withTransaction {
            dao.saveTransactionsBatch(batch)

            if (autoZeroBalance) {
                val openingAcc = dao.findAccountBySubType(ledgerId, app.folio.core.ledger.AccountSubType.EQUITY_OPENING.name)
                    ?: dao.findAccountBySubType(ledgerId, app.folio.core.ledger.AccountSubType.EQUITY_ADJUST.name)
                if (openingAcc != null) {
                    val assetOrLiabilityIds = dao.dumpAccounts()
                        .filter {
                            it.ledgerId == ledgerId && it.deletedAt == null &&
                                (it.accountType == AccountType.ASSET.name || it.accountType == AccountType.LIABILITY.name)
                        }
                        .map { it.id }
                        .toSet()
                    val touchedIds = drafts.asSequence()
                        .flatMap { it.postings.asSequence() }
                        .map { it.accountId }
                        .filter { it in assetOrLiabilityIds }
                        .distinct()
                        .toList()
                    val now = System.currentTimeMillis()
                    val adjustBatch = touchedIds.mapNotNull { accId ->
                        val currentMinor = dao.getAccountBalanceMinor(accId)
                        if (currentMinor == 0L) null
                        else LedgerEngine.balanceAdjustment(
                            ledgerId = ledgerId,
                            occurredAt = now,
                            accountId = accId,
                            equityAccountId = openingAcc.id,
                            currentBalance = Money(currentMinor),
                            actualBalance = Money.ZERO,
                            note = "导入账单后余额归零",
                        )?.let { toDbEntities(it, HlcClock.now(now)) }
                    }
                    if (adjustBatch.isNotEmpty()) {
                        dao.saveTransactionsBatch(adjustBatch)
                    }
                }
            }
        }
        return batch.size
    }

    private suspend fun buildImportContext(ledgerId: String, defaultAccountId: String?): BillImportContext {
        val activeAccounts = dao.dumpAccounts().filter { it.ledgerId == ledgerId && it.deletedAt == null && !it.archived }
        val accountHints = activeAccounts
            .filter { it.accountType == AccountType.ASSET.name || it.accountType == AccountType.LIABILITY.name }
            .map {
                ParserAccountHint(
                    id = it.id,
                    name = it.name,
                    bankName = it.bankName,
                    cardLast4 = it.cardLast4,
                    isLiability = it.accountType == AccountType.LIABILITY.name,
                )
            }
        val categoryHints = activeAccounts
            .filter { it.accountType == AccountType.EXPENSE.name || it.accountType == AccountType.INCOME.name }
            .sortedWith(compareBy<app.folio.data.db.AccountEntity> { it.parentId != null }.thenBy { it.sortOrder })
            .map { ParserCategoryHint(it.id, it.name, it.accountType == AccountType.INCOME.name) }
        val userRules = db.quickEntryDao().getCategoryRules(ledgerId).map {
            ParserCategoryRule(it.keyword, it.categoryId, it.hitCount)
        }
        val userRuleKws = userRules.mapTo(HashSet()) { it.keyword.trim().lowercase() }
        val rules = userRules + SeedData.presetSubcategoryRules(ledgerId).filter {
            it.keyword.trim().lowercase() !in userRuleKws
        }
        val existingIds = dao.getAllExternalIds(ledgerId).toMutableSet()
        val activeTxs = dao.dumpTransactions().filter { it.ledgerId == ledgerId && it.deletedAt == null }
        val postingsByTx = dao.dumpPostings().groupBy { it.transactionId }
        val accountTypeMap = activeAccounts.associate { it.id to it.accountType }
        val existingFps = HashSet<String>(activeTxs.size)
        for (tx in activeTxs) {
            existingIds.add(tx.id)
            val kind = runCatching { TransactionKind.valueOf(tx.txKind) }.getOrNull() ?: continue
            val dir = when (kind) {
                TransactionKind.EXPENSE, TransactionKind.AA_SPLIT -> ImportedTxDirection.EXPENSE
                TransactionKind.INCOME -> ImportedTxDirection.INCOME
                TransactionKind.REFUND -> ImportedTxDirection.REFUND
                TransactionKind.TRANSFER, TransactionKind.REPAYMENT -> ImportedTxDirection.TRANSFER
                else -> continue
            }
            val ps = postingsByTx[tx.id].orEmpty()
            val expMinor = ps.firstOrNull { accountTypeMap[it.accountId] == AccountType.EXPENSE.name }?.amountMinor
            val incMinor = ps.firstOrNull { accountTypeMap[it.accountId] == AccountType.INCOME.name }?.amountMinor
            val flowMinor = ps.firstOrNull { accountTypeMap[it.accountId] == AccountType.ASSET.name || accountTypeMap[it.accountId] == AccountType.LIABILITY.name }?.amountMinor
            val minor = kotlin.math.abs(
                when (dir) {
                    ImportedTxDirection.EXPENSE -> expMinor ?: flowMinor ?: 0L
                    ImportedTxDirection.INCOME -> incMinor ?: flowMinor ?: 0L
                    else -> flowMinor ?: 0L
                },
            )
            if (minor > 0L) {
                existingFps.add(
                    BillDateAndMoneyParser.computeFingerprint(tx.occurredAt, dir, Money(minor), tx.payee, tx.note, zoneId),
                )
            }
        }

        val resolvedDefaultAcc = defaultAccountId?.takeIf { id -> accountHints.any { it.id == id } }
            ?: accountHints.firstOrNull()?.id
        val defExp = categoryHints.firstOrNull { !it.isIncome && it.name.contains("其他") }?.id
            ?: categoryHints.firstOrNull { !it.isIncome }?.id
        val defInc = categoryHints.firstOrNull { it.isIncome && it.name.contains("其他") }?.id
            ?: categoryHints.firstOrNull { it.isIncome }?.id

        return BillImportContext(
            ledgerId = ledgerId,
            accounts = accountHints,
            categories = categoryHints,
            categoryRules = rules,
            existingExternalIds = existingIds,
            existingFingerprints = existingFps,
            defaultAccountId = resolvedDefaultAcc,
            defaultExpenseCategoryId = defExp,
            defaultIncomeCategoryId = defInc,
            zoneId = zoneId,
        )
    }

    private fun toDbEntities(draft: DraftTransaction, hlc: String): Pair<TransactionEntity, List<PostingEntity>> {
        val v = LedgerEngine.validate(draft)
        val entity = TransactionEntity(
            v.id, v.ledgerId, v.kind.name, v.occurredAt, v.postedAt, v.payee, v.note,
            v.paymentChannel.name, v.discount.minor, v.source.name, v.externalId, v.linkedTxId,
            v.reimburseStatus.name, v.excludeFromBudget, v.excludeFromStats, hlc,
        )
        val postings = v.postings.map {
            PostingEntity(it.id, v.id, it.accountId, it.amount.minor, it.currency, it.baseAmount.minor, it.exchangeRatePpm, it.memo)
        }
        return entity to postings
    }
}
