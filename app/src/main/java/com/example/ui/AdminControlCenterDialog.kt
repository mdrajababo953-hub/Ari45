package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.example.firebase.VipFreePostRecord
import com.example.firebase.VipKeyRecord
import com.example.ui.theme.CyberViolet
import com.example.ui.theme.DeepGoldSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ImperialGoldBright
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.OnRoyalGold
import com.example.ui.theme.RoyalGold

@Composable
internal fun AdminControlCenterDialog(
  vipState: VipAccessState,
  liveUserCount: Int,
  adminKeys: List<VipKeyRecord>,
  adminOnlineDevices: List<DevicePresenceRecord>,
  adminBlockedDevices: List<BlockedDeviceRecord>,
  globalConfig: GlobalAppConfigRecord,
  vipFreePost: VipFreePostRecord,
  adminNotice: String?,
  isPasswordChanging: Boolean,
  passwordChangeError: String?,
  passwordChangeSuccess: String?,
  rgbSweepBrush: Brush,
  onClearPasswordMessages: () -> Unit,
  onChangeOnlinePassword: (currentPassword: String, newPassword: String, confirmPassword: String) -> Unit,
  onSignOutAdmin: () -> Unit,
  onRefreshKeys: () -> Unit,
  onCreateKey: (customKey: String, durationDays: Int, maxUsers: Int, note: String) -> Unit,
  onBulkCreateKeys: (count: Int, durationDays: Int, maxUsers: Int, note: String) -> Unit,
  onToggleKey: (keyId: String, active: Boolean) -> Unit,
  onExtendKeyDays: (keyId: String, extraDays: Int) -> Unit,
  onDeleteKey: (keyId: String) -> Unit,
  onPublishVipFreePost: (enabled: Boolean, title: String, content: String, linkUrl: String) -> Unit,
  onRevokeDeviceVip: (deviceId: String, deviceName: String) -> Unit,
  onBlockDevice: (deviceId: String, deviceName: String, reason: String) -> Unit,
  onUnblockDevice: (deviceId: String, deviceName: String) -> Unit,
  onReconcileLiveCount: () -> Unit,
  onUpdateGlobalConfig: (
    maintenanceMode: Boolean,
    vipOnlyLaunch: Boolean,
    terminalInputLocked: Boolean,
    announcement: String,
    forceUpdateUrl: String,
  ) -> Unit,
  onDismiss: () -> Unit,
) {
  var selectedTab by remember { mutableIntStateOf(0) }
  val tabs = listOf(
    stringResource(R.string.admin_tab_dashboard),
    stringResource(R.string.admin_tab_keys),
    "Devices ($liveUserCount)",
    stringResource(R.string.admin_tab_post),
    stringResource(R.string.admin_tab_security),
  )

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(2.dp, rgbSweepBrush),
      tonalElevation = 16.dp,
      shadowElevation = 28.dp,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 14.dp)
        .widthIn(max = 560.dp)
        .heightIn(max = 740.dp)
        .testTag("admin_control_dialog"),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .background(
            Brush.verticalGradient(
              colors = listOf(
                CyberViolet.copy(alpha = 0.22f),
                DeepGoldSurface.copy(alpha = 0.42f),
                Color.Transparent,
              ),
            ),
          )
          .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          color = DeepGoldSurface.copy(alpha = 0.72f),
          shape = RoundedCornerShape(16.dp),
          border = BorderStroke(1.2.dp, RoyalGold.copy(alpha = 0.5f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier.weight(1f),
            ) {
              Surface(
                color = RoyalGold.copy(alpha = 0.18f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.7f)),
              ) {
                Icon(
                  imageVector = AppIcons.AdminPanelSettings,
                  contentDescription = stringResource(R.string.cd_admin_panel),
                  tint = ImperialGoldBright,
                  modifier = Modifier
                    .padding(7.dp)
                    .size(20.dp),
                )
              }
              Column {
                Text(
                  text = "ADMIN CONTROL CENTER",
                  style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                  ),
                  color = ImperialGoldBright,
                )
                if (vipState.adminEmail.isNotBlank()) {
                  Text(
                    text = vipState.adminEmail,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              IconButton(
                onClick = onRefreshKeys,
                modifier = Modifier
                  .size(40.dp)
                  .testTag("admin_refresh_button"),
              ) {
                Icon(
                  imageVector = Icons.Default.Refresh,
                  contentDescription = "Refresh",
                  tint = ElectricCyan,
                  modifier = Modifier.size(18.dp),
                )
              }
              Surface(
                color = NeonEmerald.copy(alpha = 0.16f),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, NeonEmerald.copy(alpha = 0.55f)),
              ) {
                Text(
                  text = "VAULT LIVE",
                  style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                  ),
                  color = NeonEmerald,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
              }
            }
          }
        }

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .border(1.2.dp, RoyalGold.copy(alpha = 0.42f), RoundedCornerShape(999.dp))
            .padding(4.dp),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          tabs.forEachIndexed { idx, title ->
            val selected = idx == selectedTab
            Surface(
              onClick = { selectedTab = idx },
              shape = RoundedCornerShape(999.dp),
              color = if (selected) RoyalGold else Color.Transparent,
              border = if (selected) BorderStroke(1.dp, ImperialGoldBright) else null,
              modifier = Modifier
                .height(36.dp)
                .testTag("admin_tab_$idx"),
            ) {
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 12.dp),
              ) {
                Text(
                  text = title,
                  style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.5.sp,
                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                  ),
                  color = if (selected) OnRoyalGold else MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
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

        Box(modifier = Modifier.weight(1f, fill = false)) {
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
              onExtendKeyDays = onExtendKeyDays,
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
            3 -> AdminFreePostTab(
              currentPost = vipFreePost,
              onPublishPost = onPublishVipFreePost,
            )
            4 -> AdminSecurityTab(
              vipState = vipState,
              isPasswordChanging = isPasswordChanging,
              passwordChangeError = passwordChangeError,
              passwordChangeSuccess = passwordChangeSuccess,
              onClearPasswordMessages = onClearPasswordMessages,
              onChangeOnlinePassword = onChangeOnlinePassword,
              onSignOutAdmin = onSignOutAdmin,
            )
          }
        }

        TextButton(
          onClick = onDismiss,
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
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
