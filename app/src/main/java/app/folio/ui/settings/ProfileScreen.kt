package app.folio.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.Money
import app.folio.data.prefs.ThemeMode
import app.folio.ui.FolioUiState
import app.folio.ui.components.*
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.DarkFolioColors
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LightFolioColors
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

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val encrypted = withContext(Dispatchers.IO) { onExportBytes(passphrase) }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(encrypted) } ?: error("无法写入目标文件")
                }
            }.onSuccess { isError = false; statusText = "已加密导出（AES-256-GCM · .jzb）" }
                .onFailure { isError = true; statusText = it.message ?: "导出失败" }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("无法读取备份文件")
                }
                withContext(Dispatchers.IO) { onImportBytes(bytes, passphrase) }
            }.onSuccess { isError = false; statusText = "备份验证通过，全部账目已恢复" }
                .onFailure { isError = true; statusText = it.message ?: "恢复失败，请检查密码" }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(colors.canvas).navigationBarsPadding(),
        contentPadding = PaddingValues(
            start = FolioSpacing.screenHorizontal,
            end = FolioSpacing.screenHorizontal,
            top = FolioSpacing.md,
            bottom = FolioSpacing.dockBottomClearance,
        ),
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.sectionGap),
    ) {
        item(key = "header") {
            Text("我的", style = MaterialTheme.typography.headlineMedium, color = colors.inkPrimary)
        }

        item(key = "stats") {
            val stats = listOf(
                "已记账天数" to "${state.profileStats.activeDays}",
                "总笔数" to "${state.profileStats.totalTxCount}",
                "本月笔数" to "${state.profileStats.monthTxCount}",
            )
            FolioCard {
                Row(Modifier.fillMaxWidth().padding(vertical = FolioSpacing.xl), verticalAlignment = Alignment.CenterVertically) {
                    stats.forEachIndexed { idx, (label, value) ->
                        if (idx > 0) Box(Modifier.width(0.5.dp).height(34.dp).background(colors.hairline))
                        Column(Modifier.weight(1f), Arrangement.spacedBy(FolioSpacing.xs), Alignment.CenterHorizontally) {
                            Text(
                                value,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = FolioTabularFeatures,
                                ),
                                color = colors.inkPrimary,
                            )
                            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary)
                        }
                    }
                }
            }
        }

        item(key = "appearance") {
            FolioCard {
                Column(Modifier.fillMaxWidth().padding(FolioSpacing.xl), Arrangement.spacedBy(FolioSpacing.md)) {
                    Text("界面外观", style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md)) {
                        ThemeMode.entries.forEach { mode ->
                            ThemePreviewCard(mode, state.prefs.themeMode == mode, { onThemeChange(mode) }, Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        item(key = "ledger_privacy") {
            FolioCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .pressScaleClickable(pressedScale = 0.985f, haptic = FolioHaptic.TICK) { showBudgetSheet = true }
                        .padding(horizontal = FolioSpacing.lg),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md)) {
                        Icon(FolioIcons.Sliders, null, Modifier.size(19.dp), colors.accent)
                        Text("月度总预算", style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            state.monthlyBudget?.format() ?: "未设置",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                            color = if (state.monthlyBudget != null) colors.accent else colors.inkTertiary,
                        )
                        Icon(FolioIcons.ChevronRight, null, Modifier.size(16.dp), colors.inkTertiary)
                    }
                }
                HairlineDivider(startIndent = 46.dp)
                LabeledSwitchRow(
                    title = "隐藏金额显示",
                    subtitle = "公共场合查看时自动遮盖数字",
                    checked = state.prefs.hideAmounts,
                    onCheckedChange = { onToggleHide() },
                    icon = if (state.prefs.hideAmounts) FolioIcons.EyeOff else FolioIcons.Eye,
                )
            }
        }

        item(key = "backup") {
            FolioCard {
                Column(Modifier.fillMaxWidth().padding(FolioSpacing.xl), Arrangement.spacedBy(FolioSpacing.md)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
                        Icon(FolioIcons.Lock, null, Modifier.size(19.dp), colors.accent)
                        Text("本地加密备份（AES-256-GCM）", style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
                    }
                    Text(
                        "数据仅存于本机 SQLite 数据库。导出文件经端到端加密（后缀 .jzb），可存入任意网盘；密码丢失无法找回。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkSecondary,
                    )
                    PlaceholderTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        placeholder = "输入加密/解密密码（至少 6 位）",
                        textStyle = MaterialTheme.typography.bodyLarge,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(FolioRadii.control))
                            .background(colors.surfaceSubtle)
                            .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
                    )
                    val ready = passphrase.length >= 6
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.md)) {
                        PrimaryActionButton(
                            label = "加密导出",
                            enabled = ready,
                            icon = FolioIcons.Export,
                            height = 46.dp,
                            cornerRadius = FolioRadii.control,
                            onClick = { exportLauncher.launch("jiandan-backup-${LocalDate.now()}.jzb") },
                            modifier = Modifier.weight(1f),
                        )
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(FolioRadii.control))
                                .background(colors.surfaceSubtle)
                                .pressScaleClickable(enabled = ready, pressedScale = 0.965f, haptic = FolioHaptic.TICK) {
                                    importLauncher.launch(arrayOf("*/*"))
                                },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(FolioIcons.Import, null, Modifier.size(16.dp), if (ready) colors.inkPrimary else colors.inkTertiary)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "解密恢复",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (ready) colors.inkPrimary else colors.inkTertiary,
                            )
                        }
                    }
                    statusText?.let {
                        Text(it, style = MaterialTheme.typography.labelMedium, color = if (isError) colors.danger else colors.income)
                    }
                }
            }
        }

        item(key = "footer") {
            Text(
                "简单记账 v1.0 · 复式零和本地账本",
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkTertiary,
                modifier = Modifier.fillMaxWidth().padding(vertical = FolioSpacing.xs),
                textAlign = TextAlign.Center,
            )
        }
    }

    if (showBudgetSheet) {
        BudgetEditorSheet(
            currentBudget = state.monthlyBudget,
            warnPercent = state.prefs.budgetWarnPercent,
            onDismiss = { showBudgetSheet = false },
            onSave = { money, warn -> onSaveBudget(money); onBudgetWarnPercentChange(warn); showBudgetSheet = false },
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
    val outerShape = RoundedCornerShape(FolioRadii.control)
    val innerShape = RoundedCornerShape(FolioRadii.tag)
    val (phoneBg, cardBg, accentBar) = when (mode) {
        ThemeMode.LIGHT -> Triple(LightFolioColors.canvas, LightFolioColors.surface, LightFolioColors.accent)
        ThemeMode.DARK -> Triple(DarkFolioColors.canvas, DarkFolioColors.surface, DarkFolioColors.accent)
        ThemeMode.SYSTEM -> Triple(LightFolioColors.surfaceSubtle, DarkFolioColors.surface, colors.accent)
    }
    Column(
        modifier = modifier
            .clip(outerShape)
            .background(if (selected) colors.accentSoft else colors.surfaceSubtle)
            .then(if (selected) Modifier.border(0.5.dp, colors.accent.copy(alpha = 0.5f), outerShape) else Modifier)
            .pressScaleClickable(pressedScale = 0.96f, haptic = FolioHaptic.TICK, onClick = onClick)
            .padding(FolioSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FolioSpacing.sm),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .height(74.dp)
                .clip(innerShape)
                .background(phoneBg)
                .border(0.5.dp, colors.hairline, innerShape)
                .padding(6.dp),
            Arrangement.spacedBy(5.dp),
        ) {
            Box(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(4.dp)).background(cardBg)) {
                Box(Modifier.align(Alignment.CenterStart).padding(start = 5.dp).width(22.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(accentBar))
            }
            Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(4.dp)).background(cardBg))
            Box(Modifier.fillMaxWidth(0.72f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(cardBg))
        }
        Text(
            mode.label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = if (selected) colors.accent else colors.inkSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun BudgetEditorSheet(
    currentBudget: Money?,
    warnPercent: Int,
    onDismiss: () -> Unit,
    onSave: (Money, Int) -> Unit,
) {
    val colors = LocalFolioColors.current
    var input by remember(currentBudget) { mutableStateOf(currentBudget?.formatPlainInput() ?: "5000") }
    var warnSlider by remember(warnPercent) { mutableFloatStateOf(warnPercent.toFloat()) }

    FolioBottomSheet(onDismiss) {
        Text("设置月度总预算", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(FolioRadii.control))
                .background(colors.surface)
                .border(0.5.dp, colors.hairline, RoundedCornerShape(FolioRadii.control))
                .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
            Arrangement.spacedBy(FolioSpacing.sm),
            Alignment.CenterVertically,
        ) {
            Text("¥", style = MaterialTheme.typography.headlineMedium, color = colors.inkSecondary)
            BasicTextField(
                value = input,
                onValueChange = { if (it.all { ch -> ch.isDigit() || ch == '.' }) input = it },
                singleLine = true,
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier.weight(1f),
                textStyle = MaterialTheme.typography.headlineMedium.copy(color = colors.inkPrimary, fontFeatureSettings = FolioTabularFeatures),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
            listOf(500L, 1000L, 3000L, 5000L).forEach { delta ->
                FilterPill("+$delta", false, { input = ((Money.parse(input) ?: Money.ZERO) + Money.ofYuan(delta)).formatPlainInput() })
            }
        }
        Column {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text("预算预警阈值", style = MaterialTheme.typography.labelMedium, color = colors.inkSecondary)
                Text(
                    "${warnSlider.roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = FolioTabularFeatures),
                    color = colors.accent,
                )
            }
            Slider(
                value = warnSlider,
                onValueChange = { warnSlider = it },
                valueRange = 50f..95f,
                colors = SliderDefaults.colors(
                    thumbColor = colors.accent,
                    activeTrackColor = colors.accent,
                    inactiveTrackColor = colors.surfaceSubtle,
                ),
            )
        }
        val parsed = Money.parse(input)
        PrimaryActionButton(
            label = "保存预算",
            onClick = { parsed?.let { onSave(it, warnSlider.roundToInt()) } },
            modifier = Modifier.fillMaxWidth(),
            enabled = parsed != null && parsed.isPositive,
        )
        Spacer(Modifier.height(FolioSpacing.sm))
    }
}
