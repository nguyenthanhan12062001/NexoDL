package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme
import kotlinx.coroutines.launch

/**
 * Phase 1: First-launch welcome carousel introducing NexoDL in Editorial Swiss Monochrome style.
 */
@Composable
fun FirstLaunchOnboardingOverlay(
  onCompleteOverview: () -> Unit,
  onSkipAll: () -> Unit,
) {
  val colors = NexoTheme.colors
  val pagerState = rememberPagerState(pageCount = { 3 })
  val scope = rememberCoroutineScope()

  val slides =
    listOf(
      Triple(Icons.Rounded.AutoAwesome, R.string.onb_welcome_1_title, R.string.onb_welcome_1_desc),
      Triple(Icons.Rounded.Bolt, R.string.onb_welcome_2_title, R.string.onb_welcome_2_desc),
      Triple(Icons.Rounded.VideoLibrary, R.string.onb_welcome_3_title, R.string.onb_welcome_3_desc),
    )

  Surface(
    modifier = Modifier.fillMaxSize().testTag("onboarding_overlay"),
    color = colors.background,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .statusBarsPadding()
          .navigationBarsPadding()
          .padding(NexoSpacing.xl),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Box(modifier = Modifier.size(6.dp).background(colors.primary, RoundedCornerShape(1.dp)))
          Text(
            text = "0${pagerState.currentPage + 1} / 03",
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
          )
        }
        TextButton(onClick = onSkipAll, modifier = Modifier.testTag("onboarding_skip_btn")) {
          Text(stringResource(R.string.action_skip), color = colors.textSecondary)
        }
      }

      HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { page ->
        val (icon, titleRes, descRes) = slides[page]
        Column(
          modifier = Modifier.fillMaxSize().padding(horizontal = NexoSpacing.sm),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.borderSubtle),
          ) {
            Icon(
              imageVector = icon,
              contentDescription = null,
              tint = colors.primary,
              modifier = Modifier.padding(28.dp).size(56.dp),
            )
          }
          Spacer(Modifier.height(NexoSpacing.xl))
          Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
          )
          Spacer(Modifier.height(NexoSpacing.sm))
          Text(
            text = stringResource(descRes),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
          )
        }
      }

      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          repeat(3) { idx ->
            val active = pagerState.currentPage == idx
            Box(
              modifier =
                Modifier
                  .size(width = if (active) 28.dp else 8.dp, height = 4.dp)
                  .background(
                    color = if (active) colors.primary else colors.borderSubtle,
                    shape = RoundedCornerShape(2.dp),
                  )
            )
          }
        }
        Spacer(Modifier.height(NexoSpacing.lg))
        Button(
          onClick = {
            if (pagerState.currentPage < 2) {
              val next = (pagerState.targetPage + 1).coerceAtMost(2)
              scope.launch { pagerState.animateScrollToPage(next) }
            } else {
              onCompleteOverview()
            }
          },
          shape = RoundedCornerShape(8.dp),
          colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
          modifier = Modifier.fillMaxWidth().height(50.dp).testTag("onboarding_next_btn"),
        ) {
          Text(
            text =
              if (pagerState.currentPage < 2) stringResource(R.string.action_next)
              else stringResource(R.string.onb_start_tour),
          )
        }
      }
    }
  }
}

/**
 * Phase 2: Interactive Feature Discovery spotlight guiding the user step-by-step on real UI anchors.
 */
@Composable
fun FeatureDiscoverySpotlight(
  searchBoxBounds: Rect?,
  bottomNavBounds: Rect?,
  onStepChanged: (Int) -> Unit,
  onFinish: () -> Unit,
) {
  val colors = NexoTheme.colors
  var step by remember { mutableIntStateOf(0) }

  val steps =
    listOf(
      Triple(R.string.disc_step_1_title, R.string.disc_step_1_desc, searchBoxBounds),
      Triple(R.string.disc_step_2_title, R.string.disc_step_2_desc, bottomNavBounds),
      Triple(R.string.disc_step_3_title, R.string.disc_step_3_desc, bottomNavBounds),
      Triple(R.string.disc_step_4_title, R.string.disc_step_4_desc, bottomNavBounds),
    )
  val (titleRes, descRes, targetBounds) = steps[step]

  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          onClick = {},
        )
        .testTag("feature_discovery_overlay"),
  ) {
    Canvas(
      modifier = Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    ) {
      drawRect(Color.Black.copy(alpha = 0.78f))
      if (targetBounds != null && !targetBounds.isEmpty) {
        val pad = 8.dp.toPx()
        val rectTopLeft = Offset((targetBounds.left - pad).coerceAtLeast(0f), (targetBounds.top - pad).coerceAtLeast(0f))
        val rectSize = Size(targetBounds.width + pad * 2, targetBounds.height + pad * 2)
        drawRoundRect(
          color = Color.Transparent,
          topLeft = rectTopLeft,
          size = rectSize,
          cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
          blendMode = BlendMode.Clear,
        )
        drawRoundRect(
          color = colors.primary,
          topLeft = rectTopLeft,
          size = rectSize,
          cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
          style = Stroke(width = 1.5.dp.toPx()),
        )
      }
    }

    val placeNearTop = step >= 1
    Surface(
      modifier =
        Modifier
          .align(if (placeNearTop) Alignment.Center else Alignment.BottomCenter)
          .padding(horizontal = NexoSpacing.md, vertical = if (placeNearTop) 0.dp else 112.dp)
          .fillMaxWidth(),
      shape = RoundedCornerShape(10.dp),
      color = colors.surfaceElevated,
      border = BorderStroke(1.dp, colors.primary),
    ) {
      Column(modifier = Modifier.padding(NexoSpacing.md)) {
        Text(
          text = stringResource(titleRes),
          style = MaterialTheme.typography.titleMedium,
          color = colors.textPrimary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
          text = stringResource(descRes),
          style = MaterialTheme.typography.bodyMedium,
          color = colors.textSecondary,
        )
        Spacer(Modifier.height(NexoSpacing.md))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedButton(
            onClick = onFinish,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.testTag("discovery_skip_btn"),
          ) {
            Text(stringResource(R.string.action_skip))
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${step + 1}/4", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
            Spacer(Modifier.width(4.dp))
            Button(
              onClick = {
                if (step < steps.lastIndex) {
                  step += 1
                  onStepChanged(step)
                } else {
                  onFinish()
                }
              },
              shape = RoundedCornerShape(8.dp),
              colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
              modifier = Modifier.testTag("discovery_next_btn"),
            ) {
              Text(
                text =
                  if (step < steps.lastIndex) stringResource(R.string.action_next)
                  else stringResource(R.string.disc_finish),
              )
            }
          }
        }
      }
    }
  }
}
