package app.folio

import android.app.Application
import app.folio.data.db.FolioDatabase
import app.folio.data.prefs.FolioPreferences
import app.folio.data.repo.FolioRepository

class FolioApp : Application() {
    val database: FolioDatabase by lazy { FolioDatabase.build(this) }
    val repository: FolioRepository by lazy { FolioRepository(database) }
    val preferences: FolioPreferences by lazy { FolioPreferences(this) }
}
