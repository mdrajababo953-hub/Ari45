package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.firebase.BlockedDeviceRecord
import com.example.firebase.DevicePresenceRecord
import com.example.firebase.GlobalAppConfigRecord
import com.example.firebase.VipAccessState
import com.example.firebase.VipKeyRecord
import com.example.ui.theme.CyberViolet
import com.example.ui.theme.DeepGoldSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ImperialGoldBright
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.OnRoyalGold
import com.example.ui.theme.RoyalAmber
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCrimson

@Composable
internal fun AdminControlCenterDialog(
  isUnlocked: Boolean,
  vipState: VipAccessState,
  unlockError: String?,
  lockoutSeconds: Int,
  liveUserCount: Int,
  adminKeys: List<VipKeyRecord>,
  adminOnlineDevices: List<DevicePresenceRecord>,
  adminBlockedDevices: List<BlockedDeviceRecord>,
  globalConfig: GlobalAppConfigRecord,
  adminNotice: String?,
  rgbSweepBrush: Brush,
  rgbAngle: Float,
  onClearUnlockError: () -> Unit,
  onUnlock: (String) -> Unit,
  onLockPanel: () -> Unit,
  onSignOutAdmin: () -> Unit,
  onCreateKey: (customKey: String, durationHours: Long, note: String) -> Unit,
  onBulkCreateKeys: (count: Int, durationHours: Long, note: String) -> Unit,
  onToggleKey: (keyId: String, active: Boolean) -> Unit,
  onDeleteKey: (keyId: String) -> Unit,
  onRevokeDeviceVip: (deviceId: String, deviceName: String) -> Unit,
  onBlockDevice: (deviceId: String, deviceName: String) -> Unit,
  onUnblockDevice: (deviceId: String, deviceName: String) -> Unit,
  onReconcileLiveCount: () -> Unit,
  onUpdateGlobalConfig: (maintenanceMode: Boolean, vipOnlyLaunch: Boolean, announcement: String) -> Unit,
  onDismiss: () -> Unit,
) {
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.8.dp, rgbSweepBrush),
      tonalElevation = 14.dp,
      shadowElevation = 24.dp,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 16.dp)
        .widthIn(max = 500.dp)
        .testTag("admin_control_dialog"),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .background(
            Brush.verticalGradient(
              colors = listOf(
                CyberViolet.copy(alpha = 0.16f),
                DeepGoldSurface.copy(alpha = 0.35f),
                Color.Transparent,
              ),
            ),
          )
          .padding(horizontal = 16.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        if (!vipState.isAdmin || !isUnlocked) {
          AdminPasscodeLockContent(
            unlockError = unlockError,
            lockoutSeconds = lockoutSeconds,
            rgbSweepBrush = rgbSweepBrush,
            rgbAngle = rgbAngle,
            onClearError = onClearUnlockError,
            onUnlock = onUnlock,
          )
        } else {
          AdminUnlockedConsole(
            vipState = vipState,
            liveUserCount = liveUserCount,
            adminKeys = adminKeys,
            adminOnlineDevices = adminOnlineDevices,
            adminBlockedDevices = adminBlockedDevices,
            globalConfig = globalConfig,
            adminNotice = adminNotice,
            onCreateKey = onCreateKey,
            onBulkCreateKeys = onBulkCreateKeys,
            onToggleKey = onToggleKey,
            onDeleteKey = onDeleteKey,
            onRevokeDeviceVip = onRevokeDeviceVip,
            onBlockDevice = onBlockDevice,
            onUnblockDevice = onUnblockDevice,
            onReconcileLiveCount = onReconcileLiveCount,
            onUpdateGlobalConfig = onUpdateGlobalConfig,
            onLockPanel = onLockPanel,
            onSignOutAdmin = onSignOutAdmin,
          )
        }

        Spacer(modifier = Modifier.height(6.dp))

        TextButton(
          onClick = onDismiss,
          modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .testTag("admin_close_button"),
        ) {
          Text(
            text = stringResource(R.string.vip_close_button),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun AdminPasscodeLockContent(
  unlockError: String?,
  lockoutSeconds: Int,
  rgbSweepBrush: Brush,
  rgbAngle: Float,
  onClearError: () -> Unit,
  onUnlock: (String) -> Unit,
) {
  var passcode by remember { mutableStateOf("") }
  var passwordVisible by remember { mutableStateOf(false) }

  Column(
    modifier = Modifier.fillMaxWidth(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(
      modifier = Modifier
        .size(64.dp)
        .clip(CircleShape)
        .background(DeepGoldSurface.copy(alpha = 0.92f), CircleShape)
        .drawBehind {
          val radius = (size.minDimension / 2f) - 2.dp.toPx()
          rotate(degrees = rgbAngle, pivot = center) {
            drawCircle(brush = rgbSweepBrush, radius = radius, style = Stroke(width = 2.4.dp.toPx()))
          }
        },
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Default.AdminPanelSettings,
        contentDescription = stringResource(R.string.cd_admin_panel),
        tint = RoyalGold,
        modifier = Modifier.size(32.dp),
      )
    }

    Spacer(modifier = Modifier.height(10.dp))

    Surface(
      color = RoyalAmber.copy(alpha = 0.16f),
      shape = RoundedCornerShape(999.dp),
      border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.55f)),
    ) {
      Text(
        text = stringResource(R.string.admin_lock_badge),
        style = MaterialTheme.typography.labelSmall.copy(
          fontWeight = FontWeight.ExtraBold,
          letterSpacing = 1.sp,
        ),
        color = RoyalGold,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
      )
    }

    Spacer(modifier = Modifier.height(8.dp))

    Text(
      text = stringResource(R.string.admin_lock_title),
      style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
      color = ImperialGoldBright,
      textAlign = TextAlign.Center,
    )

    Spacer(modifier = Modifier.height(4.dp))

    Text(
      text = stringResource(R.string.admin_lock_subtitle),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )

    Spacer(modifier = Modifier.height(12.dp))

    OutlinedTextField(
      value = passcode,
      onValueChange = {
        passcode = it
        if (unlockError != null) onClearError()
      },
      singleLine = true,
      enabled = lockoutSeconds == 0,
      isError = unlockError != null,
      label = { Text(stringResource(R.string.admin_passcode_label)) },
      placeholder = { Text(stringResource(R.string.admin_passcode_hint)) },
      leadingIcon = {
        Icon(
          imageVector = Icons.Default.Lock,
          contentDescription = null,
          tint = RoyalGold,
          modifier = Modifier.size(18.dp),
        )
      },
      trailingIcon = {
        IconButton(onClick = { passwordVisible = !passwordVisible }) {
          Icon(
            imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      },
      visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
      textStyle = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontSize = 13.5.sp,
        color = MaterialTheme.colorScheme.onSurface,
      ),
      keyboardOptions = KeyboardOptions(
        keyboardType = KeyboardType.Ascii,
        imeAction = ImeAction.Done,
      ),
      keyboardActions = KeyboardActions(onDone = { onUnlock(passcode) }),
      colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = RoyalGold,
        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        errorBorderColor = SignalCrimson,
        focusedLabelColor = RoyalGold,
      ),
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier
        .fillMaxWidth()
        .testTag("admin_passcode_input"),
    )

    AnimatedVisibility(visible = unlockError != null || lockoutSeconds > 0) {
      Surface(
        color = SignalCrimson.copy(alpha = 0.14f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, SignalCrimson.copy(alpha = 0.5f)),
        modifier = Modifier
          .fillMaxWidth()
          .padding(top = 10.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Default.ErrorOutline,
            contentDescription = null,
            tint = SignalCrimson,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = unlockError ?: "Cooldown: ${lockoutSeconds}s",
            style = MaterialTheme.typography.labelMedium,
            color = SignalCrimson,
            modifier = Modifier.testTag("admin_unlock_error"),
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(14.dp))

    Button(
      onClick = { onUnlock(passcode) },
      enabled = lockoutSeconds == 0,
      shape = RoundedCornerShape(999.dp),
      colors = ButtonDefaults.buttonColors(
        containerColor = RoyalGold,
        contentColor = OnRoyalGold,
      ),
      contentPadding = PaddingValues(vertical = 12.dp, horizontal = 16.dp),
      modifier = Modifier
        .fillMaxWidth()
        .height(48.dp)
        .testTag("admin_unlock_button"),
    ) {
      Icon(
        imageVector = Icons.Default.Shield,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = if (lockoutSeconds > 0) "Wait ${lockoutSeconds}s" else stringResource(R.string.admin_unlock_button),
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
      )
    }
  }
}

@Composable
private fun AdminUnlockedConsole(
  vipState: VipAccessState,
  liveUserCount: Int,
  adminKeys: List<VipKeyRecord>,
  adminOnlineDevices: List<DevicePresenceRecord>,
  adminBlockedDevices: List<BlockedDeviceRecord>,
  globalConfig: GlobalAppConfigRecord,
  adminNotice: String?,
  onCreateKey: (customKey: String, durationHours: Long, note: String) -> Unit,
  onBulkCreateKeys: (count: Int, durationHours: Long, note: String) -> Unit,
  onToggleKey: (keyId: String, active: Boolean) -> Unit,
  onDeleteKey: (keyId: String) -> Unit,
  onRevokeDeviceVip: (deviceId: String, deviceName: String) -> Unit,
  onBlockDevice: (deviceId: String, deviceName: String) -> Unit,
  onUnblockDevice: (deviceId: String, deviceName: String) -> Unit,
  onReconcileLiveCount: () -> Unit,
  onUpdateGlobalConfig: (maintenanceMode: Boolean, vipOnlyLaunch: Boolean, announcement: String) -> Unit,
  onLockPanel: () -> Unit,
  onSignOutAdmin: () -> Unit,
) {
  var selectedTab by remember { mutableIntStateOf(0) }
  val tabs = listOf(
    stringResource(R.string.admin_tab_dashboard),
    stringResource(R.string.admin_tab_keys),
    "Devices ($liveUserCount)",
    stringResource(R.string.admin_tab_security),
  )

  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = Icons.Default.AdminPanelSettings,
          contentDescription = null,
          tint = RoyalGold,
          modifier = Modifier.size(20.dp),
        )
        Text(
          text = "ADMIN CONTROL CENTER",
          style = MaterialTheme.typography.titleSmall.copy(
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp,
          ),
          color = ImperialGoldBright,
        )
      }
      Surface(
        color = NeonEmerald.copy(alpha = 0.16f),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, NeonEmerald.copy(alpha = 0.5f)),
      ) {
        Text(
          text = "ADMIN LIVE",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
          color = NeonEmerald,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
      }
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(999.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
        .border(1.dp, RoyalGold.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
        .padding(4.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      tabs.forEachIndexed { idx, title ->
        val selected = idx == selectedTab
        Surface(
          onClick = { selectedTab = idx },
          shape = RoundedCornerShape(999.dp),
          color = if (selected) RoyalGold else Color.Transparent,
          modifier = Modifier
            .weight(1f)
            .height(34.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Text(
              text = title,
              style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
              ),
              color = if (selected) OnRoyalGold else MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }

    AnimatedVisibility(visible = !adminNotice.isNullOrBlank()) {
      Surface(
        color = NeonEmerald.copy(alpha = 0.14f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, NeonEmerald.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = adminNotice.orEmpty(),
          style = MaterialTheme.typography.labelSmall,
          color = NeonEmerald,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
        )
      }
    }

    when (selectedTab) {
      0 -> AdminOverviewTab(
        liveUserCount = liveUserCount,
        adminKeys = adminKeys,
        blockedCount = adminBlockedDevices.size,
        globalConfig = globalConfig,
        onUpdateGlobalConfig = onUpdateGlobalConfig,
      )
      1 -> AdminKeysTab(
        adminKeys = adminKeys,
        onCreateKey = onCreateKey,
        onBulkCreateKeys = onBulkCreateKeys,
        onToggleKey = onToggleKey,
        onDeleteKey = onDeleteKey,
      )
      2 -> AdminLiveDevicesTab(
        liveUserCount = liveUserCount,
        myDeviceId = vipState.deviceShieldId,
        onlineDevices = adminOnlineDevices,
        blockedDevices = adminBlockedDevices,
        serverClockOffsetMs = vipState.serverClockOffsetMs,
        onReconcileLiveCount = onReconcileLiveCount,
        onRevokeDeviceVip = onRevokeDeviceVip,
        onBlockDevice = onBlockDevice,
        onUnblockDevice = onUnblockDevice,
      )
      3 -> AdminSecurityTab(
        vipState = vipState,
        onLockPanel = onLockPanel,
        onSignOutAdmin = onSignOutAdmin,
      )
    }
  }
}

@Composable
private fun AdminOverviewTab(
  liveUserCount: Int,
  adminKeys: List<VipKeyRecord>,
  blockedCount: Int,
  globalConfig: GlobalAppConfigRecord,
  onUpdateGlobalConfig: (Boolean, Boolean, String) -> Unit,
) {
  val readyCount = adminKeys.count { it.active && !it.used }
  val boundCount = adminKeys.count { it.active && it.used }

  var maintenance by remember(globalConfig.maintenanceMode) { mutableStateOf(globalConfig.maintenanceMode) }
  var vipOnly by remember(globalConfig.vipOnlyLaunch) { mutableStateOf(globalConfig.vipOnlyLaunch) }
  var announcement by remember(globalConfig.announcement) { mutableStateOf(globalConfig.announcement) }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(max = 360.dp)
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      MetricMiniCard(title = "Online", value = liveUserCount.toString(), accent = NeonEmerald, modifier = Modifier.weight(1f))
      MetricMiniCard(title = "Ready", value = readyCount.toString(), accent = ElectricCyan, modifier = Modifier.weight(1f))
      MetricMiniCard(title = "Bound", value = boundCount.toString(), accent = RoyalGold, modifier = Modifier.weight(1f))
      MetricMiniCard(title = "Blocked", value = blockedCount.toString(), accent = SignalCrimson, modifier = Modifier.weight(1f))
    }

    Surface(
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
      shape = RoundedCornerShape(16.dp),
      border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.35f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Default.Campaign,
            contentDescription = null,
            tint = RoyalGold,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = "Global Server Controls",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = RoyalGold,
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Maintenance Mode", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
            Text("Pause launches for non-admin users", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          Switch(
            checked = maintenance,
            onCheckedChange = { maintenance = it },
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SignalCrimson),
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("VIP-Only Gate", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
            Text("Require active VIP pass to start", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          Switch(
            checked = vipOnly,
            onCheckedChange = { vipOnly = it },
            colors = SwitchDefaults.colors(checkedThumbColor = OnRoyalGold, checkedTrackColor = RoyalGold),
          )
        }

        OutlinedTextField(
          value = announcement,
          onValueChange = { announcement = it.take(300) },
          singleLine = true,
          label = { Text("Live Announcement Banner") },
          placeholder = { Text("Optional notice shown to all users…", fontSize = 12.sp) },
          textStyle = TextStyle(fontSize = 12.5.sp),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth(),
        )

        Button(
          onClick = { onUpdateGlobalConfig(maintenance, vipOnly, announcement) },
          shape = RoundedCornerShape(999.dp),
          colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = OnRoyalGold),
          modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .testTag("admin_save_config_button"),
        ) {
          Text(
            text = "Save & Broadcast Settings",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
          )
        }
      }
    }
  }
}

@Composable
private fun MetricMiniCard(
  title: String,
  value: String,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLowest,
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = value,
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 16.sp,
        color = accent,
      )
      Text(
        text = title,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun AdminKeysTab(
  adminKeys: List<VipKeyRecord>,
  onCreateKey: (customKey: String, durationHours: Long, note: String) -> Unit,
  onBulkCreateKeys: (count: Int, durationHours: Long, note: String) -> Unit,
  onToggleKey: (keyId: String, active: Boolean) -> Unit,
  onDeleteKey: (keyId: String) -> Unit,
) {
  val context = LocalContext.current
  var customKey by remember { mutableStateOf("") }
  var note by remember { mutableStateOf("") }
  var durationHours by remember { mutableLongStateOf(24L) }
  var filterMode by remember { mutableIntStateOf(0) }
  var lastCopiedId by remember { mutableStateOf<String?>(null) }

  val filteredKeys = remember(adminKeys, filterMode) {
    when (filterMode) {
      1 -> adminKeys.filter { it.active && !it.used }
      2 -> adminKeys.filter { it.active && it.used }
      3 -> adminKeys.filter { !it.active }
      else -> adminKeys
    }
  }

  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      listOf(24L to "24h (1D)", 48L to "48h (2D)", 72L to "72h (3D)", 168L to "7d (1W)").forEach { (hrs, label) ->
        val selected = durationHours == hrs
        Surface(
          onClick = { durationHours = hrs },
          shape = RoundedCornerShape(999.dp),
          color = if (selected) RoyalGold else MaterialTheme.colorScheme.surfaceContainerLowest,
          border = BorderStroke(1.dp, if (selected) RoyalGold else RoyalGold.copy(alpha = 0.35f)),
        ) {
          Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (selected) OnRoyalGold else RoyalGold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          )
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      OutlinedTextField(
        value = customKey,
        onValueChange = { customKey = it },
        singleLine = true,
        placeholder = { Text("Custom key (optional)", fontSize = 11.5.sp) },
        textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 12.sp),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .weight(1.2f)
          .testTag("admin_custom_key_input"),
      )
      OutlinedTextField(
        value = note,
        onValueChange = { note = it },
        singleLine = true,
        placeholder = { Text("Buyer note", fontSize = 11.5.sp) },
        textStyle = TextStyle(fontSize = 12.sp),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.weight(1f),
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Button(
        onClick = {
          onCreateKey(customKey.trim(), durationHours, note.trim())
          customKey = ""
          note = ""
        },
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = OnRoyalGold),
        modifier = Modifier
          .weight(1f)
          .height(44.dp)
          .testTag("admin_create_key_button"),
      ) {
        Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(stringResource(R.string.admin_generate_button), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
      }

      OutlinedButton(
        onClick = {
          onBulkCreateKeys(5, durationHours, note.trim())
          note = ""
        },
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.2.dp, ElectricCyan),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricCyan),
        modifier = Modifier
          .weight(1f)
          .height(44.dp)
          .testTag("admin_bulk_create_button"),
      ) {
        Icon(imageVector = Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(stringResource(R.string.admin_bulk_5_button), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      listOf("All", "Ready", "Bound", "Disabled").forEachIndexed { idx, label ->
        val sel = filterMode == idx
        Surface(
          onClick = { filterMode = idx },
          shape = RoundedCornerShape(999.dp),
          color = if (sel) ElectricCyan.copy(alpha = 0.2f) else Color.Transparent,
          border = BorderStroke(1.dp, if (sel) ElectricCyan else MaterialTheme.colorScheme.outline),
        ) {
          Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (sel) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
          )
        }
      }
    }

    if (filteredKeys.isEmpty()) {
      Text(
        text = stringResource(R.string.admin_no_keys),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 10.dp),
      )
    } else {
      LazyColumn(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 220.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
      ) {
        items(items = filteredKeys, key = { it.id }) { keyDoc ->
          val statusColor = when {
            !keyDoc.active -> SignalCrimson
            keyDoc.used -> SignalAmber
            else -> NeonEmerald
          }
          val statusText = when {
            !keyDoc.active -> "OFF"
            keyDoc.used -> "BOUND"
            else -> "${keyDoc.durationHours}H"
          }
          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Text(
                    text = keyDoc.id,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    color = RoyalGold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable {
                      copyToClipboard(context, "VIP Key", keyDoc.id)
                      lastCopiedId = keyDoc.id
                    },
                  )
                  Surface(
                    color = statusColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp),
                  ) {
                    Text(
                      text = statusText,
                      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                      color = statusColor,
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                  }
                }
                val sub = buildString {
                  if (keyDoc.usedByDeviceName.isNotBlank()) append(keyDoc.usedByDeviceName)
                  else if (keyDoc.note.isNotBlank()) append(keyDoc.note)
                  if (keyDoc.usedByDeviceId.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(keyDoc.usedByDeviceId.take(8).uppercase())
                  }
                }
                if (sub.isNotBlank()) {
                  Text(
                    text = sub,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }

              IconButton(
                onClick = {
                  copyToClipboard(context, "VIP Key", keyDoc.id)
                  lastCopiedId = keyDoc.id
                },
                modifier = Modifier.size(34.dp),
              ) {
                Icon(
                  imageVector = if (lastCopiedId == keyDoc.id) Icons.Default.Check else Icons.Default.ContentCopy,
                  contentDescription = stringResource(R.string.cd_copy_link),
                  tint = if (lastCopiedId == keyDoc.id) NeonEmerald else ElectricCyan,
                  modifier = Modifier.size(15.dp),
                )
              }

              Switch(
                checked = keyDoc.active,
                onCheckedChange = { onToggleKey(keyDoc.id, it) },
                colors = SwitchDefaults.colors(
                  checkedThumbColor = OnRoyalGold,
                  checkedTrackColor = RoyalGold,
                ),
              )

              IconButton(
                onClick = { onDeleteKey(keyDoc.id) },
                modifier = Modifier.size(34.dp),
              ) {
                Icon(
                  imageVector = Icons.Default.DeleteOutline,
                  contentDescription = null,
                  tint = SignalCrimson,
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AdminLiveDevicesTab(
  liveUserCount: Int,
  myDeviceId: String,
  onlineDevices: List<DevicePresenceRecord>,
  blockedDevices: List<BlockedDeviceRecord>,
  serverClockOffsetMs: Long,
  onReconcileLiveCount: () -> Unit,
  onRevokeDeviceVip: (String, String) -> Unit,
  onBlockDevice: (String, String) -> Unit,
  onUnblockDevice: (String, String) -> Unit,
) {
  var subTab by remember { mutableIntStateOf(0) } // 0=Online, 1=Blocked
  val blockedIds = remember(blockedDevices) { blockedDevices.map { it.deviceId }.toSet() }

  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
          onClick = { subTab = 0 },
          shape = RoundedCornerShape(999.dp),
          color = if (subTab == 0) NeonEmerald.copy(alpha = 0.2f) else Color.Transparent,
          border = BorderStroke(1.dp, if (subTab == 0) NeonEmerald else MaterialTheme.colorScheme.outline),
        ) {
          Text(
            text = "Online ($liveUserCount)",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (subTab == 0) NeonEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
        Surface(
          onClick = { subTab = 1 },
          shape = RoundedCornerShape(999.dp),
          color = if (subTab == 1) SignalCrimson.copy(alpha = 0.2f) else Color.Transparent,
          border = BorderStroke(1.dp, if (subTab == 1) SignalCrimson else MaterialTheme.colorScheme.outline),
        ) {
          Text(
            text = "Blocked (${blockedDevices.size})",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (subTab == 1) SignalCrimson else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      OutlinedButton(
        onClick = onReconcileLiveCount,
        shape = RoundedCornerShape(999.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        border = BorderStroke(1.dp, NeonEmerald.copy(alpha = 0.5f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonEmerald),
      ) {
        Icon(imageVector = Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text("Sync", style = MaterialTheme.typography.labelSmall)
      }
    }

    if (subTab == 0) {
      if (onlineDevices.isEmpty()) {
        Text(
          text = stringResource(R.string.admin_no_online),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(vertical = 12.dp),
        )
      } else {
        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 270.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(items = onlineDevices, key = { it.id }) { presence ->
            val serverNow = System.currentTimeMillis() + serverClockOffsetMs
            val seenAgoSec = (((serverNow - (presence.lastSeen?.toDate()?.time ?: serverNow))) / 1000L).coerceAtLeast(0L)
            val isThisAdminDevice = presence.deviceId == myDeviceId
            val isAlreadyBlocked = blockedIds.contains(presence.deviceId)
            val labelName = presence.deviceName.ifBlank { "Android Device" }

            Surface(
              color = MaterialTheme.colorScheme.surfaceContainerLowest,
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(
                1.dp,
                when {
                  isAlreadyBlocked -> SignalCrimson.copy(alpha = 0.55f)
                  presence.vipActive -> RoyalGold.copy(alpha = 0.45f)
                  else -> ElectricCyan.copy(alpha = 0.3f)
                },
              ),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  modifier = Modifier.weight(1f),
                ) {
                  Icon(
                    imageVector = Icons.Default.PhoneAndroid,
                    contentDescription = null,
                    tint = if (presence.vipActive) RoyalGold else ElectricCyan,
                    modifier = Modifier.size(18.dp),
                  )
                  Column(modifier = Modifier.weight(1f)) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                      Text(
                        text = labelName,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                      )
                      if (isThisAdminDevice) {
                        Text(
                          text = "(You)",
                          style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                          color = NeonEmerald,
                        )
                      }
                    }
                    Text(
                      text = buildString {
                        append(presence.sessionState)
                        append(" · ")
                        append("${seenAgoSec}s ago · ")
                        append(presence.deviceId.take(8).uppercase())
                        if (presence.activeVipKey.isNotBlank()) {
                          append(" · ")
                          append(presence.activeVipKey)
                        }
                      },
                      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }

                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Surface(
                    color = if (presence.vipActive) DeepGoldSurface else ElectricCyan.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(
                      1.dp,
                      if (presence.vipActive) RoyalGold.copy(alpha = 0.6f) else ElectricCyan.copy(alpha = 0.4f),
                    ),
                  ) {
                    Text(
                      text = if (presence.vipActive) "VIP" else "FREE",
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.sp),
                      color = if (presence.vipActive) RoyalGold else ElectricCyan,
                      modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                  }

                  if (presence.vipActive) {
                    IconButton(
                      onClick = { onRevokeDeviceVip(presence.deviceId, labelName) },
                      modifier = Modifier.size(34.dp),
                    ) {
                      Icon(
                        imageVector = Icons.Default.VerifiedUser,
                        contentDescription = stringResource(R.string.admin_revoke_vip),
                        tint = SignalAmber,
                        modifier = Modifier.size(16.dp),
                      )
                    }
                  }

                  if (!isThisAdminDevice) {
                    IconButton(
                      onClick = {
                        if (isAlreadyBlocked) {
                          onUnblockDevice(presence.deviceId, labelName)
                        } else {
                          onBlockDevice(presence.deviceId, labelName)
                        }
                      },
                      modifier = Modifier.size(34.dp),
                    ) {
                      Icon(
                        imageVector = if (isAlreadyBlocked) Icons.Default.CheckCircle else Icons.Default.Block,
                        contentDescription = stringResource(
                          if (isAlreadyBlocked) R.string.admin_unblock_device else R.string.admin_block_device,
                        ),
                        tint = if (isAlreadyBlocked) NeonEmerald else SignalCrimson,
                        modifier = Modifier.size(17.dp),
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    } else {
      if (blockedDevices.isEmpty()) {
        Text(
          text = stringResource(R.string.admin_no_blocked),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(vertical = 12.dp),
        )
      } else {
        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 270.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(items = blockedDevices, key = { it.id }) { blocked ->
            Surface(
              color = MaterialTheme.colorScheme.surfaceContainerLowest,
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.dp, SignalCrimson.copy(alpha = 0.45f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = blocked.deviceName.ifBlank { "Blocked Device" },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = "${blocked.reason.ifBlank { "Blocked" }} · ${blocked.deviceId.take(10).uppercase()}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = SignalCrimson,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }

                OutlinedButton(
                  onClick = { onUnblockDevice(blocked.deviceId, blocked.deviceName) },
                  shape = RoundedCornerShape(999.dp),
                  contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                  border = BorderStroke(1.dp, NeonEmerald),
                  colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonEmerald),
                ) {
                  Text(stringResource(R.string.admin_unblock_device), style = MaterialTheme.typography.labelSmall)
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AdminSecurityTab(
  vipState: VipAccessState,
  onLockPanel: () -> Unit,
  onSignOutAdmin: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Surface(
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
      shape = RoundedCornerShape(14.dp),
      border = BorderStroke(1.dp, NeonEmerald.copy(alpha = 0.4f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        SecurityStatusRow("Signed-In Admin", vipState.adminEmail.ifBlank { "Verified" }, NeonEmerald)
        SecurityStatusRow("Your Device", vipState.deviceName.ifBlank { "Android" }, ElectricCyan)
        SecurityStatusRow("RuntimeVault Cipher", "ACTIVE", NeonEmerald)
        SecurityStatusRow("IntegrityGuard", "VERIFIED", NeonEmerald)
        SecurityStatusRow("Server Clock Skew", "${vipState.serverClockOffsetMs} ms", RoyalGold)
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedButton(
        onClick = onLockPanel,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.2.dp, RoyalGold),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = RoyalGold),
        modifier = Modifier
          .weight(1f)
          .height(44.dp),
      ) {
        Icon(imageVector = Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(modifier = Modifier.width(5.dp))
        Text(
          text = stringResource(R.string.admin_lock_panel_button),
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        )
      }

      OutlinedButton(
        onClick = onSignOutAdmin,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.2.dp, SignalCrimson),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = SignalCrimson),
        modifier = Modifier
          .weight(1f)
          .height(44.dp)
          .testTag("admin_sign_out_button"),
      ) {
        Icon(imageVector = Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(modifier = Modifier.width(5.dp))
        Text(
          text = stringResource(R.string.admin_sign_out_button),
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        )
      }
    }
  }
}

@Composable
private fun SecurityStatusRow(label: String, value: String, accent: Color) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
      text = value,
      fontFamily = JetBrainsMonoFamily,
      fontSize = 10.5.sp,
      fontWeight = FontWeight.Bold,
      color = accent,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
  val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
  cm?.setPrimaryClip(ClipData.newPlainText(label, text))
}
