package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.firebase.GlobalAppConfigRecord
import com.example.firebase.VipFreePostRecord
import com.example.firebase.VipKeyRecord
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.OnRoyalGold
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCrimson

internal fun copyAdminText(context: Context, label: String, text: String) {
  val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
  cm?.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
internal fun AdminOverviewTab(
  liveUserCount: Int,
  adminKeys: List<VipKeyRecord>,
  blockedCount: Int,
  globalConfig: GlobalAppConfigRecord,
  onUpdateGlobalConfig: (
    maintenanceMode: Boolean,
    vipOnlyLaunch: Boolean,
    terminalInputLocked: Boolean,
    announcement: String,
    forceUpdateUrl: String,
  ) -> Unit,
) {
  val openCount = adminKeys.count { it.active && !it.isSlotsExhausted }
  val totalRedemptions = adminKeys.sumOf { it.effectiveUsedCount }

  var maintenance by remember(globalConfig.maintenanceMode) { mutableStateOf(globalConfig.maintenanceMode) }
  var vipOnly by remember(globalConfig.vipOnlyLaunch) { mutableStateOf(globalConfig.vipOnlyLaunch) }
  var inputLocked by remember(globalConfig.terminalInputLocked) { mutableStateOf(globalConfig.terminalInputLocked) }
  var announcement by remember(globalConfig.announcement) { mutableStateOf(globalConfig.announcement) }
  var forceUpdateUrl by remember(globalConfig.forceUpdateUrl) { mutableStateOf(globalConfig.forceUpdateUrl) }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(max = 450.dp)
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(9.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
      MetricMiniCard("Online", liveUserCount.toString(), NeonEmerald, Modifier.weight(1f))
      MetricMiniCard("Open Keys", openCount.toString(), ElectricCyan, Modifier.weight(1f))
      MetricMiniCard("Uses", totalRedemptions.toString(), RoyalGold, Modifier.weight(1f))
      MetricMiniCard("Blocked", blockedCount.toString(), SignalCrimson, Modifier.weight(1f))
    }

    Surface(
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
      shape = RoundedCornerShape(16.dp),
      border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.42f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = AppIcons.Campaign,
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

        ControlSwitchRow(
          title = "Maintenance Mode",
          subtitle = "Pause launches for non-admin users",
          checked = maintenance,
          onCheckedChange = { maintenance = it },
          activeTrack = SignalCrimson,
          activeThumb = Color.White,
        )

        ControlSwitchRow(
          title = "VIP-Only Gate",
          subtitle = "Require active VIP pass to start",
          checked = vipOnly,
          onCheckedChange = { vipOnly = it },
          activeTrack = RoyalGold,
          activeThumb = OnRoyalGold,
        )

        ControlSwitchRow(
          title = stringResource(R.string.admin_input_lock_title),
          subtitle = stringResource(R.string.admin_input_lock_subtitle),
          checked = inputLocked,
          onCheckedChange = { inputLocked = it },
          activeTrack = SignalAmber,
          activeThumb = Color(0xFF1F1200),
        )

        OutlinedTextField(
          value = announcement,
          onValueChange = { announcement = it.take(300) },
          singleLine = true,
          label = { Text("Live Announcement Banner", fontSize = 11.5.sp) },
          placeholder = { Text("Optional notice shown to all users…", fontSize = 11.5.sp) },
          textStyle = TextStyle(fontSize = 12.sp),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
          value = forceUpdateUrl,
          onValueChange = { forceUpdateUrl = it.take(500) },
          singleLine = true,
          label = { Text(stringResource(R.string.admin_force_update_label), fontSize = 11.5.sp) },
          placeholder = { Text(stringResource(R.string.admin_force_update_hint), fontSize = 11.5.sp) },
          leadingIcon = {
            Icon(
              imageVector = AppIcons.RocketLaunch,
              contentDescription = null,
              tint = ElectricCyan,
              modifier = Modifier.size(16.dp),
            )
          },
          textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 12.sp),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_force_update_input"),
        )

        Button(
          onClick = {
            onUpdateGlobalConfig(
              maintenance,
              vipOnly,
              inputLocked,
              announcement,
              forceUpdateUrl,
            )
          },
          shape = RoundedCornerShape(999.dp),
          colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = OnRoyalGold),
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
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
private fun ControlSwitchRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  activeTrack: Color,
  activeThumb: Color,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
      Text(subtitle, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(checkedThumbColor = activeThumb, checkedTrackColor = activeTrack),
    )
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
    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(vertical = 8.dp, horizontal = 5.dp),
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
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
    }
  }
}

