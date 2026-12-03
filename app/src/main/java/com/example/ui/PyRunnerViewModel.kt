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
import com.example.firebase.AdminLockoutRecord
import com.example.firebase.AdminLockoutStatus
import com.example.firebase.AdminOnlineLoginOutcome
import com.example.firebase.BlockedDeviceRecord
import com.example.firebase.DevicePresenceRecord
import com.example.firebase.GlobalAppConfigRecord
import com.example.firebase.VipAccessState
import com.example.firebase.VipActivationFailure
import com.example.firebase.VipAndPresenceRepository
import com.example.firebase.VipFreePostRecord
import com.example.firebase.VipKeyRecord
import com.example.firebase.consumePendingGoogleAuthIfAny
import com.example.firebase.formatKeyDurationHours
import com.example.firebase.onGoogleAdminBrowserLoginClicked
import com.example.firebase.onGoogleAdminLoginClicked
import com.example.firebase.signOutFromFirebase
import com.example.python.IntegrityGuard
import com.example.python.PythonRuntimeManager
import com.example.python.RunnerStatus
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
  val vipFreePost: VipFreePostRecord = VipFreePostRecord(),
  val liveUserCount: Int = 1,
  val adminKeys: List<VipKeyRecord> = emptyList(),
  val adminOnlineDevices: List<DevicePresenceRecord> = emptyList(),
  val adminBlockedDevices: List<BlockedDeviceRecord> = emptyList(),
  val adminLockouts: List<AdminLockoutRecord> = emptyList(),
  val adminLockoutStatus: AdminLockoutStatus = AdminLockoutStatus(),
  val adminNotice: String? = null,
  val globalConfig: GlobalAppConfigRecord = GlobalAppConfigRecord(),
  val isAdminAuthInProgress: Boolean = false,
  val showAdminLoginDialog: Boolean = false,
  val showAdminDialog: Boolean = false,
  val showAuthCancelledDialog: Boolean = false,
  val authCancelledDiagnostic: String? = null,
  val nonAdminDeniedEmail: String? = null,
  val adminAuthError: String? = null,
  val adminOnlineLoginError: String? = null,
  val isAdminPasswordChanging: Boolean = false,
  val adminPasswordChangeError: String? = null,
  val adminPasswordChangeSuccess: String? = null,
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
  private val vipFreePostFlow = MutableStateFlow(VipFreePostRecord())
  private val liveUserCountFlow = MutableStateFlow(1)
  private val adminKeysFlow = MutableStateFlow<List<VipKeyRecord>>(emptyList())
  private val adminOnlineDevicesFlow = MutableStateFlow<List<DevicePresenceRecord>>(emptyList())
  private val adminBlockedDevicesFlow = MutableStateFlow<List<BlockedDeviceRecord>>(emptyList())
  private val adminLockoutsFlow = MutableStateFlow<List<AdminLockoutRecord>>(emptyList())
  private val adminLockoutStatusFlow = MutableStateFlow(repo.getLocalAdminLockoutStatus())
  private val adminNoticeFlow = MutableStateFlow<String?>(null)
  private val globalConfigFlow = MutableStateFlow(GlobalAppConfigRecord())
  private val dismissedServerUpdateUrlFlow = MutableStateFlow<String?>(null)

  private val isAdminAuthInProgressFlow = MutableStateFlow(false)
  private val showAdminLoginDialogFlow = MutableStateFlow(false)
  private val showAdminDialogFlow = MutableStateFlow(false)
  private val showAuthCancelledDialogFlow = MutableStateFlow(false)
  private val authCancelledDiagnosticFlow = MutableStateFlow<String?>(null)
  private val nonAdminDeniedEmailFlow = MutableStateFlow<String?>(null)
  private val adminAuthErrorFlow = MutableStateFlow<String?>(null)
  private val adminOnlineLoginErrorFlow = MutableStateFlow<String?>(null)
  private val isAdminPasswordChangingFlow = MutableStateFlow(false)
  private val adminPasswordChangeErrorFlow = MutableStateFlow<String?>(null)
  private val adminPasswordChangeSuccessFlow = MutableStateFlow<String?>(null)

  private var boundKeyObserveJob: Job? = null
  private var blockedObserveJob: Job? = null
  private var liveCountJob: Job? = null
  private var globalConfigJob: Job? = null
  private var vipFreePostJob: Job? = null
  private var onlineSessionWatchJob: Job? = null
  private var adminKeysJob: Job? = null
  private var adminPresenceJob: Job? = null
  private var adminBlockedJob: Job? = null
  private var adminLockoutsJob: Job? = null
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

  private val adminConfigSnapshotFlow = combine(
    globalConfigFlow,
    vipFreePostFlow,
    adminBlockedDevicesFlow,
    adminLockoutsFlow,
    isAdminPasswordChangingFlow,
    adminPasswordChangeErrorFlow,
    adminPasswordChangeSuccessFlow,
  ) { values ->
    @Suppress("UNCHECKED_CAST")
    AdminConfigSnapshot(
      globalConfig = values[0] as GlobalAppConfigRecord,
      vipFreePost = values[1] as VipFreePostRecord,
      adminBlockedDevices = values[2] as List<BlockedDeviceRecord>,
      adminLockouts = values[3] as List<AdminLockoutRecord>,
      isAdminPasswordChanging = values[4] as Boolean,
      adminPasswordChangeError = values[5] as String?,
      adminPasswordChangeSuccess = values[6] as String?,
    )
  }

  private val authUiFlow = combine<Any?, AdminAuthUiSnapshot>(
    isAdminAuthInProgressFlow,
    showAdminLoginDialogFlow,
    showAdminDialogFlow,
    showAuthCancelledDialogFlow,
    authCancelledDiagnosticFlow,
    nonAdminDeniedEmailFlow,
    adminAuthErrorFlow,
    adminOnlineLoginErrorFlow,
    adminLockoutStatusFlow,
  ) { values ->
    AdminAuthUiSnapshot(
      isAdminAuthInProgress = values[0] as Boolean,
      showAdminLoginDialog = values[1] as Boolean,
      showAdminDialog = values[2] as Boolean,
      showAuthCancelledDialog = values[3] as Boolean,
      authCancelledDiagnostic = values[4] as String?,
      nonAdminDeniedEmail = values[5] as String?,
      adminAuthError = values[6] as String?,
      adminOnlineLoginError = values[7] as String?,
      adminLockoutStatus = values[8] as AdminLockoutStatus,
    )
  }

  private val firebaseMetaFlow = combine(
    vipStateFlow,
    vipErrorFlow,
    liveUserCountFlow,
    adminKeysFlow,
    adminOnlineDevicesFlow,
    adminNoticeFlow,
    adminConfigSnapshotFlow,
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
      configSnapshot = values[6] as AdminConfigSnapshot,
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
      dismissedServerUpdateUrlFlow,
    ) { values ->
      val base = values[0] as BaseRunnerSnapshot
      val floatEnabled = values[1] as Boolean
      val hasPerm = values[2] as Boolean
      val elapsed = values[3] as Long
      val input = values[4] as String
      val localUpdateUrl = values[5] as String?
      val meta = values[6] as FirebaseMetaSnapshot
      val dismissedServerUrl = values[7] as String?
      val cfg = meta.configSnapshot.globalConfig
      val serverUpdateUrl = cfg.forceUpdateUrl
        .takeIf {
          it.isNotBlank() &&
            !meta.vipState.isAdmin &&
            (!cfg.allowDismissUpdate || it != dismissedServerUrl)
        }
      val effectiveUpdateUrl = localUpdateUrl?.takeIf { it.isNotBlank() } ?: serverUpdateUrl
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
        updateTelegramUrl = effectiveUpdateUrl,
        vipState = meta.vipState,
        vipErrorMessage = meta.vipErrorMessage,
        vipFreePost = meta.configSnapshot.vipFreePost,
        liveUserCount = meta.liveUserCount,
        adminKeys = meta.adminKeys,
        adminOnlineDevices = meta.adminOnlineDevices,
        adminBlockedDevices = meta.configSnapshot.adminBlockedDevices,
        adminLockouts = meta.configSnapshot.adminLockouts,
        adminLockoutStatus = meta.authUi.adminLockoutStatus,
        adminNotice = meta.adminNotice,
        globalConfig = meta.configSnapshot.globalConfig,
        isAdminAuthInProgress = meta.authUi.isAdminAuthInProgress,
        showAdminLoginDialog = meta.authUi.showAdminLoginDialog,
        showAdminDialog = meta.authUi.showAdminDialog,
        showAuthCancelledDialog = meta.authUi.showAuthCancelledDialog,
        authCancelledDiagnostic = meta.authUi.authCancelledDiagnostic,
        nonAdminDeniedEmail = meta.authUi.nonAdminDeniedEmail,
        adminAuthError = meta.authUi.adminAuthError,
        adminOnlineLoginError = meta.authUi.adminOnlineLoginError,
        isAdminPasswordChanging = meta.configSnapshot.isAdminPasswordChanging,
        adminPasswordChangeError = meta.configSnapshot.adminPasswordChangeError,
        adminPasswordChangeSuccess = meta.configSnapshot.adminPasswordChangeSuccess,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = PyRunnerUiState(
        hasOverlayPermission = Settings.canDrawOverlays(app),
        vipState = VipAccessState(deviceShieldId = deviceShieldId, deviceName = deviceName),
        adminLockoutStatus = repo.getLocalAdminLockoutStatus(),
      ),
    )

  init {
    IntegrityGuard.verifyOrExit(app)
    startElapsedAndVipCountdownTicker()
    observeGlobalLiveCount()
    observeGlobalAppConfig()
    observeVipFreePost()
    observeMyDeviceBlockedStatus()
    syncAdminLockoutFromServer()
    refreshVipStatusAndSync(startPresenceAfter = true)
  }

  private fun syncAdminLockoutFromServer() {
    viewModelScope.launch {
      adminLockoutStatusFlow.value = repo.syncAndCheckAdminLockoutStatus(deviceShieldId)
    }
  }

  private fun startElapsedAndVipCountdownTicker() {
    viewModelScope.launch {
      var ticks = 0
      while (isActive) {
        val startedAt = PythonRuntimeManager.sessionStartMillis.value
        elapsedSecondsFlow.value =
          if (startedAt != null) ((System.currentTimeMillis() - startedAt) / 1000L).coerceAtLeast(0L)
          else 0L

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
          PythonRuntimeManager.setTerminalMaxLines(config.maxTerminalLines)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
      }
    }
  }

  private fun observeVipFreePost() {
    vipFreePostJob?.cancel()
    vipFreePostJob = viewModelScope.launch {
      try {
        repo.observeVipFreePost().collect { post ->
          vipFreePostFlow.value = post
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
      val isGoogleAdmin = repo.checkIsGoogleAdmin()
      val isOnlineAdmin = repo.verifyOnlineAdminSessionValid()
      if (isGoogleAdmin || isOnlineAdmin) {
        vipStateFlow.update {
          it.copy(
            isAdmin = true,
            isGoogleAdmin = isGoogleAdmin,
            adminEmail = repo.currentAdminEmail(),
            isBlocked = false,
            blockReason = "",
          )
        }
        startAdminCollectors()
        if (isOnlineAdmin) {
          repo.currentOnlineSession()?.sessionId?.let { watchOnlineAdminSession(it) }
        }
      }
      val result = repo.verifyCurrentVipAccess(deviceShieldId, deviceName)
      result.onSuccess { verified ->
        applyVerifiedVipState(verified)
        if (verified.isAdmin) {
          startAdminCollectors()
          repo.currentOnlineSession()?.sessionId?.let { watchOnlineAdminSession(it) }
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
        totalDurationSeconds = 0L,
      )
    }
  }

  private fun watchBoundKey(keyId: String) {
    boundKeyObserveJob?.cancel()
    boundKeyObserveJob = viewModelScope.launch {
      try {
        repo.observeBoundVipKey(keyId, deviceShieldId).collect { (record, redemption) ->
          val cur = vipStateFlow.value
          val hasDeviceBinding =
            (redemption != null && redemption.deviceId == deviceShieldId) ||
              (record != null && record.used && record.usedByDeviceId == deviceShieldId)
          if (record == null || !record.active || record.deleted || !hasDeviceBinding) {
            revokeLocalVipState()
          } else {
            val redeemedMs = redemption?.redeemedAt?.toDate()?.time
              ?: record.redeemedAt?.toDate()?.time
              ?: 0L
            val durationHours = if (record.durationHours > 0L) {
              record.durationHours.coerceIn(1L, 8760L)
            } else {
              (record.durationDays.toLong().coerceIn(1L, 365L) * 24L).coerceIn(1L, 8760L)
            }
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

      suspend fun sendBeat(forceIncrementIfNeeded: Boolean) {
        if (isDisposing) return
        val cur = vipStateFlow.value
        val res = repo.upsertDevicePresenceHeartbeat(
          deviceId = deviceShieldId,
          deviceName = deviceName,
          vipActive = cur.vipActive,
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
        if (secondsSinceBeat >= 45 || curState != lastSessionState || cur.vipActive != lastVip) {
          lastSessionState = curState
          lastVip = cur.vipActive
          secondsSinceBeat = 0
          sendBeat(forceIncrementIfNeeded = !hasIncrementedPresence)
        }
      }
    }
  }

  private fun watchOnlineAdminSession(sessionId: String) {
    onlineSessionWatchJob?.cancel()
    onlineSessionWatchJob = viewModelScope.launch {
      try {
        repo.observeOnlineAdminSessionValidity(sessionId).collect { valid ->
          if (!valid && !repo.checkIsGoogleAdmin()) {
            revokeOnlineAdminStateDueToSessionExpiry()
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
      }
    }
  }

  private fun revokeOnlineAdminStateDueToSessionExpiry() {
    onlineSessionWatchJob?.cancel()
    onlineSessionWatchJob = null
    stopAdminCollectors()
    showAdminDialogFlow.value = false
    vipStateFlow.update { it.copy(isAdmin = false, adminEmail = "") }
    adminOnlineLoginErrorFlow.value =
      "Firebase Admin password changed or session expired. Please sign in again."
  }

  private fun stopAdminCollectors() {
    adminKeysJob?.cancel()
    adminKeysJob = null
    adminPresenceJob?.cancel()
    adminPresenceJob = null
    adminBlockedJob?.cancel()
    adminBlockedJob = null
    adminLockoutsJob?.cancel()
    adminLockoutsJob = null
    adminKeysFlow.value = emptyList()
    adminOnlineDevicesFlow.value = emptyList()
    adminBlockedDevicesFlow.value = emptyList()
    adminLockoutsFlow.value = emptyList()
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
    if (adminLockoutsJob == null) {
      adminLockoutsJob = viewModelScope.launch {
        try {
          repo.observeAdminLockouts().collect { lockouts ->
            adminLockoutsFlow.value = lockouts
          }
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
        }
      }
    }
  }

  fun onHeaderLoginClicked() {
    if (vipStateFlow.value.isAdmin) {
      showAdminDialogFlow.value = true
      return
    }
    adminOnlineLoginErrorFlow.value = null
    showAdminLoginDialogFlow.value = true
    syncAdminLockoutFromServer()
  }

  fun dismissAdminLoginDialog() {
    if (!isAdminAuthInProgressFlow.value) {
      showAdminLoginDialogFlow.value = false
      adminOnlineLoginErrorFlow.value = null
    }
  }

  fun clearAdminOnlineLoginError() {
    adminOnlineLoginErrorFlow.value = null
  }

  fun loginAdminWithOnlineCredentials(rawEmail: String, rawPassword: String) {
    if (!IntegrityGuard.verifyOrExit(app)) return
    if (adminLockoutStatusFlow.value.locked) {
      adminOnlineLoginErrorFlow.value =
        "This device is permanently blocked from Admin Panel login after 5 failed attempts."
      return
    }
    val cleanEmail = rawEmail.trim()
    if (cleanEmail.isEmpty()) {
      adminOnlineLoginErrorFlow.value = "Please enter the Admin Gmail address."
      return
    }
    if (rawPassword.isEmpty()) {
      adminOnlineLoginErrorFlow.value = "Please enter the Firebase online password."
      return
    }
    if (isAdminAuthInProgressFlow.value) return

    adminOnlineLoginErrorFlow.value = null
    isAdminAuthInProgressFlow.value = true

    viewModelScope.launch {
      when (
        val outcome = repo.signInAdminWithOnlineCredentials(
          rawEmail = cleanEmail,
          rawPassword = rawPassword,
          deviceId = deviceShieldId,
          deviceName = deviceName,
        )
      ) {
        is AdminOnlineLoginOutcome.Success -> {
          adminLockoutStatusFlow.value = repo.syncAndCheckAdminLockoutStatus(deviceShieldId)
          adminOnlineLoginErrorFlow.value = null
          showAdminLoginDialogFlow.value = false
          handleAdminSignedIn(email = outcome.session.adminEmail, isGoogle = false)
          watchOnlineAdminSession(outcome.session.sessionId)
        }
        is AdminOnlineLoginOutcome.NotAdminEmail -> {
          isAdminAuthInProgressFlow.value = false
          adminLockoutStatusFlow.value = AdminLockoutStatus(
            failedAttempts = outcome.attempts,
            locked = outcome.locked,
            reason = "Unauthorized Admin email attempt",
          )
          if (outcome.locked) {
            adminOnlineLoginErrorFlow.value =
              "Device permanently blocked from Admin login after 5 failed attempts."
          } else {
            showAdminLoginDialogFlow.value = false
            nonAdminDeniedEmailFlow.value = outcome.email.ifBlank { "Public Gmail" }
          }
        }
        is AdminOnlineLoginOutcome.WrongPassword -> {
          isAdminAuthInProgressFlow.value = false
          adminLockoutStatusFlow.value = AdminLockoutStatus(
            failedAttempts = outcome.attempts,
            locked = outcome.locked,
            reason = outcome.message,
          )
          adminOnlineLoginErrorFlow.value = outcome.message
        }
        is AdminOnlineLoginOutcome.DeviceLocked -> {
          isAdminAuthInProgressFlow.value = false
          adminLockoutStatusFlow.value = AdminLockoutStatus(
            failedAttempts = outcome.attempts,
            locked = true,
            reason = outcome.message,
          )
          adminOnlineLoginErrorFlow.value = outcome.message
        }
        is AdminOnlineLoginOutcome.NetworkOrConfigError -> {
          isAdminAuthInProgressFlow.value = false
          adminOnlineLoginErrorFlow.value = outcome.message
        }
      }
    }
  }

  fun onGoogleAdminLoginClicked(
    activityContext: Context,
    credentialManager: CredentialManager,
  ) {
    if (vipStateFlow.value.isAdmin) {
      showAdminLoginDialogFlow.value = false
      showAdminDialogFlow.value = true
      return
    }
    if (isAdminAuthInProgressFlow.value) return
    showAuthCancelledDialogFlow.value = false
    authCancelledDiagnosticFlow.value = null
    adminAuthErrorFlow.value = null
    nonAdminDeniedEmailFlow.value = null
    isAdminAuthInProgressFlow.value = true

    viewModelScope.launch {
      val lock = repo.syncAndCheckAdminLockoutStatus(deviceShieldId)
      adminLockoutStatusFlow.value = lock
      if (lock.locked) {
        isAdminAuthInProgressFlow.value = false
        adminOnlineLoginErrorFlow.value =
          "This device is permanently blocked from Admin login after 5 failed attempts."
        return@launch
      }

      onGoogleAdminLoginClicked(
        context = activityContext,
        credentialManager = credentialManager,
        repo = repo,
        scope = viewModelScope,
        onAdminAuthSuccess = { email ->
          showAdminLoginDialogFlow.value = false
          handleAdminSignedIn(email = email, isGoogle = true)
        },
        onNotAdmin = { attemptedEmail ->
          isAdminAuthInProgressFlow.value = false
          showAuthCancelledDialogFlow.value = false
          viewModelScope.launch {
            val nextLock = repo.recordFailedAdminLoginAttempt(
              deviceId = deviceShieldId,
              deviceName = deviceName,
              reason = "Unauthorized Google account: $attemptedEmail",
            )
            adminLockoutStatusFlow.value = nextLock
            if (nextLock.locked) {
              adminOnlineLoginErrorFlow.value =
                "Device permanently blocked from Admin login after 5 failed attempts."
            } else {
              showAdminLoginDialogFlow.value = false
              nonAdminDeniedEmailFlow.value = attemptedEmail.ifBlank { "Public Gmail" }
            }
          }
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
  }

  fun onBrowserAdminLoginClicked(activityContext: Context) {
    if (vipStateFlow.value.isAdmin) {
      showAdminLoginDialogFlow.value = false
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

    viewModelScope.launch {
      val lock = repo.syncAndCheckAdminLockoutStatus(deviceShieldId)
      adminLockoutStatusFlow.value = lock
      if (lock.locked) {
        isAdminAuthInProgressFlow.value = false
        adminOnlineLoginErrorFlow.value =
          "This device is permanently blocked from Admin login after 5 failed attempts."
        return@launch
      }

      onGoogleAdminBrowserLoginClicked(
        activity = activity,
        repo = repo,
        scope = viewModelScope,
        onAdminAuthSuccess = { email ->
          showAdminLoginDialogFlow.value = false
          handleAdminSignedIn(email = email, isGoogle = true)
        },
        onNotAdmin = { attemptedEmail ->
          isAdminAuthInProgressFlow.value = false
          showAuthCancelledDialogFlow.value = false
          viewModelScope.launch {
            val nextLock = repo.recordFailedAdminLoginAttempt(
              deviceId = deviceShieldId,
              deviceName = deviceName,
              reason = "Unauthorized Google browser login: $attemptedEmail",
            )
            adminLockoutStatusFlow.value = nextLock
            if (nextLock.locked) {
              adminOnlineLoginErrorFlow.value =
                "Device permanently blocked from Admin login after 5 failed attempts."
            } else {
              showAdminLoginDialogFlow.value = false
              nonAdminDeniedEmailFlow.value = attemptedEmail.ifBlank { "Public Gmail" }
            }
          }
        },
        onAuthError = { msg ->
          isAdminAuthInProgressFlow.value = false
          showAuthCancelledDialogFlow.value = false
          adminAuthErrorFlow.value = msg
        },
      )
    }
  }

  fun checkPendingGoogleLogin() {
    viewModelScope.launch {
      consumePendingGoogleAuthIfAny(
        repo = repo,
        onAdminAuthSuccess = { email ->
          showAdminLoginDialogFlow.value = false
          handleAdminSignedIn(email = email, isGoogle = true)
        },
        onNotAdmin = { attemptedEmail ->
          viewModelScope.launch {
            val nextLock = repo.recordFailedAdminLoginAttempt(
              deviceId = deviceShieldId,
              deviceName = deviceName,
              reason = "Unauthorized Google account: $attemptedEmail",
            )
            adminLockoutStatusFlow.value = nextLock
            if (nextLock.locked) {
              adminOnlineLoginErrorFlow.value =
                "Device permanently blocked from Admin login after 5 failed attempts."
            } else {
              showAdminLoginDialogFlow.value = false
              nonAdminDeniedEmailFlow.value = attemptedEmail.ifBlank { "Public Gmail" }
            }
          }
        },
      )
    }
  }

  private fun handleAdminSignedIn(email: String, isGoogle: Boolean) {
    isAdminAuthInProgressFlow.value = false
    showAuthCancelledDialogFlow.value = false
    authCancelledDiagnosticFlow.value = null
    val curLock = adminLockoutStatusFlow.value
    if (!curLock.locked && curLock.failedAttempts > 0) {
      viewModelScope.launch {
        repo.unlockAdminLockout(deviceShieldId, deviceName)
        adminLockoutStatusFlow.value = repo.syncAndCheckAdminLockoutStatus(deviceShieldId)
      }
    }
    vipStateFlow.update {
      it.copy(
        isAdmin = true,
        isGoogleAdmin = isGoogle || it.isGoogleAdmin,
        adminEmail = email,
        isBlocked = false,
        blockReason = "",
      )
    }
    startAdminCollectors()
    showAdminDialogFlow.value = true
  }

  fun changeAdminOnlinePassword(
    currentPassword: String,
    newPassword: String,
    confirmPassword: String,
  ) {
    adminPasswordChangeErrorFlow.value = null
    adminPasswordChangeSuccessFlow.value = null
    val isGoogle = vipStateFlow.value.isGoogleAdmin
    if (!isGoogle && currentPassword.isEmpty()) {
      adminPasswordChangeErrorFlow.value = "Please enter your current password."
      return
    }
    if (newPassword.length < 6) {
      adminPasswordChangeErrorFlow.value = "New password must be at least 6 characters long."
      return
    }
    if (newPassword != confirmPassword) {
      adminPasswordChangeErrorFlow.value = "New passwords do not match."
      return
    }
    if (isAdminPasswordChangingFlow.value) return
    isAdminPasswordChangingFlow.value = true

    viewModelScope.launch {
      val result = repo.changeAdminOnlinePassword(
        currentPassword = currentPassword,
        newPassword = newPassword,
        deviceId = deviceShieldId,
        deviceName = deviceName,
      )
      isAdminPasswordChangingFlow.value = false
      result.onSuccess { handle ->
        watchOnlineAdminSession(handle.sessionId)
        stopAdminCollectors()
        startAdminCollectors()
        adminPasswordChangeSuccessFlow.value =
          "Password updated in Firebase! All devices synced immediately."
        adminNoticeFlow.value = "Admin vault password rotated successfully."
      }.onFailure { err ->
        adminPasswordChangeErrorFlow.value =
          err.localizedMessage ?: "Failed to update password."
      }
    }
  }

  fun clearAdminPasswordChangeMessages() {
    adminPasswordChangeErrorFlow.value = null
    adminPasswordChangeSuccessFlow.value = null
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
    if (!IntegrityGuard.verifyOrExit(app)) return
    if (vipStateFlow.value.isAdmin) {
      showAdminDialogFlow.value = true
    } else {
      onHeaderLoginClicked()
    }
  }

  fun closeAdminDialog() {
    showAdminDialogFlow.value = false
    adminNoticeFlow.value = null
    clearAdminPasswordChangeMessages()
  }

  fun signOutAdmin(credentialManager: CredentialManager) {
    showAdminDialogFlow.value = false
    onlineSessionWatchJob?.cancel()
    onlineSessionWatchJob = null
    stopAdminCollectors()
    clearAdminPasswordChangeMessages()
    vipStateFlow.update { it.copy(isAdmin = false, isGoogleAdmin = false, adminEmail = "") }
    viewModelScope.launch {
      repo.signOutOnlineAdminSession()
    }
    signOutFromFirebase(
      credentialManager = credentialManager,
      scope = viewModelScope,
    )
  }

  fun clearVipError() {
    vipErrorFlow.value = null
  }

  fun clearAdminNotice() {
    adminNoticeFlow.value = null
  }

  fun activateVipKey(rawKey: String) {
    if (!IntegrityGuard.verifyOrExit(app)) return
    val clean = rawKey.trim()
    if (clean.isEmpty()) return
    vipErrorFlow.value = null
    vipStateFlow.update { it.copy(isVerifying = true) }
    viewModelScope.launch {
      val result = repo.activateVipKey(
        rawKey = clean,
        deviceId = deviceShieldId,
        deviceName = deviceName,
        pauseNewRedemptions = globalConfigFlow.value.blockNewRedemptions,
      )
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

  fun adminCreateKey(
    customKey: String,
    keyPrefix: String,
    totalHours: Int,
    maxUsers: Int,
    note: String,
  ) {
    adminNoticeFlow.value = null
    viewModelScope.launch {
      val res = repo.createAdminVipKey(
        customKey = customKey,
        keyPrefix = keyPrefix,
        durationHours = totalHours,
        maxUsers = maxUsers,
        note = note,
      )
      res.onSuccess { createdKey ->
        val label = formatKeyDurationHours(totalHours.toLong())
        adminNoticeFlow.value = "Created $label · $maxUsers users: $createdKey"
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to create key"
      }
    }
  }

  fun adminBulkCreateKeys(
    count: Int,
    keyPrefix: String,
    totalHours: Int,
    maxUsers: Int,
    note: String,
  ) {
    adminNoticeFlow.value = null
    viewModelScope.launch {
      val res = repo.bulkCreateAdminVipKeys(
        count = count,
        keyPrefix = keyPrefix,
        durationHours = totalHours,
        maxUsers = maxUsers,
        note = note,
      )
      res.onSuccess { createdKeys ->
        val joined = createdKeys.joinToString("\n")
        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("VIP Keys", joined))
        val label = formatKeyDurationHours(totalHours.toLong())
        adminNoticeFlow.value = "Created & copied ${createdKeys.size} keys ($label · $maxUsers users)"
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Bulk generation failed"
      }
    }
  }

  fun adminRefreshKeys() {
    repo.triggerAdminCatalogRefresh()
    adminNoticeFlow.value = "Syncing keys, devices, and lockouts from Firebase…"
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

  fun adminExtendKeyHours(keyId: String, extraHours: Int) {
    viewModelScope.launch {
      repo.extendAdminVipKeyHours(keyId, extraHours).onSuccess { nextHours ->
        adminNoticeFlow.value = "Extended $keyId -> ${formatKeyDurationHours(nextHours)}"
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to extend key"
      }
    }
  }

  fun adminIncreaseKeySlots(keyId: String, extraSlots: Int) {
    viewModelScope.launch {
      repo.increaseAdminKeySlots(keyId, extraSlots).onSuccess { nextMax ->
        adminNoticeFlow.value = "Expanded $keyId limit -> $nextMax users"
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to increase slots"
      }
    }
  }

  fun showAdminNotice(message: String) {
    adminNoticeFlow.value = message
  }

  fun adminPublishVipFreePost(
    enabled: Boolean,
    title: String,
    content: String,
    linkUrl: String,
  ) {
    adminNoticeFlow.value = null
    viewModelScope.launch {
      repo.publishVipFreePost(
        enabled = enabled,
        title = title,
        content = content,
        linkUrl = linkUrl,
      ).onSuccess {
        adminNoticeFlow.value = if (enabled) {
          "Free VIP post published to Firebase!"
        } else {
          "Free VIP post hidden."
        }
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to update VIP post"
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

  fun adminBlockDevice(targetDeviceId: String, targetDeviceName: String, reason: String = "Blocked by Admin") {
    viewModelScope.launch {
      repo.adminBlockDevice(
        targetDeviceId = targetDeviceId,
        targetDeviceName = targetDeviceName,
        reason = reason.trim().ifBlank { "Blocked by Admin" },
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

  fun adminUnlockLockout(targetDeviceId: String, targetDeviceName: String) {
    viewModelScope.launch {
      repo.unlockAdminLockout(targetDeviceId, targetDeviceName).onSuccess {
        val label = targetDeviceName.ifBlank { targetDeviceId.take(10) }
        if (targetDeviceId == deviceShieldId) {
          adminLockoutStatusFlow.value = repo.syncAndCheckAdminLockoutStatus(deviceShieldId)
        }
        adminNoticeFlow.value = "Unlocked Admin Panel access for $label"
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to unlock device lockout"
      }
    }
  }

  fun adminUpdateGlobalConfig(config: GlobalAppConfigRecord) {
    adminNoticeFlow.value = null
    viewModelScope.launch {
      repo.updateGlobalAppConfig(config).onSuccess {
        adminNoticeFlow.value = "All server & UI settings saved and broadcast live!"
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to update configuration"
      }
    }
  }

  fun adminResetGlobalConfig() {
    adminNoticeFlow.value = null
    viewModelScope.launch {
      repo.resetGlobalAppConfigToDefaults().onSuccess {
        adminNoticeFlow.value = "App customization reset to factory defaults!"
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to reset defaults"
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
    if (!IntegrityGuard.verifyOrExit(app)) return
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
    if (!IntegrityGuard.verifyOrExit(app)) return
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
    if (cfg.autoClearOnRestart) {
      PythonRuntimeManager.clearTerminal()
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
    val cfg = globalConfigFlow.value
    val vip = vipStateFlow.value
    if ((vip.isBlocked || cfg.terminalInputLocked) && !vip.isAdmin) return
    PythonRuntimeManager.sendCommand(app, input)
  }

  fun dismissUpdatePrompt() {
    if (PythonRuntimeManager.updateTelegramUrl.value != null) {
      PythonRuntimeManager.dismissUpdatePrompt()
    }
    if (globalConfigFlow.value.allowDismissUpdate || vipStateFlow.value.isAdmin) {
      val srvUrl = globalConfigFlow.value.forceUpdateUrl
      if (srvUrl.isNotBlank()) {
        dismissedServerUpdateUrlFlow.value = srvUrl
      }
    }
  }

  fun toggleFloatingOverlay() {
    if (!globalConfigFlow.value.allowFloatingWindow && !vipStateFlow.value.isAdmin) return
    if (!Settings.canDrawOverlays(app)) return
    if (PythonRuntimeManager.isOverlayVisible.value) {
      PythonRuntimeManager.hideFloatingOverlay(app)
    } else {
      PythonRuntimeManager.showFloatingOverlay(app)
    }
  }

  fun onAppMovedToBackground() {
    if (!globalConfigFlow.value.allowFloatingWindow && !vipStateFlow.value.isAdmin) return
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
    val cfg = globalConfigFlow.value
    val vip = vipStateFlow.value
    if ((vip.isBlocked || cfg.terminalInputLocked) && !vip.isAdmin) return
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
    vipFreePostJob?.cancel()
    onlineSessionWatchJob?.cancel()
    stopAdminCollectors()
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

  private data class AdminConfigSnapshot(
    val globalConfig: GlobalAppConfigRecord,
    val vipFreePost: VipFreePostRecord,
    val adminBlockedDevices: List<BlockedDeviceRecord>,
    val adminLockouts: List<AdminLockoutRecord>,
    val isAdminPasswordChanging: Boolean,
    val adminPasswordChangeError: String?,
    val adminPasswordChangeSuccess: String?,
  )

  private data class AdminAuthUiSnapshot(
    val isAdminAuthInProgress: Boolean,
    val showAdminLoginDialog: Boolean,
    val showAdminDialog: Boolean,
    val showAuthCancelledDialog: Boolean,
    val authCancelledDiagnostic: String?,
    val nonAdminDeniedEmail: String?,
    val adminAuthError: String?,
    val adminOnlineLoginError: String?,
    val adminLockoutStatus: AdminLockoutStatus,
  )

  private data class FirebaseMetaSnapshot(
    val vipState: VipAccessState,
    val vipErrorMessage: String?,
    val liveUserCount: Int,
    val adminKeys: List<VipKeyRecord>,
    val adminOnlineDevices: List<DevicePresenceRecord>,
    val adminNotice: String?,
    val configSnapshot: AdminConfigSnapshot,
    val authUi: AdminAuthUiSnapshot,
  )
}
