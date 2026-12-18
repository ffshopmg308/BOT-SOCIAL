package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.automation.AutomationLogEntry
import com.example.automation.AutomationPhase
import com.example.automation.AutomationState
import com.example.automation.LogLevel
import com.example.ui.theme.CosmosBg
import com.example.ui.theme.CosmosBorder
import com.example.ui.theme.CosmosSurface
import com.example.ui.theme.CosmosSurfaceElevated
import com.example.ui.theme.CrimsonPulse
import com.example.ui.theme.IceCyan
import com.example.ui.theme.MintEmerald
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TurbineGold
import com.example.ui.theme.TurbineViolet
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AccessibilityBannerCard(
  isEnabled: Boolean,
  isServiceConnected: Boolean = isEnabled,
  onEnableClick: () -> Unit,
) {
  val fullyReady = isEnabled && isServiceConnected
  val accentColor by
    animateColorAsState(
      targetValue =
        when {
          fullyReady -> MintEmerald
          isEnabled && !isServiceConnected -> CrimsonPulse
          else -> TurbineGold
        },
      animationSpec = tween(250),
      label = "accessibility_accent",
    )

  Surface(
    shape = RoundedCornerShape(20.dp),
    color = CosmosSurface,
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier =
            Modifier.size(42.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(accentColor.copy(alpha = 0.16f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector =
              when {
                fullyReady -> Icons.Rounded.CheckCircle
                isEnabled && !isServiceConnected -> Icons.Rounded.WarningAmber
                else -> Icons.Rounded.AccessibilityNew
              },
            contentDescription = null,
            tint = accentColor,
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text =
              when {
                fullyReady -> "Accessibilité active"
                isEnabled && !isServiceConnected -> "Service d'accessibilité non lié"
                else -> "Permission d'accessibilité requise"
              },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text =
              when {
                fullyReady ->
                  "Turbautom peut lire l'écran, piloter votre navigateur/Instagram et afficher le HUD flottant."
                isEnabled && !isServiceConnected ->
                  "Le paramètre est coché mais Android n'a pas démarré le service : désactivez puis réactivez Turbautom Automatisation."
                else ->
                  "Paramètres → Accessibilité → Turbautom Automatisation → Activer pour autoriser les clics."
              },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (!fullyReady) {
        Button(
          onClick = onEnableClick,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = if (isEnabled && !isServiceConnected) CrimsonPulse else TurbineGold,
              contentColor = if (isEnabled && !isServiceConnected) Color.White else CosmosBg,
            ),
          shape = RoundedCornerShape(14.dp),
          modifier =
            Modifier.fillMaxWidth()
              .height(48.dp)
              .minimumInteractiveComponentSize()
              .testTag("enable_accessibility_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.AccessibilityNew,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(8.dp))
          Text(
            text = if (isEnabled && !isServiceConnected) "Réactiver l'accessibilité" else "Activer l'accessibilité",
            fontWeight = FontWeight.Bold,
          )
        }
      }
    }
  }
}

@Composable
fun NotificationPermissionBannerCard(
  isGranted: Boolean,
  onEnableClick: () -> Unit,
) {
  if (isGranted) return

  Surface(
    shape = RoundedCornerShape(20.dp),
    color = CosmosSurface,
    border = BorderStroke(1.dp, IceCyan.copy(alpha = 0.45f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier =
            Modifier.size(42.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(IceCyan.copy(alpha = 0.14f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.Notifications,
            contentDescription = null,
            tint = IceCyan,
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Notifications recommandées (Android 13+)",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text =
              "Autorisez les notifications pour afficher le service permanent et éviter les coupures en arrière-plan.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Button(
        onClick = onEnableClick,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = IceCyan,
            contentColor = CosmosBg,
          ),
        shape = RoundedCornerShape(14.dp),
        modifier =
          Modifier.fillMaxWidth()
            .height(48.dp)
            .minimumInteractiveComponentSize()
            .testTag("enable_notifications_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Notifications,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text("Autoriser les notifications", fontWeight = FontWeight.Bold)
      }
    }
  }
}

@Composable
fun OverlayPermissionBannerCard(
  isGranted: Boolean,
  onEnableClick: () -> Unit,
) {
  val accentColor by
    animateColorAsState(
      targetValue = if (isGranted) MintEmerald else TurbineViolet,
      animationSpec = tween(250),
      label = "overlay_accent",
    )

  Surface(
    shape = RoundedCornerShape(20.dp),
    color = CosmosSurface,
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.42f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier =
            Modifier.size(42.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(accentColor.copy(alpha = 0.16f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector =
              if (isGranted) Icons.Rounded.CheckCircle else Icons.Rounded.Layers,
            contentDescription = null,
            tint = accentColor,
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text =
              if (isGranted) "HUD flottant actif"
              else "Superposition sur d'autres applis",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text =
              if (isGranted) {
                "Le HUD Turbautom peut s'afficher au-dessus de votre navigateur et d'Instagram."
              } else {
                "Autorisez « Superposer aux autres applis » pour afficher le HUD flottant et ses contrôles partout."
              },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (!isGranted) {
        Button(
          onClick = onEnableClick,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = TurbineViolet,
              contentColor = Color.White,
            ),
          shape = RoundedCornerShape(14.dp),
          modifier =
            Modifier.fillMaxWidth()
              .height(48.dp)
              .minimumInteractiveComponentSize()
              .testTag("enable_overlay_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Layers,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(8.dp))
          Text("Autoriser la superposition", fontWeight = FontWeight.Bold)
        }
      }
    }
  }
}

@Composable
fun BatteryOptimizationBannerCard(
  isIgnored: Boolean,
  onEnableClick: () -> Unit,
) {
  if (isIgnored) return

  Surface(
    shape = RoundedCornerShape(20.dp),
    color = CosmosSurface,
    border = BorderStroke(1.dp, TurbineGold.copy(alpha = 0.45f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier =
            Modifier.size(42.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(TurbineGold.copy(alpha = 0.14f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.BatteryChargingFull,
            contentDescription = null,
            tint = TurbineGold,
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Éviter l'arrêt en arrière-plan",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text =
              "Réglez la batterie de Turbautom sur « Sans restriction » / « Ne pas optimiser » pour éviter la fermeture du bot par le système.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Button(
        onClick = onEnableClick,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = TurbineGold,
            contentColor = CosmosBg,
          ),
        shape = RoundedCornerShape(14.dp),
        modifier =
          Modifier.fillMaxWidth()
            .height(48.dp)
            .minimumInteractiveComponentSize()
            .testTag("enable_battery_optimization_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.BatteryChargingFull,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text("Désactiver la restriction batterie", fontWeight = FontWeight.Bold)
      }
    }
  }
}

@Composable
fun DeviceCompatibilityBannerCard(state: AutomationState) {
  val isFullMode = state.isOcrSupportedOnDevice
  val accentColor = if (isFullMode) IceCyan else TurbineGold

  Surface(
    shape = RoundedCornerShape(18.dp),
    color = CosmosSurface,
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = "Android ${state.androidRelease} (API ${state.androidSdkInt})",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Surface(
          shape = CircleShape,
          color = accentColor.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)),
        ) {
          Text(
            text = if (isFullMode) "Mode Complet 11+" else "Compatibilité 7.1–10",
            style = MaterialTheme.typography.labelSmall,
            color = accentColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }
      Text(
        text =
          if (isFullMode) {
            "Arbre d'accessibilité + OCR ML Kit + détection couleur actifs sur cet appareil."
          } else {
            "OCR indisponible avant Android 11 : mode Arbre avancé activé (HUD automatique sans permission extra sur Android 7.1)."
          },
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text =
          if (state.isInstagramLiteInstalled) {
            "Instagram Lite : détecté ✓ (bascule via Applis récentes 3 boutons)"
          } else {
            "Instagram Lite : non installé (fonctionne directement dans le navigateur)"
          },
        style = MaterialTheme.typography.labelSmall,
        color = if (state.isInstagramLiteInstalled) MintEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
fun HeroTelemetryCard(state: AutomationState) {
  val rawProgress =
    (state.currentCycleLoops.toFloat() / state.maxLoopsPerCycle.coerceAtLeast(1).toFloat())
      .coerceIn(0f, 1f)
  val animatedProgress by
    animateFloatAsState(
      targetValue = rawProgress,
      animationSpec = tween(420),
      label = "cycle_ring_progress",
    )

  val phaseColor =
    when {
      !state.isRunning -> TextSecondary
      state.isPaused -> TurbineGold
      state.phase == AutomationPhase.COOLDOWN_PAUSE -> TurbineGold
      state.phase == AutomationPhase.ERROR -> CrimsonPulse
      else -> MintEmerald
    }

  Surface(
    shape = RoundedCornerShape(26.dp),
    color = CosmosSurface,
    border =
      BorderStroke(
        1.2.dp,
        Brush.linearGradient(
          colors = listOf(TurbineViolet.copy(alpha = 0.65f), IceCyan.copy(alpha = 0.45f), CosmosBorder),
        ),
      ),
    modifier = Modifier.fillMaxWidth(),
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
                      TurbineViolet.copy(alpha = 0.22f),
                      Color.Transparent,
                    ),
                  center = Offset(size.width * 0.14f, size.height * 0.16f),
                  radius = size.width * 0.62f,
                ),
            )
            drawCircle(
              brush =
                Brush.radialGradient(
                  colors =
                    listOf(
                      IceCyan.copy(alpha = 0.14f),
                      Color.Transparent,
                    ),
                  center = Offset(size.width * 0.90f, size.height * 0.45f),
                  radius = size.width * 0.45f,
                ),
            )
          }
          .padding(18.dp),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Split 2-column cockpit header: Gains + circular Turbine Cycle Gauge
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(
            modifier = Modifier.weight(1f).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Box(
                modifier =
                  Modifier.size(8.dp)
                    .clip(CircleShape)
                    .background(phaseColor),
              )
              Text(
                text =
                  when {
                    !state.isRunning -> "PRÊT • TURBOABONNÉS"
                    state.isPaused -> "EN PAUSE"
                    else -> "ACTIF • ${state.powerLevelPercent}%"
                  },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = phaseColor,
              )
            }

            Text(
              text = state.formattedEarningsUsd,
              style = MaterialTheme.typography.displaySmall,
              fontWeight = FontWeight.ExtraBold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )

            Text(
              text = "Vérifiées : ${state.verifiedCount}  •  Réussite : ${state.successRatePercent}%",
              style = MaterialTheme.typography.labelMedium,
              color = MintEmerald,
              fontWeight = FontWeight.SemiBold,
            )
          }

          // Circular Turbine Cycle Gauge
          Box(
            modifier = Modifier.size(88.dp),
            contentAlignment = Alignment.Center,
          ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
              val strokeWidth = 7.dp.toPx()
              val diameter = size.minDimension - strokeWidth
              val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)
              val arcSize = Size(diameter, diameter)

              drawArc(
                color = CosmosSurfaceElevated,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
              )
              drawArc(
                brush =
                  Brush.sweepGradient(
                    colors = listOf(TurbineViolet, IceCyan, TurbineGold, TurbineViolet),
                  ),
                startAngle = -90f,
                sweepAngle = (animatedProgress * 360f).coerceAtLeast(if (state.currentCycleLoops > 0) 8f else 0f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
              )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                text = "${state.currentCycleLoops}/${state.maxLoopsPerCycle}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "CYCLE",
                style = MaterialTheme.typography.labelSmall,
                fontSize = 9.sp,
                letterSpacing = 0.8.sp,
                color = TextSecondary,
              )
            }
          }
        }

        // Active Phase Pill
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = CosmosSurfaceElevated.copy(alpha = 0.92f),
          border = BorderStroke(1.dp, CosmosBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Box(
              modifier =
                Modifier.size(34.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .background(TurbineViolet.copy(alpha = 0.2f)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector =
                  when (state.phase) {
                    AutomationPhase.COOLDOWN_PAUSE,
                    AutomationPhase.WAITING_POST_VERIFY -> Icons.Rounded.Schedule
                    else -> Icons.Rounded.Bolt
                  },
                contentDescription = null,
                tint = TurbineGold,
                modifier = Modifier.size(19.dp),
              )
            }
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = state.phase.label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              val subDetail =
                when {
                  state.phase == AutomationPhase.COOLDOWN_PAUSE ->
                    "Reprise automatique dans ${formatDurationMs(state.cooldownRemainingMs)}"
                  state.phase == AutomationPhase.WAITING_POST_VERIFY ->
                    "Attente calibrée : ${(state.postVerifyRemainingMs / 1000L) + 1} s"
                  !state.activeTargetHandle.isNullOrBlank() ->
                    "Cible IG : ${state.activeTargetHandle}"
                  else -> "Cible : app.turboabonnes.com (Instagram)"
                }
              Text(
                text = subDetail,
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
fun MetricsStrip(state: AutomationState) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    MetricTile(
      title = "Vérifiées",
      value = "${state.verifiedCount}",
      icon = Icons.Rounded.TaskAlt,
      accent = MintEmerald,
      modifier = Modifier.weight(1f),
    )
    MetricTile(
      title = "Réussite",
      value = "${state.successRatePercent}%",
      icon = Icons.Rounded.Verified,
      accent = IceCyan,
      modifier = Modifier.weight(1f),
    )
    MetricTile(
      title = "Sautées",
      value = "${state.skippedFullCount}",
      icon = Icons.Rounded.SkipNext,
      accent = TurbineGold,
      modifier = Modifier.weight(1f),
    )
  }
}

@Composable
private fun MetricTile(
  title: String,
  value: String,
  icon: ImageVector,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = CosmosSurface,
    border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Box(
          modifier =
            Modifier.size(24.dp)
              .clip(RoundedCornerShape(7.dp))
              .background(accent.copy(alpha = 0.16f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = icon,
            contentDescription = title,
            tint = accent,
            modifier = Modifier.size(14.dp),
          )
        }
        Text(
          text = title,
          style = MaterialTheme.typography.labelSmall,
          color = TextSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Text(
        text = value,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.ExtraBold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
      )
    }
  }
}

@Composable
fun PipelineStepRow(
  stepNumber: Int,
  title: String,
  detail: String,
  isActive: Boolean,
) {
  val bgColor = if (isActive) TurbineViolet.copy(alpha = 0.18f) else CosmosSurfaceElevated
  val borderColor = if (isActive) TurbineViolet else Color.Transparent

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(bgColor)
        .border(1.dp, borderColor, RoundedCornerShape(12.dp))
        .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Box(
      modifier =
        Modifier.size(26.dp)
          .clip(CircleShape)
          .background(if (isActive) TurbineViolet else CosmosSurface),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = "$stepNumber",
        style = MaterialTheme.typography.labelMedium,
        color = if (isActive) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = detail,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
fun LogRowItem(entry: AutomationLogEntry) {
  val tint =
    when (entry.level) {
      LogLevel.INFO -> IceCyan
      LogLevel.SUCCESS -> MintEmerald
      LogLevel.WARNING -> TurbineGold
      LogLevel.ERROR -> CrimsonPulse
    }
  val icon =
    when (entry.level) {
      LogLevel.INFO -> Icons.Rounded.Info
      LogLevel.SUCCESS -> Icons.Rounded.CheckCircle
      LogLevel.WARNING -> Icons.Rounded.WarningAmber
      LogLevel.ERROR -> Icons.Rounded.WarningAmber
    }

  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    verticalAlignment = Alignment.Top,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = tint,
      modifier = Modifier.size(15.dp).padding(top = 2.dp),
    )
    Text(
      text = formatTimestamp(entry.timestampMs),
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = entry.message,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.weight(1f),
    )
  }
}

private fun formatDurationMs(ms: Long): String {
  val totalSec = (ms / 1000L).coerceAtLeast(0L)
  val min = totalSec / 60L
  val sec = totalSec % 60L
  return "%02d:%02d".format(min, sec)
}

private fun formatTimestamp(ms: Long): String {
  val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
  return fmt.format(Date(ms))
}