@Composable
internal fun AdminFreePostTab(
  currentPost: VipFreePostRecord,
  onPublishPost: (enabled: Boolean, title: String, content: String, linkUrl: String) -> Unit,
) {
  var enabled by remember(currentPost.enabled) { mutableStateOf(currentPost.enabled) }
  var title by remember(currentPost.title) { mutableStateOf(currentPost.title.ifBlank { "vip key free" }) }
  var content by remember(currentPost.content) { mutableStateOf(currentPost.content) }
  var linkUrl by remember(currentPost.linkUrl) { mutableStateOf(currentPost.linkUrl) }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(max = 450.dp)
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(9.dp),
  ) {
    Surface(
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
      shape = RoundedCornerShape(16.dp),
      border = BorderStroke(1.dp, NeonEmerald.copy(alpha = 0.4f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.admin_post_enable_toggle),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = NeonEmerald,
            modifier = Modifier.weight(1f),
          )
          Switch(
            checked = enabled,
            onCheckedChange = { enabled = it },
            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF041410), checkedTrackColor = NeonEmerald),
          )
        }

        OutlinedTextField(
          value = title,
          onValueChange = { title = it.take(100) },
          singleLine = true,
          label = { Text(stringResource(R.string.admin_post_title_label), fontSize = 11.5.sp) },
          textStyle = TextStyle(fontSize = 12.5.sp),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_post_title_input"),
        )

        OutlinedTextField(
          value = content,
          onValueChange = { content = it.take(1000) },
          minLines = 2,
          maxLines = 4,
          label = { Text(stringResource(R.string.admin_post_content_label), fontSize = 11.5.sp) },
          placeholder = { Text(stringResource(R.string.admin_post_content_hint), fontSize = 11.sp) },
          leadingIcon = {
            Icon(imageVector = AppIcons.Key, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(18.dp))
          },
          textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 12.sp),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_post_content_input"),
        )

        OutlinedTextField(
          value = linkUrl,
          onValueChange = { linkUrl = it.take(500) },
          singleLine = true,
          label = { Text(stringResource(R.string.admin_post_link_label), fontSize = 11.5.sp) },
          placeholder = { Text(stringResource(R.string.admin_post_link_hint), fontSize = 11.5.sp) },
          leadingIcon = {
            Icon(imageVector = AppIcons.Link, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
          },
          textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 12.sp),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_post_link_input"),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = {
              onPublishPost(
                true,
                title.trim().ifBlank { "vip key free" },
                content.trim(),
                linkUrl.trim(),
              )
            },
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = NeonEmerald,
              contentColor = Color(0xFF041410),
            ),
            modifier = Modifier
              .weight(1.2f)
              .height(48.dp)
              .testTag("admin_post_publish_button"),
          ) {
            Text(
              text = stringResource(R.string.admin_post_publish_button),
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
            )
          }

          OutlinedButton(
            onClick = {
              enabled = false
              onPublishPost(false, title.trim(), content.trim(), linkUrl.trim())
            },
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, SignalCrimson),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = SignalCrimson),
            modifier = Modifier
              .weight(0.9f)
              .height(48.dp)
              .testTag("admin_post_hide_button"),
          ) {
            Icon(imageVector = AppIcons.VisibilityOff, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = stringResource(R.string.admin_post_hide_button),
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              maxLines = 1,
            )
          }
        }
      }
    }

    val previewPost = VipFreePostRecord(
      enabled = enabled && (content.isNotBlank() || linkUrl.isNotBlank()),
      title = title.ifBlank { "vip key free" },
      content = content,
      linkUrl = linkUrl,
    )
    if (previewPost.hasVisiblePost) {
      VipFreePostBannerCard(
        post = previewPost,
        copied = false,
        onCopyContent = {},
        onGooClick = {},
      )
    }
  }
}
