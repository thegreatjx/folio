package app.folio

import android.app.Application
import app.folio.data.db.FolioDatabase
import app.folio.data.prefs.FolioPreferences
import app.folio.data.repo.FolioRepository
import app.folio.feature.budget.data.BudgetRecurringRepository
import app.folio.feature.quickentry.data.QuickEntryRepository

class FolioApp : Application() {
    val database: FolioDatabase by lazy { FolioDatabase.build(this) }
    val repository: FolioRepository by lazy { FolioRepository(database) }
    val quickEntryRepository: QuickEntryRepository by lazy { QuickEntryRepository(database) }
    val budgetRecurringRepository: BudgetRecurringRepository by lazy { BudgetRecurringRepository(database, repository) }
    val preferences: FolioPreferences by lazy { FolioPreferences(this) }
}
