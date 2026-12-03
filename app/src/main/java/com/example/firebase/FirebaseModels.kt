package com.example.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class DeviceProfileRecord(
  @DocumentId val id: String = "",
  val deviceId: String = "",
  val deviceName: String = "",
  val activeVipKey: String = "",
  @ServerTimestamp val serverClockAt: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class VipKeyRecord(
  @DocumentId val id: String = "",
  val active: Boolean = false,
  val deleted: Boolean = false,
  val durationDays: Int = 1,
  val durationHours: Long = 24L,
  val maxUsers: Int = 1,
  val usedCount: Int = 0,
  val note: String = "",
  val used: Boolean = false,
  val usedByUid: String = "",
  val usedByDeviceId: String = "",
  val usedByDeviceName: String = "",
  val usedByEmail: String = "",
  @ServerTimestamp val redeemedAt: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  val effectiveHours: Long
    get() = if (durationHours > 0L) durationHours.coerceIn(1L, 8760L) else (durationDays.coerceIn(1, 365).toLong() * 24L)

  val effectiveDays: Int
    get() = ((effectiveHours + 23L) / 24L).toInt().coerceAtLeast(1)

  val formattedDuration: String
    get() = formatKeyDurationHours(effectiveHours)

  val effectiveMaxUsers: Int
    get() = maxUsers.coerceAtLeast(1)

  val effectiveUsedCount: Int
    get() = maxOf(usedCount, if (used) 1 else 0).coerceAtMost(effectiveMaxUsers)

  val isSlotsExhausted: Boolean
    get() = effectiveUsedCount >= effectiveMaxUsers || (used && maxUsers <= 1)
}

fun formatKeyDurationHours(totalHours: Long): String {
  val h = totalHours.coerceIn(1L, 8760L)
  val days = h / 24L
  val remHours = h % 24L
  return when {
    days <= 0L -> "${h}H"
    remHours == 0L -> "${days}D"
    else -> "${days}D ${remHours}H"
  }
}

@Keep
@IgnoreExtraProperties
data class VipKeyRedemptionRecord(
  @DocumentId val id: String = "",
  val deviceId: String = "",
  val deviceName: String = "",
  val uid: String = "",
  @ServerTimestamp val redeemedAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class DevicePresenceRecord(
  @DocumentId val id: String = "",
  val deviceId: String = "",
  val deviceName: String = "",
  val vipActive: Boolean = false,
  val sessionState: String = "IDLE",
  @ServerTimestamp val lastSeen: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class BlockedDeviceRecord(
  @DocumentId val id: String = "",
  val deviceId: String = "",
  val deviceName: String = "",
  val reason: String = "",
  val blocked: Boolean = true,
  @ServerTimestamp val blockedAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AdminLockoutRecord(
  @DocumentId val id: String = "",
  val deviceId: String = "",
  val deviceName: String = "",
  val failedAttempts: Int = 0,
  val locked: Boolean = false,
  val reason: String = "",
  @ServerTimestamp val lastAttemptAt: Timestamp? = null,
  @ServerTimestamp val lockedAt: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class AdminLockoutStatus(
  val failedAttempts: Int = 0,
  val locked: Boolean = false,
  val reason: String = "",
)

@Keep
@IgnoreExtraProperties
data class GlobalAppConfigRecord(
  @DocumentId val id: String = "global",
  val maintenanceMode: Boolean = false,
  val maintenanceMessage: String = "",
  val vipOnlyLaunch: Boolean = false,
  val terminalInputLocked: Boolean = false,
  val blockNewRedemptions: Boolean = false,
  val allowDismissUpdate: Boolean = true,
  val forceUpdateTitle: String = "",
  val announcement: String = "",
  val bannerAccent: String = "GOLD",
  val forceUpdateUrl: String = "",
  val supportUrl: String = "",
  val channelUrl: String = "",
  val appTitleOverride: String = "",
  val appSubtitleOverride: String = "",
  val terminalFontSizeSp: Int = 9,
  val maxTerminalLines: Int = 450,
  val terminalLineSpacing: String = "NORMAL",
  val showLineNumbers: Boolean = false,
  val terminalWordWrap: Boolean = false,
  val showCopyLogBtn: Boolean = true,
  val confirmDeleteAccount: Boolean = true,
  val lightingMode: String = "STANDARD",
  val vipWingsEnabled: Boolean = true,
  val vipWelcomeNote: String = "",
  val macro1Label: String = "Input 1",
  val macro1Command: String = "1",
  val macro2Label: String = "Input 2",
  val macro2Command: String = "2",
  val showLiveCounter: Boolean = true,
  val allowFloatingWindow: Boolean = true,
  val showQuickMacros: Boolean = true,
  val showDeleteAccountBtn: Boolean = true,
  val autoScrollTerminal: Boolean = true,
  val autoClearOnRestart: Boolean = false,
  val compactHeaderMode: Boolean = false,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class VipFreePostRecord(
  @DocumentId val id: String = "vip_free",
  val enabled: Boolean = false,
  val title: String = "vip key free",
  val content: String = "",
  val linkUrl: String = "",
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  val hasVisiblePost: Boolean
    get() = enabled && (content.isNotBlank() || linkUrl.isNotBlank())
}

data class AdminSessionHandle(
  val sessionId: String = "",
  val listToken: String = "",
  val adminEmail: String = "",
  val passwordVersion: Int = 1,
)

sealed class AdminOnlineLoginOutcome {
  data class Success(val session: AdminSessionHandle) : AdminOnlineLoginOutcome()
  data class NotAdminEmail(
    val email: String,
    val attempts: Int = 0,
    val locked: Boolean = false,
  ) : AdminOnlineLoginOutcome()
  data class WrongPassword(
    val message: String,
    val attempts: Int = 0,
    val locked: Boolean = false,
  ) : AdminOnlineLoginOutcome()
  data class DeviceLocked(
    val message: String,
    val attempts: Int = 5,
  ) : AdminOnlineLoginOutcome()
  data class NetworkOrConfigError(val message: String) : AdminOnlineLoginOutcome()
}

data class VipAccessState(
  val vipActive: Boolean = false,
  val activeKey: String = "",
  val expiresAtServerMs: Long = 0L,
  val remainingSeconds: Long = 0L,
  val totalDurationSeconds: Long = 0L,
  val isAdmin: Boolean = false,
  val isGoogleAdmin: Boolean = false,
  val adminEmail: String = "",
  val deviceShieldId: String = "",
  val deviceName: String = "",
  val isBlocked: Boolean = false,
  val blockReason: String = "",
  val serverClockOffsetMs: Long = 0L,
  val isVerifying: Boolean = false,
)
