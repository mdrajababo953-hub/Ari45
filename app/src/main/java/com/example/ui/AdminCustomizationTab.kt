package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.firebase.GlobalAppConfigRecord
import com.example.ui.theme.CyberViolet
import com.example.ui.theme.DeepGoldSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ImperialGoldBright
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.OnRoyalGold
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCrimson

@Composable
internal fun AdminCustomizationTab(
  globalConfig: GlobalAppConfigRecord,
  onSaveConfig: (GlobalAppConfigRecord) -> Unit,
  onResetDefaults: () -> Unit,
) {
  var appTitleOverride by remember(globalConfig.appTitleOverride) {
    mutableStateOf(globalConfig.appTitleOverride)
  }
  var appSubtitleOverride by remember(globalConfig.appSubtitleOverride) {
    mutableStateOf(globalConfig.appSubtitleOverride)
  }
  var compactHeaderMode by remember(globalConfig.compactHeaderMode) {
    mutableStateOf(globalConfig.compactHeaderMode)
  }
  var showLiveCounter by remember(globalConfig.showLiveCounter) {
    mutableStateOf(globalConfig.showLiveCounter)
  }
  var terminalFontSizeSp by remember(globalConfig.terminalFontSizeSp) {
    mutableIntStateOf(globalConfig.terminalFontSizeSp.coerceIn(8, 16))
  }
  var maxTerminalLines by remember(globalConfig.maxTerminalLines) {
    mutableIntStateOf(globalConfig.maxTerminalLines.coerceIn(100, 2000))
  }
  var lightingMode by remember(globalConfig.lightingMode) {
    mutableStateOf(globalConfig.lightingMode.ifBlank { "STANDARD" })
  }
  var autoScrollTerminal by remember(globalConfig.autoScrollTerminal) {
    mutableStateOf(globalConfig.autoScrollTerminal)
  }
  var autoClearOnRestart by remember(globalConfig.autoClearOnRestart) {
    mutableStateOf(globalConfig.autoClearOnRestart)
  }
  var allowFloatingWindow by remember(globalConfig.allowFloatingWindow) {
    mutableStateOf(globalConfig.allowFloatingWindow)
  }
  var showQuickMacros by remember(globalConfig.showQuickMacros) {
    mutableStateOf(globalConfig.showQuickMacros)
  }
  var showDeleteAccountBtn by remember(globalConfig.showDeleteAccountBtn) {
    mutableStateOf(globalConfig.showDeleteAccountBtn)
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // 1. Branding & Header Studio
    StudioSectionCard(
      title = "Branding & Header Customizer",
      icon = AppIcons.Palette,
      accent = RoyalGold,
    ) {
      OutlinedTextField(
        value = appTitleOverride,
        onValueChange = { appTitleOverride = it.take(40) },
        singleLine = true,
        label = { Text("Custom Header Title (max 40 chars)", fontSize = 11.5.sp) },
        placeholder = { Text("ARIYAN GLORY PRO", fontSize = 11.5.sp) },
        textStyle = TextStyle(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("studio_title_input"),
      )

      OutlinedTextField(
        value = appSubtitleOverride,
        onValueChange = { appSubtitleOverride = it.take(60) },
        singleLine = true,
        label = { Text("Custom Header Subtitle (max 60 chars)", fontSize = 11.5.sp) },
        placeholder = { Text("Optional status tagline under title…", fontSize = 11.5.sp) },
        textStyle = TextStyle(fontSize = 12.sp),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("studio_subtitle_input"),
      )

      StudioSwitchRow(
        title = "Compact Header Mode",
        subtitle = "Slim down top header padding & badge density",
        checked = compactHeaderMode,
        onCheckedChange = { compactHeaderMode = it },
        activeTrack = ElectricCyan,
        activeThumb = Color(0xFF041418),
      )

      StudioSwitchRow(
        title = "Show Live Users Counter",
        subtitle = "Display live online user count pill in header",
        checked = showLiveCounter,
        onCheckedChange = { showLiveCounter = it },
        activeTrack = NeonEmerald,
        activeThumb = Color(0xFF041410),
      )

      // Live Preview Pill
      Surface(
        color = DeepGoldSurface.copy(alpha = 0.65f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = if (compactHeaderMode) 6.dp else 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = appTitleOverride.trim().ifBlank { "ARIYAN GLORY PRO" },
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
              color = ImperialGoldBright,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (appSubtitleOverride.isNotBlank()) {
              Text(
                text = appSubtitleOverride.trim(),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = ElectricCyan,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          if (showLiveCounter) {
            Surface(
              color = NeonEmerald.copy(alpha = 0.16f),
              shape = RoundedCornerShape(999.dp),
              border = BorderStroke(0.8.dp, NeonEmerald.copy(alpha = 0.55f)),
            ) {
              Text(
                text = "PREVIEW · LIVE",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                color = NeonEmerald,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              )
            }
          }
        }
      }
    }

    // 2. Terminal & Engine Customizer
    StudioSectionCard(
      title = "Terminal & Engine Customizer",
      icon = AppIcons.Tune,
      accent = ElectricCyan,
    ) {
      Text(
        text = "Console Font Size (${terminalFontSizeSp}sp)",
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        color = ElectricCyan,
      )
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        listOf(8, 9, 10, 11, 12, 14, 16).forEach { spVal ->
          val selected = terminalFontSizeSp == spVal
          ChipSelector(
            label = "${spVal}sp",
            selected = selected,
            accent = ElectricCyan,
            selectedText = Color(0xFF041418),
            onClick = { terminalFontSizeSp = spVal },
          )
        }
      }

      Text(
        text = "Max Scrollback Buffer ($maxTerminalLines lines)",
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        color = RoyalGold,
      )
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        listOf(250, 450, 1000, 2000).forEach { linesVal ->
          val selected = maxTerminalLines == linesVal
          ChipSelector(
            label = "$linesVal",
            selected = selected,
            accent = RoyalGold,
            selectedText = OnRoyalGold,
            onClick = { maxTerminalLines = linesVal },
          )
        }
      }

      Text(
        text = "RGB & VIP Lighting Intensity ($lightingMode)",
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        color = CyberViolet,
      )
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        listOf("OFF", "SUBTLE", "STANDARD", "TURBO").forEach { mode ->
          val selected = lightingMode.equals(mode, ignoreCase = true)
          val chipAccent = when (mode) {
            "TURBO" -> NeonEmerald
            "STANDARD" -> RoyalGold
            "SUBTLE" -> ElectricCyan
            else -> SignalAmber
          }
          ChipSelector(
            label = mode,
            selected = selected,
            accent = chipAccent,
            selectedText = Color(0xFF050912),
            onClick = { lightingMode = mode },
          )
        }
      }

      // Live Terminal Font Preview
      Surface(
        color = Color(0xFF070A12),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = "$ python main.py --mode=${lightingMode.lowercase()} # ${terminalFontSizeSp}sp / $maxTerminalLines lines",
          fontFamily = JetBrainsMonoFamily,
          fontSize = terminalFontSizeSp.coerceIn(8, 16).sp,
          lineHeight = (terminalFontSizeSp.coerceIn(8, 16) + 4).sp,
          color = NeonEmerald,
          modifier = Modifier.padding(10.dp),
        )
      }

      StudioSwitchRow(
        title = "Auto-Scroll Terminal Output",
        subtitle = "Automatically follow newest console log lines",
        checked = autoScrollTerminal,
        onCheckedChange = { autoScrollTerminal = it },
        activeTrack = NeonEmerald,
        activeThumb = Color(0xFF041410),
      )

      StudioSwitchRow(
        title = "Auto-Clear Log on Restart",
        subtitle = "Wipe previous session output when restarting Python",
        checked = autoClearOnRestart,
        onCheckedChange = { autoClearOnRestart = it },
        activeTrack = SignalAmber,
        activeThumb = Color(0xFF1F1200),
      )
    }

    // 3. Workspace & Feature Visibility
    StudioSectionCard(
      title = "Workspace & Feature Toggles",
      icon = AppIcons.Bolt,
      accent = NeonEmerald,
    ) {
      StudioSwitchRow(
        title = "Allow Floating PiP Window",
        subtitle = "Enable floating terminal launcher & overlay toggle for users",
        checked = allowFloatingWindow,
        onCheckedChange = { allowFloatingWindow = it },
        activeTrack = NeonEmerald,
        activeThumb = Color(0xFF041410),
      )

      StudioSwitchRow(
        title = "Show VIP Quick Macros",
        subtitle = "Display quick input macro pills in VIP command deck",
        checked = showQuickMacros,
        onCheckedChange = { showQuickMacros = it },
        activeTrack = RoyalGold,
        activeThumb = OnRoyalGold,
      )

      StudioSwitchRow(
        title = "Show Account Reset Button",
        subtitle = "Expose accounts-wipe button in terminal top bar",
        checked = showDeleteAccountBtn,
        onCheckedChange = { showDeleteAccountBtn = it },
        activeTrack = SignalCrimson,
        activeThumb = Color.White,
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Button(
        onClick = {
          onSaveConfig(
            globalConfig.copy(
              appTitleOverride = appTitleOverride.trim().take(40),
              appSubtitleOverride = appSubtitleOverride.trim().take(60),
              compactHeaderMode = compactHeaderMode,
              showLiveCounter = showLiveCounter,
              terminalFontSizeSp = terminalFontSizeSp.coerceIn(8, 16),
              maxTerminalLines = maxTerminalLines.coerceIn(100, 2000),
              lightingMode = lightingMode,
              autoScrollTerminal = autoScrollTerminal,
              autoClearOnRestart = autoClearOnRestart,
              allowFloatingWindow = allowFloatingWindow,
              showQuickMacros = showQuickMacros,
              showDeleteAccountBtn = showDeleteAccountBtn,
            ),
          )
        },
        shape = RoundedCornerShape(999.dp),
        colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = OnRoyalGold),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = Modifier
          .weight(1.3f)
          .height(48.dp)
          .testTag("studio_apply_button"),
      ) {
        Icon(imageVector = AppIcons.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = "Apply Customization",
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
          maxLines = 1,
        )
      }

      OutlinedButton(
        onClick = onResetDefaults,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, SignalAmber),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = SignalAmber),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
        modifier = Modifier
          .weight(0.9f)
          .height(48.dp)
          .testTag("studio_reset_button"),
      ) {
        Icon(imageVector = AppIcons.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(
          text = "Reset Defaults",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
          maxLines = 1,
        )
      }
    }

    Spacer(modifier = Modifier.height(16.dp))
  }
}

@Composable
private fun StudioSectionCard(
  title: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  accent: Color,
  content: @Composable () -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLowest,
    shape = RoundedCornerShape(16.dp),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
      ) {
        Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(17.dp))
        Text(
          text = title,
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
          color = accent,
        )
      }
      content()
    }
  }
}

@Composable
private fun StudioSwitchRow(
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
    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
      Text(title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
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
private fun ChipSelector(
  label: String,
  selected: Boolean,
  accent: Color,
  selectedText: Color,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(999.dp),
    color = if (selected) accent else MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, if (selected) accent else accent.copy(alpha = 0.35f)),
    modifier = Modifier.height(34.dp),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = if (selected) selectedText else accent,
      )
    }
  }
}
