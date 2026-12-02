package com.example.firebase

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

sealed class VipActivationFailure(message: String) : Exception(message) {
  class InvalidFormat(msg: String) : VipActivationFailure(msg)
  class KeyNotFound(msg: String) : VipActivationFailure(msg)
  class KeyDisabled(msg: String) : VipActivationFailure(msg)
  class KeyUsedOnOtherDevice(msg: String) : VipActivationFailure(msg)
  class KeyExpired(msg: String) : VipActivationFailure(msg)
}

class VipAndPresenceRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id),
    ),
  )

  private val random = SecureRandom()

  private fun requireAdminUid(): String {
    return auth.currentUser?.uid
      ?: throw IllegalStateException("Admin must be signed in with Firebase Gmail first.")
  }

  @SuppressLint("HardwareIds")
  fun computeDeviceShieldId(context: Context): String {
    val androidId = try {
      Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: ""
    } catch (_: Exception) {
      ""
    }
    val raw = "${androidId}|${context.packageName}|${Build.BOARD}|${Build.BRAND}|${Build.MODEL}|A9X_SHIELD"
    val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
  }

  fun computeReadableDeviceName(): String {
    val manufacturer = Build.MANUFACTURER.orEmpty().trim()
    val model = Build.MODEL.orEmpty().trim()
    val base = when {
      manufacturer.isEmpty() -> model
      model.isEmpty() -> manufacturer
      model.startsWith(manufacturer, ignoreCase = true) -> model
      else -> "${
        manufacturer.replaceFirstChar {
          if (it.isLowerCase()) it.titlecase() else it.toString()
        }
      } $model"
    }.ifBlank { "Android Device" }
    val osVersion = Build.VERSION.RELEASE.orEmpty().trim()
    return (if (osVersion.isNotBlank()) "$base (Android $osVersion)" else base).take(120)
  }

  suspend fun checkIsAdmin(): Boolean {
    val user = auth.currentUser ?: return false
    val resolvedEmail = user.email?.takeIf { it.isNotBlank() }
      ?: user.providerData.firstOrNull { !it.email.isNullOrBlank() }?.email.orEmpty()
    if (resolvedEmail.equals(ADMIN_EMAIL, ignoreCase = true) && user.isEmailVerified) {
      return true
    }
    return try {
      db.collection("admins").document(user.uid).get(Source.SERVER).await().exists()
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      false
    }
  }

  fun currentAdminEmail(): String {
    val user = auth.currentUser ?: return ""
    return user.email?.takeIf { it.isNotBlank() }
      ?: user.providerData.firstOrNull { !it.email.isNullOrBlank() }?.email.orEmpty()
  }

  suspend fun probeServerTimeAndDeviceProfile(
    deviceId: String,
    deviceName: String,
    activeVipKeyOverride: String? = null,
  ): Result<Pair<DeviceProfileRecord, Long>> {
    val docPath = "device_profiles/$deviceId"
    return try {
      val cleanName = deviceName.trim().ifBlank { "Android Device" }.take(120)
      val docRef = db.collection("device_profiles").document(deviceId)
      val existing = try {
        docRef.get(Source.SERVER).await()
      } catch (_: Exception) {
        docRef.get().await()
      }

      if (!existing.exists()) {
        val createPayload = mapOf(
          "deviceId" to deviceId,
          "deviceName" to cleanName,
          "activeVipKey" to (activeVipKeyOverride ?: ""),
          "serverClockAt" to FieldValue.serverTimestamp(),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        docRef.set(createPayload).await()
      } else {
        val updatePayload = mutableMapOf<String, Any>(
          "deviceName" to cleanName,
          "serverClockAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (activeVipKeyOverride != null) {
          updatePayload["activeVipKey"] = activeVipKeyOverride
        }
        docRef.update(updatePayload).await()
      }

      val fresh = docRef.get(Source.SERVER).await()
      val profile = fresh.toObject(
        DeviceProfileRecord::class.java,
        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
      ) ?: DeviceProfileRecord(id = deviceId, deviceId = deviceId, deviceName = cleanName)
      val serverNowMs = (fresh.getTimestamp("serverClockAt") ?: Timestamp.now()).toDate().time
      Result.success(profile to serverNowMs)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, docPath)
      Result.failure(e)
    }
  }

  suspend fun verifyCurrentVipAccess(
    deviceId: String,
    deviceName: String,
  ): Result<VipAccessState> {
    val isAdmin = checkIsAdmin()
    val adminEmail = if (isAdmin) auth.currentUser?.email.orEmpty() else ""

    val blockedSnap = try {
      db.collection("blocked_devices").document(deviceId).get(Source.SERVER).await()
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      null
    }
    val blockedRecord = if (blockedSnap != null && blockedSnap.exists()) {
      blockedSnap.toObject(BlockedDeviceRecord::class.java)
    } else {
      null
    }
    val isBlocked = blockedRecord?.blocked == true && !isAdmin
    val blockReason = if (isBlocked) blockedRecord.reason else ""

    val probeResult = probeServerTimeAndDeviceProfile(deviceId, deviceName)
    val (profile, serverNowMs) = probeResult.getOrElse { err ->
      return Result.failure(err)
    }
    val offsetMs = serverNowMs - System.currentTimeMillis()
    val boundKey = profile.activeVipKey.trim()
    if (boundKey.isEmpty() || !KEY_REGEX.matches(boundKey)) {
      return Result.success(
        VipAccessState(
          vipActive = false,
          activeKey = "",
          isAdmin = isAdmin,
          adminEmail = adminEmail,
          deviceShieldId = deviceId,
          deviceName = deviceName,
          isBlocked = isBlocked,
          blockReason = blockReason,
          serverClockOffsetMs = offsetMs,
        ),
      )
    }

    val keyPath = "vip_keys/$boundKey"
    return try {
      val keySnap = db.collection("vip_keys").document(boundKey).get(Source.SERVER).await()
      if (!keySnap.exists()) {
        clearBoundVipKey(deviceId, deviceName)
        return Result.success(
          VipAccessState(
            vipActive = false,
            isAdmin = isAdmin,
            adminEmail = adminEmail,
            deviceShieldId = deviceId,
            deviceName = deviceName,
            isBlocked = isBlocked,
            blockReason = blockReason,
            serverClockOffsetMs = offsetMs,
          ),
        )
      }
      val keyRecord = keySnap.toObject(
        VipKeyRecord::class.java,
        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
      )
      val redeemedMs = keyRecord?.redeemedAt?.toDate()?.time ?: 0L
      val durationHours = (keyRecord?.durationHours ?: 24L).coerceIn(1L, 8760L)
      val expiresAtMs = redeemedMs + durationHours * 3_600_000L
      val isStillValid = keyRecord != null &&
        keyRecord.active &&
        keyRecord.used &&
        keyRecord.usedByDeviceId == deviceId &&
        redeemedMs > 0L &&
        serverNowMs < expiresAtMs

      if (!isStillValid) {
        clearBoundVipKey(deviceId, deviceName)
        Result.success(
          VipAccessState(
            vipActive = false,
            isAdmin = isAdmin,
            adminEmail = adminEmail,
            deviceShieldId = deviceId,
            deviceName = deviceName,
            isBlocked = isBlocked,
            blockReason = blockReason,
            serverClockOffsetMs = offsetMs,
          ),
        )
      } else {
        val remainingSec = ((expiresAtMs - serverNowMs) / 1000L).coerceAtLeast(0L)
        Result.success(
          VipAccessState(
            vipActive = true,
            activeKey = boundKey,
            expiresAtServerMs = expiresAtMs,
            remainingSeconds = remainingSec,
            isAdmin = isAdmin,
            adminEmail = adminEmail,
            deviceShieldId = deviceId,
            deviceName = deviceName,
            isBlocked = isBlocked,
            blockReason = blockReason,
            serverClockOffsetMs = offsetMs,
          ),
        )
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.GET, keyPath)
      Result.failure(e)
    }
  }

  private suspend fun clearBoundVipKey(deviceId: String, deviceName: String) {
    try {
      db.collection("device_profiles").document(deviceId).update(
        mapOf(
          "deviceName" to deviceName.take(120),
          "activeVipKey" to "",
          "serverClockAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      ).await()
    } catch (_: Exception) {
    }
  }

  suspend fun activateVipKey(
    rawKey: String,
    deviceId: String,
    deviceName: String,
  ): Result<VipAccessState> {
    val cleanKey = rawKey.trim()
    if (!KEY_REGEX.matches(cleanKey)) {
      return Result.failure(VipActivationFailure.InvalidFormat("Invalid key format."))
    }
    val cleanName = deviceName.trim().ifBlank { "Android Device" }.take(120)
    val signedInUser = auth.currentUser
    val uid = signedInUser?.uid.orEmpty()
    val userEmail = signedInUser?.email.orEmpty().take(200)
    val isAdmin = checkIsAdmin()
    val adminEmail = if (isAdmin) userEmail else ""
    val (_, serverNowMs) = probeServerTimeAndDeviceProfile(deviceId, cleanName).getOrElse {
      return Result.failure(it)
    }
    val keyPath = "vip_keys/$cleanKey"

    return try {
      val keyRef = db.collection("vip_keys").document(cleanKey)
      val txOutcome = db.runTransaction { tx ->
        val snap = tx.get(keyRef)
        if (!snap.exists()) {
          throw VipActivationFailure.KeyNotFound("Wrong Key! Invalid VIP key.")
        }
        val active = snap.getBoolean("active") == true
        if (!active) {
          throw VipActivationFailure.KeyDisabled("This VIP key has been disabled.")
        }
        val used = snap.getBoolean("used") == true
        val usedByDevice = snap.getString("usedByDeviceId").orEmpty()
        val durationHours = (snap.getLong("durationHours") ?: 24L).coerceIn(1L, 8760L)

        if (!used && usedByDevice.isEmpty()) {
          tx.update(
            keyRef,
            mapOf(
              "used" to true,
              "usedByUid" to uid,
              "usedByDeviceId" to deviceId,
              "usedByDeviceName" to cleanName,
              "usedByEmail" to userEmail,
              "redeemedAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
          Pair(true, durationHours)
        } else if (usedByDevice != deviceId) {
          throw VipActivationFailure.KeyUsedOnOtherDevice(
            "This VIP key is already bound to another device.",
          )
        } else {
          val redeemedAtMs = snap.getTimestamp("redeemedAt")?.toDate()?.time ?: 0L
          val expiresMs = redeemedAtMs + durationHours * 3_600_000L
          if (redeemedAtMs <= 0L || serverNowMs >= expiresMs) {
            throw VipActivationFailure.KeyExpired(
              "VIP key expired! Each key works once for 24 hours on one device.",
            )
          }
          Pair(false, durationHours)
        }
      }.await()

      val durationHours = txOutcome.second
      val verifiedSnap = keyRef.get(Source.SERVER).await()
      val redeemedMs = (verifiedSnap.getTimestamp("redeemedAt") ?: Timestamp.now()).toDate().time
      val expiresMs = redeemedMs + durationHours * 3_600_000L

      val (updatedProfile, freshServerNowMs) = probeServerTimeAndDeviceProfile(
        deviceId = deviceId,
        deviceName = cleanName,
        activeVipKeyOverride = cleanKey,
      ).getOrElse {
        return Result.failure(it)
      }
      val freshOffsetMs = freshServerNowMs - System.currentTimeMillis()
      val remainingSec = ((expiresMs - freshServerNowMs) / 1000L).coerceAtLeast(0L)
      if (remainingSec <= 0L) {
        clearBoundVipKey(deviceId, cleanName)
        return Result.failure(
          VipActivationFailure.KeyExpired("VIP key expired! Each key works once for 24 hours."),
        )
      }

      Result.success(
        VipAccessState(
          vipActive = true,
          activeKey = updatedProfile.activeVipKey.ifBlank { cleanKey },
          expiresAtServerMs = expiresMs,
          remainingSeconds = remainingSec,
          isAdmin = isAdmin,
          adminEmail = adminEmail,
          deviceShieldId = deviceId,
          deviceName = cleanName,
          serverClockOffsetMs = freshOffsetMs,
        ),
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: VipActivationFailure) {
      Result.failure(e)
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, keyPath)
      val root = generateSequence(e as Throwable) { it.cause }
        .filterIsInstance<VipActivationFailure>()
        .firstOrNull()
      if (root != null) {
        Result.failure(root)
      } else {
        Result.failure(e)
      }
    }
  }

  fun observeBoundVipKey(keyId: String): Flow<VipKeyRecord?> = flow {
    if (!KEY_REGEX.matches(keyId)) {
      emit(null)
      return@flow
    }
    val path = "vip_keys/$keyId"
    emitAll(
      db.collection("vip_keys").document(keyId)
        .snapshots()
        .map { snap ->
          if (!snap.exists()) null
          else snap.toObject(VipKeyRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
        .catch { error ->
          val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (fsErr == null && error is CancellationException) throw error
          val exc = fsErr ?: (error as? Exception)
          if (exc != null) {
            handleFirestoreError(exc, OperationType.GET, path)
          }
          throw error
        },
    )
  }

  fun observeMyBlockedStatus(deviceId: String): Flow<BlockedDeviceRecord?> = flow {
    val path = "blocked_devices/$deviceId"
    emitAll(
      db.collection("blocked_devices").document(deviceId)
        .snapshots()
        .map { snap ->
          if (!snap.exists()) null
          else snap.toObject(BlockedDeviceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
        .catch { error ->
          val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (fsErr == null && error is CancellationException) throw error
          val exc = fsErr ?: (error as? Exception)
          if (exc != null) {
            handleFirestoreError(exc, OperationType.GET, path)
          }
          throw error
        },
    )
  }

  fun observeLiveOnlineCount(): Flow<Int> = flow {
    val path = "app_stats/live"
    emitAll(
      db.collection("app_stats").document("live")
        .snapshots()
        .map { snap ->
          if (!snap.exists()) 1
          else (snap.getLong("onlineCount") ?: 0L).toInt().coerceAtLeast(0)
        }
        .catch { error ->
          val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (fsErr == null && error is CancellationException) throw error
          val exc = fsErr ?: (error as? Exception)
          if (exc != null) {
            handleFirestoreError(exc, OperationType.GET, path)
          }
          throw error
        },
    )
  }

  suspend fun upsertDevicePresenceHeartbeat(
    deviceId: String,
    deviceName: String,
    vipActive: Boolean,
    activeVipKey: String,
    sessionState: String,
    incrementGlobalCount: Boolean,
  ): Result<Boolean> {
    val cleanName = deviceName.trim().ifBlank { "Android Device" }.take(120)
    val safeState = sessionState.trim().ifBlank { "IDLE" }.take(32)
    val presenceRef = db.collection("device_presence").document(deviceId)
    val statsRef = db.collection("app_stats").document("live")

    return try {
      val existing = try {
        presenceRef.get(Source.SERVER).await()
      } catch (_: Exception) {
        presenceRef.get().await()
      }
      val batch = db.batch()
      var didIncrement = false
      if (!existing.exists()) {
        batch.set(
          presenceRef,
          mapOf(
            "deviceId" to deviceId,
            "deviceName" to cleanName,
            "vipActive" to vipActive,
            "activeVipKey" to activeVipKey.take(128),
            "sessionState" to safeState,
            "lastSeen" to FieldValue.serverTimestamp(),
            "createdAt" to FieldValue.serverTimestamp(),
          ),
        )
        if (incrementGlobalCount) {
          val statsSnap = try {
            statsRef.get(Source.SERVER).await()
          } catch (_: Exception) {
            null
          }
          if (statsSnap == null || !statsSnap.exists()) {
            batch.set(
              statsRef,
              mapOf(
                "onlineCount" to 1L,
                "lastDeviceId" to deviceId,
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          } else {
            batch.update(
              statsRef,
              mapOf(
                "onlineCount" to FieldValue.increment(1L),
                "lastDeviceId" to deviceId,
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          }
          didIncrement = true
        }
      } else {
        batch.update(
          presenceRef,
          mapOf(
            "deviceName" to cleanName,
            "vipActive" to vipActive,
            "activeVipKey" to activeVipKey.take(128),
            "sessionState" to safeState,
            "lastSeen" to FieldValue.serverTimestamp(),
          ),
        )
      }
      batch.commit().await()
      Result.success(didIncrement)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, presenceRef.path)
      Result.failure(e)
    }
  }

  suspend fun clearPresenceOnExit(deviceId: String, decrementGlobalCount: Boolean) {
    val presenceRef = db.collection("device_presence").document(deviceId)
    val statsRef = db.collection("app_stats").document("live")
    val existed = try {
      val snap = presenceRef.get(Source.SERVER).await()
      val hasDoc = snap.exists()
      if (hasDoc) {
        presenceRef.delete().await()
      }
      hasDoc
    } catch (_: Exception) {
      try {
        presenceRef.delete().await()
      } catch (_: Exception) {
      }
      decrementGlobalCount
    }
    if (decrementGlobalCount && existed) {
      try {
        db.runTransaction { tx ->
          val statsSnap = tx.get(statsRef)
          if (statsSnap.exists()) {
            val cur = statsSnap.getLong("onlineCount") ?: 0L
            if (cur > 0L) {
              tx.update(
                statsRef,
                mapOf(
                  "onlineCount" to (cur - 1L).coerceAtLeast(0L),
                  "lastDeviceId" to deviceId,
                  "updatedAt" to FieldValue.serverTimestamp(),
                ),
              )
            }
          }
        }.await()
      } catch (_: Exception) {
      }
    }
  }

  fun observeAdminOnlineDevices(): Flow<List<DevicePresenceRecord>> = flow {
    requireAdminUid()
    val path = "device_presence"
    emitAll(
      db.collection(path)
        .snapshots()
        .map { snap ->
          snap.toObjects(
            DevicePresenceRecord::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          ).sortedByDescending { it.lastSeen ?: Timestamp(0, 0) }
        }
        .catch { error ->
          val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (fsErr == null && error is CancellationException) throw error
          val exc = fsErr ?: (error as? Exception)
          if (exc != null && auth.currentUser != null) {
            handleFirestoreError(exc, OperationType.LIST, path)
          }
          throw error
        },
    )
  }

  fun observeAdminBlockedDevices(): Flow<List<BlockedDeviceRecord>> = flow {
    requireAdminUid()
    val path = "blocked_devices"
    emitAll(
      db.collection(path)
        .snapshots()
        .map { snap ->
          snap.toObjects(
            BlockedDeviceRecord::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          ).sortedByDescending { it.updatedAt ?: it.blockedAt ?: Timestamp(0, 0) }
        }
        .catch { error ->
          val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (fsErr == null && error is CancellationException) throw error
          val exc = fsErr ?: (error as? Exception)
          if (exc != null && auth.currentUser != null) {
            handleFirestoreError(exc, OperationType.LIST, path)
          }
          throw error
        },
    )
  }

  suspend fun reconcileAdminLiveCount(activeCount: Int) {
    requireAdminUid()
    val statsRef = db.collection("app_stats").document("live")
    try {
      statsRef.set(
        mapOf(
          "onlineCount" to activeCount.toLong().coerceAtLeast(0L),
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      ).await()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "app_stats/live")
    }
  }

  fun observeAdminVipKeys(): Flow<List<VipKeyRecord>> = flow {
    requireAdminUid()
    val path = "vip_keys"
    emitAll(
      db.collection(path)
        .snapshots()
        .map { snap ->
          snap.toObjects(
            VipKeyRecord::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          ).sortedByDescending { it.createdAt ?: it.redeemedAt ?: Timestamp(0, 0) }
        }
        .catch { error ->
          val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (fsErr == null && error is CancellationException) throw error
          val exc = fsErr ?: (error as? Exception)
          if (exc != null && auth.currentUser != null) {
            handleFirestoreError(exc, OperationType.LIST, path)
          }
          throw error
        },
    )
  }

  suspend fun createAdminVipKey(
    customKey: String,
    durationHours: Long = 24L,
    note: String = "",
  ): Result<String> {
    val keyId = customKey.trim().ifBlank { generateRandomVipKey() }
    if (!KEY_REGEX.matches(keyId)) {
      return Result.failure(IllegalArgumentException("Key must be 4-64 chars (letters, digits, _ or -)."))
    }
    val docPath = "vip_keys/$keyId"
    return try {
      requireAdminUid()
      val payload = mapOf(
        "active" to true,
        "durationHours" to durationHours.coerceIn(1L, 8760L),
        "note" to note.trim().take(160),
        "used" to false,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      db.collection("vip_keys").document(keyId).set(payload).await()
      Result.success(keyId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun setAdminKeyActive(keyId: String, active: Boolean): Result<Unit> {
    val docPath = "vip_keys/$keyId"
    return try {
      requireAdminUid()
      db.collection("vip_keys").document(keyId).update(
        mapOf(
          "active" to active,
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun deleteAdminKey(keyId: String): Result<Unit> {
    val docPath = "vip_keys/$keyId"
    return try {
      requireAdminUid()
      db.collection("vip_keys").document(keyId).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, docPath)
      Result.failure(e)
    }
  }

  suspend fun bulkCreateAdminVipKeys(
    count: Int = 5,
    durationHours: Long = 24L,
    note: String = "",
  ): Result<List<String>> {
    val safeCount = count.coerceIn(1, 20)
    val safeHours = durationHours.coerceIn(1L, 8760L)
    val safeNote = note.trim().take(160)
    return try {
      requireAdminUid()
      val batch = db.batch()
      val created = mutableListOf<String>()
      repeat(safeCount) {
        val keyId = generateRandomVipKey()
        created.add(keyId)
        val ref = db.collection("vip_keys").document(keyId)
        batch.set(
          ref,
          mapOf(
            "active" to true,
            "durationHours" to safeHours,
            "note" to safeNote,
            "used" to false,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
      }
      batch.commit().await()
      Result.success(created)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, "vip_keys/bulk")
      Result.failure(e)
    }
  }

  suspend fun adminRevokeDeviceVip(targetDeviceId: String): Result<String> {
    val profilePath = "device_profiles/$targetDeviceId"
    return try {
      requireAdminUid()
      val profileRef = db.collection("device_profiles").document(targetDeviceId)
      val profileSnap = profileRef.get(Source.SERVER).await()
      val activeKey = profileSnap.getString("activeVipKey").orEmpty().trim()
      if (activeKey.isNotEmpty() && KEY_REGEX.matches(activeKey)) {
        db.collection("vip_keys").document(activeKey).update(
          mapOf(
            "active" to false,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
      }
      if (profileSnap.exists()) {
        profileRef.update(
          mapOf(
            "activeVipKey" to "",
            "serverClockAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
      }
      val presenceRef = db.collection("device_presence").document(targetDeviceId)
      if (presenceRef.get(Source.SERVER).await().exists()) {
        presenceRef.update(
          mapOf(
            "vipActive" to false,
            "activeVipKey" to "",
            "lastSeen" to FieldValue.serverTimestamp(),
          ),
        ).await()
      }
      Result.success(activeKey)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, profilePath)
      Result.failure(e)
    }
  }

  suspend fun adminBlockDevice(
    targetDeviceId: String,
    targetDeviceName: String,
    reason: String = "Blocked by Admin",
  ): Result<Unit> {
    val blockPath = "blocked_devices/$targetDeviceId"
    return try {
      requireAdminUid()
      val cleanName = targetDeviceName.trim().ifBlank { "Android Device" }.take(120)
      db.collection("blocked_devices").document(targetDeviceId).set(
        mapOf(
          "deviceId" to targetDeviceId,
          "deviceName" to cleanName,
          "reason" to reason.trim().ifBlank { "Blocked by Admin" }.take(200),
          "blocked" to true,
          "blockedAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, blockPath)
      Result.failure(e)
    }
  }

  suspend fun adminUnblockDevice(targetDeviceId: String): Result<Unit> {
    val blockPath = "blocked_devices/$targetDeviceId"
    return try {
      requireAdminUid()
      db.collection("blocked_devices").document(targetDeviceId).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, blockPath)
      Result.failure(e)
    }
  }

  fun observeGlobalConfig(): Flow<GlobalAppConfigRecord> = flow {
    val path = "app_config/global"
    emitAll(
      db.collection("app_config").document("global")
        .snapshots()
        .map { snap ->
          if (!snap.exists()) GlobalAppConfigRecord()
          else snap.toObject(
            GlobalAppConfigRecord::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          ) ?: GlobalAppConfigRecord()
        }
        .catch { error ->
          val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (fsErr == null && error is CancellationException) throw error
          val exc = fsErr ?: (error as? Exception)
          if (exc != null) {
            handleFirestoreError(exc, OperationType.GET, path)
          }
          throw error
        },
    )
  }

  suspend fun updateGlobalAppConfig(
    maintenanceMode: Boolean,
    vipOnlyLaunch: Boolean,
    announcement: String,
  ): Result<Unit> {
    val docPath = "app_config/global"
    return try {
      requireAdminUid()
      db.collection("app_config").document("global").set(
        mapOf(
          "maintenanceMode" to maintenanceMode,
          "vipOnlyLaunch" to vipOnlyLaunch,
          "announcement" to announcement.trim().take(300),
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, docPath)
      Result.failure(e)
    }
  }

  private fun generateRandomVipKey(): String {
    val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    fun seg(n: Int) = buildString(n) {
      repeat(n) { append(alphabet[abs(random.nextInt()) % alphabet.length]) }
    }
    return "ARIYAN-${seg(4)}-${seg(4)}"
  }

  companion object {
    const val ADMIN_EMAIL = "mdrajababo953@gmail.com"
    val KEY_REGEX = Regex("^[a-zA-Z0-9_\\-]{4,64}$")
  }
}
