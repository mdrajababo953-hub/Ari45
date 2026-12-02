package com.example.ui

import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.provider.Settings
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.firebase.BlockedDeviceRecord
import com.example.firebase.DevicePresenceRecord
import com.example.firebase.GlobalAppConfigRecord
import com.example.firebase.VipAccessState
import com.example.firebase.VipActivationFailure
import com.example.firebase.VipAndPresenceRepository
import com.example.firebase.VipKeyRecord
import com.example.firebase.consumePendingGoogleAuthIfAny
import com.example.firebase.onGoogleAdminBrowserLoginClicked
import com.example.firebase.onGoogleAdminLoginClicked
import com.example.firebase.signOutFromFirebase
import com.example.python.PythonRuntimeManager
import com.example.python.RunnerStatus
import com.example.python.RuntimeVault
import com.example.python.TerminalLine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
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
  val vipState: VipAccessState = VipAccessState(),
  val vipErrorMessage: String? = null,
  val liveUserCount: Int = 1,
  val adminKeys: List<VipKeyRecord> = emptyList(),
  val adminOnlineDevices: List<DevicePresenceRecord> = emptyList(),
  val adminBlockedDevices: List<BlockedDeviceRecord> = emptyList(),
  val adminNotice: String? = null,
  val globalConfig: GlobalAppConfigRecord = GlobalAppConfigRecord(),
  val isAdminPanelUnlocked: Boolean = false,
  val isAdminAuthInProgress: Boolean = false,
  val showAdminDialog: Boolean = false,
  val showAuthCancelledDialog: Boolean = false,
  val authCancelledDiagnostic: String? = null,
  val nonAdminDeniedEmail: String? = null,
  val adminAuthError: String? = null,
  val adminUnlockError: String? = null,
  val adminLockoutSeconds: Int = 0,
) {
  val isRunningOrInstalling: Boolean
    get() = runnerStatus == RunnerStatus.RUNNING || runnerStatus == RunnerStatus.INSTALLING
}

