package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.automation.AutomationConfig
import com.example.licensing.LicenseManager
import com.example.licensing.LicenseState
import com.example.ui.theme.PrAmber
import com.example.ui.theme.PrCyan
import com.example.ui.theme.PrNavy
import com.example.ui.theme.PrRed
import kotlinx.coroutines.launch

@Composable
fun LicenseGateScreen(
  licenseState: LicenseState,
  onRetryOnline: () -> Unit,
) {
  val scope = rememberCoroutineScope()
  var codeInput by rememberSaveable { mutableStateOf("") }
  var pseudoInput by rememberSaveable { mutableStateOf("") }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Color(0xFF0B1120))
      .safeDrawingPadding()
      .padding(horizontal = 20.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier
        .widthIn(max = 420.dp)
        .fillMaxWidth()
        .verticalScroll(rememberScrollState()),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Surface(
        shape = CircleShape,
        color = PrNavy,
        border = BorderStroke(2.dp, when {
          !licenseState.isEnabled -> PrRed
          licenseState.isOfflineLocked -> PrAmber
          else -> PrCyan
        }),
        modifier = Modifier.size(68.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = when {
              !licenseState.isEnabled -> Icons.Rounded.Block
              licenseState.isOfflineLocked -> Icons.Rounded.CloudOff
              else -> Icons.Rounded.Shield
            },
            contentDescription = "Licence PR-Turbo",
            tint = when {
              !licenseState.isEnabled -> PrRed
              licenseState.isOfflineLocked -> PrAmber
              else -> PrCyan
            },
            modifier = Modifier.size(34.dp),
          )
        }
      }

      Text(
        text = when {
          !licenseState.isConfigured -> "Configuration requise"
          licenseState.isActivated && licenseState.isBanned -> "Bot suspendu"
          licenseState.isActivated && licenseState.maintenanceActive && !licenseState.isEnabled -> "Maintenance en cours"
          licenseState.isActivated && !licenseState.isEnabled -> "Bot désactivé"
          licenseState.isOfflineLocked -> "Vérification hors ligne"
          else -> "Activation PR-Turbo"
        },
        color = Color.White,
        fontSize = 22.sp,
        fontWeight = FontWeight.ExtraBold,
        textAlign = TextAlign.Center,
      )

      Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF111B2E),
        border = BorderStroke(1.dp, Color(0xFF1E2E4A)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(20.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          when {
            !licenseState.isConfigured -> {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(Icons.Rounded.Warning, contentDescription = null, tint = PrAmber, modifier = Modifier.size(20.dp))
                Text(
                  text = "Supabase non connecté",
                  color = PrAmber,
                  fontWeight = FontWeight.Bold,
                  fontSize = 14.sp,
                )
              }
              Text(
                text = "Accès bloqué : cette version n'est pas connectée au serveur de licences (SUPABASE_URL / SUPABASE_ANON_KEY manquants). Ajoute-les dans les Secrets GitHub Actions et compile un nouvel APK.",
                color = Color(0xFFCBD5E1),
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
              )
              Text(
                text = "Sans code d'activation valide, le bot ne peut pas s'ouvrir.",
                color = Color(0xFFFCA5A5),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
              )
            }

            licenseState.isActivated && (!licenseState.isEnabled || licenseState.isBanned) -> {
              Text(
                text = licenseState.lockMessage ?: when {
                  licenseState.isBanned -> "Ce bot est temporairement suspendu par l'administrateur."
                  licenseState.maintenanceActive -> licenseState.maintenanceMessage.ifBlank { "Maintenance serveur en cours. Ton bot sera réactivé automatiquement." }
                  else -> "Ce bot a été désactivé par l'administrateur."
                },
                color = if (licenseState.maintenanceActive && !licenseState.isBanned) Color(0xFFFDE68A) else Color(0xFFFCA5A5),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp,
              )
              if (licenseState.isBanned && !licenseState.bannedUntil.isNullOrBlank()) {
                Text(
                  text = "Fin estimée : ${licenseState.bannedUntil}",
                  color = Color(0xFFFDE68A),
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Bold,
                  textAlign = TextAlign.Center,
                )
              }
              if (licenseState.botPseudo.isNotBlank()) {
                Surface(shape = RoundedCornerShape(99.dp), color = Color(0xFF1E293B)) {
                  Text(
                    text = "Bot : ${licenseState.botPseudo}",
                    color = Color(0xFFE2E8F0),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                  )
                }
              }
              Text(
                text = if (licenseState.maintenanceActive && !licenseState.isBanned) {
                  "Dès que la maintenance est terminée, appuie sur Vérifier le statut."
                } else {
                  "Contacte l'administrateur pour réactiver ton accès puis appuie sur Vérifier."
                },
                color = Color(0xFF94A3B8),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
              )
              Button(
                onClick = onRetryOnline,
                enabled = !licenseState.isChecking,
                colors = ButtonDefaults.buttonColors(containerColor = PrCyan, contentColor = Color.White),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .height(50.dp)
                  .minimumInteractiveComponentSize()
                  .testTag("license_recheck_button"),
              ) {
                if (licenseState.isChecking) {
                  CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                  Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(8.dp))
                  Text("Vérifier le statut", fontWeight = FontWeight.Bold)
                }
              }
            }

            licenseState.isOfflineLocked -> {
              Text(
                text = licenseState.lockMessage ?: "Connexion Internet requise pour vérifier ta licence.",
                color = Color(0xFFFDE68A),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp,
              )
              OutlinedButton(
                onClick = onRetryOnline,
                enabled = !licenseState.isChecking,
                border = BorderStroke(1.dp, PrAmber),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .height(50.dp)
                  .minimumInteractiveComponentSize()
                  .testTag("license_offline_retry_button"),
              ) {
                if (licenseState.isChecking) {
                  CircularProgressIndicator(color = PrAmber, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                  Icon(Icons.Rounded.Refresh, contentDescription = null, tint = PrAmber, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(8.dp))
                  Text("Réessayer", color = PrAmber, fontWeight = FontWeight.Bold)
                }
              }
            }

            else -> {
              Text(
                text = "Entre ton code d'activation à 12 caractères (usage unique) et choisis un pseudo unique pour identifier ce bot.",
                color = Color(0xFFCBD5E1),
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
              )

              val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color(0xFFE2E8F0),
                focusedBorderColor = PrCyan,
                unfocusedBorderColor = Color(0xFF334155),
                focusedLabelColor = PrCyan,
                unfocusedLabelColor = Color(0xFF94A3B8),
                cursorColor = PrCyan,
              )

              OutlinedTextField(
                value = codeInput,
                onValueChange = { codeInput = LicenseManager.normalizeActivationCode(it) },
                label = { Text("Code d'activation (12 car.)") },
                placeholder = { Text("Ex: A7K9M2P4Q8X1", color = Color(0xFF475569)) },
                leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, tint = PrCyan) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                  capitalization = KeyboardCapitalization.Characters,
                  keyboardType = KeyboardType.Ascii,
                ),
                supportingText = {
                  Text("${codeInput.length}/12 caractères", color = Color(0xFF94A3B8), fontSize = 11.sp)
                },
                colors = fieldColors,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("license_code_input"),
              )

              OutlinedTextField(
                value = pseudoInput,
                onValueChange = { if (it.length <= 24) pseudoInput = it },
                label = { Text("Pseudo unique du bot") },
                placeholder = { Text("Ex: Johan_Bot1", color = Color(0xFF475569)) },
                leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null, tint = PrCyan) },
                singleLine = true,
                colors = fieldColors,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("license_pseudo_input"),
              )

              if (!licenseState.errorMessage.isNullOrBlank()) {
                Surface(
                  color = Color(0xFF450A0A),
                  border = BorderStroke(1.dp, PrRed),
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = licenseState.errorMessage,
                    color = Color(0xFFFECACA),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(10.dp),
                    textAlign = TextAlign.Center,
                  )
                }
              }

              Button(
                onClick = {
                  scope.launch {
                    LicenseManager.activate(
                      rawCode = codeInput,
                      rawPseudo = pseudoInput,
                      appVersion = AutomationConfig.appDisplayTitle(),
                    )
                  }
                },
                enabled = !licenseState.isChecking && codeInput.length == 12 && pseudoInput.trim().length >= 3,
                colors = ButtonDefaults.buttonColors(containerColor = PrCyan, contentColor = Color.White),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .height(50.dp)
                  .minimumInteractiveComponentSize()
                  .testTag("license_activate_button"),
              ) {
                if (licenseState.isChecking) {
                  CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(8.dp))
                  Text("Vérification…", fontWeight = FontWeight.Bold)
                } else {
                  Text("Activer mon bot", fontWeight = FontWeight.Bold)
                }
              }
            }
          }
        }
      }

      Text(
        text = AutomationConfig.appDisplayTitle(),
        color = Color(0xFF64748B),
        fontSize = 11.sp,
      )
    }
  }
}
