package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.automation.AutomationState
import com.example.automation.PerformanceEngine
import com.example.automation.SystemPowerAnalysis
import com.example.automation.SystemPowerMetric
import com.example.ui.theme.ElectricOrange
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SkyCyan
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceElevated
import com.example.ui.theme.TelemetryGreen
import com.example.ui.theme.WarmAmber
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val OverdriveCrimson = Color(0xFFFF3D6E)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PowerPerformanceCard(
  state: AutomationState,
  powerAnalysis: SystemPowerAnalysis,
  onPowerLevelChange: (Int) -> Unit,
  onFastDetectionBoostChange: (Boolean) -> Unit,
  onRunSystemAnalysis: () -> SystemPowerAnalysis,
  onApplyMaxOverdrive: (Int) -> Unit,
) {
  val perf = state.performanceProfile
  var showAnalyzerMenu by rememberSaveable { mutableStateOf(false) }
  var isAnalyzing by remember { mutableStateOf(false) }
  val scope = rememberCoroutineScope()

  val accentColor by
    animateColorAsState(
      targetValue =
        when {
          perf.powerPercent > 100 -> OverdriveCrimson
          perf.powerPercent >= 90 -> ElectricOrange
          perf.powerPercent >= 70 -> SkyCyan
          perf.powerPercent >= 45 -> TelemetryGreen
          else -> WarmAmber
        },
      animationSpec = tween(220),
      label = "power_accent",
    )

  Surface(
    shape = RoundedCornerShape(20.dp),
    color = SlateSurface,
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.48f)),
    modifier = Modifier.fillMaxWidth().testTag("power_performance_card"),
  ) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .drawBehind {
            drawCircle(
              brush =
                Brush.radialGradient(
                  colors =
                    listOf(
                      accentColor.copy(alpha = if (perf.isOverdrive) 0.19f else 0.14f),
                      Color.Transparent,
                    ),
                  center = Offset(size.width * 0.90f, size.height * 0.12f),
                  radius = size.width * 0.58f,
                ),
            )
          }
          .padding(16.dp),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
          ) {
            Box(
              modifier =
                Modifier.size(34.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .background(accentColor.copy(alpha = 0.18f)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = if (perf.isOverdrive) Icons.Rounded.RocketLaunch else Icons.Rounded.Bolt,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(20.dp),
              )
            }
            Column {
              Text(
                text = "Puissance & Overdrive",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = perf.modeLabel,
                style = MaterialTheme.typography.labelMedium,
                color = accentColor,
                fontWeight = FontWeight.SemiBold,
              )
            }
          }

          Surface(
            shape = CircleShape,
            color = accentColor.copy(alpha = 0.18f),
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.50f)),
          ) {
            Text(
              text = "${perf.powerPercent}%",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = accentColor,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
          }
        }

        // Real detected device hardware resources
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = SlateSurfaceElevated,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.weight(1f),
            ) {
              Icon(
                imageVector = Icons.Rounded.Memory,
                contentDescription = null,
                tint = SkyCyan,
                modifier = Modifier.size(16.dp),
              )
              Spacer(Modifier.width(8.dp))
              Text(
                text = state.formattedHardwareSummary,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (state.lastReactionLatencyMs > 0L) {
              Text(
                text = "Clic : ${state.lastReactionLatencyMs} ms",
                style = MaterialTheme.typography.labelSmall,
                color = TelemetryGreen,
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }

        // Smooth Slider 10%..150% (Overdrive > 100%)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Slider(
            value = perf.powerPercent.toFloat(),
            onValueChange = { onPowerLevelChange(it.roundToInt()) },
            valueRange =
              PerformanceEngine.MIN_POWER_PERCENT.toFloat()..PerformanceEngine.MAX_POWER_PERCENT.toFloat(),
            colors =
              SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = SlateSurfaceElevated,
              ),
            modifier = Modifier.fillMaxWidth().testTag("power_level_slider"),
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Éco 10%",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = "100% Standard",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = "150% Overdrive",
              style = MaterialTheme.typography.labelSmall,
              color = OverdriveCrimson,
              fontWeight = FontWeight.Bold,
            )
          }
        }

        // Quick preset chips including >100% Overdrive Max
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          val presets =
            listOf(
              25 to "Éco 25%",
              55 to "Normal 55%",
              85 to "Turbo 85%",
              100 to "100% (~7ms)",
              150 to "Max 150% 🔥",
            )
          presets.forEach { (value, label) ->
            val selected =
              when (value) {
                25 -> perf.powerPercent <= 35
                55 -> perf.powerPercent in 36..68
                85 -> perf.powerPercent in 69..94
                100 -> perf.powerPercent in 95..114
                else -> perf.powerPercent >= 115
              }
            FilterChip(
              selected = selected,
              onClick = { onPowerLevelChange(value) },
              label = { Text(label, maxLines = 1) },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = accentColor.copy(alpha = 0.22f),
                  selectedLabelColor = accentColor,
                ),
              modifier = Modifier.testTag("power_preset_$value"),
            )
          }
        }

        // Computed engine telemetry strip
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          PowerStatPill(
            label = "Scan écran",
            value = "${perf.stepPollIntervalMs} ms",
            accent = SkyCyan,
            modifier = Modifier.weight(1f),
          )
          PowerStatPill(
            label = "Réaction clic",
            value =
              if (perf.stepTransitionDelayMs == 0L) "~${perf.estimatedClickReactionMs} ms"
              else "${perf.estimatedClickReactionMs} ms",
            accent = accentColor,
            modifier = Modifier.weight(1f),
          )
          PowerStatPill(
            label = "CPU / OCR",
            value = "${perf.workerThreads}T • ${perf.ocrThrottleMs} ms",
            accent = TelemetryGreen,
            modifier = Modifier.weight(1f),
          )
        }

        HorizontalDivider(color = SlateBorder)

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f),
          ) {
            Box(
              modifier =
                Modifier.size(32.dp)
                  .clip(RoundedCornerShape(9.dp))
                  .background(
                    if (state.fastDetectionBoost) TelemetryGreen.copy(alpha = 0.18f)
                    else SlateSurfaceElevated,
                  ),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Rounded.Speed,
                contentDescription = null,
                tint = if (state.fastDetectionBoost) TelemetryGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
              )
            }
            Column(modifier = Modifier.padding(end = 8.dp)) {
              Text(
                text = "Boost détection (+20%)",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "Accélère encore l'OCR, le va-et-vient et les transitions",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          Switch(
            checked = state.fastDetectionBoost,
            onCheckedChange = onFastDetectionBoostChange,
            colors =
              SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = TelemetryGreen,
              ),
            modifier = Modifier.testTag("fast_detection_boost_switch"),
          )
        }

        // System Power Analyzer Toggle Menu Button
        FilledTonalButton(
          onClick = {
            val opening = !showAnalyzerMenu
            showAnalyzerMenu = true
            if (opening || !isAnalyzing) {
              isAnalyzing = true
              scope.launch {
                delay(320L)
                onRunSystemAnalysis()
                isAnalyzing = false
              }
            } else {
              showAnalyzerMenu = false
            }
          },
          colors =
            ButtonDefaults.filledTonalButtonColors(
              containerColor = SkyCyan.copy(alpha = 0.14f),
              contentColor = SkyCyan,
            ),
          shape = RoundedCornerShape(14.dp),
          modifier =
            Modifier.fillMaxWidth()
              .height(48.dp)
              .minimumInteractiveComponentSize()
              .testTag("analyze_system_power_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Analytics,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(8.dp))
          Text(
            text =
              if (isAnalyzing) "Analyse du système en cours…"
              else "Analyser la puissance système (${powerAnalysis.overallScorePercent}/100)",
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Icon(
            imageVector =
              if (showAnalyzerMenu) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
          )
        }

        AnimatedVisibility(
          visible = showAnalyzerMenu,
          enter = fadeIn(tween(200)) + expandVertically(tween(240)),
          exit = fadeOut(tween(150)) + shrinkVertically(tween(200)),
        ) {
          SystemPowerAnalyzerPanel(
            analysis = powerAnalysis,
            isAnalyzing = isAnalyzing,
            currentPowerPercent = perf.powerPercent,
            onApplyRecommended = { onApplyMaxOverdrive(powerAnalysis.recommendedMaxPowerPercent) },
            onApplyMax150 = { onApplyMaxOverdrive(PerformanceEngine.MAX_POWER_PERCENT) },
            onReanalyze = {
              isAnalyzing = true
              scope.launch {
                delay(320L)
                onRunSystemAnalysis()
                isAnalyzing = false
              }
            },
          )
        }

        Text(
          text =
            if (perf.isOverdrive) {
              "Mode Overdrive actif (${perf.workerThreads} threads, OCR accéléré) • Attente anti-« Revérifier » maintenue avant chaque clic sur « Vérifier »."
            } else {
              "Poussez au-delà de 100% (jusqu'à 150% Overdrive) et lancez l'analyse système tout en évitant l'erreur « Revérifier »."
            },
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun SystemPowerAnalyzerPanel(
  analysis: SystemPowerAnalysis,
  isAnalyzing: Boolean,
  currentPowerPercent: Int,
  onApplyRecommended: () -> Unit,
  onApplyMax150: () -> Unit,
  onReanalyze: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = SlateSurfaceElevated,
    border = BorderStroke(1.dp, SkyCyan.copy(alpha = 0.38f)),
    modifier = Modifier.fillMaxWidth().testTag("system_power_analyzer_panel"),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Analyse Puissance Système",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = SkyCyan,
          )
          Text(
            text = analysis.summaryHeadline,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
        Surface(
          shape = CircleShape,
          color = TelemetryGreen.copy(alpha = 0.16f),
          border = BorderStroke(1.dp, TelemetryGreen.copy(alpha = 0.45f)),
        ) {
          Text(
            text = "Max ${analysis.recommendedMaxPowerPercent}%",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = TelemetryGreen,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      if (isAnalyzing) {
        LinearProgressIndicator(
          color = SkyCyan,
          trackColor = ObsidianBg,
          modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
        )
      }

      AnalyzerMetricBar(metric = analysis.ocrMetric, accent = SkyCyan)
      AnalyzerMetricBar(metric = analysis.roundTripMetric, accent = TelemetryGreen)
      AnalyzerMetricBar(metric = analysis.workflowMetric, accent = WarmAmber)

      analysis.bottleneckTip?.let { tip ->
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = ObsidianBg.copy(alpha = 0.65f),
          border = BorderStroke(1.dp, SlateBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "Conseil : $tip • Bench CPU : ${analysis.dispatchBenchmarkMicros} µs",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Button(
          onClick = onApplyMax150,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = OverdriveCrimson,
              contentColor = Color.White,
            ),
          shape = RoundedCornerShape(12.dp),
          modifier =
            Modifier.weight(1f)
              .height(48.dp)
              .minimumInteractiveComponentSize()
              .testTag("push_max_power_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.RocketLaunch,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(Modifier.width(6.dp))
          Text(
            text =
              if (currentPowerPercent >= PerformanceEngine.MAX_POWER_PERCENT) "Max 150% actif ✓"
              else "Pousser au Max (150%)",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        if (analysis.recommendedMaxPowerPercent < PerformanceEngine.MAX_POWER_PERCENT) {
          FilledTonalButton(
            onClick = onApplyRecommended,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.height(48.dp).minimumInteractiveComponentSize().testTag("apply_recommended_power_button"),
          ) {
            Text("${analysis.recommendedMaxPowerPercent}%", fontWeight = FontWeight.Bold)
          }
        } else {
          FilledTonalButton(
            onClick = onReanalyze,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.height(48.dp).minimumInteractiveComponentSize().testTag("reanalyze_power_button"),
          ) {
            Text("Recalculer", fontWeight = FontWeight.SemiBold)
          }
        }
      }
    }
  }
}

@Composable
private fun AnalyzerMetricBar(
  metric: SystemPowerMetric,
  accent: Color,
) {
  val animatedFraction by
    animateFloatAsState(
      targetValue = (metric.scorePercent / 100f).coerceIn(0f, 1f),
      animationSpec = tween(420, easing = FastOutSlowInEasing),
      label = "metric_${metric.id}",
    )

  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = metric.title,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Text(
        text = "${metric.scorePercent}% • ${metric.statusLabel}",
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = accent,
      )
    }
    LinearProgressIndicator(
      progress = { animatedFraction },
      color = accent,
      trackColor = ObsidianBg,
      modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
    )
    Text(
      text = metric.detail,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun PowerStatPill(
  label: String,
  value: String,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = SlateSurfaceElevated,
    border = BorderStroke(1.dp, SlateBorder),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = value,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = accent,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

