package com.example.python

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import com.example.service.PythonRunnerService
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class RunnerStatus {
  IDLE,
  INSTALLING,
  RUNNING,
  STOPPED,
  ERROR,
}

object PythonRuntimeManager {
  private val BUNDLED_ASSETS = listOf(
    "main3.py",
    "homor_rudp.py",
    "message_ids.py",
    "data_pb2.py",
    "StartMatch_pb2.py",
    "thunderFF_pb2.py",
    "requirements.txt",
  )

  private val terminalBuffer = TerminalBuffer(maxLines = 900)
  private val shellExecutor = Executors.newSingleThreadExecutor()
  private val sessionActive = AtomicBoolean(false)

  private val _runnerStatus = MutableStateFlow(RunnerStatus.IDLE)
  val runnerStatus: StateFlow<RunnerStatus> = _runnerStatus.asStateFlow()

  private val _statusDetail = MutableStateFlow("Ready")
  val statusDetail: StateFlow<String> = _statusDetail.asStateFlow()

  private val _terminalLines = MutableStateFlow<List<TerminalLine>>(emptyList())
  val terminalLines: StateFlow<List<TerminalLine>> = _terminalLines.asStateFlow()

  private val _isBackgroundActive = MutableStateFlow(false)
  val isBackgroundActive: StateFlow<Boolean> = _isBackgroundActive.asStateFlow()

  private val _isOverlayVisible = MutableStateFlow(false)
  val isOverlayVisible: StateFlow<Boolean> = _isOverlayVisible.asStateFlow()

  private val _floatingModeEnabled = MutableStateFlow(true)
  val floatingModeEnabled: StateFlow<Boolean> = _floatingModeEnabled.asStateFlow()

  private val _sessionStartMillis = MutableStateFlow<Long?>(null)
  val sessionStartMillis: StateFlow<Long?> = _sessionStartMillis.asStateFlow()

  init {
    appendSystemLine("\u001B[38;5;51mTerminal Ready\u001B[0m — Tap \u001B[38;5;46mSTART\u001B[0m to launch.")
  }

  private fun appendRawOutput(chunk: String) {
    _terminalLines.value = terminalBuffer.appendChunk(chunk)
  }

  private fun appendSystemLine(line: String) {
    appendRawOutput(line + "\n")
  }

  fun clearTerminal() {
    terminalBuffer.clear()
    _terminalLines.value = emptyList()
  }

  fun ensureWorkspaceSynced(context: Context): File {
    val workspaceDir = File(context.filesDir, "python_workspace")
    if (!workspaceDir.exists()) {
      workspaceDir.mkdirs()
    }
    val assetManager = context.assets
    for (fileName in BUNDLED_ASSETS) {
      val destFile = File(workspaceDir, fileName)
      assetManager.open("python_files/$fileName").use { input ->
        destFile.outputStream().use { output ->
          input.copyTo(output)
        }
      }
    }
    return workspaceDir
  }

  @Synchronized
  private fun ensurePythonStarted(context: Context): Python {
    if (!Python.isStarted()) {
      Python.start(AndroidPlatform(context.applicationContext))
    }
    return Python.getInstance()
  }

  fun startPythonSession(context: Context, extraArgs: List<String> = emptyList()) {
    if (sessionActive.get()) {
      appendSystemLine("\u001B[38;5;214m[!] Already running.\u001B[0m")
      return
    }
    _runnerStatus.value = RunnerStatus.INSTALLING
    _statusDetail.value = "Installing modules…"
    val intent = Intent(context, PythonRunnerService::class.java).apply {
      action = PythonRunnerService.ACTION_START
      putStringArrayListExtra(PythonRunnerService.EXTRA_ARGS, ArrayList(extraArgs))
    }
    ContextCompat.startForegroundService(context, intent)
  }

  fun restartPythonSession(context: Context, extraArgs: List<String> = emptyList()) {
    appendSystemLine("\u001B[38;5;214m[↻] Restarting...\u001B[0m")
    _runnerStatus.value = RunnerStatus.INSTALLING
    _statusDetail.value = "Restarting…"
    val intent = Intent(context, PythonRunnerService::class.java).apply {
      action = PythonRunnerService.ACTION_RESTART
      putStringArrayListExtra(PythonRunnerService.EXTRA_ARGS, ArrayList(extraArgs))
    }
    ContextCompat.startForegroundService(context, intent)
  }

  fun stopPythonSession(context: Context, keepOverlayIfShowing: Boolean = true) {
    if (!sessionActive.get() && _runnerStatus.value == RunnerStatus.IDLE) {
      return
    }
    appendSystemLine("\u001B[38;5;214m[!] Stopping...\u001B[0m")
    _statusDetail.value = "Stopping…"
    requestStopFromBridgeOnly()
    val intent = Intent(context, PythonRunnerService::class.java).apply {
      action = if (keepOverlayIfShowing && _isOverlayVisible.value) {
        PythonRunnerService.ACTION_STOP_SCRIPT_ONLY
      } else {
        PythonRunnerService.ACTION_STOP
      }
    }
    context.startService(intent)
  }

  fun showFloatingOverlay(context: Context) {
    if (!Settings.canDrawOverlays(context)) return
    _floatingModeEnabled.value = true
    val intent = Intent(context, PythonRunnerService::class.java).apply {
      action = PythonRunnerService.ACTION_SHOW_OVERLAY
    }
    ContextCompat.startForegroundService(context, intent)
  }

