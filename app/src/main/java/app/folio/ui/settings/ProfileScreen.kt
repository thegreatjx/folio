package app.folio.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.Money
import app.folio.data.prefs.ThemeMode
import app.folio.ui.FolioUiState
import app.folio.ui.components.EditorialCard
import app.folio.ui.components.FilterPill
import app.folio.ui.components.HairlineDivider
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
fun ProfileScreen(
    state: FolioUiState,
    onThemeChange: (ThemeMode) -> Unit,
    onToggleHide: () -> Unit,
    onSaveBudget: (Money) -> Unit,
    onBudgetWarnPercentChange: (Int) -> Unit,
    onExportBytes: suspend (String) -> ByteArray,
    onImportBytes: suspend (ByteArray, String) -> Unit,
) {
    val colors = LocalFolioColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showBudgetSheet by remember { mutableStateOf(false) }
    var passphrase by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val encrypted = withContext(Dispatchers.IO) { onExportBytes(passphrase) }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(encrypted) }
                        ?: error("无法写入目标文件")
                }
            }.onSuccess {
                isError = false
                statusText = "已加密导出（AES-256-GCM · .jzb）"
            }.onFailure {
                isError = true
                statusText = it.message ?: "导出失败"
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("无法读取备份文件")
                }
                withContext(Dispatchers.IO) { onImportBytes(bytes, passphrase) }
            }.onSuccess {
                isError = false
                statusText = "备份验证通过，全部账目已恢复"
            }.onFailure {
                isError = true
                statusText = it.message ?: "恢复失败，请检查密码"
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header") {
            Text(
                text = "我的",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.inkPrimary,
            )
        }

        // Lightweight stats card (3 metrics separated by vertical hairlines)
        item(key = "stats") {
            EditorialCard(cornerRadius = 20.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ProfileStatColumn("已记账天数", "${state.profileStats.activeDays}", Modifier.weight(1f))
                    Box(modifier = Modifier.width(0.5.dp).height(34.dp).background(colors.border))
                    ProfileStatColumn("总笔数", "${state.profileStats.totalTxCount}", Modifier.weight(1f))
                    Box(modifier = Modifier.width(0.5.dp).height(34.dp).background(colors.border))
                    ProfileStatColumn("本月笔数", "${state.profileStats.monthTxCount}", Modifier.weight(1f))
                }
            }
        }

        // Appearance: 3 mini phone thumbnails (Light / Dark / System)
        item(key = "appearance") {
            EditorialCard(cornerRadius = 20.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "界面外观",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.inkPrimary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ThemePreviewCard(
                            mode = ThemeMode.LIGHT,
                            selected = state.prefs.themeMode == ThemeMode.LIGHT,
                            onClick = { onThemeChange(ThemeMode.LIGHT) },
                            modifier = Modifier.weight(1f),
                        )
                        ThemePreviewCard(
                            mode = ThemeMode.DARK,
                            selected = state.prefs.themeMode == ThemeMode.DARK,
                            onClick = { onThemeChange(ThemeMode.DARK) },
                            modifier = Modifier.weight(1f),
                        )
                        ThemePreviewCard(
                            mode = ThemeMode.SYSTEM,
                            selected = state.prefs.themeMode == ThemeMode.SYSTEM,
                            onClick = { onThemeChange(ThemeMode.SYSTEM) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Budget & Privacy group
        item(key = "ledger_privacy") {
            EditorialCard(cornerRadius = 20.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .clickable { showBudgetSheet = true }
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = FolioIcons.Sliders,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp),
                            tint = colors.accent,
                        )
                        Text("月度总预算", style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = state.monthlyBudget?.format() ?: "未设置",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                            color = if (state.monthlyBudget != null) colors.accent else colors.inkTertiary,
                        )
                        Icon(
                            imageVector = FolioIcons.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = colors.inkTertiary,
                        )
                    }
                }

                HairlineDivider(startIndent = 46.dp)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (state.prefs.hideAmounts) FolioIcons.EyeOff else FolioIcons.Eye,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp),
                            tint = colors.accent,
                        )
                        Column {
                            Text("隐藏金额显示", style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
                            Text("公共场合查看时自动遮盖数字", style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                        }
                    }
                    Switch(checked = state.prefs.hideAmounts, onCheckedChange = { onToggleHide() })
                }
            }
        }

        // Local AES-256-GCM Encrypted Backup
        item(key = "backup") {
            EditorialCard(cornerRadius = 20.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = FolioIcons.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp),
                            tint = colors.accent,
                        )
                        Text(
                            text = "本地加密备份（AES-256-GCM）",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.inkPrimary,
                        )
                    }
                    Text(
                        text = "数据仅存于本机 SQLite 数据库。导出文件经端到端加密（后缀 .jzb），可存入任意网盘；密码丢失无法找回。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkSecondary,
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceSubtle)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        if (passphrase.isEmpty()) {
                            Text(
                                text = "输入加密/解密密码（至少 6 位）",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.inkTertiary,
                            )
                        }
                        BasicTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.inkPrimary),
                            cursorBrush = SolidColor(colors.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val ready = passphrase.length >= 6
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (ready) {
                                        Brush.horizontalGradient(listOf(colors.heroStart, colors.heroMid))
                                    } else {
                                        Brush.horizontalGradient(listOf(colors.surfaceSubtle, colors.surfaceSubtle))
                                    }
                                )
                                .clickable(enabled = ready) {
                                    exportLauncher.launch("jiandan-backup-${LocalDate.now()}.jzb")
                                },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = FolioIcons.Export,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (ready) Color.White else colors.inkTertiary,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "加密导出",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (ready) Color.White else colors.inkTertiary,
                            )
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceSubtle)
                                .border(0.5.dp, colors.border, RoundedCornerShape(14.dp))
                                .clickable(enabled = ready) {
                                    importLauncher.launch(arrayOf("*/*"))
                                },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = FolioIcons.Import,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (ready) colors.inkPrimary else colors.inkTertiary,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "解密恢复",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (ready) colors.inkPrimary else colors.inkTertiary,
                            )
                        }
                    }

                    if (statusText != null) {
                        Text(
                            text = statusText!!,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isError) colors.expense else colors.income,
                        )
                    }
                }
            }
        }

        item(key = "footer") {
            Text(
                text = "简单记账 v1.0 · 晴空纸感 · 复式零和本地账本",
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkTertiary,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }

    if (showBudgetSheet) {
        BudgetEditorSheet(
            currentBudget = state.monthlyBudget,
            warnPercent = state.prefs.budgetWarnPercent,
            onDismiss = { showBudgetSheet = false },
            onSave = { money, warn ->
                onSaveBudget(money)
                onBudgetWarnPercentChange(warn)
                showBudgetSheet = false
            },
        )
    }
}

