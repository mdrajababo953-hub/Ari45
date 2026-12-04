package com.example.firebase

import android.content.Context
import android.os.SystemClock
import com.google.firebase.Timestamp
import java.security.MessageDigest
import java.util.Date
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.json.JSONArray
import org.json.JSONObject

data class SignedVipGrant(
  val keyId: String,
  val redeemedAtMs: Long,
  val expiresAtMs: Long,
  val durationHours: Long,
  val totalDurationSeconds: Long,
  val serverClockOffsetMs: Long,
  val anchorServerMs: Long,
  val anchorElapsedMs: Long,
)

class LocalVipVaultStore(context: Context) {
  private val appContext = context.applicationContext
  private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  @Volatile
  private var lastWallTouchMs: Long = 0L

  private fun hmacHex(deviceId: String, message: String): String {
    val keyMaterial = MessageDigest.getInstance("SHA-256")
      .digest("ARIYAN_V4_GRANT|${appContext.packageName}|$deviceId".toByteArray(Charsets.UTF_8))
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(keyMaterial, "HmacSHA256"))
    return mac.doFinal(message.toByteArray(Charsets.UTF_8))
      .joinToString("") { "%02x".format(it) }
  }

  private fun constantTimeEquals(a: String, b: String): Boolean {
    if (a.length != b.length || a.isEmpty()) return false
    var diff = 0
    for (i in a.indices) {
      diff = diff or (a[i].code xor b[i].code)
    }
    return diff == 0
  }

  fun saveVipGrant(
    deviceId: String,
    keyId: String,
    redeemedAtMs: Long,
    expiresAtMs: Long,
    durationHours: Long,
    serverClockOffsetMs: Long,
    anchorServerMs: Long,
    anchorElapsedMs: Long,
  ): SignedVipGrant {
    val nowWall = System.currentTimeMillis()
    val payload = "$deviceId|$keyId|$redeemedAtMs|$expiresAtMs|$durationHours"
    val sig = hmacHex(deviceId, payload)
    val totalSec = durationHours.coerceIn(1L, 8760L) * 3600L

    prefs.edit()
      .putString(K_VIP_KEY, keyId)
      .putLong(K_VIP_REDEEMED_MS, redeemedAtMs)
      .putLong(K_VIP_EXPIRES_MS, expiresAtMs)
      .putLong(K_VIP_HOURS, durationHours)
      .putLong(K_VIP_OFFSET_MS, serverClockOffsetMs)
      .putLong(K_VIP_ANCHOR_SERVER_MS, anchorServerMs)
      .putLong(K_VIP_ANCHOR_ELAPSED_MS, anchorElapsedMs)
      .putLong(K_VIP_LAST_WALL_MS, nowWall)
      .putString(K_VIP_SIG, sig)
      .apply()
    lastWallTouchMs = nowWall

    return SignedVipGrant(
      keyId = keyId,
      redeemedAtMs = redeemedAtMs,
      expiresAtMs = expiresAtMs,
      durationHours = durationHours,
      totalDurationSeconds = totalSec,
      serverClockOffsetMs = serverClockOffsetMs,
      anchorServerMs = anchorServerMs,
      anchorElapsedMs = anchorElapsedMs,
    )
  }

  fun loadValidVipGrant(deviceId: String): SignedVipGrant? {
    val keyId = prefs.getString(K_VIP_KEY, "").orEmpty()
    val redeemedAtMs = prefs.getLong(K_VIP_REDEEMED_MS, 0L)
    val expiresAtMs = prefs.getLong(K_VIP_EXPIRES_MS, 0L)
    val durationHours = prefs.getLong(K_VIP_HOURS, 0L)
    val sig = prefs.getString(K_VIP_SIG, "").orEmpty()
    if (keyId.isBlank() || redeemedAtMs <= 0L || expiresAtMs <= 0L || durationHours <= 0L) {
      return null
    }
    val expectedSig = hmacHex(deviceId, "$deviceId|$keyId|$redeemedAtMs|$expiresAtMs|$durationHours")
    if (!constantTimeEquals(sig, expectedSig)) {
      clearVipGrant()
      return null
    }

    val storedWallMs = prefs.getLong(K_VIP_LAST_WALL_MS, 0L)
    val nowWall = System.currentTimeMillis()
    // Detect aggressive backward clock manipulation across restarts
    if (storedWallMs > 0L && nowWall + CLOCK_ROLLBACK_TOLERANCE_MS < storedWallMs) {
      clearVipGrant()
      return null
    }
    if (nowWall - lastWallTouchMs > 30_000L && nowWall > storedWallMs) {
      prefs.edit().putLong(K_VIP_LAST_WALL_MS, nowWall).apply()
      lastWallTouchMs = nowWall
    }

    val savedOffset = prefs.getLong(K_VIP_OFFSET_MS, 0L)
    val savedAnchorServer = prefs.getLong(K_VIP_ANCHOR_SERVER_MS, 0L)
    val savedAnchorElapsed = prefs.getLong(K_VIP_ANCHOR_ELAPSED_MS, 0L)
    val currentElapsed = SystemClock.elapsedRealtime()

    val wallEstimate = nowWall + savedOffset
    val monotonicEstimate = if (
      savedAnchorServer > 0L &&
      savedAnchorElapsed > 0L &&
      currentElapsed >= savedAnchorElapsed
    ) {
      savedAnchorServer + (currentElapsed - savedAnchorElapsed)
    } else {
      0L
    }
    val effectiveNow = maxOf(wallEstimate, monotonicEstimate)
    if (effectiveNow >= expiresAtMs) {
      clearVipGrant()
      return null
    }

    return SignedVipGrant(
      keyId = keyId,
      redeemedAtMs = redeemedAtMs,
      expiresAtMs = expiresAtMs,
      durationHours = durationHours,
      totalDurationSeconds = durationHours.coerceIn(1L, 8760L) * 3600L,
      serverClockOffsetMs = savedOffset,
      anchorServerMs = if (savedAnchorServer > 0L && currentElapsed >= savedAnchorElapsed) savedAnchorServer else effectiveNow,
      anchorElapsedMs = if (savedAnchorServer > 0L && currentElapsed >= savedAnchorElapsed) savedAnchorElapsed else currentElapsed,
    )
  }

  fun clearVipGrant() {
    prefs.edit()
      .remove(K_VIP_KEY)
      .remove(K_VIP_REDEEMED_MS)
      .remove(K_VIP_EXPIRES_MS)
      .remove(K_VIP_HOURS)
      .remove(K_VIP_OFFSET_MS)
      .remove(K_VIP_ANCHOR_SERVER_MS)
      .remove(K_VIP_ANCHOR_ELAPSED_MS)
      .remove(K_VIP_LAST_WALL_MS)
      .remove(K_VIP_SIG)
      .apply()
  }

  fun saveGlobalConfig(config: GlobalAppConfigRecord) {
    val obj = JSONObject().apply {
      put("maintenanceMode", config.maintenanceMode)
      put("maintenanceMessage", config.maintenanceMessage)
      put("vipOnlyLaunch", config.vipOnlyLaunch)
      put("terminalInputLocked", config.terminalInputLocked)
      put("blockNewRedemptions", config.blockNewRedemptions)
      put("allowDismissUpdate", config.allowDismissUpdate)
      put("forceUpdateTitle", config.forceUpdateTitle)
      put("announcement", config.announcement)
      put("bannerAccent", config.bannerAccent)
      put("forceUpdateUrl", config.forceUpdateUrl)
      put("supportUrl", config.supportUrl)
      put("channelUrl", config.channelUrl)
      put("appTitleOverride", config.appTitleOverride)
      put("appSubtitleOverride", config.appSubtitleOverride)
      put("terminalFontSizeSp", config.terminalFontSizeSp)
      put("maxTerminalLines", config.maxTerminalLines)
      put("terminalLineSpacing", config.terminalLineSpacing)
      put("showLineNumbers", config.showLineNumbers)
      put("terminalWordWrap", config.terminalWordWrap)
      put("showCopyLogBtn", config.showCopyLogBtn)
      put("confirmDeleteAccount", config.confirmDeleteAccount)
      put("lightingMode", config.lightingMode)
      put("vipWingsEnabled", config.vipWingsEnabled)
      put("vipWelcomeNote", config.vipWelcomeNote)
      put("macro1Label", config.macro1Label)
      put("macro1Command", config.macro1Command)
      put("macro2Label", config.macro2Label)
      put("macro2Command", config.macro2Command)
      put("showLiveCounter", config.showLiveCounter)
      put("allowFloatingWindow", config.allowFloatingWindow)
      put("showQuickMacros", config.showQuickMacros)
      put("showDeleteAccountBtn", config.showDeleteAccountBtn)
      put("autoScrollTerminal", config.autoScrollTerminal)
      put("autoClearOnRestart", config.autoClearOnRestart)
      put("compactHeaderMode", config.compactHeaderMode)
    }
    prefs.edit()
      .putString(K_CONFIG_JSON, obj.toString())
      .putLong(K_CONFIG_FETCHED_MS, System.currentTimeMillis())
      .apply()
  }

  fun loadCachedGlobalConfig(): GlobalAppConfigRecord {
    val raw = prefs.getString(K_CONFIG_JSON, null) ?: return GlobalAppConfigRecord()
    return try {
      val obj = JSONObject(raw)
      GlobalAppConfigRecord(
        maintenanceMode = obj.optBoolean("maintenanceMode", false),
        maintenanceMessage = obj.optString("maintenanceMessage", ""),
        vipOnlyLaunch = obj.optBoolean("vipOnlyLaunch", false),
        terminalInputLocked = obj.optBoolean("terminalInputLocked", false),
        blockNewRedemptions = obj.optBoolean("blockNewRedemptions", false),
        allowDismissUpdate = obj.optBoolean("allowDismissUpdate", true),
        forceUpdateTitle = obj.optString("forceUpdateTitle", ""),
        announcement = obj.optString("announcement", ""),
        bannerAccent = obj.optString("bannerAccent", "GOLD"),
        forceUpdateUrl = obj.optString("forceUpdateUrl", ""),
        supportUrl = obj.optString("supportUrl", ""),
        channelUrl = obj.optString("channelUrl", ""),
        appTitleOverride = obj.optString("appTitleOverride", ""),
        appSubtitleOverride = obj.optString("appSubtitleOverride", ""),
        terminalFontSizeSp = obj.optInt("terminalFontSizeSp", 9).coerceIn(8, 16),
        maxTerminalLines = obj.optInt("maxTerminalLines", 450).coerceIn(100, 2000),
        terminalLineSpacing = obj.optString("terminalLineSpacing", "NORMAL"),
        showLineNumbers = obj.optBoolean("showLineNumbers", false),
        terminalWordWrap = obj.optBoolean("terminalWordWrap", false),
        showCopyLogBtn = obj.optBoolean("showCopyLogBtn", true),
        confirmDeleteAccount = obj.optBoolean("confirmDeleteAccount", true),
        lightingMode = obj.optString("lightingMode", "STANDARD"),
        vipWingsEnabled = obj.optBoolean("vipWingsEnabled", true),
        vipWelcomeNote = obj.optString("vipWelcomeNote", ""),
        macro1Label = obj.optString("macro1Label", "Input 1"),
        macro1Command = obj.optString("macro1Command", "1"),
        macro2Label = obj.optString("macro2Label", "Input 2"),
        macro2Command = obj.optString("macro2Command", "2"),
        showLiveCounter = obj.optBoolean("showLiveCounter", false),
        allowFloatingWindow = obj.optBoolean("allowFloatingWindow", true),
        showQuickMacros = obj.optBoolean("showQuickMacros", true),
        showDeleteAccountBtn = obj.optBoolean("showDeleteAccountBtn", true),
        autoScrollTerminal = obj.optBoolean("autoScrollTerminal", true),
        autoClearOnRestart = obj.optBoolean("autoClearOnRestart", false),
        compactHeaderMode = obj.optBoolean("compactHeaderMode", false),
      )
    } catch (_: Exception) {
      GlobalAppConfigRecord()
    }
  }

  fun isConfigCacheFresh(ttlMs: Long = CONFIG_TTL_MS): Boolean {
    val ts = prefs.getLong(K_CONFIG_FETCHED_MS, 0L)
    return ts > 0L && (System.currentTimeMillis() - ts) in 0L..ttlMs
  }

  fun saveVipFreePost(post: VipFreePostRecord) {
    val obj = JSONObject().apply {
      put("enabled", post.enabled)
      put("title", post.title)
      put("content", post.content)
      put("linkUrl", post.linkUrl)
    }
    prefs.edit()
      .putString(K_POST_JSON, obj.toString())
      .putLong(K_POST_FETCHED_MS, System.currentTimeMillis())
      .apply()
  }

  fun loadCachedVipFreePost(): VipFreePostRecord {
    val raw = prefs.getString(K_POST_JSON, null) ?: return VipFreePostRecord()
    return try {
      val obj = JSONObject(raw)
      VipFreePostRecord(
        enabled = obj.optBoolean("enabled", false),
        title = obj.optString("title", "vip key free"),
        content = obj.optString("content", ""),
        linkUrl = obj.optString("linkUrl", ""),
      )
    } catch (_: Exception) {
      VipFreePostRecord()
    }
  }

  fun isPostCacheFresh(ttlMs: Long = POST_TTL_MS): Boolean {
    val ts = prefs.getLong(K_POST_FETCHED_MS, 0L)
    return ts > 0L && (System.currentTimeMillis() - ts) in 0L..ttlMs
  }

  fun saveBlockedStatus(blocked: Boolean, reason: String) {
    prefs.edit()
      .putBoolean(K_BLOCKED_FLAG, blocked)
      .putString(K_BLOCKED_REASON, reason.take(200))
      .putLong(K_BLOCKED_FETCHED_MS, System.currentTimeMillis())
      .apply()
  }

  fun loadCachedBlockedStatus(): Pair<Boolean, String> {
    return prefs.getBoolean(K_BLOCKED_FLAG, false) to prefs.getString(K_BLOCKED_REASON, "").orEmpty()
  }

  fun isBlockedCacheFresh(ttlMs: Long = BLOCKED_TTL_MS): Boolean {
    val ts = prefs.getLong(K_BLOCKED_FETCHED_MS, 0L)
    return ts > 0L && (System.currentTimeMillis() - ts) in 0L..ttlMs
  }

  fun shouldCheckInUser(vipActive: Boolean, appVersion: String): Boolean {
    val lastCheckIn = prefs.getLong(K_USER_CHECKIN_MS, 0L)
    val lastVip = prefs.getBoolean(K_USER_CHECKIN_VIP, false)
    val lastVer = prefs.getString(K_USER_CHECKIN_VER, "").orEmpty()
    if (lastCheckIn <= 0L) return true
    if (lastVip != vipActive || lastVer != appVersion) return true
    val age = System.currentTimeMillis() - lastCheckIn
    return age !in 0L..USER_CHECKIN_TTL_MS
  }

  fun markUserCheckedIn(vipActive: Boolean, appVersion: String) {
    prefs.edit()
      .putLong(K_USER_CHECKIN_MS, System.currentTimeMillis())
      .putBoolean(K_USER_CHECKIN_VIP, vipActive)
      .putString(K_USER_CHECKIN_VER, appVersion)
      .apply()
  }

  fun saveUserDirectory(users: List<AppUserRecord>): Long {
    val nowMs = System.currentTimeMillis()
    val arr = JSONArray()
    users.take(150).forEach { user ->
      arr.put(
        JSONObject().apply {
          put("id", user.id.ifBlank { user.deviceId })
          put("deviceId", user.deviceId.ifBlank { user.id })
          put("deviceName", user.deviceName)
          put("appVersion", user.appVersion)
          put("vipActive", user.vipActive)
          put("firstSeenMs", user.firstSeenAt?.toDate()?.time ?: 0L)
          put("lastSeenMs", user.lastSeenAt?.toDate()?.time ?: 0L)
        },
      )
    }
    prefs.edit()
      .putString(K_USERS_DIR_JSON, arr.toString())
      .putLong(K_USERS_DIR_FETCHED_MS, nowMs)
      .apply()
    return nowMs
  }

  fun loadCachedUserDirectory(): List<AppUserRecord> {
    val raw = prefs.getString(K_USERS_DIR_JSON, null) ?: return emptyList()
    return try {
      val arr = JSONArray(raw)
      buildList {
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val devId = obj.optString("deviceId", "")
          if (devId.isBlank()) continue
          val firstMs = obj.optLong("firstSeenMs", 0L)
          val lastMs = obj.optLong("lastSeenMs", 0L)
          add(
            AppUserRecord(
              id = obj.optString("id", devId),
              deviceId = devId,
              deviceName = obj.optString("deviceName", "Android Device"),
              appVersion = obj.optString("appVersion", "4.0"),
              vipActive = obj.optBoolean("vipActive", false),
              firstSeenAt = if (firstMs > 0L) Timestamp(Date(firstMs)) else null,
              lastSeenAt = if (lastMs > 0L) Timestamp(Date(lastMs)) else null,
            ),
          )
        }
      }
    } catch (_: Exception) {
      emptyList()
    }
  }

  fun getUserDirectoryCachedAtMs(): Long = prefs.getLong(K_USERS_DIR_FETCHED_MS, 0L)

  fun isUserDirectoryCacheFresh(ttlMs: Long = USER_DIRECTORY_TTL_MS): Boolean {
    val ts = prefs.getLong(K_USERS_DIR_FETCHED_MS, 0L)
    return ts > 0L && (System.currentTimeMillis() - ts) in 0L..ttlMs
  }

  companion object {
    private const val PREFS_NAME = "vip_grant_v4_prefs"
    private const val K_VIP_KEY = "grant_key"
    private const val K_VIP_REDEEMED_MS = "grant_redeemed_ms"
    private const val K_VIP_EXPIRES_MS = "grant_expires_ms"
    private const val K_VIP_HOURS = "grant_duration_hours"
    private const val K_VIP_OFFSET_MS = "grant_offset_ms"
    private const val K_VIP_ANCHOR_SERVER_MS = "grant_anchor_server_ms"
    private const val K_VIP_ANCHOR_ELAPSED_MS = "grant_anchor_elapsed_ms"
    private const val K_VIP_LAST_WALL_MS = "grant_last_wall_ms"
    private const val K_VIP_SIG = "grant_sig"

    private const val K_CONFIG_JSON = "cached_config_json"
    private const val K_CONFIG_FETCHED_MS = "cached_config_ms"
    private const val K_POST_JSON = "cached_post_json"
    private const val K_POST_FETCHED_MS = "cached_post_ms"
    private const val K_BLOCKED_FLAG = "cached_blocked"
    private const val K_BLOCKED_REASON = "cached_blocked_reason"
    private const val K_BLOCKED_FETCHED_MS = "cached_blocked_ms"

    private const val K_USER_CHECKIN_MS = "user_checkin_ms"
    private const val K_USER_CHECKIN_VIP = "user_checkin_vip"
    private const val K_USER_CHECKIN_VER = "user_checkin_ver"
    private const val K_USERS_DIR_JSON = "cached_users_dir_json"
    private const val K_USERS_DIR_FETCHED_MS = "cached_users_dir_ms"

    const val CONFIG_TTL_MS = 90_000L
    const val POST_TTL_MS = 90_000L
    const val BLOCKED_TTL_MS = 300_000L
    const val USER_DIRECTORY_TTL_MS = 9_000_000L
    const val USER_CHECKIN_TTL_MS = 12L * 3_600_000L
    private const val CLOCK_ROLLBACK_TOLERANCE_MS = 180_000L
  }
}
