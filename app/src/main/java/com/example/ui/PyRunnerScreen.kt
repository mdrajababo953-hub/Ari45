package com.example.ui

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.firebase.VipAndPresenceRepository
import com.example.python.IntegrityGuard
import com.example.python.RunnerStatus
import com.example.python.TerminalLine
import com.example.ui.theme.CyberViolet
import com.example.ui.theme.DeepGoldSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ImperialGoldBright
import com.example.ui.theme.ImperialObsidian
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.NeonMagenta
import com.example.ui.theme.OnRoyalGold
import com.example.ui.theme.RoyalAmber
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCrimson
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

@Composable
fun PyRunnerScreen() {
  val context = LocalContext.current
  val application = context.applicationContext as Application
  val activity = remember(context) { context.findActivity() }
  val credentialManager = remember(activity, context) { CredentialManager.create(activity ?: context) }
  val viewModel: PyRunnerViewModel = viewModel(
    factory = viewModelFactory {
      initializer {
        val dbId = application.getString(R.string.firestore_database_id)
        val firestore = FirebaseFirestore.getInstance(dbId)
        PyRunnerViewModel(
          app = application,
          repo = VipAndPresenceRepository(db = firestore),
        )
      }
    },
  )

  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)

  LaunchedEffect(Unit) {
    val act = context.findActivity()
    IntegrityGuard.verifyOrExit(context, act)
    kotlinx.coroutines.delay(650L)
    IntegrityGuard.verifyOrExit(context, act)
  }

  val overlaySettingsLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
      viewModel.refreshOverlayPermission()
      if (Settings.canDrawOverlays(context)) {
        viewModel.toggleFloatingOverlay()
      }
    }

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
      viewModel.startSession()
    }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> {
          IntegrityGuard.verifyOrExit(context, context.findActivity())
          viewModel.refreshOverlayPermission()
          viewModel.checkPendingGoogleLogin()
        }
        Lifecycle.Event.ON_STOP -> viewModel.onAppMovedToBackground()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  val startWithPermissions: () -> Unit = {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val granted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS,
      ) == PackageManager.PERMISSION_GRANTED
      if (granted) {
        viewModel.startSession()
      } else {
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    } else {
      viewModel.startSession()
    }
  }

  val onFloatingButtonClick: () -> Unit = {
    if (Settings.canDrawOverlays(context)) {
      viewModel.toggleFloatingOverlay()
    } else {
      val intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}"),
      )
      overlaySettingsLauncher.launch(intent)
    }
  }

  val infiniteTransition = rememberInfiniteTransition(label = "cyberLighting")
  val glowPhase by infiniteTransition.animateFloat(
    initialValue = 0f,
    targetValue = 1200f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 5200, easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "glowPhase",
  )

  val orbBreath by infiniteTransition.animateFloat(
    initialValue = 0.08f,
    targetValue = 0.18f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 3200, easing = LinearEasing),
      repeatMode = RepeatMode.Reverse,
    ),
    label = "orbBreath",
  )

  val isVip = state.vipState.vipActive

  val neonEdgeBrush = Brush.linearGradient(
    colors = if (isVip) {
      listOf(RoyalGold, ImperialGoldBright, RoyalAmber, NeonEmerald, RoyalGold)
    } else {
      listOf(ElectricCyan, NeonEmerald, CyberViolet, NeonMagenta, ElectricCyan)
    },
    start = Offset(glowPhase, 0f),
    end = Offset(glowPhase + 620f, 620f),
  )

  val rgbSweepBrush = remember {
    Brush.sweepGradient(
      colors = listOf(
        SignalCrimson,
        SignalAmber,
        NeonEmerald,
        ElectricCyan,
        CyberViolet,
        NeonMagenta,
        SignalCrimson,
      ),
    )
  }

  val rgbAngle by infiniteTransition.animateFloat(
    initialValue = 0f,
    targetValue = 360f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 3200, easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "vipRgbAngle",
  )

  var showVipDialog by remember { mutableStateOf(false) }

  state.updateTelegramUrl?.let { updateUrl ->
    PremiumUpdateDialog(
      updateUrl = updateUrl,
      neonEdgeBrush = neonEdgeBrush,
      onOpenLink = {
        try {
          val intent = Intent(Intent.ACTION_VIEW, Uri.parse(updateUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
          context.startActivity(intent)
        } catch (_: Exception) {
        }
      },
      onDismiss = viewModel::dismissUpdatePrompt,
    )
  }

  if (showVipDialog) {
    VipAccessDialog(
      vipState = state.vipState,
      vipErrorMessage = state.vipErrorMessage,
      rgbSweepBrush = rgbSweepBrush,
      rgbAngle = rgbAngle,
      onClearError = viewModel::clearVipError,
      onActivateKey = viewModel::activateVipKey,
      onDismiss = {
        viewModel.clearVipError()
        showVipDialog = false
      },
    )
  }

  if (state.showAdminDialog && state.vipState.isAdmin) {
    AdminControlCenterDialog(
      isUnlocked = state.isAdminPanelUnlocked,
      vipState = state.vipState,
      unlockError = state.adminUnlockError,
      lockoutSeconds = state.adminLockoutSeconds,
      liveUserCount = state.liveUserCount,
      adminKeys = state.adminKeys,
      adminOnlineDevices = state.adminOnlineDevices,
      adminBlockedDevices = state.adminBlockedDevices,
      globalConfig = state.globalConfig,
      adminNotice = state.adminNotice,
      rgbSweepBrush = rgbSweepBrush,
      rgbAngle = rgbAngle,
      onClearUnlockError = viewModel::clearAdminUnlockError,
      onUnlock = viewModel::unlockAdminPanel,
      onLockPanel = viewModel::lockAdminPanel,
      onSignOutAdmin = { viewModel.signOutAdmin(credentialManager) },
      onCreateKey = viewModel::adminCreateKey,
      onBulkCreateKeys = viewModel::adminBulkCreateKeys,
      onToggleKey = viewModel::adminToggleKey,
      onDeleteKey = viewModel::adminDeleteKey,
      onRevokeDeviceVip = viewModel::adminRevokeDeviceVip,
      onBlockDevice = viewModel::adminBlockDevice,
      onUnblockDevice = viewModel::adminUnblockDevice,
      onReconcileLiveCount = viewModel::adminReconcileLiveCountNow,
      onUpdateGlobalConfig = viewModel::adminUpdateGlobalConfig,
      onDismiss = viewModel::closeAdminDialog,
    )
  }

  state.nonAdminDeniedEmail?.let { deniedEmail ->
    AlertDialog(
      onDismissRequest = viewModel::dismissNonAdminDialog,
      containerColor = MaterialTheme.colorScheme.surface,
      titleContentColor = SignalCrimson,
      textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
      icon = {
        Icon(
          imageVector = Icons.Default.Block,
          contentDescription = null,
          tint = SignalCrimson,
          modifier = Modifier.size(30.dp),
        )
      },
      title = {
        Text(
          text = stringResource(R.string.non_admin_title),
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = stringResource(R.string.non_admin_message),
            style = MaterialTheme.typography.bodyMedium,
          )
          Surface(
            color = SignalCrimson.copy(alpha = 0.12f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, SignalCrimson.copy(alpha = 0.4f)),
          ) {
            Text(
              text = deniedEmail,
              fontFamily = JetBrainsMonoFamily,
              fontSize = 11.5.sp,
              color = SignalCrimson,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
        }
      },
      confirmButton = {
        Button(
          onClick = viewModel::dismissNonAdminDialog,
          colors = ButtonDefaults.buttonColors(
            containerColor = SignalCrimson,
            contentColor = Color.White,
          ),
        ) {
          Text(stringResource(R.string.non_admin_ok))
        }
      },
    )
  }

  if (state.showAuthCancelledDialog) {
    AlertDialog(
      onDismissRequest = viewModel::dismissAuthCancelledDialog,
      containerColor = MaterialTheme.colorScheme.surface,
      title = {
        Text(
          text = stringResource(R.string.auth_retry_title),
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = ElectricCyan,
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = stringResource(R.string.auth_retry_message),
            style = MaterialTheme.typography.bodyMedium,
          )
          if (!state.authCancelledDiagnostic.isNullOrBlank()) {
            Surface(
              color = MaterialTheme.colorScheme.surfaceContainerLowest,
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            ) {
              Text(
                text = state.authCancelledDiagnostic.orEmpty(),
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
              )
            }
          }
          Button(
            onClick = {
              viewModel.dismissAuthCancelledDialog()
              viewModel.onBrowserAdminLoginClicked(activity ?: context)
            },
            colors = ButtonDefaults.buttonColors(
              containerColor = RoyalGold,
              contentColor = OnRoyalGold,
            ),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(44.dp)
              .testTag("auth_browser_login_button"),
          ) {
            Text(
              text = stringResource(R.string.auth_browser_login_button),
              fontWeight = FontWeight.Bold,
            )
          }
        }
      },
      confirmButton = {
        OutlinedButton(
          onClick = {
            viewModel.dismissAuthCancelledDialog()
            viewModel.onHeaderLoginClicked(activity ?: context, credentialManager)
          },
          border = BorderStroke(1.dp, ElectricCyan),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricCyan),
          modifier = Modifier.testTag("auth_retry_button"),
        ) {
          Text(stringResource(R.string.auth_retry_button))
        }
      },
      dismissButton = {
        TextButton(onClick = viewModel::dismissAuthCancelledDialog) {
          Text(stringResource(R.string.vip_close_button))
        }
      },
    )
  }

  state.adminAuthError?.let { errMsg ->
    AlertDialog(
      onDismissRequest = viewModel::dismissAdminAuthError,
      containerColor = MaterialTheme.colorScheme.surface,
      title = { Text(stringResource(R.string.auth_error_title)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(errMsg, style = MaterialTheme.typography.bodyMedium)
          Button(
            onClick = {
              viewModel.dismissAdminAuthError()
              viewModel.onBrowserAdminLoginClicked(activity ?: context)
            },
            colors = ButtonDefaults.buttonColors(
              containerColor = RoyalGold,
              contentColor = OnRoyalGold,
            ),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(44.dp),
          ) {
            Text(
              text = stringResource(R.string.auth_browser_login_button),
              fontWeight = FontWeight.Bold,
            )
          }
        }
      },
      confirmButton = {
        OutlinedButton(
          onClick = {
            viewModel.dismissAdminAuthError()
            viewModel.onHeaderLoginClicked(activity ?: context, credentialManager)
          },
          border = BorderStroke(1.dp, ElectricCyan),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricCyan),
        ) {
          Text(stringResource(R.string.auth_retry_button))
        }
      },
      dismissButton = {
        TextButton(onClick = viewModel::dismissAdminAuthError) {
          Text(stringResource(R.string.vip_close_button))
        }
      },
    )
  }

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    containerColor = if (isVip) ImperialObsidian else MaterialTheme.colorScheme.background,
    contentWindowInsets = WindowInsets.safeDrawing,
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize(),
    ) {
      Image(
        painter = painterResource(R.drawable.img_cyber_backdrop_1795872181792),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
          .fillMaxSize()
          .alpha(if (isVip) 0.24f else 0.32f),
      )

      BoxWithConstraints(
        modifier = Modifier
          .fillMaxSize()
          .background(
            Brush.radialGradient(
              colors = if (isVip) {
                listOf(
                  RoyalGold.copy(alpha = orbBreath * 1.15f),
                  RoyalAmber.copy(alpha = orbBreath * 0.7f),
                  Color.Transparent,
                )
              } else {
                listOf(
                  ElectricCyan.copy(alpha = orbBreath),
                  CyberViolet.copy(alpha = orbBreath * 0.65f),
                  Color.Transparent,
                )
              },
              center = Offset(180f, 160f),
              radius = 950f,
            ),
          )
          .background(
            Brush.radialGradient(
              colors = if (isVip) {
                listOf(
                  NeonEmerald.copy(alpha = orbBreath * 0.55f),
                  RoyalGold.copy(alpha = orbBreath * 0.45f),
                  Color.Transparent,
                )
              } else {
                listOf(
                  NeonEmerald.copy(alpha = orbBreath * 0.7f),
                  NeonMagenta.copy(alpha = orbBreath * 0.4f),
                  Color.Transparent,
                )
              },
              center = Offset(900f, 1600f),
              radius = 1100f,
            ),
          )
          .padding(innerPadding),
      ) {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 760.dp)
            .align(Alignment.TopCenter)
            .padding(horizontal = 10.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          val isDeviceBlocked = state.vipState.isBlocked && !state.vipState.isAdmin
          val isLockedForMaintenance = state.globalConfig.maintenanceMode && !state.vipState.isAdmin
          val launchBlocked = isDeviceBlocked || isLockedForMaintenance
          val requiresVipGate = state.globalConfig.vipOnlyLaunch && !isVip && !state.vipState.isAdmin

          CyberHeaderStrip(
            state = state,
            neonBrush = neonEdgeBrush,
            rgbSweepBrush = rgbSweepBrush,
            rgbAngle = rgbAngle,
            onVipClick = { showVipDialog = true },
            onLoginOrAdminClick = {
              val act = context.findActivity() ?: context
              viewModel.onHeaderLoginClicked(act, credentialManager)
            },
          )

          AnimatedVisibility(visible = state.globalConfig.announcement.isNotBlank()) {
            Surface(
              color = RoyalGold.copy(alpha = 0.14f),
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.45f)),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("global_announcement_banner"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Default.Campaign,
                  contentDescription = null,
                  tint = RoyalGold,
                  modifier = Modifier.size(16.dp),
                )
                Text(
                  text = state.globalConfig.announcement,
                  style = MaterialTheme.typography.labelMedium,
                  color = ImperialGoldBright,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }

          AnimatedVisibility(visible = isDeviceBlocked) {
            Surface(
              color = SignalCrimson.copy(alpha = 0.16f),
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.2.dp, SignalCrimson.copy(alpha = 0.65f)),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("device_blocked_banner"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Default.Block,
                  contentDescription = null,
                  tint = SignalCrimson,
                  modifier = Modifier.size(18.dp),
                )
                Column {
                  Text(
                    text = stringResource(R.string.device_blocked_title),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = SignalCrimson,
                  )
                  Text(
                    text = stringResource(R.string.device_blocked_subtitle),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }

          AnimatedVisibility(visible = isLockedForMaintenance && !isDeviceBlocked) {
            Surface(
              color = SignalCrimson.copy(alpha = 0.14f),
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.dp, SignalCrimson.copy(alpha = 0.5f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Default.WarningAmber,
                  contentDescription = null,
                  tint = SignalCrimson,
                  modifier = Modifier.size(18.dp),
                )
                Column {
                  Text(
                    text = stringResource(R.string.maintenance_title),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = SignalCrimson,
                  )
                  Text(
                    text = stringResource(R.string.maintenance_subtitle),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }

          AnimatedVisibility(visible = isVip) {
            VipUltraCommandDeck(
              remainingSeconds = state.vipState.remainingSeconds,
              activeKey = state.vipState.activeKey,
              isRunningOrInstalling = state.isRunningOrInstalling,
              neonBrush = neonEdgeBrush,
              onQuickInput = viewModel::sendQuickInput,
              onClearConsole = viewModel::clearConsole,
              onFloatClick = onFloatingButtonClick,
            )
          }

          CyberTerminalStage(
            lines = state.terminalLines,
            status = state.runnerStatus,
            isVip = isVip,
            neonBrush = neonEdgeBrush,
            imeBottomPx = imeBottomPx,
            onDeleteAccounts = viewModel::deleteAccounts,
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth(),
          )

          NeonPillActionRow(
            state = state,
            isVip = isVip,
            launchBlocked = launchBlocked,
            onStart = {
              if (requiresVipGate) {
                showVipDialog = true
              } else {
                startWithPermissions()
              }
            },
            onStop = viewModel::stopSession,
            onRestart = {
              if (requiresVipGate) {
                showVipDialog = true
              } else {
                viewModel.restartSession()
              }
            },
          )

          CyberCommandDock(
            value = state.commandInput,
            isRunningOrInstalling = state.isRunningOrInstalling,
            isVip = isVip,
            neonBrush = neonEdgeBrush,
            onValueChange = viewModel::onCommandInputChange,
            onSend = viewModel::sendCurrentCommand,
          )
        }

        OrbitingRgbFloatLauncher(
          maxWidthPx = constraints.maxWidth,
          maxHeightPx = constraints.maxHeight,
          isOverlayVisible = state.isOverlayVisible,
          hasOverlayPermission = state.hasOverlayPermission,
          onClick = onFloatingButtonClick,
        )
      }
    }
  }
}

@Composable
private fun OrbitingRgbFloatLauncher(
  maxWidthPx: Int,
  maxHeightPx: Int,
  isOverlayVisible: Boolean,
  hasOverlayPermission: Boolean,
  onClick: () -> Unit,
) {
  val density = LocalDensity.current
  val orbSize = 48.dp
  val orbSizePx = with(density) { orbSize.roundToPx() }
  val edgeMarginPx = with(density) { 4.dp.roundToPx() }

  val orbitTransition = rememberInfiniteTransition(label = "inAppRgbOrbit")
  val orbitProgress by orbitTransition.animateFloat(
    initialValue = 0f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 52_000, easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "orbitProgress",
  )
  val rgbAngle by orbitTransition.animateFloat(
    initialValue = 0f,
    targetValue = 360f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 3_400, easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "rgbRingAngle",
  )

  val rgbSweep = remember {
    Brush.sweepGradient(
      colors = listOf(
        Color(0xFFFF006E),
        Color(0xFFFFBE0B),
        Color(0xFF00F5D4),
        Color(0xFF00BBF9),
        Color(0xFF9B5DE5),
        Color(0xFFFF006E),
      ),
    )
  }

  val iconTint = when {
    isOverlayVisible -> NeonEmerald
    hasOverlayPermission -> ElectricCyan
    else -> SignalAmber
  }

  Surface(
    onClick = onClick,
    shape = CircleShape,
    color = Color(0xEE080D1A),
    shadowElevation = 10.dp,
    modifier = Modifier
      .offset {
        val left = edgeMarginPx
        val top = edgeMarginPx
        val right = (maxWidthPx - orbSizePx - edgeMarginPx).coerceAtLeast(left)
        val bottom = (maxHeightPx - orbSizePx - edgeMarginPx).coerceAtLeast(top)
        val wSpan = (right - left).toFloat()
        val hSpan = (bottom - top).toFloat()
        val total = 2f * (wSpan + hSpan)
        if (total <= 0f) {
          IntOffset(left, top)
        } else {
          var d = orbitProgress * total
          when {
            d <= wSpan -> IntOffset((left + d).toInt(), top)
            d <= wSpan + hSpan -> {
              d -= wSpan
              IntOffset(right, (top + d).toInt())
            }
            d <= 2f * wSpan + hSpan -> {
              d -= (wSpan + hSpan)
              IntOffset((right - d).toInt(), bottom)
            }
            else -> {
              d -= (2f * wSpan + hSpan)
              IntOffset(left, (bottom - d).toInt())
            }
          }
        }
      }
      .size(orbSize)
      .drawBehind {
        val radius = (size.minDimension / 2f) - 2.dp.toPx()
        if (radius > 0f) {
          rotate(degrees = rgbAngle, pivot = center) {
            drawCircle(
              brush = rgbSweep,
              radius = radius,
              style = Stroke(width = 6.dp.toPx()),
              alpha = 0.34f,
            )
            drawCircle(
              brush = rgbSweep,
              radius = radius,
              style = Stroke(width = 2.6.dp.toPx()),
            )
          }
        }
      }
      .testTag("floating_toggle_button"),
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
      Icon(
        imageVector = Icons.Default.PictureInPictureAlt,
        contentDescription = stringResource(R.string.cd_floating_toggle),
        tint = iconTint,
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

@Composable
private fun CyberHeaderStrip(
  state: PyRunnerUiState,
  neonBrush: Brush,
  rgbSweepBrush: Brush,
  rgbAngle: Float,
  onVipClick: () -> Unit,
  onLoginOrAdminClick: () -> Unit,
) {
  val isVip = state.vipState.vipActive
  val isAdmin = state.vipState.isAdmin
  val statusColor = when (state.runnerStatus) {
    RunnerStatus.IDLE -> if (isVip) RoyalGold else ElectricCyan
    RunnerStatus.INSTALLING -> SignalAmber
    RunnerStatus.RUNNING -> NeonEmerald
    RunnerStatus.STOPPED -> MaterialTheme.colorScheme.onSurfaceVariant
    RunnerStatus.ERROR -> SignalCrimson
  }

  val statusLabel = when (state.runnerStatus) {
    RunnerStatus.IDLE -> stringResource(R.string.status_idle)
    RunnerStatus.INSTALLING -> stringResource(R.string.status_installing)
    RunnerStatus.RUNNING -> stringResource(R.string.status_running)
    RunnerStatus.STOPPED -> stringResource(R.string.status_stopped)
    RunnerStatus.ERROR -> stringResource(R.string.status_error)
  }

  val pulseTransition = rememberInfiniteTransition(label = "statusPulse")
  val pulseAlpha by pulseTransition.animateFloat(
    initialValue = 1f,
    targetValue = 0.25f,
    animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
    label = "pulseAlpha",
  )
  val dotAlpha = if (state.isRunningOrInstalling) pulseAlpha else 1f

  Surface(
    color = if (isVip) {
      DeepGoldSurface.copy(alpha = 0.88f)
    } else {
      MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
    },
    shape = RoundedCornerShape(14.dp),
    modifier = Modifier
      .fillMaxWidth()
      .border(if (isVip) 1.6.dp else 1.2.dp, neonBrush, RoundedCornerShape(14.dp)),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.weight(1f),
      ) {
        Box(
          modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .border(1.5.dp, if (isVip) RoyalGold else statusColor, CircleShape),
          contentAlignment = Alignment.Center,
        ) {
          Image(
            painter = painterResource(R.drawable.app_icon_fg_1795872182028),
            contentDescription = stringResource(R.string.app_name),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Text(
              text = stringResource(R.string.app_name),
              style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp),
              color = if (isVip) ImperialGoldBright else MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            if (isVip) {
              Surface(
                color = RoyalGold.copy(alpha = 0.22f),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(0.8.dp, RoyalGold.copy(alpha = 0.7f)),
              ) {
                Text(
                  text = stringResource(R.string.vip_pro_header_tag),
                  style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 8.sp,
                    fontWeight = FontWeight.ExtraBold,
                  ),
                  color = RoyalGold,
                  modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                )
              }
            }
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Surface(
              color = NeonEmerald.copy(alpha = 0.14f),
              shape = RoundedCornerShape(999.dp),
              border = BorderStroke(0.8.dp, NeonEmerald.copy(alpha = 0.4f)),
              modifier = Modifier.testTag("live_users_badge"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size(5.dp)
                    .alpha(pulseAlpha)
                    .clip(CircleShape)
                    .background(NeonEmerald),
                )
                Icon(
                  imageVector = Icons.Default.People,
                  contentDescription = stringResource(R.string.cd_live_users),
                  tint = NeonEmerald,
                  modifier = Modifier.size(10.dp),
                )
                Text(
                  text = stringResource(R.string.live_online_format, state.liveUserCount),
                  style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                  ),
                  color = NeonEmerald,
                  maxLines = 1,
                )
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.width(4.dp))

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Surface(
          onClick = onLoginOrAdminClick,
          enabled = !state.isAdminAuthInProgress,
          shape = RoundedCornerShape(999.dp),
          color = if (isAdmin) NeonEmerald.copy(alpha = 0.18f) else CyberViolet.copy(alpha = 0.16f),
          border = BorderStroke(
            1.dp,
            if (isAdmin) NeonEmerald.copy(alpha = 0.7f) else ElectricCyan.copy(alpha = 0.55f),
          ),
          modifier = Modifier.testTag("header_login_button"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            if (state.isAdminAuthInProgress) {
              CircularProgressIndicator(
                modifier = Modifier.size(11.dp),
                strokeWidth = 1.8.dp,
                color = ElectricCyan,
              )
            } else {
              Icon(
                imageVector = if (isAdmin) Icons.Default.AdminPanelSettings else Icons.AutoMirrored.Filled.Login,
                contentDescription = stringResource(
                  if (isAdmin) R.string.cd_admin_panel else R.string.cd_admin_login,
                ),
                tint = if (isAdmin) NeonEmerald else ElectricCyan,
                modifier = Modifier.size(12.dp),
              )
            }
            Text(
              text = stringResource(if (isAdmin) R.string.header_admin_button else R.string.header_login_button),
              style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
              ),
              color = if (isAdmin) NeonEmerald else ElectricCyan,
              maxLines = 1,
            )
          }
        }

        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onVipClick)
            .testTag("vip_button"),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .size(38.dp)
              .clip(CircleShape)
              .background(
                if (isVip) RoyalGold.copy(alpha = 0.24f) else DeepGoldSurface.copy(alpha = 0.92f),
                CircleShape,
              )
              .drawBehind {
                val outerR = (size.minDimension / 2f) - 1.5.dp.toPx()
                val innerR = (outerR - 4.dp.toPx()).coerceAtLeast(1f)
                rotate(degrees = rgbAngle, pivot = center) {
                  drawCircle(
                    brush = rgbSweepBrush,
                    radius = outerR,
                    style = Stroke(width = 4.8.dp.toPx()),
                    alpha = if (isVip) 0.42f else 0.28f,
                  )
                  drawCircle(
                    brush = rgbSweepBrush,
                    radius = outerR,
                    style = Stroke(width = 1.9.dp.toPx()),
                  )
                  drawCircle(
                    brush = rgbSweepBrush,
                    radius = innerR,
                    style = Stroke(width = 4.2.dp.toPx()),
                    alpha = 0.24f,
                  )
                }
              },
          ) {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.Center,
            ) {
              Icon(
                imageVector = Icons.Default.WorkspacePremium,
                contentDescription = stringResource(R.string.cd_vip),
                tint = if (isVip) ImperialGoldBright else RoyalGold,
                modifier = Modifier.size(12.dp),
              )
              Text(
                text = if (isVip) "PRO" else stringResource(R.string.vip_button),
                style = MaterialTheme.typography.labelSmall.copy(
                  fontSize = 8.sp,
                  lineHeight = 9.sp,
                  fontWeight = FontWeight.ExtraBold,
                  letterSpacing = 0.6.sp,
                ),
                color = if (isVip) ImperialGoldBright else RoyalGold,
                maxLines = 1,
              )
            }
          }
        }

        Surface(
          color = statusColor.copy(alpha = 0.14f),
          shape = RoundedCornerShape(999.dp),
          border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f)),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier = Modifier
                .size(6.dp)
                .alpha(dotAlpha)
                .clip(CircleShape)
                .background(statusColor),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
              text = if (state.elapsedSeconds > 0L && state.isRunningOrInstalling) {
                "$statusLabel · ${formatDuration(state.elapsedSeconds)}"
              } else {
                statusLabel
              },
              style = MaterialTheme.typography.labelSmall,
              color = statusColor,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun VipUltraCommandDeck(
  remainingSeconds: Long,
  activeKey: String,
  isRunningOrInstalling: Boolean,
  neonBrush: Brush,
  onQuickInput: (String) -> Unit,
  onClearConsole: () -> Unit,
  onFloatClick: () -> Unit,
) {
  Surface(
    color = DeepGoldSurface.copy(alpha = 0.90f),
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.2.dp, neonBrush),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("vip_command_deck"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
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
            imageVector = Icons.Default.WorkspacePremium,
            contentDescription = null,
            tint = ImperialGoldBright,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = "VIP ENGINE · $activeKey",
            fontFamily = JetBrainsMonoFamily,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            color = RoyalGold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Default.Shield,
            contentDescription = null,
            tint = ElectricCyan,
            modifier = Modifier.size(12.dp),
          )
          Surface(
            color = NeonEmerald.copy(alpha = 0.16f),
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(0.8.dp, NeonEmerald.copy(alpha = 0.5f)),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = Icons.Default.Timer,
                contentDescription = null,
                tint = NeonEmerald,
                modifier = Modifier.size(11.dp),
              )
              Text(
                text = formatVipCountdown(remainingSeconds),
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = NeonEmerald,
              )
            }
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
        VipMacroPill(
          label = "Input 1",
          enabled = isRunningOrInstalling,
          onClick = { onQuickInput("1") },
        )
        VipMacroPill(
          label = "Input 2",
          enabled = isRunningOrInstalling,
          onClick = { onQuickInput("2") },
        )
        VipMacroPill(
          label = stringResource(R.string.quick_enter),
          icon = Icons.AutoMirrored.Filled.KeyboardReturn,
          enabled = isRunningOrInstalling,
          onClick = { onQuickInput("") },
        )
        VipMacroPill(
          label = stringResource(R.string.quick_clear),
          icon = Icons.Default.CleaningServices,
          enabled = true,
          onClick = onClearConsole,
        )
        VipMacroPill(
          label = stringResource(R.string.floating_window),
          icon = Icons.Default.PictureInPictureAlt,
          enabled = true,
          onClick = onFloatClick,
        )
      }
    }
  }
}

