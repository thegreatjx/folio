package app.folio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import app.folio.core.ledger.transfer.BillColumnMapping
import app.folio.core.ledger.transfer.BillImportResult
import app.folio.feature.transfer.ui.BillImportOverlayState
import app.folio.ui.FolioViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class BillImportSessionController(
    private val vm: FolioViewModel,
    private val scope: CoroutineScope,
) {
    var overlay by mutableStateOf<BillImportOverlayState?>(null)
        private set
    private var pendingFile by mutableStateOf<Pair<String, ByteArray>?>(null)
    private var importJob: Job? = null
    private var sessionToken: Any? = null

    fun startParse(fileName: String, bytes: ByteArray, password: String? = null) {
        val token = beginSession("正在解析「$fileName」…")
        pendingFile = fileName to bytes
        importJob = scope.launch {
            runResultStep(token) { vm.inspectImportFile(fileName, bytes, password) }
        }
    }

    fun submitZipPassword(password: String) {
        val file = pendingFile ?: return
        startParse(file.first, file.second, password)
    }

    fun confirmMapping(needs: BillImportResult.NeedsMapping, mapping: BillColumnMapping) {
        val token = beginSession("正在生成导入预览…")
        importJob = scope.launch {
            runResultStep(token) { vm.applyColumnMapping(needs.fileName, needs.table, mapping) }
        }
    }

    fun confirmImport(ready: BillImportResult.Ready, skipDup: Boolean, autoZero: Boolean) {
        val token = beginSession("正在导入账单…")
        importJob = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    currentCoroutineContext().ensureActive()
                    vm.commitImportedRows(ready.rows, skipDup, autoZero)
                }
                finishSession(token)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                showFailure(token, e.message ?: "账单导入失败，请重试")
            }
        }
    }

    fun dismiss() {
        sessionToken = null
        importJob?.cancel()
        importJob = null
        overlay = null
        pendingFile = null
    }

    fun dispose() {
        sessionToken = null
        importJob?.cancel()
        importJob = null
    }

    private fun beginSession(loadingLabel: String): Any {
        sessionToken = null
        importJob?.cancel()
        val token = Any()
        sessionToken = token
        overlay = BillImportOverlayState.Loading(loadingLabel)
        return token
    }

    private fun isActiveSession(token: Any): Boolean = sessionToken === token

    private fun finishSession(token: Any) {
        if (!isActiveSession(token)) return
        sessionToken = null
        importJob = null
        overlay = null
        pendingFile = null
    }

    private fun showFailure(token: Any, message: String) {
        if (!isActiveSession(token)) return
        overlay = BillImportOverlayState.Result(BillImportResult.Failure(message))
    }

    private suspend fun runResultStep(token: Any, block: suspend () -> BillImportResult) {
        try {
            val res = withContext(Dispatchers.IO) { block() }
            if (isActiveSession(token)) {
                overlay = BillImportOverlayState.Result(res)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            showFailure(token, e.message ?: "账单解析失败，请检查文件格式")
        }
    }
}

@Composable
internal fun rememberBillImportSessionController(vm: FolioViewModel): BillImportSessionController {
    val scope = rememberCoroutineScope()
    val controller = remember(vm, scope) { BillImportSessionController(vm, scope) }
    DisposableEffect(controller) {
        onDispose { controller.dispose() }
    }
    return controller
}
