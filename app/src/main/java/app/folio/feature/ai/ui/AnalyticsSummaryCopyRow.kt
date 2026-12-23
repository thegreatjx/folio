package app.folio.feature.ai.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import app.folio.ui.components.FilterPill
import app.folio.ui.icons.FolioIcons
import app.folio.ui.theme.FolioSpacing
import app.folio.ui.theme.LocalFolioColors

@Composable
fun AnalyticsSummaryCopyRow(
    onBuildSummary: (isYear: Boolean) -> String,
    onCopied: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFolioColors.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "脱敏摘要",
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkSecondary,
            maxLines = 1,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(FolioSpacing.sm)) {
            FilterPill(
                label = "复制本月",
                selected = false,
                leadingIcon = FolioIcons.Copy,
                onClick = {
                    val md = onBuildSummary(false)
                    clipboard.setText(AnnotatedString(md))
                    onCopied("已复制本月脱敏 Markdown 摘要")
                },
            )
            FilterPill(
                label = "复制本年",
                selected = false,
                leadingIcon = FolioIcons.Copy,
                onClick = {
                    val md = onBuildSummary(true)
                    clipboard.setText(AnnotatedString(md))
                    onCopied("已复制本年脱敏 Markdown 摘要")
                },
            )
        }
    }
}
