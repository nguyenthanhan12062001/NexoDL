package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme
import com.example.update.AppUpdateInfo
import java.util.Locale

@Composable
fun UpdateAvailableDialog(
  updateInfo: AppUpdateInfo,
  onDismiss: () -> Unit,
  onSkipVersion: () -> Unit = onDismiss,
  onDownloadApk: () -> Unit,
  onViewOnGitHub: () -> Unit,
) {
  val colors = NexoTheme.colors

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true),
  ) {
    Card(
      shape = RoundedCornerShape(24.dp),
      colors = CardDefaults.cardColors(containerColor = colors.surface),
      border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
      modifier = Modifier.fillMaxWidth().testTag("update_available_dialog"),
    ) {
      Column(
        modifier = Modifier.padding(NexoSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(NexoSpacing.md),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.primary.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
            modifier = Modifier.size(48.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.RocketLaunch,
              contentDescription = null,
              tint = colors.primaryGlow,
              modifier = Modifier.padding(12.dp),
            )
          }

          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = stringResource(R.string.update_dialog_title),
              style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
              color = colors.textPrimary,
            )
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = "v${updateInfo.currentVersion}",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
              )
              Text(
                text = "➔",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.primaryGlow,
              )
              Surface(
                shape = CircleShape,
                color = colors.primary.copy(alpha = 0.2f),
                modifier = Modifier.padding(horizontal = 2.dp),
              ) {
                Text(
                  text = "v${updateInfo.latestVersion}",
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                  color = colors.primaryGlow,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
              }
            }
          }
        }

        HorizontalDivider(color = colors.borderSubtle)

        if (updateInfo.releaseTitle.isNotBlank() || updateInfo.publishedAt.isNotBlank() || updateInfo.apkSize > 0L) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (updateInfo.releaseTitle.isNotBlank()) {
              Text(
                text = updateInfo.releaseTitle,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              if (updateInfo.apkSize > 0L) {
                val sizeMb = String.format(Locale.US, "%.1f", updateInfo.apkSize / (1024.0 * 1024.0))
                Text(
                  text = "${stringResource(R.string.update_size_label)}: ~$sizeMb MB",
                  style = MaterialTheme.typography.labelMedium,
                  color = colors.infoCyan,
                )
              }
              val dateLabel = updateInfo.publishedAt.take(10)
              if (dateLabel.isNotBlank()) {
                Text(
                  text = "${stringResource(R.string.update_released_label)}: $dateLabel",
                  style = MaterialTheme.typography.labelSmall,
                  color = colors.textMuted,
                )
              }
            }
          }
        }

        if (updateInfo.releaseNotes.isNotBlank()) {
          Text(
            text = stringResource(R.string.update_changelog_title),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary,
          )

          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .heightIn(max = 180.dp)
                .background(colors.surfaceElevated, RoundedCornerShape(12.dp))
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
          ) {
            Text(
              text = updateInfo.releaseNotes,
              style = MaterialTheme.typography.bodySmall,
              color = colors.textSecondary,
            )
          }
        }

        Spacer(Modifier.height(4.dp))

        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = onDownloadApk,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
            modifier = Modifier.fillMaxWidth().testTag("update_download_btn"),
          ) {
            Icon(
              imageVector = if (updateInfo.apkDownloadUrl != null) Icons.Rounded.Download else Icons.Rounded.OpenInNew,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = stringResource(
                if (updateInfo.apkDownloadUrl != null) R.string.update_action_download
                else R.string.update_action_open_release
              )
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            OutlinedButton(
              onClick = onViewOnGitHub,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.weight(1f).testTag("update_github_btn"),
            ) {
              Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(
                text = stringResource(R.string.update_action_view_github),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }

            TextButton(
              onClick = onSkipVersion,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.testTag("update_skip_btn"),
            ) {
              Text(stringResource(R.string.update_action_skip), color = colors.textMuted)
            }

            TextButton(
              onClick = onDismiss,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.testTag("update_later_btn"),
            ) {
              Text(stringResource(R.string.update_action_later), color = colors.textSecondary)
            }
          }
        }
      }
    }
  }
}
