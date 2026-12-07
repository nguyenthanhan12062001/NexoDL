package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.download.LiveActivityBannerState
import com.example.download.LiveActivityMode
import com.example.download.LogEntry
import com.example.extractor.LogLevel
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveActivityDock(
  banner: LiveActivityBannerState,
  onOpenLog: () -> Unit,
  onStop: () -> Unit,
  onRetry: () -> Unit,
  onDismiss: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val colors = NexoTheme.colors
  val visible = banner.mode != LiveActivityMode.IDLE

  LaunchedEffect(banner.mode, banner.title, banner.subtitle) {
    if (banner.mode == LiveActivityMode.ERROR) {
      delay(5_000L)
      onDismiss()
    }
  }

  AnimatedVisibility(
    visible = visible,
    enter = slideInVertically { it } + fadeIn(),
    exit = slideOutVertically { it } + fadeOut(),
    modifier = modifier,
  ) {
    val accent =
      when (banner.mode) {
        LiveActivityMode.ERROR -> colors.errorCoral
        LiveActivityMode.WAITING_NETWORK, LiveActivityMode.CAPTCHA_REQUIRED -> colors.warningAmber
        else -> colors.primary
      }
    val leadingIcon =
      when (banner.mode) {
        LiveActivityMode.ERROR -> Icons.Rounded.ErrorOutline
        LiveActivityMode.WAITING_NETWORK -> Icons.Rounded.WifiOff
        else -> Icons.Rounded.Bolt
      }
    val canDismissBySwipe =
      banner.mode == LiveActivityMode.ERROR ||
        banner.mode == LiveActivityMode.WAITING_NETWORK ||
        banner.mode == LiveActivityMode.CAPTCHA_REQUIRED

    key(banner.mode, banner.title, banner.subtitle) {
      val dismissState =
        rememberSwipeToDismissBoxState(
          confirmValueChange = { target ->
            if (canDismissBySwipe && target != SwipeToDismissBoxValue.Settled) {
              onDismiss()
              true
            } else {
              false
            }
          }
        )

      SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = canDismissBySwipe,
        enableDismissFromEndToStart = canDismissBySwipe,
        backgroundContent = {},
      ) {
        Surface(
          modifier =
            Modifier
              .fillMaxWidth()
              .padding(horizontal = NexoSpacing.md, vertical = 4.dp)
              .semantics { liveRegion = LiveRegionMode.Polite }
              .clickable(onClick = onOpenLog)
              .testTag("live_activity_dock"),
          shape = RoundedCornerShape(10.dp),
          color = colors.surfaceElevated,
          border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        ) {
          Column {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = banner.title,
                  style = MaterialTheme.typography.labelLarge,
                  color = colors.textPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (banner.subtitle.isNotBlank()) {
                  Text(
                    text = banner.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
              if (banner.canStop) {
                IconButton(
                  onClick = onStop,
                  modifier = Modifier.minimumInteractiveComponentSize().size(36.dp).testTag("live_dock_stop"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Stop,
                    contentDescription = stringResource(R.string.action_stop),
                    tint = colors.errorCoral,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
              if (banner.canRetry) {
                IconButton(
                  onClick = onRetry,
                  modifier = Modifier.minimumInteractiveComponentSize().size(36.dp).testTag("live_dock_retry"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.action_retry),
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
            if (banner.progressFraction != null) {
              LinearProgressIndicator(
                progress = { banner.progressFraction.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = accent,
                trackColor = colors.surfaceVariant,
              )
            } else if (banner.mode == LiveActivityMode.SCANNING) {
              LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = accent,
                trackColor = colors.surfaceVariant,
              )
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveLogBottomSheet(
  logs: List<LogEntry>,
  onDismiss: () -> Unit,
  onClear: () -> Unit,
  onCopyAll: (String) -> Unit,
  exportText: () -> String,
) {
  val colors = NexoTheme.colors
  val context = LocalContext.current

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = colors.surface,
    contentColor = colors.textPrimary,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = NexoSpacing.md)
          .padding(bottom = NexoSpacing.lg)
          .testTag("live_log_sheet"),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.log_title),
          style = MaterialTheme.typography.titleMedium,
          color = colors.textPrimary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = {
              val text = exportText()
              val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
              cm?.setPrimaryClip(ClipData.newPlainText("NexoDL Logs", text))
              onCopyAll(context.getString(R.string.log_copied))
            },
            modifier = Modifier.testTag("copy_logs_button"),
          ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.action_copy))
          }
          FilledTonalButton(onClick = onClear) {
            Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
          }
          IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
          }
        }
      }
      Spacer(Modifier.height(NexoSpacing.sm))
      Surface(
        modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 380.dp),
        shape = RoundedCornerShape(14.dp),
        color = colors.background,
        border = BorderStroke(1.dp, colors.borderSubtle),
      ) {
        LazyColumn(
          modifier = Modifier.padding(NexoSpacing.sm),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          items(items = logs, key = { it.id }) { entry ->
            val lineColor =
              when (entry.level) {
                LogLevel.INFO -> colors.infoCyan
                LogLevel.SUCCESS -> colors.successEmerald
                LogLevel.WARNING -> colors.warningAmber
                LogLevel.ERROR -> colors.errorCoral
              }
            Text(
              text = "[${entry.timestamp}] ${entry.message}",
              style = MaterialTheme.typography.labelSmall,
              color = lineColor,
            )
          }
        }
      }
    }
  }
}
