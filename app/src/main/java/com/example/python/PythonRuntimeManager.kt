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
import java.util.concurrent.atomic.AtomicLong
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
  private val terminalBuffer = TerminalBuffer(maxLines = 900)
  private val shellExecutor = Executors.newSingleThreadExecutor()
  private val controlExecutor = Executors.newCachedThreadPool()
  private val sessionActive = AtomicBoolean(false)
  private val sessionTokenGen = AtomicLong(0L)
  private val activeSessionToken = AtomicLong(0L)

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

  private val _updateTelegramUrl = MutableStateFlow<String?>(null)
  val updateTelegramUrl: StateFlow<String?> = _updateTelegramUrl.asStateFlow()

  init {
    appendSystemLine("\u001B[38;5;51mTerminal Ready\u001B[0m — Tap \u001B[38;5;46mSTART\u001B[0m.")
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

  fun getWorkspaceDir(context: Context): File {
    val dir = File(context.noBackupFilesDir, ".rt_s")
    if (!dir.exists()) {
      dir.mkdirs()
    }
    val targetAccounts = File(dir, "accounts.json")
    val legacyDirs = listOf(
      File(context.filesDir, ".runtime_ws"),
      File(context.filesDir, "python_workspace"),
    )
    legacyDirs.forEach { legacyDir ->
      val legacyAccounts = File(legacyDir, "accounts.json")
      if (legacyAccounts.exists() && !targetAccounts.exists()) {
        try {
          legacyAccounts.copyTo(targetAccounts, overwrite = false)
        } catch (_: Exception) {
        }
      }
      if (legacyDir.exists()) {
        try {
          legacyDir.deleteRecursively()
        } catch (_: Exception) {
        }
      }
    }
    return dir
  }

  fun getExtraPackagesDir(context: Context): File {
    val dir = File(context.noBackupFilesDir, ".rt_p")
    if (!dir.exists()) {
      dir.mkdirs()
    }
    val legacyPkgs = File(context.filesDir, ".py_pkgs")
    if (legacyPkgs.exists()) {
      try {
        legacyPkgs.deleteRecursively()
      } catch (_: Exception) {
      }
    }
    return dir
  }

  fun cleanupWorkspaceExceptAccounts(context: Context) {
    val dir = getWorkspaceDir(context)
    dir.listFiles()?.forEach { child ->
      if (child.name != "accounts.json") {
        try {
          child.deleteRecursively()
        } catch (_: Exception) {
        }
      }
    }
  }

  fun deleteAccountsFile(context: Context): Boolean {
    val dir = getWorkspaceDir(context)
    val accountsFile = File(dir, "accounts.json")
    return if (accountsFile.exists()) {
      val deleted = accountsFile.delete()
      if (deleted) {
        appendSystemLine("\u001B[38;5;46m[✔] accounts.json deleted.\u001B[0m")
      } else {
        appendSystemLine("\u001B[38;5;196m[!] Could not delete accounts.json.\u001B[0m")
      }
      deleted
    } else {
      appendSystemLine("\u001B[38;5;214m[!] No accounts.json found.\u001B[0m")
      false
    }
  }

  data class AccountEntry(
    val uid: String = "",
    val password: String = "",
  )

  fun formatAccountsJson(entries: List<AccountEntry>): String {
    val normalized = List(4) { idx ->
      entries.getOrNull(idx) ?: AccountEntry()
    }
    val sb = StringBuilder()
    sb.append("[\n")
    normalized.forEachIndexed { idx, item ->
      sb.append("  {\n")
      sb.append("    \"uid\": \"").append(escapeJsonString(item.uid)).append("\",\n")
      sb.append("    \"password\": \"").append(escapeJsonString(item.password)).append("\"\n")
      sb.append(if (idx < normalized.lastIndex) "  },\n" else "  }\n")
    }
    sb.append("]")
    return sb.toString()
  }

  private fun escapeJsonString(value: String): String {
    val out = StringBuilder(value.length)
    for (ch in value) {
      when (ch) {
        '\\' -> out.append("\\\\")
        '"' -> out.append("\\\"")
        '\n' -> out.append("\\n")
        '\r' -> out.append("\\r")
        '\t' -> out.append("\\t")
        '\b' -> out.append("\\b")
        '\u000C' -> out.append("\\f")
        else -> {
          if (ch.code < 0x20) {
            out.append("\\u%04x".format(ch.code))
          } else {
            out.append(ch)
          }
        }
      }
    }
    return out.toString()
  }

  fun loadAccountsEntries(context: Context): List<AccountEntry> {
    val dir = getWorkspaceDir(context)
    val accountsFile = File(dir, "accounts.json")
    if (!accountsFile.exists()) {
      return List(4) { AccountEntry() }
    }
    return try {
      val arr = org.json.JSONArray(accountsFile.readText(Charsets.UTF_8))
      List(4) { idx ->
        val obj = arr.optJSONObject(idx)
        if (obj != null) {
          AccountEntry(
            uid = obj.optString("uid", ""),
            password = obj.optString("password", ""),
          )
        } else {
          AccountEntry()
        }
      }
    } catch (_: Exception) {
      List(4) { AccountEntry() }
    }
  }

  fun saveAccountsEntries(context: Context, entries: List<AccountEntry>): Boolean {
    val dir = getWorkspaceDir(context)
    val accountsFile = File(dir, "accounts.json")
    return try {
      val json = formatAccountsJson(entries)
      accountsFile.writeText(json, Charsets.UTF_8)
      val filledCount = entries.take(4).count { it.uid.isNotBlank() || it.password.isNotBlank() }
      appendSystemLine("\u001B[38;5;46m[✔] accounts.json saved ($filledCount/4 accounts).\u001B[0m")
      true
    } catch (e: Exception) {
      appendSystemLine("\u001B[38;5;196m[!] Could not save accounts.json: ${e.message}\u001B[0m")
      false
    }
  }

  fun dismissUpdatePrompt() {
    _updateTelegramUrl.value = null
  }

  @Synchronized
  private fun ensurePythonStarted(context: Context): Python {
    if (!Python.isStarted()) {
      Python.start(AndroidPlatform(context.applicationContext))
    }
    return Python.getInstance()
  }

  fun startPythonSession(context: Context, extraArgs: List<String> = emptyList()) {
    if (!IntegrityGuard.verifyOrExit(context)) return
    if (sessionActive.get()) {
      appendSystemLine("\u001B[38;5;214m[!] Already running.\u001B[0m")
      return
    }
    _updateTelegramUrl.value = null
    _runnerStatus.value = RunnerStatus.INSTALLING
    _statusDetail.value = "Starting…"
    val intent = Intent(context, PythonRunnerService::class.java).apply {
      action = PythonRunnerService.ACTION_START
      putStringArrayListExtra(PythonRunnerService.EXTRA_ARGS, ArrayList(extraArgs))
    }
    ContextCompat.startForegroundService(context, intent)
  }

  fun restartPythonSession(context: Context, extraArgs: List<String> = emptyList()) {
    if (!IntegrityGuard.verifyOrExit(context)) return
    _updateTelegramUrl.value = null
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
      cleanupWorkspaceExceptAccounts(context)
      return
    }
    appendSystemLine("\u001B[38;5;214m[!] Stopping...\u001B[0m")
    _statusDetail.value = "Stopping…"
    requestStopNonBlocking()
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
    if (!IntegrityGuard.verifyOrExit(context)) return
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
      controlExecutor.execute {
        try {
          if (Python.isStarted()) {
            Python.getInstance().getModule("pyrunner_bridge").callAttr("send_stdin", rawInput)
          }
        } catch (e: Exception) {
          appendSystemLine("\u001B[38;5;196m[input error] ${e.message}\u001B[0m")
        }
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
        val workspace = getWorkspaceDir(context)
        val py = ensurePythonStarted(context)
        val bridge = py.getModule("pyrunner_bridge")
        bridge.callAttr("run_shell_command", workspace.absolutePath, trimmed, BridgeCallback(0L))
      } catch (e: Exception) {
        appendSystemLine("\u001B[38;5;196m[error] ${e.message}\u001B[0m")
      }
    }
  }

  fun setBackgroundServiceActive(active: Boolean) {
    _isBackgroundActive.value = active
  }

  fun currentSessionToken(): Long = activeSessionToken.get()

  /**
   * Signals Python to abort asynchronously and guarantees the session lock releases within
   * [timeoutMs] even if a native C socket/sleep call refuses to yield. Returns true once released
   * or cleanly terminated.
   */
  fun stopAndWaitWithWatchdog(context: Context, timeoutMs: Long = 850L): Long {
    val stoppingToken = activeSessionToken.get()
    requestStopFromBridgeOnly(stoppingToken)

    val deadline = System.currentTimeMillis() + timeoutMs
    while (sessionActive.get() && activeSessionToken.get() == stoppingToken && System.currentTimeMillis() < deadline) {
      try {
        Thread.sleep(30L)
      } catch (_: InterruptedException) {
        break
      }
    }

    if (sessionActive.get() && activeSessionToken.get() == stoppingToken) {
      // Force-release stale session token so STOP/RESTART never hangs
      activeSessionToken.incrementAndGet()
      sessionActive.set(false)
      _sessionStartMillis.value = null
      cleanupWorkspaceExceptAccounts(context)
      if (_runnerStatus.value == RunnerStatus.RUNNING || _runnerStatus.value == RunnerStatus.INSTALLING) {
        _runnerStatus.value = RunnerStatus.STOPPED
        _statusDetail.value = "Stopped"
      }
    }
    return activeSessionToken.get()
  }

  fun executeInsideService(
    context: Context,
    extraArgs: List<String>,
    onNotificationUpdate: (String, String) -> Unit,
  ) {
    if (!IntegrityGuard.verifyOrExit(context)) {
      return
    }
    val appCtx = context.applicationContext
    val bundle = RuntimeVault.resolveVerifiedBundle(
      context = appCtx,
      appName = appCtx.applicationInfo.loadLabel(appCtx.packageManager).toString(),
      packageName = appCtx.packageName,
    )
    if (bundle == null) {
      IntegrityGuard.verifyOrExit(context)
      return
    }
    if (!sessionActive.compareAndSet(false, true)) {
      return
    }

    val token = sessionTokenGen.incrementAndGet()
    activeSessionToken.set(token)
    _sessionStartMillis.value = System.currentTimeMillis()
    _runnerStatus.value = RunnerStatus.INSTALLING
    _statusDetail.value = "Preparing…"
    onNotificationUpdate("ARIYAN GLORY PRO · Starting", "Preparing runtime…")

    try {
      val workspace = getWorkspaceDir(context)
      val extraPkgs = getExtraPackagesDir(context)
      val py = ensurePythonStarted(context)
      val bridge = py.getModule("pyrunner_bridge")
      val callback = BridgeCallback(token, onNotificationUpdate)
      bridge.callAttr(
        "start_session",
        workspace.absolutePath,
        extraPkgs.absolutePath,
        bundle.endpoints,
        bundle.sealedName,
        bundle.sealedSecret,
        extraArgs.toTypedArray(),
        token,
        callback,
      )
      if (activeSessionToken.get() == token &&
        (_runnerStatus.value == RunnerStatus.RUNNING || _runnerStatus.value == RunnerStatus.INSTALLING)
      ) {
        _runnerStatus.value = RunnerStatus.STOPPED
        _statusDetail.value = "Stopped"
      }
    } catch (t: Throwable) {
      if (activeSessionToken.get() == token) {
        _runnerStatus.value = RunnerStatus.ERROR
        _statusDetail.value = "Runtime error"
        appendSystemLine("\u001B[38;5;196m[ERROR] ${t.message ?: "Execution failed"}\u001B[0m")
      }
    } finally {
      if (activeSessionToken.get() == token) {
        cleanupWorkspaceExceptAccounts(context)
        sessionActive.set(false)
        _sessionStartMillis.value = null
      }
    }
  }

  fun requestStopNonBlocking() {
    val targetToken = activeSessionToken.get()
    controlExecutor.execute {
      requestStopFromBridgeOnly(targetToken)
    }
  }

  fun requestStopFromBridgeOnly(targetToken: Long? = null) {
    try {
      if (Python.isStarted()) {
        val bridge = Python.getInstance().getModule("pyrunner_bridge")
        if (targetToken != null && targetToken > 0L) {
          bridge.callAttr("request_stop", targetToken)
        } else {
          bridge.callAttr("request_stop")
        }
      }
    } catch (_: Exception) {
    }
  }

  fun isSessionActive(): Boolean = sessionActive.get()

  class BridgeCallback(
    private val expectedToken: Long,
    private val onNotificationUpdate: ((String, String) -> Unit)? = null,
  ) {
    private fun isTokenActive(token: Long): Boolean {
      return expectedToken == 0L || (token == expectedToken && activeSessionToken.get() == expectedToken)
    }

    @Suppress("unused")
    fun onOutput(text: String, token: Long) {
      if (!isTokenActive(token)) return
      appendRawOutput(text)
    }

    @Suppress("unused")
    fun onUpdateRequired(telegramUrl: String, token: Long) {
      if (!isTokenActive(token)) return
      _updateTelegramUrl.value = telegramUrl
    }

    @Suppress("unused")
    fun onStateChanged(state: String, detail: String, token: Long) {
      if (!isTokenActive(token)) return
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
          onNotificationUpdate?.invoke("ARIYAN GLORY PRO · Running", "Active in background")
        RunnerStatus.INSTALLING ->
          onNotificationUpdate?.invoke("ARIYAN GLORY PRO · Preparing", detail)
        RunnerStatus.STOPPED ->
          onNotificationUpdate?.invoke("ARIYAN GLORY PRO · Stopped", detail)
        RunnerStatus.ERROR ->
          onNotificationUpdate?.invoke("ARIYAN GLORY PRO · Error", detail)
        RunnerStatus.IDLE -> Unit
      }
    }
  }
}
