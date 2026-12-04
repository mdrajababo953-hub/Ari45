package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.firebase.VipAccessState
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.OnRoyalGold
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCrimson

@Composable
internal fun AdminSecurityTab(
  vipState: VipAccessState,
  totalKeysCount: Int,
  openKeysCount: Int,
  blockedDevicesCount: Int,
  lockedDevicesCount: Int,
  isPasswordChanging: Boolean,
  passwordChangeError: String?,
  passwordChangeSuccess: String?,
  onClearPasswordMessages: () -> Unit,
  onChangeOnlinePassword: (currentPassword: String, newPassword: String, confirmPassword: String) -> Unit,
  onShowNotice: (String) -> Unit,
  onSignOutAdmin: () -> Unit,
) {
  val context = LocalContext.current
  var currentPass by remember { mutableStateOf("") }
  var newPass by remember { mutableStateOf("") }
  var confirmPass by remember { mutableStateOf("") }
  var showPass by remember { mutableStateOf(false) }

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Surface(
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
      shape = RoundedCornerShape(14.dp),
      border = BorderStroke(1.dp, NeonEmerald.copy(alpha = 0.4f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SecurityStatusRow("Admin Email", vipState.adminEmail.ifBlank { "Verified" }, NeonEmerald)
        SecurityStatusRow("Auth Mode", if (vipState.isGoogleAdmin) "Google + Vault" else "Firebase Online Vault", ElectricCyan)
        SecurityStatusRow("Your Device", vipState.deviceName.ifBlank { "Android" }, RoyalGold)
        SecurityStatusRow("Firebase Quota Mode", "V4 ZERO-LIVE CACHE", NeonEmerald)
        SecurityStatusRow("Local Password in APK", "NONE (0%)", NeonEmerald)
        SecurityStatusRow("Anti-Tamper Shield", "SHA-256 ACTIVE", NeonEmerald)
        SecurityStatusRow("5-Attempt Auto-Lock", "ARMED (Permanent Block)", if (lockedDevicesCount > 0) SignalAmber else NeonEmerald)
        SecurityStatusRow("Locked Intruder Devices", lockedDevicesCount.toString(), if (lockedDevicesCount > 0) SignalCrimson else NeonEmerald)
        SecurityStatusRow("Blocked Runtime Devices", blockedDevicesCount.toString(), if (blockedDevicesCount > 0) SignalAmber else NeonEmerald)
        SecurityStatusRow("Server Clock Skew", "${vipState.serverClockOffsetMs} ms", RoyalGold)

        OutlinedButton(
          onClick = {
            val audit = buildString {
              appendLine("ARIYAN GLORY PRO - SECURITY AUDIT REPORT")
              appendLine("Admin: ${vipState.adminEmail}")
              appendLine("Device: ${vipState.deviceName} (${vipState.deviceShieldId.take(12).uppercase()})")
              appendLine("Telemetry Mode: V4 On-Demand (0 Live Listeners)")
              appendLine("VIP Keys: $openKeysCount open / $totalKeysCount total")
              appendLine("Blocked Devices: $blockedDevicesCount")
              appendLine("Admin Intruder Lockouts: $lockedDevicesCount")
              appendLine("Clock Offset: ${vipState.serverClockOffsetMs} ms")
              appendLine("APK Password Storage: ZERO (100% Online Firebase Vault)")
            }
            copyAdminText(context, "Security Audit Report", audit)
            onShowNotice("Full security audit report copied to clipboard.")
          },
          shape = RoundedCornerShape(999.dp),
          border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f)),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricCyan),
          modifier = Modifier.fillMaxWidth().height(44.dp),
        ) {
          Icon(AppIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Copy Security Audit Report", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
        }
      }
    }

    Surface(
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
      shape = RoundedCornerShape(16.dp),
      border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.45f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Icon(Icons.Default.Lock, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(16.dp))
          Text("Firebase Online Vault Password Rotation", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = RoyalGold)
        }

        OutlinedTextField(
          value = currentPass,
          onValueChange = { currentPass = it; if (passwordChangeError != null || passwordChangeSuccess != null) onClearPasswordMessages() },
          singleLine = true,
          enabled = !isPasswordChanging,
          label = { Text("Current Password", fontSize = 11.5.sp) },
          visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
          trailingIcon = {
            IconButton(onClick = { showPass = !showPass }) {
              Icon(if (showPass) AppIcons.VisibilityOff else AppIcons.Visibility, contentDescription = "Toggle password visibility")
            }
          },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
          textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 12.5.sp),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("admin_change_pass_current"),
        )

        OutlinedTextField(
          value = newPass,
          onValueChange = { newPass = it; if (passwordChangeError != null || passwordChangeSuccess != null) onClearPasswordMessages() },
          singleLine = true,
          enabled = !isPasswordChanging,
          label = { Text("New Password (6+ characters)", fontSize = 11.5.sp) },
          visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
          textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 12.5.sp),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("admin_change_pass_new"),
        )

        OutlinedTextField(
          value = confirmPass,
          onValueChange = { confirmPass = it; if (passwordChangeError != null || passwordChangeSuccess != null) onClearPasswordMessages() },
          singleLine = true,
          enabled = !isPasswordChanging,
          label = { Text("Confirm New Password", fontSize = 11.5.sp) },
          visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
          textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 12.5.sp),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("admin_change_pass_confirm"),
        )

        AnimatedVisibility(visible = !passwordChangeError.isNullOrBlank()) {
          Surface(color = SignalCrimson.copy(alpha = 0.14f), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, SignalCrimson.copy(alpha = 0.5f)), modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(AppIcons.ErrorOutline, contentDescription = null, tint = SignalCrimson, modifier = Modifier.size(16.dp))
              Text(passwordChangeError.orEmpty(), style = MaterialTheme.typography.labelSmall, color = SignalCrimson)
            }
          }
        }

        AnimatedVisibility(visible = !passwordChangeSuccess.isNullOrBlank()) {
          Surface(color = NeonEmerald.copy(alpha = 0.14f), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, NeonEmerald.copy(alpha = 0.5f)), modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(Icons.Default.CheckCircle, contentDescription = null, tint = NeonEmerald, modifier = Modifier.size(16.dp))
              Text(passwordChangeSuccess.orEmpty(), style = MaterialTheme.typography.labelSmall, color = NeonEmerald)
            }
          }
        }

        Button(
          onClick = { onChangeOnlinePassword(currentPass, newPass, confirmPass); currentPass = ""; newPass = ""; confirmPass = "" },
          enabled = !isPasswordChanging,
          shape = RoundedCornerShape(999.dp),
          colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = OnRoyalGold),
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_change_pass_submit"),
        ) {
          if (isPasswordChanging) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = OnRoyalGold)
            Spacer(modifier = Modifier.width(6.dp))
          }
          Text("Update Password", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
        }
      }
    }

    OutlinedButton(
      onClick = onSignOutAdmin,
      shape = RoundedCornerShape(999.dp),
      border = BorderStroke(1.2.dp, SignalCrimson),
      colors = ButtonDefaults.outlinedButtonColors(contentColor = SignalCrimson),
      modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_sign_out_button"),
    ) {
      Icon(AppIcons.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text("Sign Out Admin", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
    }
    Spacer(modifier = Modifier.height(12.dp))
  }
}

@Composable
private fun SecurityStatusRow(label: String, value: String, accent: Color) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, fontFamily = JetBrainsMonoFamily, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}
