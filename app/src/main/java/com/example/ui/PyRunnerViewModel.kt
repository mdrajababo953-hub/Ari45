package com.example.ui

import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.R
import com.example.firebase.AdminLockoutRecord
import com.example.firebase.AdminLockoutStatus
import com.example.firebase.AdminOnlineLoginOutcome
import com.example.firebase.AppUserRecord
import com.example.firebase.BlockedDeviceRecord
import com.example.firebase.GlobalAppConfigRecord
import com.example.firebase.LocalVipVaultStore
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
import com.example.python.PackageInstallStatus
import com.example.python.PythonRuntimeManager
import com.example.python.RunnerStatus
import com.example.python.TerminalLine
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
  val packageInstallStatus: PackageInstallStatus = PackageInstallStatus.IDLE,
  val packageProgressText: String = "",
  val packageProgressFraction: Float = 0f,
  val packageErrorDetail: String = "",
  val vipState: VipAccessState = VipAccessState(),
  val vipErrorMessage: String? = null,
  val isVipSyncing: Boolean = false,
  val vipUnlockCelebrationKey: String? = null,
  val vipUnlockCelebrationDuration: String = "",
  val vipFreePost: VipFreePostRecord = VipFreePostRecord(),
  val adminKeys: List<VipKeyRecord> = emptyList(),
  val adminBlockedDevices: List<BlockedDeviceRecord> = emptyList(),
  val adminLockouts: List<AdminLockoutRecord> = emptyList(),
  val adminUsers: List<AppUserRecord> = emptyList(),
  val usersLastSyncedMs: Long = 0L,
  val adminLockoutStatus: AdminLockoutStatus = AdminLockoutStatus(),
  val isAdminSyncing: Boolean = false,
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
  private val isVipSyncingFlow = MutableStateFlow(false)
  private val vipUnlockCelebrationKeyFlow = MutableStateFlow<String?>(null)
  private val vipUnlockCelebrationDurationFlow = MutableStateFlow("")
  private val vipFreePostFlow = MutableStateFlow(repo.loadCachedVipFreePost())
  private val adminKeysFlow = MutableStateFlow<List<VipKeyRecord>>(emptyList())
  private val adminBlockedDevicesFlow = MutableStateFlow<List<BlockedDeviceRecord>>(emptyList())
  private val adminLockoutsFlow = MutableStateFlow<List<AdminLockoutRecord>>(emptyList())
  private val adminUsersFlow = MutableStateFlow(repo.loadCachedAdminUsers())
  private val usersLastSyncedMsFlow = MutableStateFlow(repo.getAdminUsersCachedAtMs())
  private val adminLockoutStatusFlow = MutableStateFlow(repo.getLocalAdminLockoutStatus())
  private val isAdminSyncingFlow = MutableStateFlow(false)
  private val adminNoticeFlow = MutableStateFlow<String?>(null)
  private val globalConfigFlow = MutableStateFlow(repo.loadCachedGlobalConfig())
  private val dismissedServerUpdateUrlFlow = MutableStateFlow<String?>(null)
  @Volatile private var lastForegroundSyncMs: Long = 0L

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

  private val packageBootstrapFlow = combine(
    PythonRuntimeManager.packageInstallStatus,
    PythonRuntimeManager.packageProgressText,
    PythonRuntimeManager.packageProgressFraction,
    PythonRuntimeManager.packageErrorDetail,
  ) { status, text, fraction, errDetail ->
    PackageBootstrapSnapshot(
      status = status,
      progressText = text,
      progressFraction = fraction,
      errorDetail = errDetail,
    )
  }

  private val vipPortalUiFlow = combine(
    vipStateFlow,
    vipErrorFlow,
    isVipSyncingFlow,
    vipUnlockCelebrationKeyFlow,
    vipUnlockCelebrationDurationFlow,
  ) { vipState, vipError, isSyncing, celKey, celDuration ->
    VipPortalUiSnapshot(
      vipState = vipState,
      vipErrorMessage = vipError,
      isVipSyncing = isSyncing,
      celebrationKey = celKey,
      celebrationDuration = celDuration,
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
    isAdminSyncingFlow,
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
      isAdminSyncing = values[7] as Boolean,
    )
  }

  private val adminUsersDirSnapshotFlow = combine(
    adminUsersFlow,
    usersLastSyncedMsFlow,
  ) { users, cachedAt ->
    users to cachedAt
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
    vipPortalUiFlow,
    adminKeysFlow,
    adminNoticeFlow,
    adminConfigSnapshotFlow,
    authUiFlow,
    adminUsersDirSnapshotFlow,
  ) { values ->
    @Suppress("UNCHECKED_CAST")
    val usersPair = values[5] as Pair<List<AppUserRecord>, Long>
    FirebaseMetaSnapshot(
      vipPortal = values[0] as VipPortalUiSnapshot,
      adminKeys = values[1] as List<VipKeyRecord>,
      adminNotice = values[2] as String?,
      configSnapshot = values[3] as AdminConfigSnapshot,
      authUi = values[4] as AdminAuthUiSnapshot,
      adminUsers = usersPair.first,
      usersLastSyncedMs = usersPair.second,
    )
  }

  val uiState: StateFlow<PyRunnerUiState> =
    combine(
      baseRunnerFlow,
      packageBootstrapFlow,
      PythonRuntimeManager.floatingModeEnabled,
      overlayPermissionFlow,
      elapsedSecondsFlow,
      commandInputFlow,
      PythonRuntimeManager.updateTelegramUrl,
      firebaseMetaFlow,
      dismissedServerUpdateUrlFlow,
    ) { values ->
      val base = values[0] as BaseRunnerSnapshot
      val pkg = values[1] as PackageBootstrapSnapshot
      val floatEnabled = values[2] as Boolean
      val hasPerm = values[3] as Boolean
      val elapsed = values[4] as Long
      val input = values[5] as String
      val localUpdateUrl = values[6] as String?
      val meta = values[7] as FirebaseMetaSnapshot
      val dismissedServerUrl = values[8] as String?
      val cfg = meta.configSnapshot.globalConfig
      val serverUpdateUrl = cfg.forceUpdateUrl
        .takeIf {
          it.isNotBlank() &&
            !meta.vipPortal.vipState.isAdmin &&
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
        packageInstallStatus = pkg.status,
        packageProgressText = pkg.progressText,
        packageProgressFraction = pkg.progressFraction,
        packageErrorDetail = pkg.errorDetail,
        vipState = meta.vipPortal.vipState,
        vipErrorMessage = meta.vipPortal.vipErrorMessage,
        isVipSyncing = meta.vipPortal.isVipSyncing,
        vipUnlockCelebrationKey = meta.vipPortal.celebrationKey,
        vipUnlockCelebrationDuration = meta.vipPortal.celebrationDuration,
        vipFreePost = meta.configSnapshot.vipFreePost,
        adminKeys = meta.adminKeys,
        adminBlockedDevices = meta.configSnapshot.adminBlockedDevices,
        adminLockouts = meta.configSnapshot.adminLockouts,
        adminUsers = meta.adminUsers,
        usersLastSyncedMs = meta.usersLastSyncedMs,
        adminLockoutStatus = meta.authUi.adminLockoutStatus,
        isAdminSyncing = meta.configSnapshot.isAdminSyncing,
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
        vipState = repo.loadCurrentLocalVipAccess(deviceShieldId, deviceName),
        vipFreePost = repo.loadCachedVipFreePost(),
        globalConfig = repo.loadCachedGlobalConfig(),
        adminLockoutStatus = repo.getLocalAdminLockoutStatus(),
      ),
    )

  init {
    IntegrityGuard.verifyOrExit(app)
    PythonRuntimeManager.setTerminalMaxLines(globalConfigFlow.value.maxTerminalLines)
    val initialLocalVip = repo.loadCurrentLocalVipAccess(deviceShieldId, deviceName)
    applyVerifiedVipState(initialLocalVip)
    PythonRuntimeManager.bootstrapRuntimePackagesIfNeeded(app)
    startElapsedAndVipCountdownTicker()
    refreshInitialStartupState()
  }

  fun retryPackageBootstrap() {
    PythonRuntimeManager.bootstrapRuntimePackagesIfNeeded(app, forceRetry = true)
  }

  fun dismissVipUnlockCelebration() {
    vipUnlockCelebrationKeyFlow.value = null
    vipUnlockCelebrationDurationFlow.value = ""
  }

  private fun refreshInitialStartupState() {
    viewModelScope.launch {
      val isGoogleAdmin = repo.checkIsGoogleAdmin()
      val isOnlineAdmin = if (!isGoogleAdmin && repo.currentOnlineSession() != null) {
        repo.verifyOnlineAdminSessionValid()
      } else {
        false
      }
      val isAdmin = isGoogleAdmin || isOnlineAdmin

      val localVip = repo.loadCurrentLocalVipAccess(
        deviceId = deviceShieldId,
        deviceName = deviceName,
        isAdminKnown = isAdmin,
        isGoogleAdminKnown = isGoogleAdmin,
      )
      applyVerifiedVipState(localVip)

      // Fetch config & post & blocked status honoring 90s / 5m TTL caches
      val cfg = repo.fetchGlobalConfigOnce(force = false)
      globalConfigFlow.value = cfg
      PythonRuntimeManager.setTerminalMaxLines(cfg.maxTerminalLines)

      val post = repo.fetchVipFreePostOnce(force = false)
      vipFreePostFlow.value = post

      val (rawBlocked, blockReason) = repo.checkBlockedStatusOnce(deviceShieldId, force = false)
      val blockedNow = rawBlocked && !isAdmin
      if (blockedNow) {
        repo.clearLocalVipGrant()
        PythonRuntimeManager.setVipAccessGrant(false, 0L, 0L)
        vipStateFlow.update {
          it.copy(
            vipActive = false,
            activeKey = "",
            expiresAtServerMs = 0L,
            remainingSeconds = 0L,
            totalDurationSeconds = 0L,
            isBlocked = true,
            blockReason = blockReason,
          )
        }
        if (PythonRuntimeManager.isSessionActive()) {
          PythonRuntimeManager.stopPythonSession(app, keepOverlayIfShowing = false)
        }
      } else if (vipStateFlow.value.isBlocked && !blockedNow) {
        vipStateFlow.update { it.copy(isBlocked = false, blockReason = "") }
      }

      lastForegroundSyncMs = System.currentTimeMillis()
      repo.registerUserCheckInIfNeeded(
        deviceId = deviceShieldId,
        deviceName = deviceName,
        appVersion = BuildConfig.VERSION_NAME,
        vipActive = vipStateFlow.value.vipActive,
      )
    }
  }

  fun onAppForegrounded() {
    val nowMs = System.currentTimeMillis()
    if (nowMs - lastForegroundSyncMs < LocalVipVaultStore.CONFIG_TTL_MS) return
    lastForegroundSyncMs = nowMs
    viewModelScope.launch {
      val cfg = repo.fetchGlobalConfigOnce(force = false)
      globalConfigFlow.value = cfg
      PythonRuntimeManager.setTerminalMaxLines(cfg.maxTerminalLines)

      val post = repo.fetchVipFreePostOnce(force = false)
      vipFreePostFlow.value = post

      val isAdmin = vipStateFlow.value.isAdmin
      val (rawBlocked, blockReason) = repo.checkBlockedStatusOnce(deviceShieldId, force = false)
      val blockedNow = rawBlocked && !isAdmin
      if (blockedNow) {
        repo.clearLocalVipGrant()
        PythonRuntimeManager.setVipAccessGrant(false, 0L, 0L)
        vipStateFlow.update {
          it.copy(
            vipActive = false,
            activeKey = "",
            expiresAtServerMs = 0L,
            remainingSeconds = 0L,
            totalDurationSeconds = 0L,
            isBlocked = true,
            blockReason = blockReason,
          )
        }
        if (PythonRuntimeManager.isSessionActive()) {
          PythonRuntimeManager.stopPythonSession(app, keepOverlayIfShowing = false)
        }
      } else if (vipStateFlow.value.isBlocked && !blockedNow) {
        vipStateFlow.update { it.copy(isBlocked = false, blockReason = "") }
      }

      repo.registerUserCheckInIfNeeded(
        deviceId = deviceShieldId,
        deviceName = deviceName,
        appVersion = BuildConfig.VERSION_NAME,
        vipActive = vipStateFlow.value.vipActive,
      )
    }
  }

  private fun syncAdminLockoutFromServer() {
    viewModelScope.launch {
      adminLockoutStatusFlow.value = repo.syncAndCheckAdminLockoutStatus(deviceShieldId)
    }
  }

  private fun startElapsedAndVipCountdownTicker() {
    viewModelScope.launch {
      while (isActive) {
        val startedAt = PythonRuntimeManager.sessionStartMillis.value
        elapsedSecondsFlow.value =
          if (startedAt != null) ((System.currentTimeMillis() - startedAt) / 1000L).coerceAtLeast(0L)
          else 0L

        val curVip = vipStateFlow.value
        if (curVip.vipActive && curVip.expiresAtServerMs > 0L) {
          val wallEstimate = System.currentTimeMillis() + curVip.serverClockOffsetMs
          val monotonicEstimate = if (
            curVip.anchorServerMs > 0L &&
            curVip.anchorElapsedMs > 0L &&
            SystemClock.elapsedRealtime() >= curVip.anchorElapsedMs
          ) {
            curVip.anchorServerMs + (SystemClock.elapsedRealtime() - curVip.anchorElapsedMs)
          } else {
            0L
          }
          val effectiveNow = maxOf(wallEstimate, monotonicEstimate)
          val rem = ((curVip.expiresAtServerMs - effectiveNow) / 1000L).coerceAtLeast(0L)
          if (rem <= 0L) {
            revokeLocalVipState()
          } else if (rem != curVip.remainingSeconds) {
            vipStateFlow.update { it.copy(remainingSeconds = rem) }
          }
        }
        delay(1_000L)
      }
    }
  }

  fun onVipDialogOpened() {
    viewModelScope.launch {
      val post = repo.fetchVipFreePostOnce(force = false)
      vipFreePostFlow.value = post
      val cfg = repo.fetchGlobalConfigOnce(force = false)
      globalConfigFlow.value = cfg
      PythonRuntimeManager.setTerminalMaxLines(cfg.maxTerminalLines)
    }
  }

  fun refreshVipPortalStatus() {
    if (isVipSyncingFlow.value) return
    isVipSyncingFlow.value = true
    vipErrorFlow.value = null
    viewModelScope.launch {
      try {
        val cfg = repo.fetchGlobalConfigOnce(force = true)
        globalConfigFlow.value = cfg
        PythonRuntimeManager.setTerminalMaxLines(cfg.maxTerminalLines)

        val post = repo.fetchVipFreePostOnce(force = true)
        vipFreePostFlow.value = post

        if (vipStateFlow.value.vipActive) {
          repo.verifyVipAccessOnlineOnce(deviceShieldId, deviceName).onSuccess { verified ->
            applyVerifiedVipState(verified)
          }.onFailure { err ->
            vipErrorFlow.value = err.localizedMessage ?: "Failed to sync VIP status."
          }
        } else {
          val (rawBlocked, blockReason) = repo.checkBlockedStatusOnce(deviceShieldId, force = true)
          val blockedNow = rawBlocked && !vipStateFlow.value.isAdmin
          vipStateFlow.update {
            it.copy(
              isBlocked = blockedNow,
              blockReason = if (blockedNow) blockReason else "",
            )
          }
        }
      } finally {
        isVipSyncingFlow.value = false
      }
    }
  }

  private fun applyVerifiedVipState(verified: VipAccessState) {
    vipStateFlow.value = verified
    PythonRuntimeManager.setVipAccessGrant(
      active = verified.vipActive,
      expiresAtServerMs = verified.expiresAtServerMs,
      serverClockOffsetMs = verified.serverClockOffsetMs,
      anchorServerMs = verified.anchorServerMs,
      anchorElapsedMs = if (verified.anchorElapsedMs > 0L) verified.anchorElapsedMs else SystemClock.elapsedRealtime(),
    )
  }

  private fun revokeLocalVipState() {
    repo.clearLocalVipGrant()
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

  private fun revokeOnlineAdminStateDueToSessionExpiry() {
    clearAdminLists()
    showAdminDialogFlow.value = false
    vipStateFlow.update { it.copy(isAdmin = false, adminEmail = "") }
    adminOnlineLoginErrorFlow.value =
      "Firebase Admin password changed or session expired. Please sign in again."
  }

  private fun clearAdminLists() {
    adminKeysFlow.value = emptyList()
    adminBlockedDevicesFlow.value = emptyList()
    adminLockoutsFlow.value = emptyList()
  }

  fun refreshAdminDashboardData(showNotice: Boolean = false) {
    if (!vipStateFlow.value.isAdmin) return
    if (isAdminSyncingFlow.value && !showNotice) return
    isAdminSyncingFlow.value = true
    viewModelScope.launch {
      try {
        if (!repo.checkIsGoogleAdmin()) {
          val valid = repo.verifyOnlineAdminSessionValid()
          if (!valid) {
            revokeOnlineAdminStateDueToSessionExpiry()
            return@launch
          }
        }
        val cfg = repo.fetchGlobalConfigOnce(force = true)
        globalConfigFlow.value = cfg
        PythonRuntimeManager.setTerminalMaxLines(cfg.maxTerminalLines)

        val post = repo.fetchVipFreePostOnce(force = true)
        vipFreePostFlow.value = post

        repo.fetchAdminDashboardData(forceUsers = false).onSuccess { snap ->
          adminKeysFlow.value = snap.keys
          adminBlockedDevicesFlow.value = snap.blockedDevices
          adminLockoutsFlow.value = snap.lockouts
          adminUsersFlow.value = snap.users
          usersLastSyncedMsFlow.value = snap.usersCachedAtMs
          if (showNotice) {
            val lockedCount = snap.lockouts.count { it.locked }
            adminNoticeFlow.value =
              "Synced ${snap.keys.size} keys, ${snap.users.size} users (cached 2.5h), ${snap.blockedDevices.size} blocked, $lockedCount lockouts."
          }
        }.onFailure { err ->
          if (showNotice) {
            adminNoticeFlow.value = err.localizedMessage ?: "Failed to sync Admin data."
          }
        }
      } finally {
        isAdminSyncingFlow.value = false
      }
    }
  }

  fun adminForceSyncUsers() {
    if (!vipStateFlow.value.isAdmin || isAdminSyncingFlow.value) return
    isAdminSyncingFlow.value = true
    viewModelScope.launch {
      try {
        val (users, cachedAt) = repo.fetchAdminUsersDirectoryOnce(force = true)
        adminUsersFlow.value = users
        usersLastSyncedMsFlow.value = cachedAt
        adminNoticeFlow.value = "Synced ${users.size} users in 1 query (cached for 2.5h)."
      } catch (e: Exception) {
        adminNoticeFlow.value = e.localizedMessage ?: "Failed to sync users directory."
      } finally {
        isAdminSyncingFlow.value = false
      }
    }
  }

  fun onHeaderLoginClicked() {
    if (vipStateFlow.value.isAdmin) {
      openAdminDialog()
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
          adminLockoutStatusFlow.value = AdminLockoutStatus()
          adminOnlineLoginErrorFlow.value = null
          showAdminLoginDialogFlow.value = false
          handleAdminSignedIn(email = outcome.session.adminEmail, isGoogle = false)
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
      openAdminDialog()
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
      openAdminDialog()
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
        adminLockoutStatusFlow.value = AdminLockoutStatus()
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
    showAdminDialogFlow.value = true
    refreshAdminDashboardData(showNotice = false)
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
      result.onSuccess {
        adminPasswordChangeSuccessFlow.value =
          "Password updated in Firebase Vault! All other sessions invalidated."
        adminNoticeFlow.value = "Admin vault password rotated successfully."
        refreshAdminDashboardData(showNotice = false)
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
      refreshAdminDashboardData(showNotice = false)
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
    clearAdminLists()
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

  fun activateVipKey(rawKey: String, onSuccessCloseDialog: () -> Unit = {}) {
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
        val finalState = activated.copy(isVerifying = false)
        applyVerifiedVipState(finalState)
        val hours = ((finalState.totalDurationSeconds + 3_599L) / 3_600L).coerceAtLeast(1L)
        vipUnlockCelebrationDurationFlow.value = formatKeyDurationHours(hours)
        vipUnlockCelebrationKeyFlow.value = finalState.activeKey
        onSuccessCloseDialog()
        viewModelScope.launch {
          repo.registerUserCheckInIfNeeded(
            deviceId = deviceShieldId,
            deviceName = deviceName,
            appVersion = BuildConfig.VERSION_NAME,
            vipActive = true,
          )
        }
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
        refreshAdminDashboardData(showNotice = false)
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
        refreshAdminDashboardData(showNotice = false)
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Bulk generation failed"
      }
    }
  }

  fun adminRefreshKeys() {
    refreshAdminDashboardData(showNotice = true)
  }

  fun adminToggleKey(keyId: String, active: Boolean) {
    viewModelScope.launch {
      repo.setAdminKeyActive(keyId, active).onSuccess {
        adminNoticeFlow.value = if (active) "Enabled $keyId" else "Disabled $keyId"
        refreshAdminDashboardData(showNotice = false)
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to update key"
      }
    }
  }

  fun adminDeleteKey(keyId: String) {
    viewModelScope.launch {
      repo.deleteAdminKey(keyId).onSuccess {
        adminNoticeFlow.value = "Deleted key $keyId"
        refreshAdminDashboardData(showNotice = false)
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to delete key"
      }
    }
  }

  fun adminExtendKeyHours(keyId: String, extraHours: Int) {
    viewModelScope.launch {
      repo.extendAdminVipKeyHours(keyId, extraHours).onSuccess { nextHours ->
        adminNoticeFlow.value = "Extended $keyId -> ${formatKeyDurationHours(nextHours)}"
        refreshAdminDashboardData(showNotice = false)
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to extend key"
      }
    }
  }

  fun adminIncreaseKeySlots(keyId: String, extraSlots: Int) {
    viewModelScope.launch {
      repo.increaseAdminKeySlots(keyId, extraSlots).onSuccess { nextMax ->
        adminNoticeFlow.value = "Expanded $keyId limit -> $nextMax users"
        refreshAdminDashboardData(showNotice = false)
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to increase slots"
      }
    }
  }

  fun adminRevokeVipKey(keyId: String) {
    viewModelScope.launch {
      repo.adminRevokeVipKey(keyId).onSuccess {
        adminNoticeFlow.value = "Disabled VIP key $keyId"
        refreshAdminDashboardData(showNotice = false)
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to revoke key"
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
        vipFreePostFlow.value = repo.loadCachedVipFreePost()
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

  fun adminBlockDevice(targetDeviceId: String, targetDeviceName: String, reason: String = "Blocked by Admin") {
    viewModelScope.launch {
      repo.adminBlockDevice(
        targetDeviceId = targetDeviceId,
        targetDeviceName = targetDeviceName,
        reason = reason.trim().ifBlank { "Blocked by Admin" },
      ).onSuccess {
        adminNoticeFlow.value = "Blocked device: $targetDeviceName"
        refreshAdminDashboardData(showNotice = false)
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to block device"
      }
    }
  }

  fun adminUnblockDevice(targetDeviceId: String, targetDeviceName: String) {
    viewModelScope.launch {
      repo.adminUnblockDevice(targetDeviceId).onSuccess {
        adminNoticeFlow.value = "Unblocked device: $targetDeviceName"
        refreshAdminDashboardData(showNotice = false)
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
          adminLockoutStatusFlow.value = AdminLockoutStatus()
        }
        adminNoticeFlow.value = "Unlocked Admin Panel access for $label"
        refreshAdminDashboardData(showNotice = false)
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to unlock device lockout"
      }
    }
  }

  fun adminUpdateGlobalConfig(config: GlobalAppConfigRecord) {
    adminNoticeFlow.value = null
    viewModelScope.launch {
      repo.updateGlobalAppConfig(config).onSuccess {
        val updated = repo.loadCachedGlobalConfig()
        globalConfigFlow.value = updated
        PythonRuntimeManager.setTerminalMaxLines(updated.maxTerminalLines)
        adminNoticeFlow.value = "All server & UI settings saved!"
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to update configuration"
      }
    }
  }

  fun adminResetGlobalConfig() {
    adminNoticeFlow.value = null
    viewModelScope.launch {
      repo.resetGlobalAppConfigToDefaults().onSuccess {
        val updated = repo.loadCachedGlobalConfig()
        globalConfigFlow.value = updated
        PythonRuntimeManager.setTerminalMaxLines(updated.maxTerminalLines)
        adminNoticeFlow.value = "App customization reset to factory defaults!"
      }.onFailure { err ->
        adminNoticeFlow.value = err.localizedMessage ?: "Failed to reset defaults"
      }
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

  private data class BaseRunnerSnapshot(
    val runnerStatus: RunnerStatus,
    val statusDetail: String,
    val terminalLines: List<TerminalLine>,
    val isBackgroundActive: Boolean,
    val isOverlayVisible: Boolean,
  )

  private data class PackageBootstrapSnapshot(
    val status: PackageInstallStatus,
    val progressText: String,
    val progressFraction: Float,
    val errorDetail: String,
  )

  private data class VipPortalUiSnapshot(
    val vipState: VipAccessState,
    val vipErrorMessage: String?,
    val isVipSyncing: Boolean,
    val celebrationKey: String?,
    val celebrationDuration: String,
  )

  private data class AdminConfigSnapshot(
    val globalConfig: GlobalAppConfigRecord,
    val vipFreePost: VipFreePostRecord,
    val adminBlockedDevices: List<BlockedDeviceRecord>,
    val adminLockouts: List<AdminLockoutRecord>,
    val isAdminPasswordChanging: Boolean,
    val adminPasswordChangeError: String?,
    val adminPasswordChangeSuccess: String?,
    val isAdminSyncing: Boolean,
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
    val vipPortal: VipPortalUiSnapshot,
    val adminKeys: List<VipKeyRecord>,
    val adminNotice: String?,
    val configSnapshot: AdminConfigSnapshot,
    val authUi: AdminAuthUiSnapshot,
    val adminUsers: List<AppUserRecord>,
    val usersLastSyncedMs: Long,
  )
}
