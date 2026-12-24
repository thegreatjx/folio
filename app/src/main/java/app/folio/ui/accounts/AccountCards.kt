package app.folio.ui.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.folio.core.ledger.AccountSubType
import app.folio.core.ledger.AccountType
import app.folio.core.ledger.Money
import app.folio.data.bank.parseHexColor
import app.folio.data.repo.AccountModel
import app.folio.ui.components.*
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioRadii
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.FolioTabularFeatures
import app.folio.ui.theme.LocalFolioColors
import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal fun resolveBrandVisual(account: AccountModel, fallbackAccent: Color): Triple<String?, Color, String> {
    val preset = account.resolvedBank
    val code = account.bankCode ?: preset?.code
    val brand = parseHexColor(account.brandColorHex) ?: preset?.brandColor ?: fallbackAccent
    val monogram = preset?.monogram ?: account.bankName?.take(1) ?: account.name.take(1)
    return Triple(code, brand, monogram)
}

@Composable
internal fun AccountLeadingBadge(account: AccountModel, sizeDp: Int = 36) {
    val colors = LocalFolioColors.current
    val (code, brand, monogram) = resolveBrandVisual(account, colors.accent)
    val isContact = account.subType == AccountSubType.RECEIVABLE || account.subType == AccountSubType.PAYABLE
    if (isContact && code == null) {
        CategoryBadge(
            iconKey = account.iconKey,
            size = sizeDp.dp,
            iconSize = (sizeDp * 0.5f).dp,
            tintOverride = if (account.subType == AccountSubType.RECEIVABLE) colors.income else colors.warning,
        )
    } else {
        BankBadge(
            monogram = monogram,
            brandColor = brand,
            size = sizeDp.dp,
            fontSize = 14.sp,
            bankCode = code,
        )
    }
}

