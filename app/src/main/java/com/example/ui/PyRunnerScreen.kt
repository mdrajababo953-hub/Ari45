package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.python.IntegrityGuard
import com.example.python.RunnerStatus
import com.example.python.TerminalLine
import com.example.ui.theme.CyberViolet
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.NeonMagenta
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCrimson
import kotlinx.coroutines.launch

@Composable
fun PyRunnerScreen(
  viewModel: PyRunnerViewModel = viewModel(),
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)

  LaunchedEffect(Unit) {
    IntegrityGuard.verifyOrExit(context, context as? Activity)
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
        Lifecycle.Event.ON_RESUME -> viewModel.refreshOverlayPermission()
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

  val neonEdgeBrush = Brush.linearGradient(
    colors = listOf(ElectricCyan, NeonEmerald, CyberViolet, NeonMagenta, ElectricCyan),
    start = Offset(glowPhase, 0f),
    end = Offset(glowPhase + 620f, 620f),
  )

  state.updateTelegramUrl?.let { telegramUrl ->
    AlertDialog(
      onDismissRequest = viewModel::dismissUpdatePrompt,
      containerColor = MaterialTheme.colorScheme.surface,
      icon = {
        Icon(
          imageVector = Icons.Default.SystemUpdate,
          contentDescription = null,
          tint = SignalAmber,
          modifier = Modifier.size(34.dp),
        )
      },
      title = {
        Text(
          text = stringResource(R.string.update_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      },
      text = {
        Text(
          text = stringResource(R.string.update_message),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            try {
              val intent = Intent(Intent.ACTION_VIEW, Uri.parse(telegramUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
              }
              context.startActivity(intent)
            } catch (_: Exception) {
            }
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = ElectricCyan,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
          modifier = Modifier.testTag("join_telegram_button"),
        ) {
          Text(text = stringResource(R.string.update_join_telegram))
        }
      },
      dismissButton = {
        TextButton(
          onClick = viewModel::dismissUpdatePrompt,
          modifier = Modifier.testTag("dismiss_update_button"),
        ) {
          Text(
            text = stringResource(R.string.update_close),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      },
    )
  }

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    contentWindowInsets = WindowInsets.safeDrawing,
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
    ) {
      Image(
        painter = painterResource(R.drawable.img_cyber_backdrop_1795872181792),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
          .fillMaxSize()
          .alpha(0.32f),
      )

      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(
            Brush.radialGradient(
              colors = listOf(
                ElectricCyan.copy(alpha = orbBreath),
                CyberViolet.copy(alpha = orbBreath * 0.65f),
                Color.Transparent,
              ),
              center = Offset(180f, 160f),
              radius = 950f,
            )
          )
          .background(
            Brush.radialGradient(
              colors = listOf(
                NeonEmerald.copy(alpha = orbBreath * 0.7f),
                NeonMagenta.copy(alpha = orbBreath * 0.4f),
                Color.Transparent,
              ),
              center = Offset(900f, 1600f),
              radius = 1100f,
            )
          )
          .padding(innerPadding)
          .padding(horizontal = 10.dp, vertical = 8.dp),
      ) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 760.dp)
          .align(Alignment.TopCenter),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        CyberHeaderStrip(
          state = state,
          neonBrush = neonEdgeBrush,
          onFloatingToggle = onFloatingButtonClick,
        )

        CyberTerminalStage(
          lines = state.terminalLines,
          status = state.runnerStatus,
          neonBrush = neonEdgeBrush,
          imeBottomPx = imeBottomPx,
          onDeleteAccounts = viewModel::deleteAccounts,
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
        )

        NeonPillActionRow(
          state = state,
          onStart = startWithPermissions,
          onStop = viewModel::stopSession,
          onRestart = viewModel::restartSession,
        )

        CyberCommandDock(
          value = state.commandInput,
          isRunningOrInstalling = state.isRunningOrInstalling,
          neonBrush = neonEdgeBrush,
          onValueChange = viewModel::onCommandInputChange,
          onSend = viewModel::sendCurrentCommand,
        )
      }
      }
    }
  }
}