  fun hideFloatingOverlay(context: Context) {
    _floatingModeEnabled.value = false
    val intent = Intent(context, PythonRunnerService::class.java).apply {
      action = PythonRunnerService.ACTION_HIDE_OVERLAY
    }
    context.startService(intent)
  }

  fun setFloatingModePreference(enabled: Boolean) {
    _floatingModeEnabled.value = enabled
  }

  fun setOverlayVisible(visible: Boolean) {
    _isOverlayVisible.value = visible
  }

  fun sendCommand(context: Context, rawInput: String) {
    val status = _runnerStatus.value
    if (status == RunnerStatus.RUNNING || status == RunnerStatus.INSTALLING) {
      val display = if (rawInput.isEmpty()) "[Enter]" else rawInput
      appendSystemLine("\u001B[38;5;51m›\u001B[0m $display")
      try {
        if (Python.isStarted()) {
          Python.getInstance().getModule("pyrunner_bridge").callAttr("send_stdin", rawInput)
        }
      } catch (e: Exception) {
        appendSystemLine("\u001B[38;5;196m[input error] ${e.message}\u001B[0m")
      }
      return
    }

    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return
    appendSystemLine("\u001B[38;5;46m$\u001B[0m $trimmed")

    when (trimmed.lowercase()) {
      "start", "run" -> {
        startPythonSession(context)
        return
      }
      "restart" -> {
        restartPythonSession(context)
        return
      }
      "clear", "cls" -> {
        clearTerminal()
        return
      }
    }

    shellExecutor.execute {
      try {
        val workspace = ensureWorkspaceSynced(context)
        val py = ensurePythonStarted(context)
        val bridge = py.getModule("pyrunner_bridge")
        bridge.callAttr("run_shell_command", workspace.absolutePath, trimmed, BridgeCallback())
      } catch (e: Exception) {
        appendSystemLine("\u001B[38;5;196m[error] ${e.message}\u001B[0m")
      }
    }
  }

  fun setBackgroundServiceActive(active: Boolean) {
    _isBackgroundActive.value = active
  }

  fun executeInsideService(
    context: Context,
    extraArgs: List<String>,
    onNotificationUpdate: (String, String) -> Unit,
  ) {
    if (!sessionActive.compareAndSet(false, true)) {
      return
    }
    _sessionStartMillis.value = System.currentTimeMillis()
    _runnerStatus.value = RunnerStatus.INSTALLING
    _statusDetail.value = "Installing modules…"
    onNotificationUpdate("PyRunner · Installing", "Preparing modules…")

    try {
      val workspace = ensureWorkspaceSynced(context)
      val py = ensurePythonStarted(context)
      val bridge = py.getModule("pyrunner_bridge")
      val callback = BridgeCallback(onNotificationUpdate)
      bridge.callAttr(
        "start_session",
        workspace.absolutePath,
        extraArgs.toTypedArray(),
        callback,
      )
      if (_runnerStatus.value == RunnerStatus.RUNNING || _runnerStatus.value == RunnerStatus.INSTALLING) {
        _runnerStatus.value = RunnerStatus.STOPPED
        _statusDetail.value = "Stopped"
      }
    } catch (t: Throwable) {
      _runnerStatus.value = RunnerStatus.ERROR
      _statusDetail.value = t.message ?: "Runtime error"
      appendSystemLine("\u001B[38;5;196m[ERROR] ${t.message ?: "Execution failed"}\u001B[0m")
    } finally {
      sessionActive.set(false)
      _sessionStartMillis.value = null
    }
  }

  fun requestStopFromBridgeOnly() {
    try {
      if (Python.isStarted()) {
        Python.getInstance().getModule("pyrunner_bridge").callAttr("request_stop")
      }
    } catch (_: Exception) {
    }
  }

  fun isSessionActive(): Boolean = sessionActive.get()

  class BridgeCallback(
    private val onNotificationUpdate: ((String, String) -> Unit)? = null,
  ) {
    @Suppress("unused")
    fun onOutput(text: String) {
      appendRawOutput(text)
    }

    @Suppress("unused")
    fun onStateChanged(state: String, detail: String) {
      val mapped = when (state.uppercase()) {
        "INSTALLING" -> RunnerStatus.INSTALLING
        "RUNNING" -> RunnerStatus.RUNNING
        "STOPPED" -> RunnerStatus.STOPPED
        "ERROR" -> RunnerStatus.ERROR
        else -> RunnerStatus.IDLE
      }
      _runnerStatus.value = mapped
      if (detail.isNotBlank()) {
        _statusDetail.value = detail
      }
      when (mapped) {
        RunnerStatus.RUNNING ->
          onNotificationUpdate?.invoke("PyRunner · Running", "Active in background")
        RunnerStatus.INSTALLING ->
          onNotificationUpdate?.invoke("PyRunner · Preparing", detail)
        RunnerStatus.STOPPED ->
          onNotificationUpdate?.invoke("PyRunner · Stopped", detail)
        RunnerStatus.ERROR ->
          onNotificationUpdate?.invoke("PyRunner · Error", detail)
        RunnerStatus.IDLE -> Unit
      }
    }
  }
}
