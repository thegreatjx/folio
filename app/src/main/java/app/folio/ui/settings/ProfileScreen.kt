package app.folio.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.feature.ai.data.AiStoredState
import app.folio.feature.sync.data.CloudSyncStoredState
import app.folio.ui.FolioUiState
import app.folio.ui.components.CopilotImmersionHeader
import app.folio.ui.components.CopilotStatusBarScrim
import app.folio.ui.components.FolioCard
import app.folio.ui.components.FolioHaptic
import app.folio.ui.components.HairlineDivider
import app.folio.ui.components.HeroSurfaceCard
import app.folio.ui.components.pressScaleClickable
import app.folio.ui.components.rowPressClickable
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Duotone
import com.adamglin.phosphoricons.duotone.*

private val ProfileDuotone = PhosphorIcons.Duotone

@Composable
fun ProfileScreen(
    state: FolioUiState,
    cloudSyncState: CloudSyncStoredState,
    aiState: AiStoredState,
    onOpenLedgerManager: () -> Unit,
    onOpenBudgetHub: (Int) -> Unit,
    onOpenCloudSync: () -> Unit,
    onOpenArchivedAccounts: () -> Unit,
    onOpenSubPage: (ProfileSubPage) -> Unit,
    onHeaderCollapsedChange: (Boolean) -> Unit = {},
) {
    val colors = LocalFolioColors.current
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val ledgerName = state.activeLedger?.name ?: "日常账本"
    val versionName = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "0.1.0"
    }
    val syncSummary = if (cloudSyncState.config.isConfigured) {
        cloudSyncState.config.protocol.label
    } else {
        "未开启，仅存本地"
    }
    val aiSummary = if (aiState.config.enabled && aiState.config.isConfigured) "已启用" else "未配置"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        CopilotImmersionHeader(
            listState = listState,
            backdropHeight = 264.dp,
            onCollapseChanged = onHeaderCollapsedChange,
        )
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(
                start = FolioSpacing.screenHorizontal,
                end = FolioSpacing.screenHorizontal,
                bottom = FolioSpacing.dockBottomClearance,
            ),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.sectionGap),
        ) {
            item(key = "top_title", contentType = "header") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(top = FolioSpacing.xs)
                        .heightIn(min = 44.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        "我的",
                        style = MaterialTheme.typography.headlineMedium.copy(fontSize = 20.sp, fontFeatureSettings = FolioTabularFeatures),
                        color = Color.White,
                        maxLines = 1,
                    )
                }
            }

            item(key = "profile_header", contentType = "profile_summary") {
                HeroSurfaceCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
                        verticalArrangement = Arrangement.spacedBy(FolioSpacing.lg),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(colors.accentSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(FolioIcons.Ledger, null, Modifier.size(22.dp), colors.accent)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "拾厘 · $ledgerName",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "坚持记账的第 ${state.profileStats.activeDays} 天 · 共 ${state.profileStats.totalTxCount} 笔",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                                    color = colors.inkSecondary,
                                )
                            }
                        }

                        HairlineDivider()

                        val stats = listOf(
                            "已记账天数" to "${state.profileStats.activeDays}",
                            "总笔数" to "${state.profileStats.totalTxCount}",
                            "本月笔数" to "${state.profileStats.monthTxCount}",
                        )
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            stats.forEachIndexed { idx, (label, value) ->
                                if (idx > 0) {
                                    Box(
                                        Modifier
                                            .width(1.dp)
                                            .height(28.dp)
                                            .drawBehind {
                                                drawLine(
                                                    color = colors.hairline,
                                                    start = Offset(size.width / 2f, 0f),
                                                    end = Offset(size.width / 2f, size.height),
                                                    strokeWidth = Dp.Hairline.toPx().coerceAtLeast(1f),
                                                )
                                            },
                                    )
                                }
                                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
                                    Text(
                                        value,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontSize = 20.sp,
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
            }

            item(key = "quick_grid", contentType = "quick_grid") {
                FolioCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = FolioSpacing.sm, vertical = FolioSpacing.lg),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        ProfileGridItem(ProfileDuotone.Notebook, if (colors.isDark) Color(0xFF6BA6F8) else Color(0xFF2B6CB8), "账本管理", "${state.ledgers.size}个", onOpenLedgerManager, Modifier.weight(1f))
                        ProfileGridItem(ProfileDuotone.Gauge, if (colors.isDark) Color(0xFFF2B24E) else Color(0xFFC97A10), "预算节奏", state.monthlyBudget?.let { "已开启" } ?: "未开启", { onOpenBudgetHub(0) }, Modifier.weight(1f))
                        ProfileGridItem(ProfileDuotone.Repeat, if (colors.isDark) Color(0xFF54CDBA) else Color(0xFF148C7E), "周期固定", "${state.recurringSummary.totalCount}项", { onOpenBudgetHub(1) }, Modifier.weight(1f))
                        ProfileGridItem(ProfileDuotone.Sparkle, if (colors.isDark) Color(0xFFBC8CF5) else Color(0xFF8B46D9), "AI 助手", aiSummary, { onOpenSubPage(ProfileSubPage.AI_SETTINGS) }, Modifier.weight(1f))
                    }
                }
            }

            item(key = "data_section", contentType = "section_card") {
                FolioCard {
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            "数据管理",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inkTertiary,
                            modifier = Modifier.padding(start = FolioSpacing.lg, top = FolioSpacing.md, bottom = FolioSpacing.xs),
                        )
                        ProfileNavRow(
                            icon = ProfileDuotone.CloudArrowUp,
                            tint = if (colors.isDark) Color(0xFF67BDF5) else Color(0xFF2B86C8),
                            title = "云端同步",
                            trailingText = syncSummary,
                            accentValue = cloudSyncState.config.isConfigured,
                            warnValue = false,
                            onClick = onOpenCloudSync,
                        )
                        HairlineDivider(startIndent = 48.dp)
                        ProfileNavRow(
                            icon = ProfileDuotone.ShieldCheck,
                            tint = if (colors.isDark) Color(0xFF4BCB98) else Color(0xFF148F63),
                            title = "数据备份与恢复",
                            trailingText = ".jzb / JSON",
                            accentValue = false,
                            warnValue = false,
                            onClick = { onOpenSubPage(ProfileSubPage.DATA_BACKUP) },
                        )
                        HairlineDivider(startIndent = 48.dp)
                        ProfileNavRow(
                            icon = ProfileDuotone.ArrowsDownUp,
                            tint = if (colors.isDark) Color(0xFF9B94F6) else Color(0xFF5A54D4),
                            title = "账单导入与导出",
                            trailingText = "CSV / XLSX",
                            accentValue = false,
                            warnValue = false,
                            onClick = { onOpenSubPage(ProfileSubPage.DATA_TRANSFER) },
                        )
                        HairlineDivider(startIndent = 48.dp)
                        ProfileNavRow(
                            icon = ProfileDuotone.EyeSlash,
                            tint = if (colors.isDark) Color(0xFFEBA265) else Color(0xFFC26B2D),
                            title = "已隐藏账户",
                            trailingText = if (state.archivedAccounts.isEmpty()) "无" else "${state.archivedAccounts.size} 个",
                            accentValue = state.archivedAccounts.isNotEmpty(),
                            warnValue = false,
                            onClick = onOpenArchivedAccounts,
                        )
                    }
                }
            }

            item(key = "prefs_section", contentType = "section_card") {
                FolioCard {
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            "外观与偏好",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inkTertiary,
                            modifier = Modifier.padding(start = FolioSpacing.lg, top = FolioSpacing.md, bottom = FolioSpacing.xs),
                        )
                        ProfileNavRow(
                            icon = ProfileDuotone.Palette,
                            tint = if (colors.isDark) Color(0xFFF084B4) else Color(0xFFC94B82),
                            title = "主题与外观",
                            trailingText = state.prefs.themeMode.label,
                            accentValue = false,
                            warnValue = false,
                            onClick = { onOpenSubPage(ProfileSubPage.APPEARANCE) },
                        )
                    }
                }
            }

            item(key = "footer", contentType = "footer") {
                Text(
                    "拾厘记账 v$versionName · 本地私密记账",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkTertiary,
                    modifier = Modifier.fillMaxWidth().padding(vertical = FolioSpacing.xs),
                    textAlign = TextAlign.Center,
                )
            }
        }
        CopilotStatusBarScrim(listState = listState, modifier = Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun ProfileGridItem(
    icon: ImageVector,
    tint: Color,
    label: String,
    subLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(FolioRadii.control))
            .pressScaleClickable(pressedScale = 0.94f, haptic = FolioHaptic.TICK, onClick = onClick)
            .padding(vertical = FolioSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(FolioRadii.cardInner))
                .background(tint.copy(alpha = if (colors.isDark) 0.18f else 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(21.dp), tint = tint)
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = colors.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            subLabel,
            style = MaterialTheme.typography.labelSmall,
            color = colors.inkTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProfileNavRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    trailingText: String,
    accentValue: Boolean,
    warnValue: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalFolioColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .rowPressClickable(haptic = FolioHaptic.TICK, onClick = onClick)
            .padding(horizontal = FolioSpacing.lg),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md)) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = if (colors.isDark) 0.18f else 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, Modifier.size(18.dp), tint)
            }
            Text(title, style = MaterialTheme.typography.bodyLarge, color = colors.inkPrimary)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                trailingText,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = FolioTabularFeatures),
                color = when {
                    warnValue -> colors.warning
                    accentValue -> colors.inkSecondary
                    else -> colors.inkTertiary
                },
            )
            Icon(FolioIcons.ChevronRight, null, Modifier.size(16.dp), colors.inkTertiary)
        }
    }
}