@Composable
internal fun AccountActionDock(
    account: AccountModel,
    onEditBalance: () -> Unit,
    onRecordIncome: () -> Unit,
    onTransfer: () -> Unit,
    onRepay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val isLiability = account.type == AccountType.LIABILITY
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(FolioSpacing.sm)) {
        ActionDockTile(
            label = "修改余额",
            icon = FolioIcons.Sliders,
            accentBg = colors.softButtonBg,
            accentFg = colors.softButtonText,
            onClick = onEditBalance,
            modifier = Modifier.weight(1f),
        )
        ActionDockTile(
            label = "记收入",
            icon = FolioIcons.Plus,
            accentBg = colors.incomeSoft,
            accentFg = colors.income,
            onClick = onRecordIncome,
            modifier = Modifier.weight(1f),
        )
        ActionDockTile(
            label = "转账",
            icon = FolioIcons.Transfer,
            accentBg = colors.surfaceSubtle,
            accentFg = colors.inkPrimary,
            onClick = onTransfer,
            modifier = Modifier.weight(1f),
        )
        if (isLiability) {
            ActionDockTile(
                label = "还款",
                icon = FolioIcons.CreditCard,
                accentBg = colors.warningSoft,
                accentFg = colors.warning,
                onClick = onRepay,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ActionDockTile(
    label: String,
    icon: ImageVector,
    accentBg: Color,
    accentFg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(FolioRadii.control))
            .background(colors.surface)
            .border(Dp.Hairline, colors.hairline, RoundedCornerShape(FolioRadii.control))
            .pressScaleClickable(pressedScale = 0.96f, haptic = FolioHaptic.TICK, onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(accentBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(17.dp), accentFg)
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = colors.inkPrimary,
            maxLines = 1,
        )
    }
}

@Composable
fun BankCardFace(
    account: AccountModel,
    masked: Boolean,
    onClick: (() -> Unit)? = null,
    onEditName: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    val (_, rawBrand, _) = resolveBrandVisual(account, colors.accent)
    val isCredit = account.type == AccountType.LIABILITY
    val owed = if (isCredit) account.owedAmount else Money.ZERO
    val available = remember(account) { account.availableCreditLimit() }

    val daysToRepay = remember(account.repaymentDay) {
        val rd = account.repaymentDay ?: return@remember null
        val today = LocalDate.now()
        var target = today.withDayOfMonth(rd.coerceAtMost(today.lengthOfMonth()))
        if (target.isBefore(today)) {
            val next = today.plusMonths(1)
            target = next.withDayOfMonth(rd.coerceAtMost(next.lengthOfMonth()))
        }
        ChronoUnit.DAYS.between(today, target).toInt()
    }

    val shape = RoundedCornerShape(FolioRadii.hero)
    val cardStart = if (colors.isDark) colors.surfaceElevated else colors.surface
    val cardEnd = if (colors.isDark) colors.surface else colors.surfaceSubtle
    val neutralBrush = remember(cardStart, cardEnd) {
        Brush.linearGradient(listOf(cardStart, cardEnd), Offset.Zero, Offset(900f, 520f))
    }
    val subtleTintBrush = remember(rawBrand, colors.isDark) {
        Brush.radialGradient(
            colors = listOf(rawBrand.copy(alpha = if (colors.isDark) 0.10f else 0.055f), Color.Transparent),
            center = Offset(780f, 80f),
            radius = 540f,
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(neutralBrush)
            .background(subtleTintBrush)
            .border(Dp.Hairline, if (colors.isDark) colors.rimLight else colors.hairline, shape)
            .then(if (onClick != null) Modifier.pressScaleClickable(pressedScale = 0.985f, onClick = onClick) else Modifier),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(FolioSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(FolioSpacing.lg),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(Modifier.weight(1f), Arrangement.spacedBy(FolioSpacing.md), Alignment.CenterVertically) {
                    AccountLeadingBadge(account, sizeDp = 36)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                account.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (onEditName != null) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .pressScaleClickable(pressedScale = 0.9f, haptic = FolioHaptic.TICK, onClick = onEditName),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(colors.surfaceSubtle),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(FolioIcons.Edit, "修改名称", Modifier.size(13.dp), colors.inkSecondary)
                                    }
                                }
                            }
                        }
                        val subLabel = buildList {
                            if (!account.bankName.isNullOrBlank() && !account.name.contains(account.bankName)) add(account.bankName)
                            if (!account.cardLast4.isNullOrBlank()) add("尾号 ${account.cardLast4}")
                            if (isEmpty()) add(account.subType.displayName)
                        }.joinToString(" · ")
                        Text(subLabel, style = MaterialTheme.typography.labelSmall, color = colors.inkSecondary, maxLines = 1)
                    }
                }
                Text(
                    account.subType.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkSecondary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.surfaceSubtle)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (isCredit) "当前待还" else "当前余额",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkSecondary,
                )
                AmountText(
                    money = if (isCredit) owed else account.balance,
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 28.sp, fontWeight = FontWeight.Bold),
                    color = if (isCredit && owed.isPositive) colors.warning else colors.inkPrimary,
                    masked = masked,
                )
            }

            val hasFooter = (isCredit && (available != null || account.repaymentDay != null)) || !account.accountNote.isNullOrBlank()
            if (hasFooter) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    if (isCredit && available != null) {
                        Text(
                            "可用额度 ${if (masked) "••••" else available.format()}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                            color = colors.inkSecondary,
                        )
                    } else if (!account.accountNote.isNullOrBlank()) {
                        Text(
                            account.accountNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    when {
                        isCredit && daysToRepay != null && daysToRepay <= 3 -> Text(
                            if (daysToRepay == 0) "今日还款" else "距还款 ${daysToRepay} 天",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.danger,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.dangerSoft)
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                        isCredit && account.billingDay != null && account.repaymentDay != null -> Text(
                            "${account.billingDay}日账单 · ${account.repaymentDay}日还款",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkTertiary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PfmAccountRow(account: AccountModel, masked: Boolean, onClick: () -> Unit) {
    val colors = LocalFolioColors.current
    val isLiability = account.type == AccountType.LIABILITY
    val owed = if (isLiability) account.owedAmount else Money.ZERO
    val available = remember(account) { account.availableCreditLimit() }

    val subtitle = remember(account, masked) {
        when {
            isLiability -> buildList {
                if (available != null) add("可用 ${if (masked) "••••" else available.format()}")
                if (account.repaymentDay != null) add("${account.repaymentDay}日还款")
                if (isEmpty()) add(account.bankName ?: account.subType.displayName)
            }.joinToString(" · ")
            account.subType == AccountSubType.RECEIVABLE -> "应收 / 待报销"
            account.subType == AccountSubType.PAYABLE -> "借入应付"
            else -> buildList {
                if (!account.bankName.isNullOrBlank() && !account.name.contains(account.bankName)) add(account.bankName)
                if (!account.cardLast4.isNullOrBlank()) add("•••• ${account.cardLast4}")
                if (isEmpty()) add(account.subType.displayName)
            }.joinToString(" · ")
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .rowPressClickable(onClick = onClick)
            .padding(horizontal = FolioSpacing.lg, vertical = FolioSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(FolioSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccountLeadingBadge(account, sizeDp = 36)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    account.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isLiability && !account.cardLast4.isNullOrBlank()) {
                    Text(
                        "•••• ${account.cardLast4}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                        color = colors.inkTertiary,
                    )
                }
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = FolioTabularFeatures),
                color = colors.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(1.dp)) {
            val amountToShow = if (isLiability) owed else account.balance
            val amountColor = when {
                isLiability && owed.isPositive -> colors.warning
                account.subType == AccountSubType.RECEIVABLE && account.balance.isPositive -> colors.income
                else -> colors.inkPrimary
            }
            AmountText(
                money = amountToShow,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp),
                color = amountColor,
                masked = masked,
            )
            if (isLiability) {
                Text(
                    if (owed.isPositive) "待还" else "无欠款",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkTertiary,
                )
            }
        }
    }
}
