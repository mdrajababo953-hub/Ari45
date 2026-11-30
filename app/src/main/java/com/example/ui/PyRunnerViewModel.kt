package com.example.ui

import android.app.Application
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.python.PythonRuntimeManager
import com.example.python.RunnerStatus
import com.example.python.TerminalLine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PyRunnerUiState(
  val runnerStatus: RunnerStatus = RunnerStatus.IDLE,
  val statusDetail: String = "Ready",
  val terminalLines: List<TerminalLine> = emptyList(),
  val isBackgroundActive: Boolean = false,
  val isOverlayVisible: Boolean = false,
  val floatingModeEnabled: Boolean = true,
  val hasOverlayPermission: Boolean = false,
  val elapsedSeconds: Long = 0L,
  val commandInput: String = "",
  val updateTelegramUrl: String? = null,
) {
  val isRunningOrInstalling: Boolean
    get() = runnerStatus == RunnerStatus.RUNNING || runnerStatus == RunnerStatus.INSTALLING
}

class PyRunnerViewModel(application: Application) : AndroidViewModel(application) {
  private val commandInputFlow = MutableStateFlow("")
  private val elapsedSecondsFlow = MutableStateFlow(0L)
  private val overlayPermissionFlow = MutableStateFlow(Settings.canDrawOverlays(application))

  val uiState: StateFlow<PyRunnerUiState> =
    combine(
      PythonRuntimeManager.runnerStatus,
      PythonRuntimeManager.statusDetail,
      PythonRuntimeManager.terminalLines,
      PythonRuntimeManager.isBackgroundActive,
      PythonRuntimeManager.isOverlayVisible,
      PythonRuntimeManager.floatingModeEnabled,
      overlayPermissionFlow,
      elapsedSecondsFlow,
      commandInputFlow,
      PythonRuntimeManager.updateTelegramUrl,
    ) { values ->
      val status = values[0] as RunnerStatus
      val detail = values[1] as String
      @Suppress("UNCHECKED_CAST")
      val lines = values[2] as List<TerminalLine>
      val bgActive = values[3] as Boolean
      val overlayVis = values[4] as Boolean
      val floatEnabled = values[5] as Boolean
      val hasPerm = values[6] as Boolean
      val elapsed = values[7] as Long
      val input = values[8] as String
      val updateUrl = values[9] as String?
      PyRunnerUiState(
        runnerStatus = status,
        statusDetail = detail,
        terminalLines = lines,
        isBackgroundActive = bgActive,
        isOverlayVisible = overlayVis,
        floatingModeEnabled = floatEnabled,
        hasOverlayPermission = hasPerm,
        elapsedSeconds = elapsed,
        commandInput = input,
        updateTelegramUrl = updateUrl,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = PyRunnerUiState(
        hasOverlayPermission = Settings.canDrawOverlays(application),
      ),
    )

  init {
    viewModelScope.launch {
      while (true) {
        val startedAt = PythonRuntimeManager.sessionStartMillis.value
        elapsedSecondsFlow.value =
          if (startedAt != null) ((System.currentTimeMillis() - startedAt) / 1000L).coerceAtLeast(0L)
          else 0L
        delay(1_000L)
      }
    }
  }

  fun refreshOverlayPermission() {
    overlayPermissionFlow.value = Settings.canDrawOverlays(getApplication())
  }

  fun onCommandInputChange(value: String) {
    commandInputFlow.value = value
  }

  fun startSession() {
    PythonRuntimeManager.startPythonSession(getApplication())
  }

  fun stopSession() {
    PythonRuntimeManager.stopPythonSession(getApplication(), keepOverlayIfShowing = true)
  }

  fun restartSession() {
    PythonRuntimeManager.restartPythonSession(getApplication())
  }

  fun deleteAccounts() {
    PythonRuntimeManager.deleteAccountsFile(getApplication())
  }

  fun loadAccounts(): List<PythonRuntimeManager.AccountEntry> {
    return PythonRuntimeManager.loadAccountsEntries(getApplication())
  }

  fun saveAccounts(entries: List<PythonRuntimeManager.AccountEntry>): Boolean {
    return PythonRuntimeManager.saveAccountsEntries(getApplication(), entries)
  }

  fun dismissUpdatePrompt() {
    PythonRuntimeManager.dismissUpdatePrompt()
  }

  fun toggleFloatingOverlay() {
    val ctx = getApplication<Application>()
    if (!Settings.canDrawOverlays(ctx)) return
    if (PythonRuntimeManager.isOverlayVisible.value) {
      PythonRuntimeManager.hideFloatingOverlay(ctx)
    } else {
      PythonRuntimeManager.showFloatingOverlay(ctx)
    }
  }

  fun onAppMovedToBackground() {
    val ctx = getApplication<Application>()
    if (
      Settings.canDrawOverlays(ctx) &&
      PythonRuntimeManager.floatingModeEnabled.value &&
      (PythonRuntimeManager.isSessionActive() || PythonRuntimeManager.isBackgroundActive.value) &&
      !PythonRuntimeManager.isOverlayVisible.value
    ) {
      PythonRuntimeManager.showFloatingOverlay(ctx)
    }
  }

  fun sendCurrentCommand() {
    val current = commandInputFlow.value
    val running = uiState.value.isRunningOrInstalling
    if (!running && current.isBlank()) return
    commandInputFlow.value = ""
    PythonRuntimeManager.sendCommand(getApplication(), current)
  }
}
