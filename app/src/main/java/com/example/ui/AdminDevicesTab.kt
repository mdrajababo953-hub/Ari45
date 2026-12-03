package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.firebase.AdminLockoutRecord
import com.example.firebase.BlockedDeviceRecord
import com.example.firebase.DevicePresenceRecord
import com.example.ui.theme.DeepGoldSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCrimson

@Composable
internal fun AdminLiveDevicesTab(
  liveUserCount: Int,
  myDeviceId: String,
  onlineDevices: List<DevicePresenceRecord>,
  blockedDevices: List<BlockedDeviceRecord>,
  adminLockouts: List<AdminLockoutRecord>,
  serverClockOffsetMs: Long,
  onReconcileLiveCount: () -> Unit,
  onRevokeDeviceVip: (String, String) -> Unit,
  onBlockDevice: (String, String, String) -> Unit,
  onUnblockDevice: (String, String) -> Unit,
  onUnlockAdminLockout: (String, String) -> Unit,
  onShowNotice: (String) -> Unit,
) {
  val context = LocalContext.current
  var subTab by remember { mutableIntStateOf(0) }
  var deviceSearch by remember { mutableStateOf("") }
  var deviceFilter by remember { mutableIntStateOf(0) }
  var pendingBlockTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
  var blockReasonInput by remember { mutableStateOf("Blocked by Admin") }
  val blockedIds = remember(blockedDevices) { blockedDevices.map { it.deviceId }.toSet() }
  val lockedCount = remember(adminLockouts) { adminLockouts.count { it.locked } }

  val filteredOnline = remember(onlineDevices, deviceSearch, deviceFilter) {
    val q = deviceSearch.trim()
    onlineDevices.filter { dev ->
      val passesFilter = when (deviceFilter) {
        1 -> dev.vipActive
        2 -> dev.sessionState == "RUNNING" || dev.sessionState == "INSTALLING"
        else -> true
      }
      val passesSearch = q.isEmpty() ||
        dev.deviceName.contains(q, ignoreCase = true) ||
        dev.deviceId.contains(q, ignoreCase = true)
      passesFilter && passesSearch
    }
  }

  pendingBlockTarget?.let { (targetId, targetName) ->
    AlertDialog(
      onDismissRequest = { pendingBlockTarget = null },
      containerColor = MaterialTheme.colorScheme.surface,
      title = { Text("Block Device Access", color = SignalCrimson) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(targetName, style = MaterialTheme.typography.labelMedium, color = RoyalGold)
          OutlinedTextField(
            value = blockReasonInput,
            onValueChange = { blockReasonInput = it.take(200) },
            singleLine = true,
            placeholder = { Text("Reason (e.g. Spam or Policy Violation)", fontSize = 11.5.sp) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = { onBlockDevice(targetId, targetName, blockReasonInput); pendingBlockTarget = null },
          colors = ButtonDefaults.buttonColors(containerColor = SignalCrimson, contentColor = Color.White),
        ) { Text("Confirm Block") }
      },
      dismissButton = { TextButton(onClick = { pendingBlockTarget = null }) { Text("Cancel") } },
    )
  }

  Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
      Row(modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DeviceSubTabChip("Online ($liveUserCount)", subTab == 0, NeonEmerald) { subTab = 0 }
        DeviceSubTabChip("Blocked (${blockedDevices.size})", subTab == 1, SignalCrimson) { subTab = 1 }
        DeviceSubTabChip("Lockouts ($lockedCount)", subTab == 2, SignalAmber, Modifier.testTag("admin_lockouts_subtab")) { subTab = 2 }
      }
      Spacer(modifier = Modifier.width(6.dp))
      OutlinedButton(
        onClick = onReconcileLiveCount,
        shape = RoundedCornerShape(999.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        border = BorderStroke(1.dp, NeonEmerald.copy(alpha = 0.5f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonEmerald),
      ) {
        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text("Sync", style = MaterialTheme.typography.labelSmall)
      }
    }

    when (subTab) {
      0 -> {
        OutlinedTextField(
          value = deviceSearch,
          onValueChange = { deviceSearch = it },
          singleLine = true,
          placeholder = { Text("Filter devices by name or Shield ID…", fontSize = 11.sp) },
          leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp), tint = ElectricCyan) },
          textStyle = TextStyle(fontSize = 11.5.sp),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf("All", "VIP Only", "Running").forEachIndexed { idx, label ->
            val sel = deviceFilter == idx
            Surface(
              onClick = { deviceFilter = idx },
              shape = RoundedCornerShape(999.dp),
              color = if (sel) RoyalGold.copy(alpha = 0.18f) else Color.Transparent,
              border = BorderStroke(1.dp, if (sel) RoyalGold else MaterialTheme.colorScheme.outline),
            ) {
              Text(label, style = MaterialTheme.typography.labelSmall, color = if (sel) RoyalGold else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
            }
          }
        }
        if (filteredOnline.isEmpty()) {
          Text("No active devices online right now.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
        } else {
          LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items = filteredOnline, key = { it.id }) { presence ->
              val serverNow = System.currentTimeMillis() + serverClockOffsetMs
              val seenAgoSec = (((serverNow - (presence.lastSeen?.toDate()?.time ?: serverNow))) / 1000L).coerceAtLeast(0L)
              val isThisAdminDevice = presence.deviceId == myDeviceId
              val isAlreadyBlocked = blockedIds.contains(presence.deviceId)
              val labelName = presence.deviceName.ifBlank { "Android Device" }

              Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, when { isAlreadyBlocked -> SignalCrimson.copy(alpha = 0.55f); presence.vipActive -> RoyalGold.copy(alpha = 0.45f); else -> ElectricCyan.copy(alpha = 0.3f) }),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                    Icon(AppIcons.PhoneAndroid, contentDescription = null, tint = if (presence.vipActive) RoyalGold else ElectricCyan, modifier = Modifier.size(18.dp))
                    Column(modifier = Modifier.weight(1f)) {
                      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(labelName, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (isThisAdminDevice) Text("(You)", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = NeonEmerald)
                      }
                      Text(
                        text = "${presence.sessionState} · ${seenAgoSec}s ago · ${presence.deviceId.take(10).uppercase()}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable {
                          copyAdminText(context, "Device Shield ID", presence.deviceId)
                          onShowNotice("Copied Shield ID for $labelName")
                        },
                      )
                    }
                  }
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                      color = if (presence.vipActive) DeepGoldSurface else ElectricCyan.copy(alpha = 0.14f),
                      shape = RoundedCornerShape(999.dp),
                      border = BorderStroke(1.dp, if (presence.vipActive) RoyalGold.copy(alpha = 0.6f) else ElectricCyan.copy(alpha = 0.4f)),
                    ) {
                      Text(if (presence.vipActive) "VIP" else "FREE", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.sp), color = if (presence.vipActive) RoyalGold else ElectricCyan, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                    }
                    if (presence.vipActive) {
                      IconButton(onClick = { onRevokeDeviceVip(presence.deviceId, labelName) }, modifier = Modifier.size(36.dp)) {
                        Icon(AppIcons.VerifiedUser, contentDescription = "Revoke VIP pass", tint = SignalAmber, modifier = Modifier.size(16.dp))
                      }
                    }
                    if (!isThisAdminDevice) {
                      IconButton(
                        onClick = {
                          if (isAlreadyBlocked) onUnblockDevice(presence.deviceId, labelName)
                          else { blockReasonInput = "Blocked by Admin"; pendingBlockTarget = presence.deviceId to labelName }
                        },
                        modifier = Modifier.size(36.dp),
                      ) {
                        Icon(if (isAlreadyBlocked) Icons.Default.CheckCircle else AppIcons.Block, contentDescription = if (isAlreadyBlocked) "Unblock device" else "Block device", tint = if (isAlreadyBlocked) NeonEmerald else SignalCrimson, modifier = Modifier.size(17.dp))
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }

      1 -> {
        if (blockedDevices.isEmpty()) {
          Text("No blocked devices right now.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
        } else {
          LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items = blockedDevices, key = { it.id }) { blocked ->
              Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SignalCrimson.copy(alpha = 0.45f)), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(blocked.deviceName.ifBlank { "Blocked Device" }, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${blocked.reason.ifBlank { "Blocked" }} · ${blocked.deviceId.take(10).uppercase()}", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = SignalCrimson, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  }
                  OutlinedButton(onClick = { onUnblockDevice(blocked.deviceId, blocked.deviceName) }, shape = RoundedCornerShape(999.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), border = BorderStroke(1.dp, NeonEmerald), colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonEmerald)) {
                    Text("Unblock", style = MaterialTheme.typography.labelSmall)
                  }
                }
              }
            }
          }
        }
      }

      else -> {
        val visibleLockouts = remember(adminLockouts) { adminLockouts.filter { it.locked || it.failedAttempts > 0 } }
        if (visibleLockouts.isEmpty()) {
          Text("No brute-force Admin login lockouts recorded.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
        } else {
          LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items = visibleLockouts, key = { it.id }) { lockout ->
              val accent = if (lockout.locked) SignalCrimson else SignalAmber
              Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                  Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                      Icon(AppIcons.GppBad, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                      Text(lockout.deviceName.ifBlank { "Unknown Device" }, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                      text = if (lockout.locked) "LOCKED (${lockout.failedAttempts}/5 attempts) · ID ${lockout.deviceId.take(10).uppercase()}" else "Warning (${lockout.failedAttempts}/5 attempts) · ID ${lockout.deviceId.take(10).uppercase()}",
                      fontFamily = JetBrainsMonoFamily,
                      fontSize = 9.5.sp,
                      color = accent,
                    )
                    if (lockout.reason.isNotBlank()) {
                      Text(lockout.reason, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                  }
                  OutlinedButton(
                    onClick = { onUnlockAdminLockout(lockout.deviceId, lockout.deviceName) },
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    border = BorderStroke(1.dp, NeonEmerald),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonEmerald),
                    modifier = Modifier.testTag("admin_unlock_lockout_button"),
                  ) {
                    Icon(AppIcons.LockOpen, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Unlock Device", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                  }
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
private fun DeviceSubTabChip(label: String, selected: Boolean, accent: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(999.dp),
    color = if (selected) accent.copy(alpha = 0.2f) else Color.Transparent,
    border = BorderStroke(1.dp, if (selected) accent else MaterialTheme.colorScheme.outline),
    modifier = modifier,
  ) {
    Text(label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
  }
}
