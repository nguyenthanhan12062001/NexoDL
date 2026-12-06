package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AudioMode
import com.example.data.local.SavedChannelEntity
import com.example.extractor.VideoQualityPreset
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChannelRulesSheet(
  channel: SavedChannelEntity,
  onDismiss: () -> Unit,
  onSave: (SavedChannelEntity) -> Unit,
) {
  val colors = NexoTheme.colors
  var autoNew by remember(channel.id) { mutableStateOf(channel.autoDownloadNew) }
  var minDurText by remember(channel.id) { mutableStateOf(channel.minDurationSec.toString()) }
  var minViewsText by remember(channel.id) { mutableStateOf(channel.minViews.toString()) }
  var preferHd by remember(channel.id) { mutableStateOf(channel.preferHd) }
  var qualityPreset by remember(channel.id) { mutableStateOf(channel.qualityPreset) }
  var audioMode by remember(channel.id) { mutableStateOf(channel.audioMode) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = colors.surface,
    contentColor = colors.textPrimary,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = NexoSpacing.md)
          .padding(top = NexoSpacing.xs, bottom = NexoSpacing.xl)
          .testTag("channel_rules_sheet"),
      verticalArrangement = Arrangement.spacedBy(NexoSpacing.sm),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = colors.primary.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.4f)),
          modifier = Modifier.size(40.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Tune,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.padding(9.dp),
          )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = stringResource(R.string.rules_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
          )
          Text(
            text = "@${channel.channelHandle}",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.infoCyan,
          )
        }
      }
      HorizontalDivider(color = colors.borderSubtle, thickness = 0.5.dp)

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(stringResource(R.string.rules_auto_new), style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary)
        Switch(checked = autoNew, onCheckedChange = { autoNew = it })
      }

      Text(stringResource(R.string.quality_preset_title), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
      QualityPresetCardsGrid(
        selectedPreset = qualityPreset,
        onSelectPreset = { preset ->
          qualityPreset = preset
          preferHd = preset != VideoQualityPreset.SD_DATA_SAVER
        },
        testTagPrefix = "rules_quality",
      )

      OutlinedTextField(
        value = minDurText,
        onValueChange = { minDurText = it.filter(Char::isDigit) },
        label = { Text(stringResource(R.string.rules_min_duration)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth(),
      )

      OutlinedTextField(
        value = minViewsText,
        onValueChange = { minViewsText = it.filter(Char::isDigit) },
        label = { Text(stringResource(R.string.rules_min_views)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth(),
      )

      Text(stringResource(R.string.rules_audio_mode), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        listOf(
          AudioMode.KEEP_ORIGINAL to R.string.rules_audio_keep,
          AudioMode.VIDEO_PLUS_MP3 to R.string.rules_audio_plus_mp3,
          AudioMode.MP3_ONLY to R.string.rules_audio_only,
        ).forEach { (mode, labelRes) ->
          FilterChip(
            selected = audioMode == mode,
            onClick = { audioMode = mode },
            shape = RoundedCornerShape(6.dp),
            label = { Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall) },
            colors =
              FilterChipDefaults.filterChipColors(
                selectedContainerColor = colors.primary,
                selectedLabelColor = colors.onPrimary,
              ),
          )
        }
      }

      Spacer(Modifier.height(NexoSpacing.xs))
      Button(
        onClick = {
          onSave(
            channel.copy(
              autoDownloadNew = autoNew,
              minDurationSec = minDurText.toIntOrNull() ?: 0,
              minViews = minViewsText.toLongOrNull() ?: 0L,
              preferHd = preferHd,
              qualityPreset = qualityPreset,
              audioMode = audioMode,
            )
          )
          onDismiss()
        },
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_channel_rules_btn"),
      ) {
        Text(stringResource(R.string.action_save))
      }
    }
  }
}