@Composable
private fun CyberHeaderStrip(
  state: PyRunnerUiState,
  neonBrush: Brush,
  onFloatingToggle: () -> Unit,
) {
  val statusColor = when (state.runnerStatus) {
    RunnerStatus.IDLE -> ElectricCyan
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
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
    shape = RoundedCornerShape(14.dp),
    modifier = Modifier
      .fillMaxWidth()
      .border(1.2.dp, neonBrush, RoundedCornerShape(14.dp)),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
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
            .border(1.5.dp, statusColor, CircleShape),
          contentAlignment = Alignment.Center,
        ) {
          Image(
            painter = painterResource(R.drawable.app_icon_fg_1795872182028),
            contentDescription = stringResource(R.string.app_name),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
          text = stringResource(R.string.app_name),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.width(10.dp))
        Surface(
          color = statusColor.copy(alpha = 0.14f),
          shape = RoundedCornerShape(999.dp),
          border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f)),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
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

      IconButton(
        onClick = onFloatingToggle,
        modifier = Modifier
          .size(48.dp)
          .testTag("floating_toggle_button"),
        colors = IconButtonDefaults.iconButtonColors(
          containerColor = if (state.isOverlayVisible) {
            NeonEmerald.copy(alpha = 0.2f)
          } else {
            Color.Transparent
          },
          contentColor = if (state.isOverlayVisible) {
            NeonEmerald
          } else if (state.hasOverlayPermission) {
            ElectricCyan
          } else {
            SignalAmber
          },
        ),
      ) {
        Icon(
          imageVector = Icons.Default.PictureInPictureAlt,
          contentDescription = stringResource(R.string.cd_floating_toggle),
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

@Composable
private fun NeonPillActionRow(
  state: PyRunnerUiState,
  onStart: () -> Unit,
  onStop: () -> Unit,
  onRestart: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    OutlinedButton(
      onClick = onStart,
      enabled = !state.isRunningOrInstalling,
      modifier = Modifier
        .weight(1f)
        .height(48.dp)
        .testTag("start_button"),
      shape = RoundedCornerShape(999.dp),
      contentPadding = PaddingValues(horizontal = 8.dp),
      border = BorderStroke(
        1.5.dp,
        if (!state.isRunningOrInstalling) NeonEmerald else NeonEmerald.copy(alpha = 0.28f),
      ),
      colors = ButtonDefaults.outlinedButtonColors(
        containerColor = if (!state.isRunningOrInstalling) {
          NeonEmerald.copy(alpha = 0.16f)
        } else {
          NeonEmerald.copy(alpha = 0.05f)
        },
        contentColor = NeonEmerald,
        disabledContentColor = NeonEmerald.copy(alpha = 0.45f),
      ),
    ) {
      Icon(
        imageVector = Icons.Default.PlayArrow,
        contentDescription = stringResource(R.string.cd_start),
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(4.dp))
      Text(
        text = stringResource(R.string.start_button),
        style = MaterialTheme.typography.labelLarge,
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

    OutlinedButton(
      onClick = onRestart,
      modifier = Modifier
        .weight(1f)
        .height(48.dp)
        .testTag("restart_button"),
      shape = RoundedCornerShape(999.dp),
      contentPadding = PaddingValues(horizontal = 8.dp),
      border = BorderStroke(1.5.dp, ElectricCyan),
      colors = ButtonDefaults.outlinedButtonColors(
        containerColor = ElectricCyan.copy(alpha = 0.14f),
        contentColor = ElectricCyan,
      ),
    ) {
      Icon(
        imageVector = Icons.Default.Refresh,
        contentDescription = stringResource(R.string.cd_restart),
        modifier = Modifier.size(17.dp),
      )
      Spacer(modifier = Modifier.width(4.dp))
      Text(
        text = stringResource(R.string.restart_button),
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun CyberTerminalStage(
  lines: List<TerminalLine>,
  status: RunnerStatus,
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

  LaunchedEffect(lines.size, lines.lastOrNull()?.rawText, imeBottomPx) {
    if (lines.isNotEmpty() && isAtBottom) {
      listState.scrollToItem(lines.lastIndex)
    }
  }

  Surface(
    modifier = modifier
      .border(1.6.dp, neonBrush, RoundedCornerShape(16.dp))
      .testTag("terminal_output"),
    color = MaterialTheme.colorScheme.surfaceContainerLowest,
    shape = RoundedCornerShape(16.dp),
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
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
            text = "LIVE CONSOLE",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = if (status == RunnerStatus.RUNNING) "ONLINE" else status.name,
            style = MaterialTheme.typography.labelSmall,
            color = if (status == RunnerStatus.RUNNING) NeonEmerald else ElectricCyan,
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
        SelectionContainer {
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
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = ElectricCyan,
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
  neonBrush: Brush,
  onValueChange: (String) -> Unit,
  onSend: () -> Unit,
) {
  var isFocused by remember { mutableStateOf(false) }

  Surface(
    color = MaterialTheme.colorScheme.surface,
    shape = RoundedCornerShape(14.dp),
    border = if (isFocused) {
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
        color = if (isRunningOrInstalling) ElectricCyan else NeonEmerald,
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
          cursorBrush = SolidColor(ElectricCyan),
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
          containerColor = ElectricCyan,
          contentColor = MaterialTheme.colorScheme.onPrimary,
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
