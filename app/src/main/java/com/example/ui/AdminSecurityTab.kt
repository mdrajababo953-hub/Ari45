package com.example.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.LaunchedEffect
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
import com.example.firebase.AdminVaultSecretsStatus
import com.example.firebase.GlobalAppConfigRecord
import com.example.firebase.VipAccessState
import com.example.firebase.VipAndPresenceRepository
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
  globalConfig: GlobalAppConfigRecord,
  totalKeysCount: Int,
  openKeysCount: Int,
  blockedDevicesCount: Int,
  lockedDevicesCount: Int,
  isPasswordChanging: Boolean,
  passwordChangeError: String?,
  passwordChangeSuccess: String?,
  vaultSecretsStatus: AdminVaultSecretsStatus,
  isVaultSecretsSaving: Boolean,
  vaultSecretsError: String?,
  vaultSecretsSuccess: String?,
  currentSigningCertSha256: String,
  pyLockState: PyLockToolState,
  onClearPasswordMessages: () -> Unit,
  onChangeOnlinePassword: (currentPassword: String, newPassword: String, confirmPassword: String) -> Unit,
  onSaveVaultPasswords: (freePassword: String, vipPassword: String) -> Unit,
  onPinCurrentApkSignature: () -> Unit,
  onClearPinnedSignatures: () -> Unit,
  onClearVaultSecretMessages: () -> Unit,
  onPickPyLockUri: (Uri) -> Unit,
  onEncryptPyLockScript: (mode: PyLockPasswordMode, customPassword: String, keepExactName: Boolean) -> Unit,
  onDirectDownloadPyLock: ((String) -> Unit) -> Unit,
  onClearPyLockTool: () -> Unit,
  onClearPyLockMessages: () -> Unit,
  onShowNotice: (String) -> Unit,
  onSignOutAdmin: () -> Unit,
) {
  val context = LocalContext.current
  var currentPass by remember { mutableStateOf("") }
  var newPass by remember { mutableStateOf("") }
  var confirmPass by remember { mutableStateOf("") }
  var showPass by remember { mutableStateOf(false) }

  var freeArchivePass by remember { mutableStateOf(vaultSecretsStatus.freePassword) }
  var vipArchivePass by remember { mutableStateOf(vaultSecretsStatus.vipPassword) }
  var showVaultArchivePass by remember { mutableStateOf(false) }

  var pyLockMode by remember { mutableStateOf(PyLockPasswordMode.VIP_VAULT) }
  var pyLockCustomPass by remember { mutableStateOf("") }
  var pyLockShowCustomPass by remember { mutableStateOf(false) }
  var pyLockKeepExactName by remember { mutableStateOf(true) }

  val scriptPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      onPickPyLockUri(uri)
    }
  }

  val scriptExportLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("text/x-python"),
  ) { uri ->
    if (uri != null && pyLockState.encryptedCode.isNotEmpty()) {
      try {
        context.contentResolver.openOutputStream(uri)?.use { out ->
          out.write(pyLockState.encryptedCode.toByteArray(Charsets.UTF_8))
          out.flush()
        }
        onShowNotice("Saved ${pyLockState.outputFileName.ifBlank { "protected_script.py" }} successfully!")
      } catch (t: Throwable) {
        onShowNotice("Failed to save file: ${t.localizedMessage ?: "Write error"}")
      }
    }
  }

  LaunchedEffect(vaultSecretsStatus.freePassword, vaultSecretsStatus.vipPassword) {
    if (vaultSecretsStatus.freePassword.isNotBlank() && freeArchivePass.isBlank()) {
      freeArchivePass = vaultSecretsStatus.freePassword
    }
    if (vaultSecretsStatus.vipPassword.isNotBlank() && vipArchivePass.isBlank()) {
      vipArchivePass = vaultSecretsStatus.vipPassword
    }
  }

  val pinnedList = remember(globalConfig.pinnedCertHashes) {
    VipAndPresenceRepository.normalizePinnedCertHashesCsv(globalConfig.pinnedCertHashes)
      .split(',')
      .filter { it.length == 64 }
  }
  val isSignatureLocked = pinnedList.isNotEmpty()
  val isThisApkPinned = currentSigningCertSha256.lowercase() in pinnedList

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
        SecurityStatusRow("Python Execution", "100% IN-RAM (0 .py ON DISK)", NeonEmerald)
        SecurityStatusRow("Password Storage", "SERVER ONLY (0% ON USER PHONE)", NeonEmerald)
        SecurityStatusRow("Script Encryption", "PYLOCK01 (200K PBKDF2-SHA256)", ElectricCyan)
        SecurityStatusRow("Firebase Quota Mode", "V4 SMART TTL + RAM VAULT", NeonEmerald)
        SecurityStatusRow("Static Password in APK", "NONE (0%)", NeonEmerald)
        SecurityStatusRow("Anti-Tamper Shield", "PERMANENT BLOCK + NOTIFY", NeonEmerald)
        SecurityStatusRow(
          "APK Signature Lock",
          if (isSignatureLocked) "LOCKED (${pinnedList.size} CERT)" else "OPEN (DEV/TEST ALLOWED)",
          if (isSignatureLocked) NeonEmerald else SignalAmber,
        )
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
              appendLine("Python Execution: 100% Pure In-RAM (Zero .py/.pyc on disk)")
              appendLine("Password Storage: 100% Firebase Server (Zero passwords cached on user phones)")
              appendLine("Script Encryption: PYLOCK01 PBKDF2-HMAC-SHA256 (200,000 iters) + HMAC Stream")
              appendLine("Telemetry Mode: V4 On-Demand (0 Live Listeners)")
              appendLine("Free Vault Version: v${vaultSecretsStatus.freeVaultVersion} (${if (vaultSecretsStatus.hasFreePassword) "Configured" else "Unset"})")
              appendLine("VIP Vault Version: v${vaultSecretsStatus.vipVaultVersion} (${if (vaultSecretsStatus.hasVipPassword) "Configured" else "Unset"})")
              appendLine("APK Signature Lock: ${if (isSignatureLocked) "LOCKED (${pinnedList.joinToString()})" else "OPEN"}")
              appendLine("VIP Keys: $openKeysCount open / $totalKeysCount total")
              appendLine("Blocked Devices: $blockedDevicesCount")
              appendLine("Admin Intruder Lockouts: $lockedDevicesCount")
              appendLine("Clock Offset: ${vipState.serverClockOffsetMs} ms")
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
      border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f),
          ) {
            Icon(AppIcons.Key, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
            Text(
              text = "GitHub Encrypted Archive Vault Passwords",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
              color = ElectricCyan,
            )
          }
          IconButton(onClick = { showVaultArchivePass = !showVaultArchivePass }) {
            Icon(
              imageVector = if (showVaultArchivePass) AppIcons.VisibilityOff else AppIcons.Visibility,
              contentDescription = "Toggle archive password visibility",
              tint = ElectricCyan,
            )
          }
        }

        Text(
          text = "Both File 1 (Free) and File 2 (VIP) passwords live strictly on Firebase server (never saved on user devices). They automatically unlock both encrypted ZIPs and PYLOCK01-protected .py scripts in RAM.",
          style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          VaultSlotStatusChip(
            title = "File 1 (Free)",
            configured = vaultSecretsStatus.hasFreePassword,
            version = vaultSecretsStatus.freeVaultVersion,
            modifier = Modifier.weight(1f),
          )
          VaultSlotStatusChip(
            title = "File 2 (VIP)",
            configured = vaultSecretsStatus.hasVipPassword,
            version = vaultSecretsStatus.vipVaultVersion,
            modifier = Modifier.weight(1f),
          )
        }

        OutlinedTextField(
          value = freeArchivePass,
          onValueChange = {
            freeArchivePass = it
            if (vaultSecretsError != null || vaultSecretsSuccess != null) onClearVaultSecretMessages()
          },
          singleLine = true,
          enabled = !isVaultSecretsSaving,
          label = { Text("File 1 — Free GitHub Archive Password", fontSize = 11.5.sp) },
          visualTransformation = if (showVaultArchivePass) VisualTransformation.None else PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
          textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 12.5.sp),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("admin_free_archive_pass_input"),
        )

        OutlinedTextField(
          value = vipArchivePass,
          onValueChange = {
            vipArchivePass = it
            if (vaultSecretsError != null || vaultSecretsSuccess != null) onClearVaultSecretMessages()
          },
          singleLine = true,
          enabled = !isVaultSecretsSaving,
          label = { Text("File 2 — VIP GitHub Archive Password", fontSize = 11.5.sp) },
          visualTransformation = if (showVaultArchivePass) VisualTransformation.None else PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
          textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 12.5.sp),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().testTag("admin_vip_archive_pass_input"),
        )

        AnimatedVisibility(visible = !vaultSecretsError.isNullOrBlank()) {
          Surface(
            color = SignalCrimson.copy(alpha = 0.14f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, SignalCrimson.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(AppIcons.ErrorOutline, contentDescription = null, tint = SignalCrimson, modifier = Modifier.size(16.dp))
              Text(vaultSecretsError.orEmpty(), style = MaterialTheme.typography.labelSmall, color = SignalCrimson)
            }
          }
        }

        AnimatedVisibility(visible = !vaultSecretsSuccess.isNullOrBlank()) {
          Surface(
            color = NeonEmerald.copy(alpha = 0.14f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, NeonEmerald.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(Icons.Default.CheckCircle, contentDescription = null, tint = NeonEmerald, modifier = Modifier.size(16.dp))
              Text(vaultSecretsSuccess.orEmpty(), style = MaterialTheme.typography.labelSmall, color = NeonEmerald)
            }
          }
        }

        Button(
          onClick = { onSaveVaultPasswords(freeArchivePass, vipArchivePass) },
          enabled = !isVaultSecretsSaving,
          shape = RoundedCornerShape(999.dp),
          colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = Color(0xFF02131A)),
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_save_vault_passwords_btn"),
        ) {
          if (isVaultSecretsSaving) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF02131A))
            Spacer(modifier = Modifier.width(6.dp))
          }
          Text("Save & Sync Vault Passwords", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
        }
      }
    }

    Surface(
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
      shape = RoundedCornerShape(16.dp),
      border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.55f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f),
          ) {
            Icon(AppIcons.AutoAwesome, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(16.dp))
            Text(
              text = "PYLOCK01 Script Shield (lock_tool.py)",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
              color = RoyalGold,
            )
          }
          Surface(
            color = RoyalGold.copy(alpha = 0.16f),
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(0.8.dp, RoyalGold.copy(alpha = 0.55f)),
          ) {
            Text(
              text = "200K PBKDF2",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.ExtraBold),
              color = RoyalGold,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
          }
        }

        Text(
          text = "Upload any Python (.py) script directly, lock & hide its source code with your File 1 (Free), File 2 (VIP), or custom password, and download the protected .py file to upload on GitHub (no ZIP password needed!).",
          style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (pyLockState.sourceFileName.isBlank()) {
          Surface(
            onClick = {
              onClearPyLockMessages()
              scriptPickerLauncher.launch(arrayOf("*/*"))
            },
            shape = RoundedCornerShape(14.dp),
            color = ElectricCyan.copy(alpha = 0.08f),
            border = BorderStroke(1.2.dp, ElectricCyan.copy(alpha = 0.65f)),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("admin_pylock_pick_btn"),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(AppIcons.OpenInNew, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(22.dp))
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = "Direct Upload Python (.py) File",
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                  color = ElectricCyan,
                )
                Text(
                  text = "Tap to pick main3.py or any .py script from your phone",
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        } else {
          Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(
              1.dp,
              (if (pyLockState.syntaxValid) NeonEmerald else SignalAmber).copy(alpha = 0.55f),
            ),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "${pyLockState.sourceFileName} (${pyLockState.sourceBytes} B)",
                  fontFamily = JetBrainsMonoFamily,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Bold,
                  color = ElectricCyan,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = pyLockState.syntaxMessage.ifBlank { "Uploaded" },
                  fontFamily = JetBrainsMonoFamily,
                  fontSize = 9.5.sp,
                  color = if (pyLockState.syntaxValid) NeonEmerald else SignalCrimson,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              OutlinedButton(
                onClick = {
                  onClearPyLockMessages()
                  scriptPickerLauncher.launch(arrayOf("*/*"))
                },
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricCyan),
                modifier = Modifier.height(36.dp).testTag("admin_pylock_pick_btn"),
              ) {
                Text("Replace", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
              }
              IconButton(
                onClick = {
                  onClearPyLockTool()
                  onShowNotice("Cleared uploaded Python script.")
                },
                modifier = Modifier.size(40.dp).testTag("admin_pylock_clear_btn"),
              ) {
                Icon(
                  imageVector = AppIcons.DeleteOutline,
                  contentDescription = "Delete uploaded Python script",
                  tint = SignalCrimson,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          listOf(
            Triple(PyLockPasswordMode.FREE_VAULT, "File 1 (Free)", ElectricCyan),
            Triple(PyLockPasswordMode.VIP_VAULT, "File 2 (VIP)", RoyalGold),
            Triple(PyLockPasswordMode.CUSTOM, "Custom", NeonEmerald),
          ).forEach { (mode, label, accent) ->
            val selected = pyLockMode == mode
            Surface(
              onClick = {
                pyLockMode = mode
                onClearPyLockMessages()
              },
              shape = RoundedCornerShape(999.dp),
              color = if (selected) accent.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surface,
              border = BorderStroke(
                1.dp,
                if (selected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
              ),
              modifier = Modifier.weight(1f).height(38.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 6.dp),
              ) {
                Text(
                  text = label,
                  style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.5.sp,
                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                  ),
                  color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }

        if (pyLockMode == PyLockPasswordMode.CUSTOM) {
          OutlinedTextField(
            value = pyLockCustomPass,
            onValueChange = {
              pyLockCustomPass = it
              onClearPyLockMessages()
            },
            singleLine = true,
            enabled = !pyLockState.isProcessing,
            label = { Text("Custom Script Password (4+ characters)", fontSize = 11.5.sp) },
            visualTransformation = if (pyLockShowCustomPass) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
              IconButton(onClick = { pyLockShowCustomPass = !pyLockShowCustomPass }) {
                Icon(
                  if (pyLockShowCustomPass) AppIcons.VisibilityOff else AppIcons.Visibility,
                  contentDescription = "Toggle custom script password",
                )
              }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 12.5.sp),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("admin_pylock_custom_pass_input"),
          )
        } else {
          val activeVaultPass = if (pyLockMode == PyLockPasswordMode.FREE_VAULT) {
            vaultSecretsStatus.freePassword
          } else {
            vaultSecretsStatus.vipPassword
          }
          Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(
              0.8.dp,
              (if (activeVaultPass.length >= 4) NeonEmerald else SignalAmber).copy(alpha = 0.45f),
            ),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = if (activeVaultPass.length >= 4) {
                "Auto-using synced ${if (pyLockMode == PyLockPasswordMode.FREE_VAULT) "File 1 (Free)" else "File 2 (VIP)"} Firebase Vault password."
              } else {
                "Vault password not configured (or under 4 chars) — save Vault Passwords above first."
              },
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
              color = if (activeVaultPass.length >= 4) NeonEmerald else SignalAmber,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Surface(
            onClick = { pyLockKeepExactName = true },
            shape = RoundedCornerShape(999.dp),
            color = if (pyLockKeepExactName) ElectricCyan.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, if (pyLockKeepExactName) ElectricCyan else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
            modifier = Modifier.weight(1f).height(36.dp),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
              Text(
                text = "Keep Exact Name",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                color = if (pyLockKeepExactName) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          Surface(
            onClick = { pyLockKeepExactName = false },
            shape = RoundedCornerShape(999.dp),
            color = if (!pyLockKeepExactName) RoyalGold.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, if (!pyLockKeepExactName) RoyalGold else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
            modifier = Modifier.weight(1f).height(36.dp),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
              Text(
                text = "Prefix protected_",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                color = if (!pyLockKeepExactName) RoyalGold else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        AnimatedVisibility(visible = !pyLockState.error.isNullOrBlank()) {
          Surface(
            color = SignalCrimson.copy(alpha = 0.14f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, SignalCrimson.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(AppIcons.ErrorOutline, contentDescription = null, tint = SignalCrimson, modifier = Modifier.size(16.dp))
              Text(pyLockState.error.orEmpty(), style = MaterialTheme.typography.labelSmall, color = SignalCrimson)
            }
          }
        }

        AnimatedVisibility(visible = !pyLockState.success.isNullOrBlank()) {
          Surface(
            color = NeonEmerald.copy(alpha = 0.14f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, NeonEmerald.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(Icons.Default.CheckCircle, contentDescription = null, tint = NeonEmerald, modifier = Modifier.size(16.dp))
              Text(pyLockState.success.orEmpty(), style = MaterialTheme.typography.labelSmall, color = NeonEmerald)
            }
          }
        }

        Button(
          onClick = {
            onEncryptPyLockScript(pyLockMode, pyLockCustomPass, pyLockKeepExactName)
          },
          enabled = !pyLockState.isProcessing && pyLockState.sourceContent.isNotBlank() && pyLockState.syntaxValid,
          shape = RoundedCornerShape(999.dp),
          colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = OnRoyalGold),
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_pylock_encrypt_btn"),
        ) {
          if (pyLockState.isProcessing) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = OnRoyalGold)
            Spacer(modifier = Modifier.width(6.dp))
            Text("Encrypting & Locking…", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
          } else {
            Text("Encrypt & Lock Script (.py)", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
          }
        }

        AnimatedVisibility(visible = pyLockState.encryptedCode.isNotEmpty()) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = {
                  onDirectDownloadPyLock { fallbackName ->
                    scriptExportLauncher.launch(fallbackName)
                  }
                },
                enabled = !pyLockState.isProcessing,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeonEmerald, contentColor = Color(0xFF03170E)),
                modifier = Modifier.weight(1f).height(48.dp).testTag("admin_pylock_download_btn"),
              ) {
                Icon(AppIcons.ArrowDownward, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = "Direct Download",
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              OutlinedButton(
                onClick = {
                  scriptExportLauncher.launch(pyLockState.outputFileName.ifBlank { "protected_main3.py" })
                },
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, RoyalGold),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = RoyalGold),
                modifier = Modifier.height(48.dp).testTag("admin_pylock_save_btn"),
              ) {
                Text("Save As…", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedButton(
                onClick = {
                  copyAdminText(context, pyLockState.outputFileName.ifBlank { "PYLOCK01 Script" }, pyLockState.encryptedCode)
                  onShowNotice("Encrypted Python loader copied (${pyLockState.encryptedCode.length} chars).")
                },
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, ElectricCyan),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricCyan),
                modifier = Modifier.weight(1f).height(44.dp).testTag("admin_pylock_copy_btn"),
              ) {
                Icon(AppIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("Copy Code", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
              }
              OutlinedButton(
                onClick = {
                  onClearPyLockTool()
                  onShowNotice("Deleted script from Shield workspace.")
                },
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, SignalCrimson),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = SignalCrimson),
                modifier = Modifier.height(44.dp).testTag("admin_pylock_delete_btn"),
              ) {
                Icon(AppIcons.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Delete", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
              }
            }
          }
        }
      }
    }

    Surface(
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
      shape = RoundedCornerShape(16.dp),
      border = BorderStroke(1.dp, if (isSignatureLocked) NeonEmerald.copy(alpha = 0.5f) else SignalAmber.copy(alpha = 0.5f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(AppIcons.Shield, contentDescription = null, tint = if (isSignatureLocked) NeonEmerald else SignalAmber, modifier = Modifier.size(16.dp))
            Text(
              text = "Official APK Signature Lock",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
              color = if (isSignatureLocked) NeonEmerald else SignalAmber,
            )
          }
          Surface(
            color = if (isSignatureLocked) NeonEmerald.copy(alpha = 0.16f) else SignalAmber.copy(alpha = 0.16f),
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(0.8.dp, if (isSignatureLocked) NeonEmerald.copy(alpha = 0.6f) else SignalAmber.copy(alpha = 0.6f)),
          ) {
            Text(
              text = if (isSignatureLocked) "LOCKED" else "OPEN",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.ExtraBold),
              color = if (isSignatureLocked) NeonEmerald else SignalAmber,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
          }
        }

        Text(
          text = "Pin your final Release APK signing certificate SHA-256 to reject any re-signed or cracked APK clones at runtime.",
          style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Surface(
          color = MaterialTheme.colorScheme.surface,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = if (isThisApkPinned) "Current APK SHA-256 (Pinned)" else "Current APK Signing SHA-256",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = if (isThisApkPinned) NeonEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = currentSigningCertSha256.ifBlank { "Unavailable" },
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                color = ElectricCyan,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
            IconButton(
              onClick = {
                if (currentSigningCertSha256.isNotBlank()) {
                  copyAdminText(context, "APK Signing SHA-256", currentSigningCertSha256)
                  onShowNotice("Signing certificate SHA-256 copied.")
                }
              },
            ) {
              Icon(AppIcons.ContentCopy, contentDescription = "Copy signing SHA-256", tint = ElectricCyan, modifier = Modifier.size(16.dp))
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = onPinCurrentApkSignature,
            enabled = currentSigningCertSha256.length == 64 && !isThisApkPinned,
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = NeonEmerald, contentColor = Color(0xFF03170E)),
            modifier = Modifier.weight(1f).height(48.dp).testTag("admin_pin_apk_sig_btn"),
          ) {
            Text(
              text = if (isThisApkPinned) "APK Signature Pinned" else "Lock to This APK Signature",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          if (isSignatureLocked) {
            OutlinedButton(
              onClick = onClearPinnedSignatures,
              shape = RoundedCornerShape(999.dp),
              border = BorderStroke(1.dp, SignalAmber),
              colors = ButtonDefaults.outlinedButtonColors(contentColor = SignalAmber),
              modifier = Modifier.height(48.dp).testTag("admin_unpin_apk_sig_btn"),
            ) {
              Text("Unlock Signatures", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
            }
          }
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
private fun VaultSlotStatusChip(
  title: String,
  configured: Boolean,
  version: Long,
  modifier: Modifier = Modifier,
) {
  val accent = if (configured) NeonEmerald else SignalAmber
  Surface(
    color = accent.copy(alpha = 0.12f),
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(0.9.dp, accent.copy(alpha = 0.45f)),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = accent,
      )
      Text(
        text = if (configured) "v$version · Active" else "Not Configured",
        fontFamily = JetBrainsMonoFamily,
        fontSize = 10.sp,
        color = accent.copy(alpha = 0.9f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun SecurityStatusRow(label: String, value: String, accent: Color) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, fontFamily = JetBrainsMonoFamily, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}
