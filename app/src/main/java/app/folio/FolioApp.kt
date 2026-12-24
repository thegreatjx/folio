package app.folio

import android.app.Application
import app.folio.data.db.FolioDatabase
import app.folio.data.prefs.FolioPreferences
import app.folio.data.repo.FolioRepository
import app.folio.feature.ai.data.AiConfigStore
import app.folio.feature.ai.data.AiQuickEntryRepository
import app.folio.feature.budget.data.BudgetRecurringRepository
import app.folio.feature.quickentry.data.QuickEntryRepository
import app.folio.feature.sync.data.CloudSyncConfigStore
import app.folio.feature.sync.data.CloudSyncRepository
import app.folio.feature.transfer.data.BillTransferRepository
import java.io.File

class FolioApp : Application() {
    val database: FolioDatabase by lazy { FolioDatabase.build(this) }
    val repository: FolioRepository by lazy { FolioRepository(database, File(filesDir, "safety_backups")) }
    val quickEntryRepository: QuickEntryRepository by lazy { QuickEntryRepository(database) }
    val budgetRecurringRepository: BudgetRecurringRepository by lazy { BudgetRecurringRepository(database, repository) }
    val billTransferRepository: BillTransferRepository by lazy { BillTransferRepository(database) }
    val cloudSyncStore: CloudSyncConfigStore by lazy { CloudSyncConfigStore(this) }
    val cloudSyncRepository: CloudSyncRepository by lazy { CloudSyncRepository(this, database, cloudSyncStore) }
    val aiConfigStore: AiConfigStore by lazy { AiConfigStore(this) }
    val aiQuickEntryRepository: AiQuickEntryRepository by lazy { AiQuickEntryRepository(aiConfigStore) }
    val preferences: FolioPreferences by lazy { FolioPreferences(this) }
}
