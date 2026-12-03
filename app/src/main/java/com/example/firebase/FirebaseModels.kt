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
  val effectiveDays: Int
    get() = if (durationDays >= 1) durationDays else ((durationHours + 23L) / 24L).toInt().coerceAtLeast(1)

  val effectiveMaxUsers: Int
    get() = maxUsers.coerceAtLeast(1)

  val effectiveUsedCount: Int
    get() = maxOf(usedCount, if (used) 1 else 0).coerceAtMost(effectiveMaxUsers)

  val isSlotsExhausted: Boolean
    get() = effectiveUsedCount >= effectiveMaxUsers || (used && maxUsers <= 1)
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
  val announcement: String = "",
  val bannerAccent: String = "GOLD",
  val forceUpdateUrl: String = "",
  val supportUrl: String = "",
  val appTitleOverride: String = "",
  val appSubtitleOverride: String = "",
  val terminalFontSizeSp: Int = 9,
  val maxTerminalLines: Int = 450,
  val lightingMode: String = "STANDARD",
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
