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
  val durationHours: Long = 24L,
  val note: String = "",
  val used: Boolean = false,
  val usedByUid: String = "",
  val usedByDeviceId: String = "",
  val usedByDeviceName: String = "",
  val usedByEmail: String = "",
  @ServerTimestamp val redeemedAt: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class DevicePresenceRecord(
  @DocumentId val id: String = "",
  val deviceId: String = "",
  val deviceName: String = "",
  val vipActive: Boolean = false,
  val activeVipKey: String = "",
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
data class GlobalAppConfigRecord(
  @DocumentId val id: String = "global",
  val maintenanceMode: Boolean = false,
  val vipOnlyLaunch: Boolean = false,
  val announcement: String = "",
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class VipAccessState(
  val vipActive: Boolean = false,
  val activeKey: String = "",
  val expiresAtServerMs: Long = 0L,
  val remainingSeconds: Long = 0L,
  val isAdmin: Boolean = false,
  val adminEmail: String = "",
  val deviceShieldId: String = "",
  val deviceName: String = "",
  val isBlocked: Boolean = false,
  val blockReason: String = "",
  val serverClockOffsetMs: Long = 0L,
  val isVerifying: Boolean = false,
)