@Composable
private fun VipMacroPill(
  label: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
  enabled: Boolean,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(999.dp),
    color = if (enabled) RoyalGold.copy(alpha = 0.16f) else RoyalGold.copy(alpha = 0.06f),
    border = BorderStroke(
      1.dp,
      if (enabled) RoyalGold.copy(alpha = 0.55f) else RoyalGold.copy(alpha = 0.2f),
    ),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      if (icon != null) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = if (enabled) RoyalGold else RoyalGold.copy(alpha = 0.4f),
          modifier = Modifier.size(13.dp),
        )
      }
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(
          fontWeight = FontWeight.Bold,
          fontSize = 10.5.sp,
        ),
        color = if (enabled) ImperialGoldBright else RoyalGold.copy(alpha = 0.4f),
      )
    }
  }
}

@Composable
private fun NeonPillActionRow(
  state: PyRunnerUiState,
  isVip: Boolean,
  launchBlocked: Boolean,
  onStart: () -> Unit,
  onStop: () -> Unit,
  onRestart: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    val startAccent = if (isVip) RoyalGold else NeonEmerald
    val canStart = !state.isRunningOrInstalling && !launchBlocked
    OutlinedButton(
      onClick = onStart,
      enabled = canStart,
      modifier = Modifier
        .weight(1f)
        .height(48.dp)
        .testTag("start_button"),
      shape = RoundedCornerShape(999.dp),
      contentPadding = PaddingValues(horizontal = 8.dp),
      border = BorderStroke(
        1.5.dp,
        if (canStart) startAccent else startAccent.copy(alpha = 0.28f),
      ),
      colors = ButtonDefaults.outlinedButtonColors(
        containerColor = if (canStart) {
          startAccent.copy(alpha = if (isVip) 0.24f else 0.16f)
        } else {
          startAccent.copy(alpha = 0.05f)
        },
        contentColor = startAccent,
        disabledContentColor = startAccent.copy(alpha = 0.45f),
      ),
    ) {
      Icon(
        imageVector = Icons.Default.PlayArrow,
        contentDescription = stringResource(R.string.cd_start),
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(4.dp))
      Text(
        text = stringResource(if (isVip) R.string.vip_start_button else R.string.start_button),
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        maxLines = 1,
      )
    }

    OutlinedButton(
      onClick = onStop,
      enabled = state.isRunningOrInstalling,
      modifier = Modifier
        .weight(1f)
        .height(48.dp)
        .testTag("stop_button"),
      shape = RoundedCornerShape(999.dp),
      contentPadding = PaddingValues(horizontal = 8.dp),
      border = BorderStroke(
        1.5.dp,
        if (state.isRunningOrInstalling) SignalCrimson else SignalCrimson.copy(alpha = 0.28f),
      ),
      colors = ButtonDefaults.outlinedButtonColors(
        containerColor = if (state.isRunningOrInstalling) {
          SignalCrimson.copy(alpha = 0.18f)
        } else {
          SignalCrimson.copy(alpha = 0.05f)
        },
        contentColor = SignalCrimson,
        disabledContentColor = SignalCrimson.copy(alpha = 0.4f),
      ),
    ) {
      Icon(
        imageVector = Icons.Default.Stop,
        contentDescription = stringResource(R.string.cd_stop),
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(4.dp))
      Text(
        text = stringResource(R.string.stop_button),
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
      )
    }

    val restartAccent = if (isVip) ImperialGoldBright else ElectricCyan
    OutlinedButton(
      onClick = onRestart,
      enabled = !launchBlocked,
      modifier = Modifier
        .weight(1f)
        .height(48.dp)
        .testTag("restart_button"),
      shape = RoundedCornerShape(999.dp),
      contentPadding = PaddingValues(horizontal = 8.dp),
      border = BorderStroke(1.5.dp, if (!launchBlocked) restartAccent else restartAccent.copy(alpha = 0.28f)),
      colors = ButtonDefaults.outlinedButtonColors(
        containerColor = if (!launchBlocked) restartAccent.copy(alpha = 0.14f) else restartAccent.copy(alpha = 0.05f),
        contentColor = restartAccent,
        disabledContentColor = restartAccent.copy(alpha = 0.45f),
      ),
    ) {
      Icon(
        imageVector = Icons.Default.Refresh,
        contentDescription = stringResource(R.string.cd_restart),
        modifier = Modifier.size(17.dp),
      )
      Spacer(modifier = Modifier.width(4.dp))
      Text(
        text = stringResource(if (isVip) R.string.vip_restart_button else R.string.restart_button),
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun CyberTerminalStage(
  lines: List<TerminalLine>,
  status: RunnerStatus,
  isVip: Boolean,
  neonBrush: Brush,
  imeBottomPx: Int,
  onDeleteAccounts: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val listState = rememberLazyListState()
  val hScrollState = rememberScrollState()
  val coroutineScope = rememberCoroutineScope()
  val isAtBottom by remember {
    derivedStateOf {
      val info = listState.layoutInfo
      val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
      info.totalItemsCount == 0 || lastVisible >= info.totalItemsCount - 2
    }
  }

  LaunchedEffect(lines.lastOrNull()?.id, lines.lastOrNull()?.rawText?.length, imeBottomPx) {
    if (lines.isNotEmpty() && isAtBottom) {
      listState.scrollToItem(lines.lastIndex)
    }
  }

  Surface(
    modifier = modifier
      .border(if (isVip) 1.8.dp else 1.6.dp, neonBrush, RoundedCornerShape(16.dp))
      .testTag("terminal_output"),
    color = MaterialTheme.colorScheme.surfaceContainerLowest,
    shape = RoundedCornerShape(16.dp),
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(
            if (isVip) DeepGoldSurface.copy(alpha = 0.85f)
            else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
          )
          .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(5.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(SignalCrimson))
          Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(SignalAmber))
          Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(NeonEmerald))
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = if (isVip) "VIP ROYAL CONSOLE" else "LIVE CONSOLE",
            style = MaterialTheme.typography.labelSmall.copy(
              fontWeight = if (isVip) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (isVip) RoyalGold else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = if (status == RunnerStatus.RUNNING) "ONLINE" else status.name,
            style = MaterialTheme.typography.labelSmall,
            color = if (status == RunnerStatus.RUNNING) NeonEmerald else if (isVip) RoyalGold else ElectricCyan,
          )
          IconButton(
            onClick = onDeleteAccounts,
            modifier = Modifier
              .size(48.dp)
              .testTag("delete_account_button"),
          ) {
            Icon(
              imageVector = Icons.Default.PersonRemove,
              contentDescription = stringResource(R.string.cd_delete_account),
              tint = SignalCrimson,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }

      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(1.dp)
          .background(neonBrush),
      )

      BoxWithConstraints(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth(),
      ) {
        val viewportWidth = maxWidth - 16.dp
        LazyColumn(
          state = listState,
          modifier = Modifier
            .fillMaxSize()
            .horizontalScroll(hScrollState)
            .padding(horizontal = 8.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
          items(items = lines, key = { it.id }) { line ->
            Text(
              text = line.annotated,
              fontFamily = JetBrainsMonoFamily,
              fontSize = 8.8.sp,
              lineHeight = 12.5.sp,
              softWrap = false,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.widthIn(min = viewportWidth),
            )
          }
        }

        if (!isAtBottom && lines.isNotEmpty()) {
          SmallFloatingActionButton(
            onClick = {
              coroutineScope.launch {
                listState.animateScrollToItem(lines.lastIndex)
              }
            },
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .padding(10.dp),
            containerColor = if (isVip) DeepGoldSurface else MaterialTheme.colorScheme.primaryContainer,
            contentColor = if (isVip) RoyalGold else ElectricCyan,
          ) {
            Icon(
              imageVector = Icons.Default.ArrowDownward,
              contentDescription = stringResource(R.string.cd_scroll_bottom),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun CyberCommandDock(
  value: String,
  isRunningOrInstalling: Boolean,
  isVip: Boolean,
  neonBrush: Brush,
  onValueChange: (String) -> Unit,
  onSend: () -> Unit,
) {
  var isFocused by remember { mutableStateOf(false) }

  Surface(
    color = if (isVip) DeepGoldSurface.copy(alpha = 0.72f) else MaterialTheme.colorScheme.surface,
    shape = RoundedCornerShape(14.dp),
    border = if (isFocused || isVip) {
      BorderStroke(1.6.dp, neonBrush)
    } else {
      BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    },
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = if (isRunningOrInstalling) "›" else "$",
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        color = if (isVip) RoyalGold else if (isRunningOrInstalling) ElectricCyan else NeonEmerald,
      )
      Spacer(modifier = Modifier.width(8.dp))

      Box(
        modifier = Modifier.weight(1f),
        contentAlignment = Alignment.CenterStart,
      ) {
        if (value.isEmpty()) {
          Text(
            text = stringResource(R.string.command_hint),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        BasicTextField(
          value = value,
          onValueChange = onValueChange,
          singleLine = true,
          textStyle = TextStyle(
            fontFamily = JetBrainsMonoFamily,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface,
          ),
          cursorBrush = SolidColor(if (isVip) RoyalGold else ElectricCyan),
          keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Send,
          ),
          keyboardActions = KeyboardActions(onSend = { onSend() }),
          modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused }
            .testTag("command_input"),
        )
      }

      Spacer(modifier = Modifier.width(6.dp))

      IconButton(
        onClick = onSend,
        modifier = Modifier
          .size(48.dp)
          .testTag("send_button"),
        colors = IconButtonDefaults.filledIconButtonColors(
          containerColor = if (isVip) RoyalGold else ElectricCyan,
          contentColor = if (isVip) OnRoyalGold else MaterialTheme.colorScheme.onPrimary,
        ),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.Send,
          contentDescription = stringResource(R.string.cd_send),
          modifier = Modifier.size(19.dp),
        )
      }
    }
  }
}

@Composable
private fun PremiumUpdateDialog(
  updateUrl: String,
  neonEdgeBrush: Brush,
  onOpenLink: () -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  var copied by remember(updateUrl) { mutableStateOf(false) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.8.dp, neonEdgeBrush),
      tonalElevation = 12.dp,
      shadowElevation = 24.dp,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .widthIn(max = 420.dp)
        .testTag("premium_update_dialog"),
    ) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .background(
            Brush.verticalGradient(
              colors = listOf(
                ElectricCyan.copy(alpha = 0.14f),
                CyberViolet.copy(alpha = 0.08f),
                Color.Transparent,
              ),
            ),
          )
          .padding(horizontal = 20.dp, vertical = 22.dp),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Box(
            modifier = Modifier
              .size(64.dp)
              .clip(CircleShape)
              .background(
                Brush.linearGradient(
                  colors = listOf(
                    ElectricCyan.copy(alpha = 0.24f),
                    NeonEmerald.copy(alpha = 0.22f),
                  ),
                ),
              )
              .border(1.5.dp, neonEdgeBrush, CircleShape),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Default.RocketLaunch,
              contentDescription = null,
              tint = ElectricCyan,
              modifier = Modifier.size(30.dp),
            )
          }

          Spacer(modifier = Modifier.height(12.dp))

          Surface(
            color = SignalAmber.copy(alpha = 0.16f),
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.45f)),
          ) {
            Text(
              text = stringResource(R.string.update_badge),
              style = MaterialTheme.typography.labelSmall,
              color = SignalAmber,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
          }

          Spacer(modifier = Modifier.height(10.dp))

          Text(
            text = stringResource(R.string.update_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
          )

          Spacer(modifier = Modifier.height(8.dp))

          Text(
            text = stringResource(R.string.update_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )

          Spacer(modifier = Modifier.height(16.dp))

          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.35f)),
            modifier = Modifier
              .fillMaxWidth()
              .clickable(onClick = onOpenLink),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(
                  imageVector = Icons.Default.Link,
                  contentDescription = null,
                  tint = NeonEmerald,
                  modifier = Modifier.size(15.dp),
                )
                Text(
                  text = if (copied) {
                    stringResource(R.string.update_link_copied)
                  } else {
                    stringResource(R.string.update_link_label)
                  },
                  style = MaterialTheme.typography.labelSmall,
                  color = if (copied) NeonEmerald else ElectricCyan,
                )
              }

              Spacer(modifier = Modifier.height(4.dp))

              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = updateUrl,
                  fontFamily = JetBrainsMonoFamily,
                  fontSize = 11.5.sp,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                IconButton(
                  onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("Update Link", updateUrl))
                    copied = true
                  },
                  modifier = Modifier.size(40.dp),
                ) {
                  Icon(
                    imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                    contentDescription = stringResource(R.string.cd_copy_link),
                    tint = if (copied) NeonEmerald else ElectricCyan,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }

          Spacer(modifier = Modifier.height(18.dp))

          Button(
            onClick = onOpenLink,
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = ElectricCyan,
              contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            contentPadding = PaddingValues(vertical = 12.dp, horizontal = 16.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("join_telegram_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.OpenInNew,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = stringResource(R.string.update_join_telegram),
              style = MaterialTheme.typography.labelLarge,
            )
          }

          Spacer(modifier = Modifier.height(6.dp))

          TextButton(
            onClick = onDismiss,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("dismiss_update_button"),
          ) {
            Text(
              text = stringResource(R.string.update_close),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}

private fun formatDuration(totalSeconds: Long): String {
  val hours = totalSeconds / 3600L
  val minutes = (totalSeconds % 3600L) / 60L
  val seconds = totalSeconds % 60L
  return if (hours > 0L) {
    "%02d:%02d:%02d".format(hours, minutes, seconds)
  } else {
    "%02d:%02d".format(minutes, seconds)
  }
}
