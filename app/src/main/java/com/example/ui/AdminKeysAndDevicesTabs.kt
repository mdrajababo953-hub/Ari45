package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.firebase.BlockedDeviceRecord
import com.example.firebase.DevicePresenceRecord
import com.example.firebase.VipKeyRecord
import com.example.ui.theme.DeepGoldSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.OnRoyalGold
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCrimson

@Composable
internal fun AdminKeysTab(
  adminKeys: List<VipKeyRecord>,
  onCreateKey: (customKey: String, durationDays: Int, maxUsers: Int, note: String) -> Unit,
  onBulkCreateKeys: (count: Int, durationDays: Int, maxUsers: Int, note: String) -> Unit,
  onToggleKey: (keyId: String, active: Boolean) -> Unit,
  onExtendKeyDays: (keyId: String, extraDays: Int) -> Unit,
  onDeleteKey: (keyId: String) -> Unit,
) {
  val context = LocalContext.current
  var customKey by remember { mutableStateOf("") }
  var note by remember { mutableStateOf("") }
  var daysText by remember { mutableStateOf("1") }
  var maxUsersText by remember { mutableStateOf("1") }
  var filterMode by remember { mutableIntStateOf(0) }
  var searchQuery by remember { mutableStateOf("") }
  var lastCopiedId by remember { mutableStateOf<String?>(null) }

  val parsedDays = (daysText.toIntOrNull() ?: 1).coerceIn(1, 365)
  val parsedMaxUsers = (maxUsersText.toIntOrNull() ?: 1).coerceIn(1, 10000)

  val openKeys = remember(adminKeys) {
    adminKeys.filter { it.active && !it.isSlotsExhausted }
  }

  val filteredKeys = remember(adminKeys, filterMode, searchQuery) {
    val q = searchQuery.trim()
    adminKeys.filter { key ->
      val passesFilter = when (filterMode) {
        1 -> key.active && !key.isSlotsExhausted
        2 -> key.active && key.isSlotsExhausted
        3 -> !key.active
        else -> true
      }
      val passesSearch = q.isEmpty() ||
        key.id.contains(q, ignoreCase = true) ||
        key.note.contains(q, ignoreCase = true) ||
        key.usedByDeviceName.contains(q, ignoreCase = true)
      passesFilter && passesSearch
    }
  }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(max = 460.dp)
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text("দিন:", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = RoyalGold)
      listOf(1, 3, 7, 15, 30).forEach { d ->
        val selected = parsedDays == d && daysText == d.toString()
        Surface(
          onClick = { daysText = d.toString() },
          shape = RoundedCornerShape(999.dp),
          color = if (selected) RoyalGold else MaterialTheme.colorScheme.surfaceContainerLowest,
          border = BorderStroke(1.dp, if (selected) RoyalGold else RoyalGold.copy(alpha = 0.35f)),
        ) {
          Text(
            text = "${d}D",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (selected) OnRoyalGold else RoyalGold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
          )
        }
      }
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text("ইউজার:", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = ElectricCyan)
      listOf(1, 5, 10, 25, 50, 100).forEach { u ->
        val selected = parsedMaxUsers == u && maxUsersText == u.toString()
        Surface(
          onClick = { maxUsersText = u.toString() },
          shape = RoundedCornerShape(999.dp),
          color = if (selected) ElectricCyan else MaterialTheme.colorScheme.surfaceContainerLowest,
          border = BorderStroke(1.dp, if (selected) ElectricCyan else ElectricCyan.copy(alpha = 0.35f)),
        ) {
          Text(
            text = "${u}U",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (selected) Color(0xFF041418) else ElectricCyan,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
          )
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      OutlinedTextField(
        value = daysText,
        onValueChange = { daysText = it.filter { ch -> ch.isDigit() }.take(3) },
        singleLine = true,
        label = { Text("কত দিন (1-365)", fontSize = 11.sp) },
        textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 12.sp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .weight(1f)
          .testTag("admin_key_days_input"),
      )
      OutlinedTextField(
        value = maxUsersText,
        onValueChange = { maxUsersText = it.filter { ch -> ch.isDigit() }.take(5) },
        singleLine = true,
        label = { Text("সর্বোচ্চ ইউজার", fontSize = 11.sp) },
        textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 12.sp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .weight(1f)
          .testTag("admin_key_users_input"),
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      OutlinedTextField(
        value = customKey,
        onValueChange = { customKey = it },
        singleLine = true,
        placeholder = { Text("Custom key (optional)", fontSize = 11.sp) },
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
        placeholder = { Text("Buyer / Note", fontSize = 11.sp) },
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
          onCreateKey(customKey.trim(), parsedDays, parsedMaxUsers, note.trim())
          customKey = ""
          note = ""
        },
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = OnRoyalGold),
        modifier = Modifier
          .weight(1f)
          .height(48.dp)
          .testTag("admin_create_key_button"),
      ) {
        Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(stringResource(R.string.admin_generate_button), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
      }

      OutlinedButton(
        onClick = {
          onBulkCreateKeys(5, parsedDays, parsedMaxUsers, note.trim())
          note = ""
        },
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.2.dp, ElectricCyan),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricCyan),
        modifier = Modifier
          .weight(1f)
          .height(48.dp)
          .testTag("admin_bulk_create_button"),
      ) {
        Icon(imageVector = AppIcons.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(stringResource(R.string.admin_bulk_5_button), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        singleLine = true,
        placeholder = { Text("Search key or note…", fontSize = 11.sp) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp), tint = ElectricCyan) },
        textStyle = TextStyle(fontSize = 11.5.sp),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.weight(1f),
      )

      if (openKeys.isNotEmpty()) {
        OutlinedButton(
          onClick = {
            copyAdminText(context, "Open VIP Keys", openKeys.joinToString("\n") { it.id })
            lastCopiedId = "__ALL__"
          },
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, NeonEmerald.copy(alpha = 0.65f)),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonEmerald),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
          modifier = Modifier.height(48.dp),
        ) {
          Icon(
            imageVector = if (lastCopiedId == "__ALL__") Icons.Default.Check else AppIcons.ContentCopy,
            contentDescription = stringResource(R.string.admin_copy_open_keys),
            modifier = Modifier.size(14.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text("${openKeys.size}", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      listOf("All", "Open", "Full", "Disabled").forEachIndexed { idx, label ->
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
            keyDoc.isSlotsExhausted -> SignalAmber
            else -> NeonEmerald
          }
          val statusText = when {
            !keyDoc.active -> "OFF"
            keyDoc.isSlotsExhausted -> "FULL"
            else -> "${keyDoc.effectiveDays}D"
          }
          val quotaLabel = "${keyDoc.effectiveUsedCount}/${keyDoc.effectiveMaxUsers} Users · ${keyDoc.effectiveDays}D"

          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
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
                        copyAdminText(context, "VIP Key", keyDoc.id)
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
                    append(quotaLabel)
                    if (keyDoc.note.isNotBlank()) {
                      append(" · ")
                      append(keyDoc.note)
                    } else if (keyDoc.usedByDeviceName.isNotBlank()) {
                      append(" · ")
                      append(keyDoc.usedByDeviceName)
                    }
                  }
                  Text(
                    text = sub,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }

                IconButton(
                  onClick = {
                    copyAdminText(context, "VIP Key", keyDoc.id)
                    lastCopiedId = keyDoc.id
                  },
                  modifier = Modifier.size(34.dp),
                ) {
                  Icon(
                    imageVector = if (lastCopiedId == keyDoc.id) Icons.Default.Check else AppIcons.ContentCopy,
                    contentDescription = stringResource(R.string.cd_copy_link),
                    tint = if (lastCopiedId == keyDoc.id) NeonEmerald else ElectricCyan,
                    modifier = Modifier.size(16.dp),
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
                    imageVector = AppIcons.DeleteOutline,
                    contentDescription = "Delete key",
                    tint = SignalCrimson,
                    modifier = Modifier.size(17.dp),
                  )
                }
              }

              Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 4.dp),
              ) {
                Surface(
                  onClick = { onExtendKeyDays(keyDoc.id, 1) },
                  shape = RoundedCornerShape(999.dp),
                  color = ElectricCyan.copy(alpha = 0.12f),
                  border = BorderStroke(0.8.dp, ElectricCyan.copy(alpha = 0.45f)),
                ) {
                  Text(
                    text = "+1D",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                    color = ElectricCyan,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                  )
                }
                Surface(
                  onClick = { onExtendKeyDays(keyDoc.id, 7) },
                  shape = RoundedCornerShape(999.dp),
                  color = RoyalGold.copy(alpha = 0.14f),
                  border = BorderStroke(0.8.dp, RoyalGold.copy(alpha = 0.5f)),
                ) {
                  Text(
                    text = "+7D",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                    color = RoyalGold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                  )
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
internal fun AdminLiveDevicesTab(
  liveUserCount: Int,
  myDeviceId: String,
  onlineDevices: List<DevicePresenceRecord>,
  blockedDevices: List<BlockedDeviceRecord>,
  serverClockOffsetMs: Long,
  onReconcileLiveCount: () -> Unit,
  onRevokeDeviceVip: (String, String) -> Unit,
  onBlockDevice: (String, String, String) -> Unit,
  onUnblockDevice: (String, String) -> Unit,
) {
  var subTab by remember { mutableIntStateOf(0) }
  var deviceSearch by remember { mutableStateOf("") }
  var deviceFilter by remember { mutableIntStateOf(0) }
  var pendingBlockTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
  var blockReasonInput by remember { mutableStateOf("Blocked by Admin") }
  val blockedIds = remember(blockedDevices) { blockedDevices.map { it.deviceId }.toSet() }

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
      title = { Text(stringResource(R.string.admin_block_reason_title), color = SignalCrimson) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(targetName, style = MaterialTheme.typography.labelMedium, color = RoyalGold)
          OutlinedTextField(
            value = blockReasonInput,
            onValueChange = { blockReasonInput = it.take(200) },
            singleLine = true,
            placeholder = { Text(stringResource(R.string.admin_block_reason_hint), fontSize = 11.5.sp) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onBlockDevice(targetId, targetName, blockReasonInput)
            pendingBlockTarget = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = SignalCrimson, contentColor = Color.White),
        ) {
          Text(stringResource(R.string.admin_block_confirm))
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingBlockTarget = null }) {
          Text(stringResource(R.string.vip_close_button))
        }
      },
    )
  }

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
      OutlinedTextField(
        value = deviceSearch,
        onValueChange = { deviceSearch = it },
        singleLine = true,
        placeholder = { Text("Filter devices by name or ID…", fontSize = 11.sp) },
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
            Text(
              text = label,
              style = MaterialTheme.typography.labelSmall,
              color = if (sel) RoyalGold else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            )
          }
        }
      }

      if (filteredOnline.isEmpty()) {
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
            .heightIn(max = 260.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(items = filteredOnline, key = { it.id }) { presence ->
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
                    imageVector = AppIcons.PhoneAndroid,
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
                      text = "${presence.sessionState} · ${seenAgoSec}s ago · ${presence.deviceId.take(8).uppercase()}",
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
                        imageVector = AppIcons.VerifiedUser,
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
                          blockReasonInput = "Blocked by Admin"
                          pendingBlockTarget = presence.deviceId to labelName
                        }
                      },
                      modifier = Modifier.size(34.dp),
                    ) {
                      Icon(
                        imageVector = if (isAlreadyBlocked) Icons.Default.CheckCircle else AppIcons.Block,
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
            .heightIn(max = 320.dp),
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