class PyRunnerViewModel(
  private val app: Application,
  private val repo: VipAndPresenceRepository,
) : ViewModel() {

  private val deviceShieldId: String = repo.computeDeviceShieldId(app)
  private val deviceName: String = repo.computeReadableDeviceName()

  private val commandInputFlow = MutableStateFlow("")
  private val elapsedSecondsFlow = MutableStateFlow(0L)
  private val overlayPermissionFlow = MutableStateFlow(Settings.canDrawOverlays(app))
  private val vipStateFlow = MutableStateFlow(
    VipAccessState(
      deviceShieldId = deviceShieldId,
      deviceName = deviceName,
    ),
  )
  private val vipErrorFlow = MutableStateFlow<String?>(null)
  private val liveUserCountFlow = MutableStateFlow(1)
  private val adminKeysFlow = MutableStateFlow<List<VipKeyRecord>>(emptyList())
  private val adminOnlineDevicesFlow = MutableStateFlow<List<DevicePresenceRecord>>(emptyList())
  private val adminBlockedDevicesFlow = MutableStateFlow<List<BlockedDeviceRecord>>(emptyList())
  private val adminNoticeFlow = MutableStateFlow<String?>(null)
  private val globalConfigFlow = MutableStateFlow(GlobalAppConfigRecord())
  private val isAdminUnlockedFlow = MutableStateFlow(false)
  private val isAdminAuthInProgressFlow = MutableStateFlow(false)
  private val showAdminDialogFlow = MutableStateFlow(false)
  private val showAuthCancelledDialogFlow = MutableStateFlow(false)
  private val authCancelledDiagnosticFlow = MutableStateFlow<String?>(null)
  private val nonAdminDeniedEmailFlow = MutableStateFlow<String?>(null)
  private val adminAuthErrorFlow = MutableStateFlow<String?>(null)
  private val adminUnlockErrorFlow = MutableStateFlow<String?>(null)
  private val adminLockoutSecondsFlow = MutableStateFlow(0)

  private var boundKeyObserveJob: Job? = null
  private var blockedObserveJob: Job? = null
  private var liveCountJob: Job? = null
  private var globalConfigJob: Job? = null
  private var adminKeysJob: Job? = null
  private var adminPresenceJob: Job? = null
  private var adminBlockedJob: Job? = null
  private var failedPasscodeAttempts: Int = 0
  @Volatile private var hasIncrementedPresence: Boolean = false
  @Volatile private var isDisposing: Boolean = false

  private val baseRunnerFlow = combine(
    PythonRuntimeManager.runnerStatus,
    PythonRuntimeManager.statusDetail,
    PythonRuntimeManager.terminalLines,
    PythonRuntimeManager.isBackgroundActive,
    PythonRuntimeManager.isOverlayVisible,
  ) { status, detail, lines, bgActive, overlayVis ->
    BaseRunnerSnapshot(
      runnerStatus = status,
      statusDetail = detail,
      terminalLines = lines,
      isBackgroundActive = bgActive,
      isOverlayVisible = overlayVis,
    )
  }

  private val adminSecurityFlow = combine(
    globalConfigFlow,
    isAdminUnlockedFlow,
    adminUnlockErrorFlow,
    adminLockoutSecondsFlow,
    adminBlockedDevicesFlow,
  ) { config, unlocked, unlockErr, lockoutSec, blockedList ->
    AdminSecuritySnapshot(
      globalConfig = config,
      isAdminPanelUnlocked = unlocked,
      adminUnlockError = unlockErr,
      adminLockoutSeconds = lockoutSec,
      adminBlockedDevices = blockedList,
    )
  }

  private val authUiFlow = combine<Any?, AdminAuthUiSnapshot>(
    isAdminAuthInProgressFlow,
    showAdminDialogFlow,
    showAuthCancelledDialogFlow,
    authCancelledDiagnosticFlow,
    nonAdminDeniedEmailFlow,
    adminAuthErrorFlow,
  ) { values ->
    AdminAuthUiSnapshot(
      isAdminAuthInProgress = values[0] as Boolean,
      showAdminDialog = values[1] as Boolean,
      showAuthCancelledDialog = values[2] as Boolean,
      authCancelledDiagnostic = values[3] as String?,
      nonAdminDeniedEmail = values[4] as String?,
      adminAuthError = values[5] as String?,
    )
  }

  private val firebaseMetaFlow = combine(
    vipStateFlow,
    vipErrorFlow,
    liveUserCountFlow,
    adminKeysFlow,
    adminOnlineDevicesFlow,
    adminNoticeFlow,
    adminSecurityFlow,
    authUiFlow,
  ) { values ->
    @Suppress("UNCHECKED_CAST")
    FirebaseMetaSnapshot(
      vipState = values[0] as VipAccessState,
      vipErrorMessage = values[1] as String?,
      liveUserCount = values[2] as Int,
      adminKeys = values[3] as List<VipKeyRecord>,
      adminOnlineDevices = values[4] as List<DevicePresenceRecord>,
      adminNotice = values[5] as String?,
      security = values[6] as AdminSecuritySnapshot,
      authUi = values[7] as AdminAuthUiSnapshot,
    )
  }

  val uiState: StateFlow<PyRunnerUiState> =
    combine(
      baseRunnerFlow,
      PythonRuntimeManager.floatingModeEnabled,
      overlayPermissionFlow,
      elapsedSecondsFlow,
      commandInputFlow,
      PythonRuntimeManager.updateTelegramUrl,
      firebaseMetaFlow,
    ) { values ->
      val base = values[0] as BaseRunnerSnapshot
      val floatEnabled = values[1] as Boolean
      val hasPerm = values[2] as Boolean
      val elapsed = values[3] as Long
      val input = values[4] as String
      val updateUrl = values[5] as String?
      val meta = values[6] as FirebaseMetaSnapshot
      PyRunnerUiState(
        runnerStatus = base.runnerStatus,
        statusDetail = base.statusDetail,
        terminalLines = base.terminalLines,
        isBackgroundActive = base.isBackgroundActive,
        isOverlayVisible = base.isOverlayVisible,
        floatingModeEnabled = floatEnabled,
        hasOverlayPermission = hasPerm,
        elapsedSeconds = elapsed,
        commandInput = input,
        updateTelegramUrl = updateUrl,
        vipState = meta.vipState,
        vipErrorMessage = meta.vipErrorMessage,
        liveUserCount = meta.liveUserCount,
        adminKeys = meta.adminKeys,
        adminOnlineDevices = meta.adminOnlineDevices,
        adminBlockedDevices = meta.security.adminBlockedDevices,
        adminNotice = meta.adminNotice,
        globalConfig = meta.security.globalConfig,
        isAdminPanelUnlocked = meta.security.isAdminPanelUnlocked,
        isAdminAuthInProgress = meta.authUi.isAdminAuthInProgress,
        showAdminDialog = meta.authUi.showAdminDialog,
        showAuthCancelledDialog = meta.authUi.showAuthCancelledDialog,
        authCancelledDiagnostic = meta.authUi.authCancelledDiagnostic,
        nonAdminDeniedEmail = meta.authUi.nonAdminDeniedEmail,
        adminAuthError = meta.authUi.adminAuthError,
        adminUnlockError = meta.security.adminUnlockError,
        adminLockoutSeconds = meta.security.adminLockoutSeconds,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = PyRunnerUiState(
        hasOverlayPermission = Settings.canDrawOverlays(app),
        vipState = VipAccessState(deviceShieldId = deviceShieldId, deviceName = deviceName),
      ),
    )

  init {
    startElapsedAndVipCountdownTicker()
    observeGlobalLiveCount()
    observeGlobalAppConfig()
    observeMyDeviceBlockedStatus()
    refreshVipStatusAndSync(startPresenceAfter = true)
  }

  private fun startElapsedAndVipCountdownTicker() {
    viewModelScope.launch {
      var ticks = 0
      while (isActive) {
        val startedAt = PythonRuntimeManager.sessionStartMillis.value
        elapsedSecondsFlow.value =
          if (startedAt != null) ((System.currentTimeMillis() - startedAt) / 1000L).coerceAtLeast(0L)
          else 0L

        val curLock = adminLockoutSecondsFlow.value
        if (curLock > 0) {
          adminLockoutSecondsFlow.value = (curLock - 1).coerceAtLeast(0)
        }

        val curVip = vipStateFlow.value
        if (curVip.vipActive && curVip.expiresAtServerMs > 0L) {
          val estimatedServerNow = System.currentTimeMillis() + curVip.serverClockOffsetMs
          val rem = ((curVip.expiresAtServerMs - estimatedServerNow) / 1000L).coerceAtLeast(0L)
          if (rem <= 0L) {
            revokeLocalVipState()
          } else if (rem != curVip.remainingSeconds) {
            vipStateFlow.update { it.copy(remainingSeconds = rem) }
          }
        }

        ticks++
        if (ticks % 30 == 0 && !isDisposing && curVip.vipActive) {
          refreshVipStatusSilent()
        }
        delay(1_000L)
      }
    }
  }

  private fun observeGlobalLiveCount() {
    liveCountJob?.cancel()
    liveCountJob = viewModelScope.launch {
      try {
        repo.observeLiveOnlineCount().collect { count ->
          liveUserCountFlow.value = count.coerceAtLeast(1)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
      }
    }
  }

  private fun observeGlobalAppConfig() {
    globalConfigJob?.cancel()
    globalConfigJob = viewModelScope.launch {
      try {
        repo.observeGlobalConfig().collect { config ->
          globalConfigFlow.value = config
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
      }
    }
  }

  private fun observeMyDeviceBlockedStatus() {
    blockedObserveJob?.cancel()
    blockedObserveJob = viewModelScope.launch {
      try {
        repo.observeMyBlockedStatus(deviceShieldId).collect { record ->
          val curAdmin = vipStateFlow.value.isAdmin
          val blockedNow = record?.blocked == true && !curAdmin
          vipStateFlow.update {
            it.copy(
              isBlocked = blockedNow,
              blockReason = if (blockedNow) record.reason else "",
            )
          }
          if (blockedNow && PythonRuntimeManager.isSessionActive()) {
            PythonRuntimeManager.stopPythonSession(app, keepOverlayIfShowing = false)
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
      }
    }
  }

  private fun refreshVipStatusAndSync(startPresenceAfter: Boolean) {
    viewModelScope.launch {
      if (repo.checkIsAdmin()) {
        vipStateFlow.update {
          it.copy(
            isAdmin = true,
            adminEmail = repo.currentAdminEmail(),
            isBlocked = false,
            blockReason = "",
          )
        }
        isAdminUnlockedFlow.value = true
        startAdminCollectors()
      }
      val result = repo.verifyCurrentVipAccess(deviceShieldId, deviceName)
      result.onSuccess { verified ->
        applyVerifiedVipState(verified)
        if (verified.isAdmin) {
          isAdminUnlockedFlow.value = true
          startAdminCollectors()
        }
      }
      if (startPresenceAfter) {
        startPresenceHeartbeatLoop()
      }
    }
  }

  private fun refreshVipStatusSilent() {
    viewModelScope.launch {
      repo.verifyCurrentVipAccess(deviceShieldId, deviceName).onSuccess { verified ->
        applyVerifiedVipState(verified)
        if (verified.isAdmin) {
          startAdminCollectors()
        }
      }
    }
  }

  private fun applyVerifiedVipState(verified: VipAccessState) {
    vipStateFlow.value = verified
    PythonRuntimeManager.setVipAccessGrant(
      active = verified.vipActive,
      expiresAtServerMs = verified.expiresAtServerMs,
      serverClockOffsetMs = verified.serverClockOffsetMs,
    )
    if (verified.vipActive && verified.activeKey.isNotBlank()) {
      watchBoundKey(verified.activeKey)
    } else {
      boundKeyObserveJob?.cancel()
      boundKeyObserveJob = null
    }
  }

  private fun revokeLocalVipState() {
    boundKeyObserveJob?.cancel()
    boundKeyObserveJob = null
    PythonRuntimeManager.setVipAccessGrant(false, 0L, 0L)
    vipStateFlow.update {
      it.copy(
        vipActive = false,
        activeKey = "",
        expiresAtServerMs = 0L,
        remainingSeconds = 0L,
      )
    }
  }

  private fun watchBoundKey(keyId: String) {
    boundKeyObserveJob?.cancel()
    boundKeyObserveJob = viewModelScope.launch {
      try {
        repo.observeBoundVipKey(keyId).collect { record ->
          val cur = vipStateFlow.value
          if (record == null || !record.active || record.usedByDeviceId != deviceShieldId) {
            revokeLocalVipState()
          } else {
            val redeemedMs = record.redeemedAt?.toDate()?.time ?: 0L
            val durationHours = record.durationHours.coerceIn(1L, 8760L)
            val expiresMs = redeemedMs + durationHours * 3_600_000L
            val serverNow = System.currentTimeMillis() + cur.serverClockOffsetMs
            if (redeemedMs > 0L && serverNow >= expiresMs) {
              revokeLocalVipState()
            }
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
      }
    }
  }

  private fun startPresenceHeartbeatLoop() {
    viewModelScope.launch {
      var lastSessionState = PythonRuntimeManager.runnerStatus.value.name
      var lastVip = vipStateFlow.value.vipActive
      var lastKey = vipStateFlow.value.activeKey

      suspend fun sendBeat(forceIncrementIfNeeded: Boolean) {
        if (isDisposing) return
        val cur = vipStateFlow.value
        val res = repo.upsertDevicePresenceHeartbeat(
          deviceId = deviceShieldId,
          deviceName = deviceName,
          vipActive = cur.vipActive,
          activeVipKey = cur.activeKey,
          sessionState = PythonRuntimeManager.runnerStatus.value.name,
          incrementGlobalCount = forceIncrementIfNeeded && !hasIncrementedPresence,
        )
        res.onSuccess { didInc ->
          if (didInc) {
            hasIncrementedPresence = true
          }
        }
      }

      sendBeat(forceIncrementIfNeeded = true)

      var secondsSinceBeat = 0
      while (isActive && !isDisposing) {
        delay(5_000L)
        secondsSinceBeat += 5
        val curState = PythonRuntimeManager.runnerStatus.value.name
        val cur = vipStateFlow.value
        if (secondsSinceBeat >= 45 || curState != lastSessionState || cur.vipActive != lastVip || cur.activeKey != lastKey) {
          lastSessionState = curState
          lastVip = cur.vipActive
          lastKey = cur.activeKey
          secondsSinceBeat = 0
          sendBeat(forceIncrementIfNeeded = !hasIncrementedPresence)
        }
      }
    }
  }

  private fun startAdminCollectors() {
    if (adminKeysJob == null) {
      adminKeysJob = viewModelScope.launch {
        try {
          repo.observeAdminVipKeys().collect { keys ->
            adminKeysFlow.value = keys
          }
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
        }
      }
    }
    if (adminPresenceJob == null) {
      adminPresenceJob = viewModelScope.launch {
        try {
          repo.observeAdminOnlineDevices().collect { devices ->
            val serverNow = System.currentTimeMillis() + vipStateFlow.value.serverClockOffsetMs
            val freshDevices = devices.filter { dev ->
              val seenMs = dev.lastSeen?.toDate()?.time ?: serverNow
              (serverNow - seenMs) <= 150_000L
            }
            adminOnlineDevicesFlow.value = freshDevices
            val expectedCount = freshDevices.size.coerceAtLeast(1)
            if (liveUserCountFlow.value != expectedCount) {
              repo.reconcileAdminLiveCount(expectedCount)
            }
          }
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
        }
      }
    }
    if (adminBlockedJob == null) {
      adminBlockedJob = viewModelScope.launch {
        try {
          repo.observeAdminBlockedDevices().collect { blocked ->
            adminBlockedDevicesFlow.value = blocked.filter { it.blocked }
          }
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
        }
      }
    }
  }

  fun onHeaderLoginClicked(
    activityContext: Context,
    credentialManager: CredentialManager,
  ) {
    if (vipStateFlow.value.isAdmin) {
      showAdminDialogFlow.value = true
      return
    }
    if (isAdminAuthInProgressFlow.value) return
    showAuthCancelledDialogFlow.value = false
    authCancelledDiagnosticFlow.value = null
    adminAuthErrorFlow.value = null
    nonAdminDeniedEmailFlow.value = null
    isAdminAuthInProgressFlow.value = true

    onGoogleAdminLoginClicked(
      context = activityContext,
      credentialManager = credentialManager,
      repo = repo,
      scope = viewModelScope,
      onAdminAuthSuccess = { email ->
        handleAdminSignedIn(email)
      },
      onNotAdmin = { attemptedEmail ->
        isAdminAuthInProgressFlow.value = false
        showAuthCancelledDialogFlow.value = false
        nonAdminDeniedEmailFlow.value = attemptedEmail.ifBlank { "Public Gmail" }
      },
      onAuthError = { msg ->
        isAdminAuthInProgressFlow.value = false
        showAuthCancelledDialogFlow.value = false
        adminAuthErrorFlow.value = msg
      },
      onAuthCancelled = { diag ->
        isAdminAuthInProgressFlow.value = false
        authCancelledDiagnosticFlow.value = diag
        showAuthCancelledDialogFlow.value = true
      },
    )
  }

  fun onBrowserAdminLoginClicked(activityContext: Context) {
    if (vipStateFlow.value.isAdmin) {
      showAdminDialogFlow.value = true
      return
    }
    val activity = activityContext as? Activity
    if (activity == null) {
      adminAuthErrorFlow.value = "Activity context unavailable for browser login."
      return
    }
    if (isAdminAuthInProgressFlow.value) return
    showAuthCancelledDialogFlow.value = false
    authCancelledDiagnosticFlow.value = null
    adminAuthErrorFlow.value = null
    nonAdminDeniedEmailFlow.value = null
    isAdminAuthInProgressFlow.value = true

    onGoogleAdminBrowserLoginClicked(
      activity = activity,
      repo = repo,
      scope = viewModelScope,
      onAdminAuthSuccess = { email ->
        handleAdminSignedIn(email)
      },
      onNotAdmin = { attemptedEmail ->
        isAdminAuthInProgressFlow.value = false
        showAuthCancelledDialogFlow.value = false
        nonAdminDeniedEmailFlow.value = attemptedEmail.ifBlank { "Public Gmail" }
      },
      onAuthError = { msg ->
        isAdminAuthInProgressFlow.value = false
        showAuthCancelledDialogFlow.value = false
        adminAuthErrorFlow.value = msg
      },
    )
  }

  fun checkPendingGoogleLogin() {
    viewModelScope.launch {
      consumePendingGoogleAuthIfAny(
        repo = repo,
        onAdminAuthSuccess = { email -> handleAdminSignedIn(email) },
        onNotAdmin = { attemptedEmail ->
          nonAdminDeniedEmailFlow.value = attemptedEmail.ifBlank { "Public Gmail" }
        },
      )
    }
  }

  private fun handleAdminSignedIn(email: String) {
    isAdminAuthInProgressFlow.value = false
    showAuthCancelledDialogFlow.value = false
    authCancelledDiagnosticFlow.value = null
    vipStateFlow.update {
      it.copy(
        isAdmin = true,
        adminEmail = email,
        isBlocked = false,
        blockReason = "",
      )
    }
    isAdminUnlockedFlow.value = true
    startAdminCollectors()
    showAdminDialogFlow.value = true
  }

  fun dismissAuthCancelledDialog() {
    showAuthCancelledDialogFlow.value = false
  }

  fun dismissNonAdminDialog() {
    nonAdminDeniedEmailFlow.value = null
  }

  fun dismissAdminAuthError() {
    adminAuthErrorFlow.value = null
  }

  fun openAdminDialog() {
    if (vipStateFlow.value.isAdmin) {
      showAdminDialogFlow.value = true
    }
  }

  fun closeAdminDialog() {
    showAdminDialogFlow.value = false
    adminUnlockErrorFlow.value = null
    adminNoticeFlow.value = null
  }

  fun signOutAdmin(credentialManager: CredentialManager) {
    showAdminDialogFlow.value = false
    isAdminUnlockedFlow.value = false
    adminKeysJob?.cancel()
    adminKeysJob = null
    adminPresenceJob?.cancel()
    adminPresenceJob = null
    adminBlockedJob?.cancel()
    adminBlockedJob = null
    adminKeysFlow.value = emptyList()
    adminOnlineDevicesFlow.value = emptyList()
    adminBlockedDevicesFlow.value = emptyList()
    vipStateFlow.update { it.copy(isAdmin = false, adminEmail = "") }
    signOutFromFirebase(
      credentialManager = credentialManager,
      scope = viewModelScope,
    )
  }

  fun clearVipError() {
    vipErrorFlow.value = null
  }

  fun clearAdminUnlockError() {
    adminUnlockErrorFlow.value = null
  }

  fun clearAdminNotice() {
    adminNoticeFlow.value = null
  }

  fun unlockAdminPanel(passcode: String) {
    val clean = passcode.trim()
    if (clean.isEmpty()) {
      adminUnlockErrorFlow.value = app.getString(R.string.admin_empty_passcode)
      return
    }
    if (adminLockoutSecondsFlow.value > 0) {
      adminUnlockErrorFlow.value = "Too many wrong attempts. Wait ${adminLockoutSecondsFlow.value}s."
      return
    }
    viewModelScope.launch {
      val isAdminGoogle = repo.checkIsAdmin()
      if (!isAdminGoogle) {
        adminUnlockErrorFlow.value = app.getString(R.string.non_admin_message)
        return@launch
      }
      val validPass = RuntimeVault.verifyAdminPasscode(app, clean)
      if (!validPass) {
        failedPasscodeAttempts++
        if (failedPasscodeAttempts >= 5) {
          failedPasscodeAttempts = 0
          adminLockoutSecondsFlow.value = 30
          adminUnlockErrorFlow.value = "Too many wrong attempts. Locked for 30s."
        } else {
          adminUnlockErrorFlow.value = app.getString(R.string.admin_wrong_passcode)
        }
        return@launch
      }
      failedPasscodeAttempts = 0
      adminUnlockErrorFlow.value = null
      startAdminCollectors()
      isAdminUnlockedFlow.value = true
    }
  }

  fun lockAdminPanel() {
    isAdminUnlockedFlow.value = false
    adminUnlockErrorFlow.value = null
  }

  fun activateVipKey(rawKey: String) {
    val clean = rawKey.trim()
    if (clean.isEmpty()) return
    vipErrorFlow.value = null
    vipStateFlow.update { it.copy(isVerifying = true) }
    viewModelScope.launch {
      val result = repo.activateVipKey(clean, deviceShieldId, deviceName)
      result.onSuccess { activated ->
        vipStateFlow.value = activated.copy(isVerifying = false)
        applyVerifiedVipState(activated)
        if (activated.isAdmin) {
          startAdminCollectors()
        }
        repo.upsertDevicePresenceHeartbeat(
          deviceId = deviceShieldId,
          deviceName = deviceName,
          vipActive = true,
          activeVipKey = activated.activeKey,
          sessionState = PythonRuntimeManager.runnerStatus.value.name,
          incrementGlobalCount = !hasIncrementedPresence,
        )
      }.onFailure { err ->
        vipStateFlow.update { it.copy(isVerifying = false) }
        vipErrorFlow.value = when (err) {
          is VipActivationFailure -> err.message
          else -> err.localizedMessage ?: "Failed to verify VIP key. Please check connection."
        }
      }
    }
  }

  fun adminCreateKey(customKey: String, durationHours: Long, note: String) {
    adminNoticeFlow.value = null
    viewModelScope.launch {
      val res = repo.createAdminVipKey(
        customKey = customKey,
        durationHours = durationHours,
        note = note,
      )
      res.onSuccess { createdKey ->
        adminNoticeFlow.value = "Created ${durationHours}h key: $createdKey"
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to create key"
      }
    }
  }

  fun adminBulkCreateKeys(count: Int, durationHours: Long, note: String) {
    adminNoticeFlow.value = null
    viewModelScope.launch {
      val res = repo.bulkCreateAdminVipKeys(
        count = count,
        durationHours = durationHours,
        note = note,
      )
      res.onSuccess { createdKeys ->
        val joined = createdKeys.joinToString("\n")
        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("VIP Keys", joined))
        adminNoticeFlow.value = "Created & copied ${createdKeys.size} keys (${durationHours}h each)"
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Bulk generation failed"
      }
    }
  }

  fun adminToggleKey(keyId: String, active: Boolean) {
    viewModelScope.launch {
      repo.setAdminKeyActive(keyId, active).onSuccess {
        adminNoticeFlow.value = if (active) "Enabled $keyId" else "Disabled $keyId"
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to update key"
      }
    }
  }

  fun adminDeleteKey(keyId: String) {
    viewModelScope.launch {
      repo.deleteAdminKey(keyId).onSuccess {
        adminNoticeFlow.value = "Deleted key $keyId"
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to delete key"
      }
    }
  }

  fun adminRevokeDeviceVip(targetDeviceId: String, targetDeviceName: String) {
    viewModelScope.launch {
      repo.adminRevokeDeviceVip(targetDeviceId).onSuccess { keyId ->
        val label = targetDeviceName.ifBlank { targetDeviceId.take(8) }
        adminNoticeFlow.value = if (keyId.isNotBlank()) {
          "Revoked VIP ($keyId) on $label"
        } else {
          "Cleared VIP state on $label"
        }
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to revoke VIP"
      }
    }
  }

  fun adminBlockDevice(targetDeviceId: String, targetDeviceName: String) {
    viewModelScope.launch {
      repo.adminBlockDevice(
        targetDeviceId = targetDeviceId,
        targetDeviceName = targetDeviceName,
        reason = "Blocked by Admin",
      ).onSuccess {
        adminNoticeFlow.value = "Blocked device: $targetDeviceName"
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to block device"
      }
    }
  }

  fun adminUnblockDevice(targetDeviceId: String, targetDeviceName: String) {
    viewModelScope.launch {
      repo.adminUnblockDevice(targetDeviceId).onSuccess {
        adminNoticeFlow.value = "Unblocked device: $targetDeviceName"
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to unblock device"
      }
    }
  }

  fun adminUpdateGlobalConfig(
    maintenanceMode: Boolean,
    vipOnlyLaunch: Boolean,
    announcement: String,
  ) {
    adminNoticeFlow.value = null
    viewModelScope.launch {
      repo.updateGlobalAppConfig(
        maintenanceMode = maintenanceMode,
        vipOnlyLaunch = vipOnlyLaunch,
        announcement = announcement,
      ).onSuccess {
        adminNoticeFlow.value = "Global server settings saved"
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to update config"
      }
    }
  }

  fun adminReconcileLiveCountNow() {
    viewModelScope.launch {
      val count = adminOnlineDevicesFlow.value.size.coerceAtLeast(1)
      repo.reconcileAdminLiveCount(count)
      adminNoticeFlow.value = "Live counter synced to $count"
    }
  }

  fun refreshOverlayPermission() {
    overlayPermissionFlow.value = Settings.canDrawOverlays(app)
  }

  fun onCommandInputChange(value: String) {
    commandInputFlow.value = value
  }

  fun startSession() {
    val cfg = globalConfigFlow.value
    val vip = vipStateFlow.value
    if (vip.isBlocked && !vip.isAdmin) {
      return
    }
    if (cfg.maintenanceMode && !vip.isAdmin) {
      return
    }
    if (cfg.vipOnlyLaunch && !vip.vipActive && !vip.isAdmin) {
      vipErrorFlow.value = app.getString(R.string.vip_only_required)
      return
    }
    PythonRuntimeManager.startPythonSession(app)
  }

  fun stopSession() {
    PythonRuntimeManager.stopPythonSession(app, keepOverlayIfShowing = true)
  }

  fun restartSession() {
    val cfg = globalConfigFlow.value
    val vip = vipStateFlow.value
    if (vip.isBlocked && !vip.isAdmin) {
      return
    }
    if (cfg.maintenanceMode && !vip.isAdmin) {
      return
    }
    if (cfg.vipOnlyLaunch && !vip.vipActive && !vip.isAdmin) {
      vipErrorFlow.value = app.getString(R.string.vip_only_required)
      return
    }
    PythonRuntimeManager.restartPythonSession(app)
  }

  fun deleteAccounts() {
    PythonRuntimeManager.deleteAccountsFile(app)
  }

  fun clearConsole() {
    PythonRuntimeManager.clearTerminal()
  }

  fun sendQuickInput(input: String) {
    PythonRuntimeManager.sendCommand(app, input)
  }

  fun dismissUpdatePrompt() {
    PythonRuntimeManager.dismissUpdatePrompt()
  }

  fun toggleFloatingOverlay() {
    if (!Settings.canDrawOverlays(app)) return
    if (PythonRuntimeManager.isOverlayVisible.value) {
      PythonRuntimeManager.hideFloatingOverlay(app)
    } else {
      PythonRuntimeManager.showFloatingOverlay(app)
    }
  }

  fun onAppMovedToBackground() {
    if (
      Settings.canDrawOverlays(app) &&
      PythonRuntimeManager.floatingModeEnabled.value &&
      (PythonRuntimeManager.isSessionActive() || PythonRuntimeManager.isBackgroundActive.value) &&
      !PythonRuntimeManager.isOverlayVisible.value
    ) {
      PythonRuntimeManager.showFloatingOverlay(app)
    }
  }

  fun sendCurrentCommand() {
    val vip = vipStateFlow.value
    if (vip.isBlocked && !vip.isAdmin) return
    val current = commandInputFlow.value
    val running = uiState.value.isRunningOrInstalling
    if (!running && current.isBlank()) return
    commandInputFlow.value = ""
    PythonRuntimeManager.sendCommand(app, current)
  }

  override fun onCleared() {
    isDisposing = true
    boundKeyObserveJob?.cancel()
    blockedObserveJob?.cancel()
    liveCountJob?.cancel()
    globalConfigJob?.cancel()
    adminKeysJob?.cancel()
    adminPresenceJob?.cancel()
    adminBlockedJob?.cancel()
    val dec = hasIncrementedPresence
    CoroutineScope(Dispatchers.IO + NonCancellable).launch {
      repo.clearPresenceOnExit(deviceId = deviceShieldId, decrementGlobalCount = dec)
    }
    super.onCleared()
  }

  private data class BaseRunnerSnapshot(
    val runnerStatus: RunnerStatus,
    val statusDetail: String,
    val terminalLines: List<TerminalLine>,
    val isBackgroundActive: Boolean,
    val isOverlayVisible: Boolean,
  )

  private data class AdminSecuritySnapshot(
    val globalConfig: GlobalAppConfigRecord,
    val isAdminPanelUnlocked: Boolean,
    val adminUnlockError: String?,
    val adminLockoutSeconds: Int,
    val adminBlockedDevices: List<BlockedDeviceRecord>,
  )

  private data class AdminAuthUiSnapshot(
    val isAdminAuthInProgress: Boolean,
    val showAdminDialog: Boolean,
    val showAuthCancelledDialog: Boolean,
    val authCancelledDiagnostic: String?,
    val nonAdminDeniedEmail: String?,
    val adminAuthError: String?,
  )

  private data class FirebaseMetaSnapshot(
    val vipState: VipAccessState,
    val vipErrorMessage: String?,
    val liveUserCount: Int,
    val adminKeys: List<VipKeyRecord>,
    val adminOnlineDevices: List<DevicePresenceRecord>,
    val adminNotice: String?,
    val security: AdminSecuritySnapshot,
    val authUi: AdminAuthUiSnapshot,
  )
}