@Composable
private fun ProfileStatColumn(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = LocalFolioColors.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = FolioTabularFeatures,
            ),
            color = colors.inkPrimary,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.inkSecondary,
        )
    }
}

@Composable
private fun ThemePreviewCard(
    mode: ThemeMode,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .border(
                width = if (selected) 2.dp else 0.5.dp,
                color = if (selected) colors.accent else colors.border,
                shape = shape,
            )
            .background(if (selected) colors.accentSoft.copy(alpha = 0.25f) else colors.surfaceSubtle)
            .clickable(onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Mini phone screen mockup
        val phoneBg = when (mode) {
            ThemeMode.LIGHT -> Color(0xFFF5F9FD)
            ThemeMode.DARK -> Color(0xFF0D141C)
            ThemeMode.SYSTEM -> Color(0xFFE5EFFA)
        }
        val cardBg = when (mode) {
            ThemeMode.LIGHT -> Color.White
            ThemeMode.DARK -> Color(0xFF151F2A)
            ThemeMode.SYSTEM -> Color(0xFF223244)
        }
        val heroBg = when (mode) {
            ThemeMode.LIGHT -> Brush.horizontalGradient(listOf(Color(0xFF4BA3FF), Color(0xFF27B5D6)))
            ThemeMode.DARK -> Brush.horizontalGradient(listOf(Color(0xFF1F4F8F), Color(0xFF178A9E)))
            ThemeMode.SYSTEM -> Brush.horizontalGradient(listOf(Color(0xFF4BA3FF), Color(0xFF1B6FA8)))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(phoneBg)
                .border(0.5.dp, colors.border, RoundedCornerShape(10.dp))
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(heroBg),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(cardBg),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(cardBg),
            )
        }

        Text(
            text = mode.label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) colors.accent else colors.inkSecondary,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BudgetEditorSheet(
    currentBudget: Money?,
    warnPercent: Int,
    onDismiss: () -> Unit,
    onSave: (Money, Int) -> Unit,
) {
    val colors = LocalFolioColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var input by remember(currentBudget) {
        mutableStateOf(currentBudget?.formatPlainInput() ?: "5000")
    }
    var warnSlider by remember(warnPercent) { mutableFloatStateOf(warnPercent.toFloat()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.canvas,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "设置月度总预算",
                style = MaterialTheme.typography.headlineSmall,
                color = colors.inkPrimary,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .border(0.5.dp, colors.border, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("¥", style = MaterialTheme.typography.headlineMedium, color = colors.accent)
                BasicTextField(
                    value = input,
                    onValueChange = { if (it.all { ch -> ch.isDigit() || ch == '.' }) input = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineMedium.copy(
                        color = colors.inkPrimary,
                        fontFeatureSettings = FolioTabularFeatures,
                    ),
                    cursorBrush = SolidColor(colors.accent),
                    modifier = Modifier.weight(1f),
                )
            }

            // Quick add chips
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(500L, 1000L, 3000L, 5000L).forEach { delta ->
                    FilterPill(
                        label = "+$delta",
                        selected = false,
                        onClick = {
                            val curr = Money.parse(input) ?: Money.ZERO
                            input = (curr + Money.ofYuan(delta)).formatPlainInput()
                        },
                    )
                }
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("预算预警阈值", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                    Text(
                        text = "${warnSlider.roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = FolioTabularFeatures,
                        ),
                        color = colors.accent,
                    )
                }
                Slider(
                    value = warnSlider,
                    onValueChange = { warnSlider = it },
                    valueRange = 50f..95f,
                )
            }

            val parsed = Money.parse(input)
            val valid = parsed != null && parsed.isPositive
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        if (valid) {
                            Brush.horizontalGradient(listOf(colors.heroStart, colors.heroMid, colors.heroEnd))
                        } else {
                            Brush.horizontalGradient(listOf(colors.surfaceSubtle, colors.surfaceSubtle))
                        }
                    )
                    .clickable(enabled = valid) {
                        parsed?.let { onSave(it, warnSlider.roundToInt()) }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "保存预算",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (valid) Color.White else colors.inkTertiary,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}
