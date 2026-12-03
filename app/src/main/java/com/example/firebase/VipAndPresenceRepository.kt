package com.example.firebase

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.example.R
import com.example.python.IntegrityGuard
import com.example.python.RuntimeVault
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import com.google.firebase.firestore.snapshots
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.tasks.await

sealed class VipActivationFailure(message: String) : Exception(message) {
  class InvalidFormat(msg: String) : VipActivationFailure(msg)
  class KeyNotFound(msg: String) : VipActivationFailure(msg)
  class KeyDisabled(msg: String) : VipActivationFailure(msg)
  class KeyLimitReached(msg: String) : VipActivationFailure(msg)
  class KeyExpired(msg: String) : VipActivationFailure(msg)
}

class VipAndPresenceRepository(
  context: Context,
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  constructor(context: Context) : this(
    context = context.applicationContext,
    db = FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id),
    ),
  )

  private val appContext: Context = context.applicationContext
  private val random = SecureRandom()
  private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val adminKeysRefreshSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

  @Volatile
  private var cachedOnlineSession: AdminSessionHandle? = loadPersistedSession()

  private fun loadPersistedSession(): AdminSessionHandle? {
    val sid = prefs.getString(KEY_SESSION_ID, "").orEmpty()
    val token = prefs.getString(KEY_LIST_TOKEN, "").orEmpty()
    val email = prefs.getString(KEY_ADMIN_EMAIL, "").orEmpty()
    val ver = prefs.getInt(KEY_PASS_VERSION, 1)
    return if (HEX64_REGEX.matches(sid) && HEX64_REGEX.matches(token) && email.isNotBlank()) {
      AdminSessionHandle(sessionId = sid, listToken = token, adminEmail = email, passwordVersion = ver)
    } else {
      null
    }
  }

  private fun persistOnlineSession(handle: AdminSessionHandle?) {
    cachedOnlineSession = handle
    if (handle == null) {
      prefs.edit()
        .remove(KEY_SESSION_ID)
        .remove(KEY_LIST_TOKEN)
        .remove(KEY_ADMIN_EMAIL)
        .remove(KEY_PASS_VERSION)
        .apply()
    } else {
      prefs.edit()
        .putString(KEY_SESSION_ID, handle.sessionId)
        .putString(KEY_LIST_TOKEN, handle.listToken)
        .putString(KEY_ADMIN_EMAIL, handle.adminEmail)
        .putInt(KEY_PASS_VERSION, handle.passwordVersion)
        .apply()
    }
  }

  fun currentOnlineSession(): AdminSessionHandle? = cachedOnlineSession

  private fun sha256Hex(input: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02x".format(it) }
  }

  private fun computePassHash(emailLower: String, password: String): String =
    sha256Hex("ARIYAN_PRO_ADMIN_V1|$emailLower|$password")

  private fun computeAuthBoxId(passHash: String): String =
    sha256Hex("BOX_V1|$passHash")

  private fun randomHex64(): String {
    val bytes = ByteArray(32)
    random.nextBytes(bytes)
    return bytes.joinToString("") { "%02x".format(it) }
  }

  private suspend fun appendAdminOpIfNeeded(
    batch: WriteBatch,
    action: String,
    payload: MutableMap<String, Any>,
  ) {
    if (checkIsGoogleAdmin()) return
    val session = cachedOnlineSession
      ?: throw IllegalStateException("Admin session required.")
    val opId = randomHex64()
    batch.set(
      db.collection("admin_ops").document(opId),
      mapOf(
        "opId" to opId,
        "sessionId" to session.sessionId,
        "action" to action,
        "createdAt" to FieldValue.serverTimestamp(),
      ),
    )
    payload["lastOpId"] = opId
  }

  @SuppressLint("HardwareIds")
  fun computeDeviceShieldId(context: Context): String {
    val androidId = try {
      Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: ""
    } catch (_: Exception) {
      ""
    }
    val raw = "${androidId}|${context.packageName}|${Build.BOARD}|${Build.BRAND}|${Build.MODEL}|A9X_SHIELD"
    return sha256Hex(raw)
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

  suspend fun checkIsGoogleAdmin(): Boolean {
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

  suspend fun verifyOnlineAdminSessionValid(): Boolean {
    val session = cachedOnlineSession ?: return false
    return try {
      val snap = db.collection("admin_sessions").document(session.sessionId).get(Source.SERVER).await()
      if (!snap.exists()) {
        persistOnlineSession(null)
        false
      } else {
        true
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: FirebaseFirestoreException) {
      if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
        persistOnlineSession(null)
      }
      false
    } catch (_: Exception) {
      false
    }
  }

  suspend fun checkIsAdmin(): Boolean {
    if (checkIsGoogleAdmin()) return true
    return verifyOnlineAdminSessionValid()
  }

  fun currentAdminEmail(): String {
    val user = auth.currentUser
    val googleEmail = user?.email?.takeIf { it.isNotBlank() }
      ?: user?.providerData?.firstOrNull { !it.email.isNullOrBlank() }?.email.orEmpty()
    if (googleEmail.isNotBlank()) return googleEmail
    return cachedOnlineSession?.adminEmail.orEmpty()
  }

  fun getLocalAdminLockoutStatus(): AdminLockoutStatus {
    val attempts = prefs.getInt(KEY_LOCKOUT_ATTEMPTS, 0).coerceAtLeast(0)
    val locked = prefs.getBoolean(KEY_LOCKOUT_BLOCKED, false) || attempts >= MAX_ADMIN_LOGIN_ATTEMPTS
    val reason = prefs.getString(KEY_LOCKOUT_REASON, "").orEmpty()
    return AdminLockoutStatus(failedAttempts = attempts, locked = locked, reason = reason)
  }

  private fun saveLocalAdminLockout(status: AdminLockoutStatus) {
    prefs.edit()
      .putInt(KEY_LOCKOUT_ATTEMPTS, status.failedAttempts.coerceIn(0, 50))
      .putBoolean(KEY_LOCKOUT_BLOCKED, status.locked || status.failedAttempts >= MAX_ADMIN_LOGIN_ATTEMPTS)
      .putString(KEY_LOCKOUT_REASON, status.reason.take(200))
      .apply()
  }

  suspend fun syncAndCheckAdminLockoutStatus(deviceId: String): AdminLockoutStatus {
    val local = getLocalAdminLockoutStatus()
    if (!HEX64_REGEX.matches(deviceId)) return local
    return try {
      val snap = db.collection("admin_lockouts").document(deviceId).get(Source.SERVER).await()
      if (!snap.exists()) {
        if (local.locked || local.failedAttempts > 0) {
          val cleared = AdminLockoutStatus(failedAttempts = 0, locked = false, reason = "")
          saveLocalAdminLockout(cleared)
          cleared
        } else {
          local
        }
      } else {
        val serverAttempts = (snap.getLong("failedAttempts") ?: 0L).toInt().coerceIn(0, 50)
        val serverLocked = snap.getBoolean("locked") == true
        val serverReason = snap.getString("reason").orEmpty()
        if (!serverLocked && serverAttempts == 0) {
          val unlocked = AdminLockoutStatus(failedAttempts = 0, locked = false, reason = "")
          saveLocalAdminLockout(unlocked)
          unlocked
        } else {
          val mergedAttempts = maxOf(local.failedAttempts, serverAttempts)
          val mergedLocked = local.locked || serverLocked || mergedAttempts >= MAX_ADMIN_LOGIN_ATTEMPTS
          val merged = AdminLockoutStatus(
            failedAttempts = mergedAttempts,
            locked = mergedLocked,
            reason = serverReason.ifBlank { local.reason },
          )
          saveLocalAdminLockout(merged)
          merged
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      local
    }
  }

  suspend fun recordFailedAdminLoginAttempt(
    deviceId: String,
    deviceName: String,
    reason: String,
  ): AdminLockoutStatus {
    val localCur = getLocalAdminLockoutStatus()
    val safeReason = reason.trim().ifBlank { "Invalid Admin login attempt" }.take(200)
    val localNextAttempts = (localCur.failedAttempts + 1).coerceIn(1, 50)
    val localNextLocked = localCur.locked || localNextAttempts >= MAX_ADMIN_LOGIN_ATTEMPTS
    var resultStatus = AdminLockoutStatus(
      failedAttempts = localNextAttempts,
      locked = localNextLocked,
      reason = if (localNextLocked) "Permanently blocked after $MAX_ADMIN_LOGIN_ATTEMPTS failed attempts" else safeReason,
    )
    saveLocalAdminLockout(resultStatus)

    if (!HEX64_REGEX.matches(deviceId)) return resultStatus
    val cleanName = deviceName.trim().ifBlank { "Android Device" }.take(120)
    val docRef = db.collection("admin_lockouts").document(deviceId)
    try {
      val existing = docRef.get(Source.SERVER).await()
      if (!existing.exists()) {
        docRef.set(
          mapOf(
            "deviceId" to deviceId,
            "deviceName" to cleanName,
            "failedAttempts" to 1,
            "locked" to false,
            "reason" to safeReason,
            "lastAttemptAt" to FieldValue.serverTimestamp(),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
        val finalAttempts = maxOf(localNextAttempts, 1)
        val finalLocked = localNextLocked
        resultStatus = AdminLockoutStatus(finalAttempts, finalLocked, safeReason)
        saveLocalAdminLockout(resultStatus)
      } else {
        val curServer = (existing.getLong("failedAttempts") ?: 0L).toInt().coerceIn(0, 49)
        val existingLocked = existing.getBoolean("locked") == true
        val nextServer = (curServer + 1).coerceIn(1, 50)
        val nextLocked = existingLocked || nextServer >= MAX_ADMIN_LOGIN_ATTEMPTS
        val nextReason = if (nextLocked) {
          "Permanently blocked after $nextServer failed attempts"
        } else {
          safeReason
        }
        val updateMap = mutableMapOf<String, Any>(
          "deviceName" to cleanName,
          "failedAttempts" to nextServer,
          "locked" to nextLocked,
          "reason" to nextReason,
          "lastAttemptAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (nextLocked) {
          updateMap["lockedAt"] = FieldValue.serverTimestamp()
        }
        docRef.update(updateMap).await()
        val finalAttempts = maxOf(localNextAttempts, nextServer)
        val finalLocked = localNextLocked || nextLocked || finalAttempts >= MAX_ADMIN_LOGIN_ATTEMPTS
        resultStatus = AdminLockoutStatus(finalAttempts, finalLocked, nextReason)
        saveLocalAdminLockout(resultStatus)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
    }
    return resultStatus
  }

  fun observeAdminLockouts(): Flow<List<AdminLockoutRecord>> = flow {
    val path = "admin_lockouts"
    val query = if (checkIsGoogleAdmin()) {
      db.collection(path)
    } else {
      db.collection(path).limit(100)
    }
    emitAll(
      query.snapshots()
        .map { snap ->
          snap.toObjects(
            AdminLockoutRecord::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          ).sortedByDescending { it.lockedAt ?: it.lastAttemptAt ?: Timestamp(0, 0) }
        }
        .catch { error ->
          val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (fsErr == null && error is CancellationException) throw error
          throw error
        },
    )
  }

  suspend fun unlockAdminLockout(targetDeviceId: String, targetDeviceName: String): Result<Unit> {
    if (!HEX64_REGEX.matches(targetDeviceId)) {
      return Result.failure(IllegalArgumentException("Invalid device ID."))
    }
    val docPath = "admin_lockouts/$targetDeviceId"
    return try {
      val docRef = db.collection("admin_lockouts").document(targetDeviceId)
      val snap = docRef.get(Source.SERVER).await()
      val batch = db.batch()
      val payload = mutableMapOf<String, Any>(
        "deviceId" to targetDeviceId,
        "deviceName" to targetDeviceName.trim().ifBlank { "Android Device" }.take(120),
        "failedAttempts" to 0,
        "locked" to false,
        "reason" to "Unlocked by Admin",
        "lastAttemptAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      appendAdminOpIfNeeded(batch, "UNLOCK_ADMIN_LOCKOUT", payload)
      if (snap.exists()) {
        batch.update(docRef, payload)
      } else {
        payload["createdAt"] = FieldValue.serverTimestamp()
        batch.set(docRef, payload)
      }
      batch.commit().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, docPath)
      Result.failure(e)
    }
  }

  suspend fun signInAdminWithOnlineCredentials(
    rawEmail: String,
    rawPassword: String,
    deviceId: String,
    deviceName: String,
  ): AdminOnlineLoginOutcome {
    if (!IntegrityGuard.verifyOrExit(appContext) || !RuntimeVault.isAdminEmailDigestValid(ADMIN_EMAIL)) {
      return AdminOnlineLoginOutcome.NetworkOrConfigError("Integrity verification failed.")
    }
    val lockStatus = syncAndCheckAdminLockoutStatus(deviceId)
    if (lockStatus.locked) {
      return AdminOnlineLoginOutcome.DeviceLocked(
        message = "This device is permanently blocked from Admin login after ${lockStatus.failedAttempts} failed attempts.",
        attempts = lockStatus.failedAttempts,
      )
    }
    val cleanName = deviceName.trim().ifBlank { "Android Device" }.take(120)
    val emailLower = rawEmail.trim().lowercase()
    if (emailLower != ADMIN_EMAIL) {
      val nextLock = recordFailedAdminLoginAttempt(deviceId, cleanName, "Unauthorized Admin email attempt")
      if (nextLock.locked) {
        return AdminOnlineLoginOutcome.DeviceLocked(
          message = "This device is permanently blocked after $MAX_ADMIN_LOGIN_ATTEMPTS failed Admin login attempts.",
          attempts = nextLock.failedAttempts,
        )
      }
      return AdminOnlineLoginOutcome.NotAdminEmail(rawEmail.trim(), nextLock.failedAttempts, false)
    }
    if (rawPassword.isEmpty()) {
      return AdminOnlineLoginOutcome.WrongPassword("Please enter the Firebase Admin password.", lockStatus.failedAttempts, false)
    }

    val passHash = computePassHash(emailLower, rawPassword)
    val authBoxId = computeAuthBoxId(passHash)

    return try {
      val boxSnap = db.collection("admin_auth_boxes").document(authBoxId).get(Source.SERVER).await()
      if (boxSnap.exists()) {
        val listToken = boxSnap.getString("listToken").orEmpty()
        val version = (boxSnap.getLong("passwordVersion") ?: 1L).toInt().coerceAtLeast(1)
        if (!HEX64_REGEX.matches(listToken)) {
          return AdminOnlineLoginOutcome.NetworkOrConfigError("Invalid vault configuration on server.")
        }
        val sessionId = randomHex64()
        db.collection("admin_sessions").document(sessionId).set(
          mapOf(
            "sessionId" to sessionId,
            "deviceId" to deviceId,
            "deviceName" to cleanName,
            "adminEmail" to emailLower,
            "passHash" to passHash,
            "listToken" to listToken,
            "passwordVersion" to version,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
        val handle = AdminSessionHandle(
          sessionId = sessionId,
          listToken = listToken,
          adminEmail = emailLower,
          passwordVersion = version,
        )
        persistOnlineSession(handle)
        AdminOnlineLoginOutcome.Success(handle)
      } else {
        // First-run atomic bootstrap on Firebase if vault is uninitialized; rejected by Firestore rules if password mismatches or vault exists
        val newListToken = randomHex64()
        val sessionId = randomHex64()
        val batch = db.batch()
        batch.set(
          db.collection("admin_vault").document("credentials"),
          mapOf(
            "adminEmail" to emailLower,
            "passwordHash" to passHash,
            "listToken" to newListToken,
            "authBoxId" to authBoxId,
            "passwordVersion" to 1,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        batch.set(
          db.collection("admin_auth_boxes").document(authBoxId),
          mapOf(
            "authBoxId" to authBoxId,
            "adminEmail" to emailLower,
            "listToken" to newListToken,
            "passwordVersion" to 1,
            "createdAt" to FieldValue.serverTimestamp(),
          ),
        )
        batch.set(
          db.collection("admin_sessions").document(sessionId),
          mapOf(
            "sessionId" to sessionId,
            "deviceId" to deviceId,
            "deviceName" to cleanName,
            "adminEmail" to emailLower,
            "passHash" to passHash,
            "listToken" to newListToken,
            "passwordVersion" to 1,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        batch.commit().await()
        val handle = AdminSessionHandle(
          sessionId = sessionId,
          listToken = newListToken,
          adminEmail = emailLower,
          passwordVersion = 1,
        )
        persistOnlineSession(handle)
        AdminOnlineLoginOutcome.Success(handle)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: FirebaseFirestoreException) {
      if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
        val nextLock = recordFailedAdminLoginAttempt(deviceId, cleanName, "Wrong Admin password")
        if (nextLock.locked) {
          AdminOnlineLoginOutcome.DeviceLocked(
            message = "This device is permanently blocked after $MAX_ADMIN_LOGIN_ATTEMPTS failed Admin login attempts.",
            attempts = nextLock.failedAttempts,
          )
        } else {
          val remaining = (MAX_ADMIN_LOGIN_ATTEMPTS - nextLock.failedAttempts).coerceAtLeast(1)
          AdminOnlineLoginOutcome.WrongPassword(
            message = "Incorrect password! Attempt ${nextLock.failedAttempts}/$MAX_ADMIN_LOGIN_ATTEMPTS ($remaining left before permanent block).",
            attempts = nextLock.failedAttempts,
            locked = false,
          )
        }
      } else {
        AdminOnlineLoginOutcome.NetworkOrConfigError(
          e.localizedMessage ?: "Failed to connect to Firebase.",
        )
      }
    } catch (e: Exception) {
      AdminOnlineLoginOutcome.NetworkOrConfigError(
        e.localizedMessage ?: "Failed to verify Admin login.",
      )
    }
  }

  fun observeOnlineAdminSessionValidity(sessionId: String): Flow<Boolean> = flow {
    if (!HEX64_REGEX.matches(sessionId)) {
      emit(false)
      return@flow
    }
    emitAll(
      db.collection("admin_sessions").document(sessionId)
        .snapshots()
        .map { snap -> snap.exists() }
        .catch { error ->
          val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (fsErr == null && error is CancellationException) throw error
          if (fsErr?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            persistOnlineSession(null)
            emit(false)
          } else {
            throw error
          }
        },
    )
  }

  suspend fun signOutOnlineAdminSession() {
    val cur = cachedOnlineSession
    persistOnlineSession(null)
    if (cur != null) {
      try {
        db.collection("admin_sessions").document(cur.sessionId).delete().await()
      } catch (_: Exception) {
      }
    }
  }

  suspend fun changeAdminOnlinePassword(
    currentPassword: String,
    newPassword: String,
    deviceId: String,
    deviceName: String,
  ): Result<AdminSessionHandle> {
    if (!IntegrityGuard.verifyOrExit(appContext) || !RuntimeVault.isAdminEmailDigestValid(ADMIN_EMAIL)) {
      return Result.failure(SecurityException("Integrity check failed."))
    }
    if (newPassword.length < 6) {
      return Result.failure(IllegalArgumentException("New password must be at least 6 characters long."))
    }
    val emailLower = ADMIN_EMAIL
    val oldPassHash = computePassHash(emailLower, currentPassword)
    val oldAuthBoxId = computeAuthBoxId(oldPassHash)
    val newPassHash = computePassHash(emailLower, newPassword)
    val newAuthBoxId = computeAuthBoxId(newPassHash)
    val newListToken = randomHex64()
    val cleanName = deviceName.trim().ifBlank { "Android Device" }.take(120)
    val isGoogle = checkIsGoogleAdmin()

    return try {
      val oldBoxSnap = db.collection("admin_auth_boxes").document(oldAuthBoxId).get(Source.SERVER).await()
      if (!oldBoxSnap.exists()) {
        if (!isGoogle) {
          return Result.failure(IllegalArgumentException("Current password is incorrect."))
        }
        // Google Admin initializing vault cleanly when vault does not exist yet
        val initSessionId = cachedOnlineSession?.sessionId ?: randomHex64()
        val initBatch = db.batch()
        initBatch.set(
          db.collection("admin_vault").document("credentials"),
          mapOf(
            "adminEmail" to emailLower,
            "passwordHash" to newPassHash,
            "listToken" to newListToken,
            "authBoxId" to newAuthBoxId,
            "passwordVersion" to 1,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        initBatch.set(
          db.collection("admin_auth_boxes").document(newAuthBoxId),
          mapOf(
            "authBoxId" to newAuthBoxId,
            "adminEmail" to emailLower,
            "listToken" to newListToken,
            "passwordVersion" to 1,
            "createdAt" to FieldValue.serverTimestamp(),
          ),
        )
        initBatch.set(
          db.collection("admin_sessions").document(initSessionId),
          mapOf(
            "sessionId" to initSessionId,
            "deviceId" to deviceId,
            "deviceName" to cleanName,
            "adminEmail" to emailLower,
            "passHash" to newPassHash,
            "listToken" to newListToken,
            "passwordVersion" to 1,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        initBatch.commit().await()
        val handle = AdminSessionHandle(initSessionId, newListToken, emailLower, 1)
        persistOnlineSession(handle)
        return Result.success(handle)
      }

      val oldListToken = oldBoxSnap.getString("listToken").orEmpty()
      val curVersion = (oldBoxSnap.getLong("passwordVersion") ?: 1L).toInt().coerceAtLeast(1)
      val nextVersion = curVersion + 1
      val sessionId = cachedOnlineSession?.sessionId ?: randomHex64()
      val hadSessionDoc = cachedOnlineSession != null
      val opId = randomHex64()

      // Snapshot old catalog items before rotating listToken so key/blocked list migrates cleanly
      val oldKeyIds = if (HEX64_REGEX.matches(oldListToken)) {
        try {
          db.collection("admin_spaces").document(oldListToken).collection("keys").get(Source.SERVER).await()
            .documents.map { it.id }
        } catch (_: Exception) {
          emptyList()
        }
      } else {
        emptyList()
      }
      val oldBlockedIds = if (HEX64_REGEX.matches(oldListToken)) {
        try {
          db.collection("admin_spaces").document(oldListToken).collection("blocked").get(Source.SERVER).await()
            .documents.map { it.id }
        } catch (_: Exception) {
          emptyList()
        }
      } else {
        emptyList()
      }

      val batch = db.batch()
      if (hadSessionDoc) {
        batch.set(
          db.collection("admin_ops").document(opId),
          mapOf(
            "opId" to opId,
            "sessionId" to sessionId,
            "action" to "CHANGE_PASSWORD",
            "oldPassHash" to oldPassHash,
            "newPassHash" to newPassHash,
            "newListToken" to newListToken,
            "createdAt" to FieldValue.serverTimestamp(),
          ),
        )
      }

      val vaultPayload = mutableMapOf<String, Any>(
        "adminEmail" to emailLower,
        "passwordHash" to newPassHash,
        "listToken" to newListToken,
        "authBoxId" to newAuthBoxId,
        "passwordVersion" to nextVersion,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      if (hadSessionDoc) vaultPayload["lastOpId"] = opId
      batch.update(db.collection("admin_vault").document("credentials"), vaultPayload)

      val newBoxPayload = mutableMapOf<String, Any>(
        "authBoxId" to newAuthBoxId,
        "adminEmail" to emailLower,
        "listToken" to newListToken,
        "passwordVersion" to nextVersion,
        "createdAt" to FieldValue.serverTimestamp(),
      )
      if (hadSessionDoc) newBoxPayload["lastOpId"] = opId
      batch.set(db.collection("admin_auth_boxes").document(newAuthBoxId), newBoxPayload)

      if (oldAuthBoxId != newAuthBoxId) {
        batch.delete(db.collection("admin_auth_boxes").document(oldAuthBoxId))
      }

      if (hadSessionDoc) {
        batch.update(
          db.collection("admin_sessions").document(sessionId),
          mapOf(
            "passHash" to newPassHash,
            "listToken" to newListToken,
            "passwordVersion" to nextVersion,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
      } else {
        batch.set(
          db.collection("admin_sessions").document(sessionId),
          mapOf(
            "sessionId" to sessionId,
            "deviceId" to deviceId,
            "deviceName" to cleanName,
            "adminEmail" to emailLower,
            "passHash" to newPassHash,
            "listToken" to newListToken,
            "passwordVersion" to nextVersion,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
      }

      batch.commit().await()

      // Migrate catalog pointers to rotated listToken
      if (oldKeyIds.isNotEmpty() || oldBlockedIds.isNotEmpty()) {
        try {
          val migBatch = db.batch()
          oldKeyIds.take(200).forEach { kid ->
            migBatch.set(
              db.collection("admin_spaces").document(newListToken).collection("keys").document(kid),
              mapOf("keyId" to kid, "createdAt" to FieldValue.serverTimestamp()),
            )
          }
          oldBlockedIds.take(200).forEach { bid ->
            migBatch.set(
              db.collection("admin_spaces").document(newListToken).collection("blocked").document(bid),
              mapOf("deviceId" to bid, "createdAt" to FieldValue.serverTimestamp()),
            )
          }
          migBatch.commit().await()
        } catch (_: Exception) {
        }
      }

      val updatedHandle = AdminSessionHandle(
        sessionId = sessionId,
        listToken = newListToken,
        adminEmail = emailLower,
        passwordVersion = nextVersion,
      )
      persistOnlineSession(updatedHandle)
      Result.success(updatedHandle)
    } catch (e: CancellationException) {
      throw e
    } catch (e: FirebaseFirestoreException) {
      if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
        Result.failure(IllegalArgumentException("Password change denied — verify your current password."))
      } else {
        Result.failure(e)
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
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
    val isGoogleAdmin = checkIsGoogleAdmin()
    val isAdmin = isGoogleAdmin || verifyOnlineAdminSessionValid()
    val adminEmail = if (isAdmin) currentAdminEmail() else ""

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
          isGoogleAdmin = isGoogleAdmin,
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
      val keyRef = db.collection("vip_keys").document(boundKey)
      val keySnap = keyRef.get(Source.SERVER).await()
      if (!keySnap.exists()) {
        clearBoundVipKey(deviceId, deviceName)
        return Result.success(
          VipAccessState(
            vipActive = false,
            isAdmin = isAdmin,
            isGoogleAdmin = isGoogleAdmin,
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
      val redemptionSnap = try {
        keyRef.collection("redemptions").document(deviceId).get(Source.SERVER).await()
      } catch (_: Exception) {
        null
      }

      val hasRedemptionDoc = redemptionSnap != null && redemptionSnap.exists()
      val redeemedMs = when {
        hasRedemptionDoc -> redemptionSnap.getTimestamp("redeemedAt")?.toDate()?.time ?: 0L
        keyRecord?.usedByDeviceId == deviceId -> keyRecord.redeemedAt?.toDate()?.time ?: 0L
        else -> 0L
      }
      val durationHours = computeKeyDurationHours(keyRecord)
      val expiresAtMs = redeemedMs + durationHours * 3_600_000L
      val isStillValid = keyRecord != null &&
        keyRecord.active &&
        !keyRecord.deleted &&
        (hasRedemptionDoc || (keyRecord.used && keyRecord.usedByDeviceId == deviceId)) &&
        redeemedMs > 0L &&
        serverNowMs < expiresAtMs

      if (!isStillValid) {
        clearBoundVipKey(deviceId, deviceName)
        Result.success(
          VipAccessState(
            vipActive = false,
            isAdmin = isAdmin,
            isGoogleAdmin = isGoogleAdmin,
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
            totalDurationSeconds = durationHours * 3600L,
            isAdmin = isAdmin,
            isGoogleAdmin = isGoogleAdmin,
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

  private fun computeKeyDurationHours(record: VipKeyRecord?): Long {
    if (record == null) return 24L
    if (record.durationHours > 0L) return record.durationHours.coerceIn(1L, 8760L)
    return (record.durationDays.toLong().coerceIn(1L, 365L) * 24L).coerceIn(1L, 8760L)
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
    pauseNewRedemptions: Boolean = false,
  ): Result<VipAccessState> {
    if (!IntegrityGuard.verifyOrExit(appContext)) {
      return Result.failure(SecurityException("Integrity verification failed."))
    }
    val cleanKey = rawKey.trim()
    if (!KEY_REGEX.matches(cleanKey)) {
      return Result.failure(VipActivationFailure.InvalidFormat("Invalid key format."))
    }
    val cleanName = deviceName.trim().ifBlank { "Android Device" }.take(120)
    val signedInUser = auth.currentUser
    val uid = signedInUser?.uid.orEmpty()
    val userEmail = signedInUser?.email.orEmpty().take(200)
    val isGoogleAdmin = checkIsGoogleAdmin()
    val isAdmin = isGoogleAdmin || (cachedOnlineSession != null)
    val adminEmail = if (isAdmin) currentAdminEmail() else ""
    val (_, serverNowMs) = probeServerTimeAndDeviceProfile(deviceId, cleanName).getOrElse {
      return Result.failure(it)
    }
    val keyPath = "vip_keys/$cleanKey"

    return try {
      val keyRef = db.collection("vip_keys").document(cleanKey)
      val redemptionRef = keyRef.collection("redemptions").document(deviceId)

      val durationHours = db.runTransaction { tx ->
        val snap = tx.get(keyRef)
        val existingRedemption = tx.get(redemptionRef)
        if (!snap.exists()) {
          throw VipActivationFailure.KeyNotFound("Wrong Key! Invalid VIP key.")
        }
        val active = snap.getBoolean("active") == true
        val deleted = snap.getBoolean("deleted") == true
        if (!active || deleted) {
          throw VipActivationFailure.KeyDisabled("This VIP key has been disabled by Admin.")
        }
        val maxUsers = (snap.getLong("maxUsers") ?: 1L).coerceIn(1L, 10000L)
        val legacyUsed = snap.getBoolean("used") == true
        val curUsedCount = (snap.getLong("usedCount") ?: if (legacyUsed) 1L else 0L).coerceAtLeast(0L)
        val legacyDevice = snap.getString("usedByDeviceId").orEmpty()
        val days = (snap.getLong("durationDays") ?: 0L)
        val hrs = (snap.getLong("durationHours") ?: if (days > 0L) days * 24L else 24L).coerceIn(1L, 8760L)

        if (existingRedemption.exists() || (curUsedCount == 1L && maxUsers == 1L && legacyDevice == deviceId)) {
          val redeemedMs = existingRedemption.getTimestamp("redeemedAt")?.toDate()?.time
            ?: snap.getTimestamp("redeemedAt")?.toDate()?.time
            ?: 0L
          val expiresMs = redeemedMs + hrs * 3_600_000L
          if (redeemedMs <= 0L || serverNowMs >= expiresMs) {
            throw VipActivationFailure.KeyExpired("This VIP key has expired.")
          }
          hrs
        } else {
          if (pauseNewRedemptions && !isAdmin) {
            throw VipActivationFailure.KeyDisabled("New VIP key activations are temporarily paused by Admin.")
          }
          if (curUsedCount >= maxUsers) {
            throw VipActivationFailure.KeyLimitReached(
              "This VIP key has reached its maximum limit ($maxUsers devices).",
            )
          }
          val nextCount = curUsedCount + 1L
          tx.set(
            redemptionRef,
            mapOf(
              "deviceId" to deviceId,
              "deviceName" to cleanName,
              "uid" to uid,
              "redeemedAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
          tx.update(
            keyRef,
            mapOf(
              "usedCount" to nextCount,
              "used" to (nextCount >= maxUsers),
              "usedByUid" to uid,
              "usedByDeviceId" to deviceId,
              "usedByDeviceName" to cleanName,
              "usedByEmail" to userEmail,
              "redeemedAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
          hrs
        }
      }.await()

      val verifiedRedemption = try {
        redemptionRef.get(Source.SERVER).await()
      } catch (_: Exception) {
        null
      }
      val verifiedKey = keyRef.get(Source.SERVER).await()
      val redeemedMs = (
        verifiedRedemption?.getTimestamp("redeemedAt")
          ?: verifiedKey.getTimestamp("redeemedAt")
          ?: Timestamp.now()
        ).toDate().time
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
          VipActivationFailure.KeyExpired("This VIP key has expired."),
        )
      }

      Result.success(
        VipAccessState(
          vipActive = true,
          activeKey = updatedProfile.activeVipKey.ifBlank { cleanKey },
          expiresAtServerMs = expiresMs,
          remainingSeconds = remainingSec,
          totalDurationSeconds = durationHours * 3600L,
          isAdmin = isAdmin,
          isGoogleAdmin = isGoogleAdmin,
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

  fun observeBoundVipKey(keyId: String, deviceId: String): Flow<Pair<VipKeyRecord?, VipKeyRedemptionRecord?>> = flow {
    if (!KEY_REGEX.matches(keyId)) {
      emit(null to null)
      return@flow
    }
    val keyRef = db.collection("vip_keys").document(keyId)
    val keyFlow = keyRef.snapshots().map { snap ->
      if (!snap.exists()) null
      else snap.toObject(VipKeyRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    }
    val redemptionFlow = keyRef.collection("redemptions").document(deviceId).snapshots().map { snap ->
      if (!snap.exists()) null
      else snap.toObject(VipKeyRedemptionRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    }
    emitAll(
      combine(keyFlow, redemptionFlow) { keyRec, redRec -> keyRec to redRec }
        .catch { error ->
          val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (fsErr == null && error is CancellationException) throw error
          val exc = fsErr ?: (error as? Exception)
          if (exc != null) {
            handleFirestoreError(exc, OperationType.GET, "vip_keys/$keyId")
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

  fun observeVipFreePost(): Flow<VipFreePostRecord> = flow {
    val path = "app_posts/vip_free"
    emitAll(
      db.collection("app_posts").document("vip_free")
        .snapshots()
        .map { snap ->
          if (!snap.exists()) VipFreePostRecord()
          else snap.toObject(
            VipFreePostRecord::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          ) ?: VipFreePostRecord()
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

  suspend fun publishVipFreePost(
    enabled: Boolean,
    title: String,
    content: String,
    linkUrl: String,
  ): Result<Unit> {
    val cleanUrl = sanitizeHttpUrl(linkUrl)
    if (linkUrl.isNotBlank() && cleanUrl.isBlank()) {
      return Result.failure(IllegalArgumentException("Link URL must start with https:// or http://."))
    }
    val docPath = "app_posts/vip_free"
    return try {
      val batch = db.batch()
      val payload = mutableMapOf<String, Any>(
        "enabled" to enabled,
        "title" to title.trim().ifBlank { "vip key free" }.take(100),
        "content" to content.trim().take(1000),
        "linkUrl" to cleanUrl,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      appendAdminOpIfNeeded(batch, "PUBLISH_POST", payload)
      batch.set(db.collection("app_posts").document("vip_free"), payload)
      batch.commit().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, docPath)
      Result.failure(e)
    }
  }

  suspend fun upsertDevicePresenceHeartbeat(
    deviceId: String,
    deviceName: String,
    vipActive: Boolean,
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
    val path = "device_presence"
    val query = if (checkIsGoogleAdmin()) {
      db.collection(path)
    } else {
      db.collection(path).limit(100)
    }
    emitAll(
      query.snapshots()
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
          if (exc != null) {
            handleFirestoreError(exc, OperationType.LIST, path)
          }
          throw error
        },
    )
  }

  fun observeAdminBlockedDevices(): Flow<List<BlockedDeviceRecord>> = flow {
    if (checkIsGoogleAdmin()) {
      emitAll(
        db.collection("blocked_devices")
          .snapshots()
          .map { snap ->
            snap.toObjects(
              BlockedDeviceRecord::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            ).filter { it.blocked }
              .sortedByDescending { it.updatedAt ?: it.blockedAt ?: Timestamp(0, 0) }
          }
          .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            throw error
          },
      )
    } else {
      val listToken = cachedOnlineSession?.listToken.orEmpty()
      if (!HEX64_REGEX.matches(listToken)) {
        emit(emptyList())
        return@flow
      }
      val catFlow = db.collection("admin_spaces").document(listToken).collection("blocked").snapshots()
      val refreshFlow = adminKeysRefreshSignal.onStart { emit(Unit) }
      emitAll(
        combine(catFlow, refreshFlow) { snap, _ ->
          snap.documents.map { it.id }
        }.map { ids ->
          coroutineScope {
            ids.map { id ->
              async {
                try {
                  db.collection("blocked_devices").document(id).get(Source.SERVER).await()
                    .takeIf { it.exists() }
                    ?.toObject(
                      BlockedDeviceRecord::class.java,
                      DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                } catch (_: Exception) {
                  null
                }
              }
            }.awaitAll().filterNotNull().filter { it.blocked }
              .sortedByDescending { it.updatedAt ?: it.blockedAt ?: Timestamp(0, 0) }
          }
        }.catch { error ->
          val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (fsErr == null && error is CancellationException) throw error
          throw error
        },
      )
    }
  }

  fun triggerAdminCatalogRefresh() {
    adminKeysRefreshSignal.tryEmit(Unit)
  }

  fun observeAdminVipKeys(): Flow<List<VipKeyRecord>> = flow {
    if (checkIsGoogleAdmin()) {
      emitAll(
        db.collection("vip_keys")
          .snapshots()
          .map { snap ->
            snap.toObjects(
              VipKeyRecord::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            ).filter { !it.deleted }
              .sortedByDescending { it.createdAt ?: it.redeemedAt ?: Timestamp(0, 0) }
          }
          .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            throw error
          },
      )
    } else {
      val listToken = cachedOnlineSession?.listToken.orEmpty()
      if (!HEX64_REGEX.matches(listToken)) {
        emit(emptyList())
        return@flow
      }
      val catFlow = db.collection("admin_spaces").document(listToken).collection("keys").snapshots()
      val refreshFlow = adminKeysRefreshSignal.onStart { emit(Unit) }
      emitAll(
        combine(catFlow, refreshFlow) { snap, _ ->
          snap.documents.map { it.id }
        }.map { ids ->
          coroutineScope {
            ids.map { keyId ->
              async {
                try {
                  db.collection("vip_keys").document(keyId).get(Source.SERVER).await()
                    .takeIf { it.exists() }
                    ?.toObject(
                      VipKeyRecord::class.java,
                      DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                } catch (_: Exception) {
                  null
                }
              }
            }.awaitAll().filterNotNull().filter { !it.deleted }
              .sortedByDescending { it.createdAt ?: it.redeemedAt ?: Timestamp(0, 0) }
          }
        }.catch { error ->
          val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (fsErr == null && error is CancellationException) throw error
          throw error
        },
      )
    }
  }

  suspend fun reconcileAdminLiveCount(activeCount: Int) {
    val statsRef = db.collection("app_stats").document("live")
    try {
      val batch = db.batch()
      val payload = mutableMapOf<String, Any>(
        "onlineCount" to activeCount.toLong().coerceAtLeast(0L),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      appendAdminOpIfNeeded(batch, "RECONCILE_COUNT", payload)
      batch.set(statsRef, payload)
      batch.commit().await()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "app_stats/live")
    }
  }

  suspend fun createAdminVipKey(
    customKey: String,
    keyPrefix: String = "ARIYAN",
    durationHours: Int = 24,
    maxUsers: Int = 1,
    note: String = "",
  ): Result<String> {
    val normalized = customKey.trim().replace(' ', '-')
    val keyId = normalized.ifBlank { generateRandomVipKey(keyPrefix) }
    if (!KEY_REGEX.matches(keyId)) {
      return Result.failure(
        IllegalArgumentException("Key must be 4-64 characters using letters, numbers, '-' or '_'."),
      )
    }
    val safeHours = durationHours.coerceIn(1, 8760)
    val safeDays = ((safeHours + 23) / 24).coerceIn(1, 365)
    val safeMaxUsers = maxUsers.coerceIn(1, 10000)
    val docPath = "vip_keys/$keyId"

    return try {
      val batch = db.batch()
      val payload = mutableMapOf<String, Any>(
        "active" to true,
        "deleted" to false,
        "durationDays" to safeDays,
        "durationHours" to safeHours.toLong(),
        "maxUsers" to safeMaxUsers,
        "usedCount" to 0,
        "note" to note.trim().take(160),
        "used" to false,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      appendAdminOpIfNeeded(batch, "CREATE_KEY", payload)
      batch.set(db.collection("vip_keys").document(keyId), payload)
      cachedOnlineSession?.listToken?.takeIf { HEX64_REGEX.matches(it) }?.let { token ->
        batch.set(
          db.collection("admin_spaces").document(token).collection("keys").document(keyId),
          mapOf("keyId" to keyId, "createdAt" to FieldValue.serverTimestamp()),
        )
      }
      batch.commit().await()
      adminKeysRefreshSignal.tryEmit(Unit)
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
      val batch = db.batch()
      val payload = mutableMapOf<String, Any>(
        "active" to active,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      appendAdminOpIfNeeded(batch, "UPDATE_KEY", payload)
      batch.update(db.collection("vip_keys").document(keyId), payload)
      batch.commit().await()
      adminKeysRefreshSignal.tryEmit(Unit)
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun extendAdminVipKeyHours(keyId: String, extraHours: Int): Result<Long> {
    val safeExtra = extraHours.coerceIn(1, 8760)
    val docPath = "vip_keys/$keyId"
    return try {
      val keyRef = db.collection("vip_keys").document(keyId)
      val snap = keyRef.get(Source.SERVER).await()
      if (!snap.exists()) {
        return Result.failure(IllegalStateException("Key not found on server."))
      }
      val curDays = (snap.getLong("durationDays") ?: 1L).coerceIn(1L, 365L)
      val curHours = (snap.getLong("durationHours") ?: (curDays * 24L)).coerceIn(1L, 8760L)
      val nextHours = (curHours + safeExtra.toLong()).coerceIn(1L, 8760L)
      val nextDays = ((nextHours + 23L) / 24L).toInt().coerceIn(1, 365)

      val batch = db.batch()
      val payload = mutableMapOf<String, Any>(
        "durationDays" to nextDays,
        "durationHours" to nextHours,
        "active" to true,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      appendAdminOpIfNeeded(batch, "UPDATE_KEY", payload)
      batch.update(keyRef, payload)
      batch.commit().await()
      adminKeysRefreshSignal.tryEmit(Unit)
      Result.success(nextHours)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun increaseAdminKeySlots(keyId: String, extraSlots: Int): Result<Int> {
    val safeExtra = extraSlots.coerceIn(1, 1000)
    val docPath = "vip_keys/$keyId"
    return try {
      val keyRef = db.collection("vip_keys").document(keyId)
      val snap = keyRef.get(Source.SERVER).await()
      if (!snap.exists()) {
        return Result.failure(IllegalStateException("Key not found on server."))
      }
      val curMax = (snap.getLong("maxUsers") ?: 1L).toInt().coerceIn(1, 10000)
      val curUsed = (snap.getLong("usedCount") ?: 0L).toInt().coerceIn(0, 10000)
      val nextMax = (curMax + safeExtra).coerceIn(1, 10000)

      val batch = db.batch()
      val payload = mutableMapOf<String, Any>(
        "maxUsers" to nextMax,
        "used" to (curUsed >= nextMax),
        "active" to true,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      appendAdminOpIfNeeded(batch, "UPDATE_KEY", payload)
      batch.update(keyRef, payload)
      batch.commit().await()
      adminKeysRefreshSignal.tryEmit(Unit)
      Result.success(nextMax)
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
      val isGoogle = checkIsGoogleAdmin()
      val token = cachedOnlineSession?.listToken.orEmpty()
      val batch = db.batch()
      if (isGoogle) {
        batch.delete(db.collection("vip_keys").document(keyId))
      } else {
        val payload = mutableMapOf<String, Any>(
          "active" to false,
          "deleted" to true,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        appendAdminOpIfNeeded(batch, "DELETE_KEY", payload)
        batch.update(db.collection("vip_keys").document(keyId), payload)
      }
      if (HEX64_REGEX.matches(token)) {
        batch.delete(db.collection("admin_spaces").document(token).collection("keys").document(keyId))
      }
      batch.commit().await()
      adminKeysRefreshSignal.tryEmit(Unit)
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
    keyPrefix: String = "ARIYAN",
    durationHours: Int = 24,
    maxUsers: Int = 1,
    note: String = "",
  ): Result<List<String>> {
    val safeCount = count.coerceIn(1, 20)
    val safeHours = durationHours.coerceIn(1, 8760)
    val safeDays = ((safeHours + 23) / 24).coerceIn(1, 365)
    val safeMaxUsers = maxUsers.coerceIn(1, 10000)
    val safeNote = note.trim().take(160)
    return try {
      val isGoogle = checkIsGoogleAdmin()
      val batch = db.batch()
      var sharedOpId: String? = null
      if (!isGoogle) {
        val session = cachedOnlineSession ?: throw IllegalStateException("Admin session required.")
        sharedOpId = randomHex64()
        batch.set(
          db.collection("admin_ops").document(sharedOpId),
          mapOf(
            "opId" to sharedOpId,
            "sessionId" to session.sessionId,
            "action" to "CREATE_KEY",
            "createdAt" to FieldValue.serverTimestamp(),
          ),
        )
      }
      val token = cachedOnlineSession?.listToken.orEmpty()
      val created = mutableListOf<String>()
      repeat(safeCount) {
        val keyId = generateRandomVipKey(keyPrefix)
        created.add(keyId)
        val payload = mutableMapOf<String, Any>(
          "active" to true,
          "deleted" to false,
          "durationDays" to safeDays,
          "durationHours" to safeHours.toLong(),
          "maxUsers" to safeMaxUsers,
          "usedCount" to 0,
          "note" to safeNote,
          "used" to false,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (sharedOpId != null) {
          payload["lastOpId"] = sharedOpId
        }
        batch.set(db.collection("vip_keys").document(keyId), payload)
        if (HEX64_REGEX.matches(token)) {
          batch.set(
            db.collection("admin_spaces").document(token).collection("keys").document(keyId),
            mapOf("keyId" to keyId, "createdAt" to FieldValue.serverTimestamp()),
          )
        }
      }
      batch.commit().await()
      adminKeysRefreshSignal.tryEmit(Unit)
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
      val profileRef = db.collection("device_profiles").document(targetDeviceId)
      val profileSnap = profileRef.get(Source.SERVER).await()
      val activeKey = profileSnap.getString("activeVipKey").orEmpty().trim()
      val presenceRef = db.collection("device_presence").document(targetDeviceId)
      val presenceExists = presenceRef.get(Source.SERVER).await().exists()

      val batch = db.batch()
      var sharedOpId: String? = null
      if (!checkIsGoogleAdmin()) {
        val session = cachedOnlineSession ?: throw IllegalStateException("Admin session required.")
        sharedOpId = randomHex64()
        batch.set(
          db.collection("admin_ops").document(sharedOpId),
          mapOf(
            "opId" to sharedOpId,
            "sessionId" to session.sessionId,
            "action" to "REVOKE_VIP",
            "createdAt" to FieldValue.serverTimestamp(),
          ),
        )
      }

      if (activeKey.isNotEmpty() && KEY_REGEX.matches(activeKey)) {
        val keySnap = db.collection("vip_keys").document(activeKey).get(Source.SERVER).await()
        val maxUsers = (keySnap.getLong("maxUsers") ?: 1L).toInt()
        if (keySnap.exists() && maxUsers <= 1) {
          val kUpdate = mutableMapOf<String, Any>(
            "active" to false,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
          if (sharedOpId != null) kUpdate["lastOpId"] = sharedOpId
          batch.update(db.collection("vip_keys").document(activeKey), kUpdate)
        }
      }
      if (profileSnap.exists()) {
        val pUpdate = mutableMapOf<String, Any>(
          "activeVipKey" to "",
          "serverClockAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (sharedOpId != null) pUpdate["lastOpId"] = sharedOpId
        batch.update(profileRef, pUpdate)
      }
      if (presenceExists) {
        val prUpdate = mutableMapOf<String, Any>(
          "vipActive" to false,
          "lastSeen" to FieldValue.serverTimestamp(),
        )
        if (sharedOpId != null) prUpdate["lastOpId"] = sharedOpId
        batch.update(presenceRef, prUpdate)
      }
      batch.commit().await()
      adminKeysRefreshSignal.tryEmit(Unit)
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
      val cleanName = targetDeviceName.trim().ifBlank { "Android Device" }.take(120)
      val existingSnap = try {
        db.collection("blocked_devices").document(targetDeviceId).get(Source.SERVER).await()
      } catch (_: Exception) {
        null
      }
      val batch = db.batch()
      val payload = mutableMapOf<String, Any>(
        "deviceId" to targetDeviceId,
        "deviceName" to cleanName,
        "reason" to reason.trim().ifBlank { "Blocked by Admin" }.take(200),
        "blocked" to true,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      appendAdminOpIfNeeded(batch, "BLOCK_DEVICE", payload)
      if (existingSnap != null && existingSnap.exists()) {
        batch.update(db.collection("blocked_devices").document(targetDeviceId), payload)
      } else {
        payload["blockedAt"] = FieldValue.serverTimestamp()
        batch.set(db.collection("blocked_devices").document(targetDeviceId), payload)
      }
      cachedOnlineSession?.listToken?.takeIf { HEX64_REGEX.matches(it) }?.let { token ->
        batch.set(
          db.collection("admin_spaces").document(token).collection("blocked").document(targetDeviceId),
          mapOf("deviceId" to targetDeviceId, "createdAt" to FieldValue.serverTimestamp()),
        )
      }
      batch.commit().await()
      adminKeysRefreshSignal.tryEmit(Unit)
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
      val isGoogle = checkIsGoogleAdmin()
      val token = cachedOnlineSession?.listToken.orEmpty()
      val batch = db.batch()
      if (isGoogle) {
        batch.delete(db.collection("blocked_devices").document(targetDeviceId))
      } else {
        val payload = mutableMapOf<String, Any>(
          "blocked" to false,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        appendAdminOpIfNeeded(batch, "UNBLOCK_DEVICE", payload)
        batch.update(db.collection("blocked_devices").document(targetDeviceId), payload)
      }
      if (HEX64_REGEX.matches(token)) {
        batch.delete(
          db.collection("admin_spaces").document(token).collection("blocked").document(targetDeviceId),
        )
      }
      batch.commit().await()
      adminKeysRefreshSignal.tryEmit(Unit)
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

  suspend fun updateGlobalAppConfig(config: GlobalAppConfigRecord): Result<Unit> {
    val cleanUpdateUrl = sanitizeHttpUrl(config.forceUpdateUrl)
    if (config.forceUpdateUrl.isNotBlank() && cleanUpdateUrl.isBlank()) {
      return Result.failure(
        IllegalArgumentException("Force Update URL must start with https:// or http://."),
      )
    }
    val cleanSupportUrl = sanitizeHttpUrl(config.supportUrl)
    if (config.supportUrl.isNotBlank() && cleanSupportUrl.isBlank()) {
      return Result.failure(
        IllegalArgumentException("Support URL must start with https:// or http://."),
      )
    }
    val cleanChannelUrl = sanitizeHttpUrl(config.channelUrl)
    if (config.channelUrl.isNotBlank() && cleanChannelUrl.isBlank()) {
      return Result.failure(
        IllegalArgumentException("Channel URL must start with https:// or http://."),
      )
    }
    val validAccents = setOf("GOLD", "CYAN", "EMERALD", "CRIMSON")
    val safeAccent = config.bannerAccent.uppercase().takeIf { it in validAccents } ?: "GOLD"
    val validLighting = setOf("OFF", "SUBTLE", "STANDARD", "TURBO")
    val safeLighting = config.lightingMode.uppercase().takeIf { it in validLighting } ?: "STANDARD"
    val validSpacing = setOf("COMPACT", "NORMAL", "RELAXED")
    val safeSpacing = config.terminalLineSpacing.uppercase().takeIf { it in validSpacing } ?: "NORMAL"

    val docPath = "app_config/global"
    return try {
      val batch = db.batch()
      val payload = mutableMapOf<String, Any>(
        "maintenanceMode" to config.maintenanceMode,
        "maintenanceMessage" to config.maintenanceMessage.trim().take(200),
        "vipOnlyLaunch" to config.vipOnlyLaunch,
        "terminalInputLocked" to config.terminalInputLocked,
        "blockNewRedemptions" to config.blockNewRedemptions,
        "allowDismissUpdate" to config.allowDismissUpdate,
        "forceUpdateTitle" to config.forceUpdateTitle.trim().take(80),
        "announcement" to config.announcement.trim().take(300),
        "bannerAccent" to safeAccent,
        "forceUpdateUrl" to cleanUpdateUrl,
        "supportUrl" to cleanSupportUrl,
        "channelUrl" to cleanChannelUrl,
        "appTitleOverride" to config.appTitleOverride.trim().take(40),
        "appSubtitleOverride" to config.appSubtitleOverride.trim().take(60),
        "terminalFontSizeSp" to config.terminalFontSizeSp.coerceIn(8, 16),
        "maxTerminalLines" to config.maxTerminalLines.coerceIn(100, 2000),
        "terminalLineSpacing" to safeSpacing,
        "showLineNumbers" to config.showLineNumbers,
        "terminalWordWrap" to config.terminalWordWrap,
        "showCopyLogBtn" to config.showCopyLogBtn,
        "confirmDeleteAccount" to config.confirmDeleteAccount,
        "lightingMode" to safeLighting,
        "vipWingsEnabled" to config.vipWingsEnabled,
        "vipWelcomeNote" to config.vipWelcomeNote.trim().take(160),
        "macro1Label" to config.macro1Label.trim().ifBlank { "Input 1" }.take(24),
        "macro1Command" to config.macro1Command.trim().ifBlank { "1" }.take(64),
        "macro2Label" to config.macro2Label.trim().ifBlank { "Input 2" }.take(24),
        "macro2Command" to config.macro2Command.trim().ifBlank { "2" }.take(64),
        "showLiveCounter" to config.showLiveCounter,
        "allowFloatingWindow" to config.allowFloatingWindow,
        "showQuickMacros" to config.showQuickMacros,
        "showDeleteAccountBtn" to config.showDeleteAccountBtn,
        "autoScrollTerminal" to config.autoScrollTerminal,
        "autoClearOnRestart" to config.autoClearOnRestart,
        "compactHeaderMode" to config.compactHeaderMode,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      appendAdminOpIfNeeded(batch, "UPDATE_CONFIG", payload)
      batch.set(db.collection("app_config").document("global"), payload)
      batch.commit().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, docPath)
      Result.failure(e)
    }
  }

  suspend fun resetGlobalAppConfigToDefaults(): Result<Unit> {
    return updateGlobalAppConfig(GlobalAppConfigRecord())
  }

  private fun generateRandomVipKey(rawPrefix: String = "ARIYAN"): String {
    val cleanPrefix = rawPrefix.trim()
      .uppercase()
      .filter { it in 'A'..'Z' || it in '0'..'9' }
      .take(12)
      .ifBlank { "ARIYAN" }
    val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    fun seg(n: Int) = buildString(n) {
      repeat(n) { append(alphabet[abs(random.nextInt()) % alphabet.length]) }
    }
    return "$cleanPrefix-${seg(4)}-${seg(4)}"
  }

  companion object {
    const val ADMIN_EMAIL = "mdrajababo953@gmail.com"
    const val MAX_ADMIN_LOGIN_ATTEMPTS = 5
    val KEY_REGEX = Regex("^[a-zA-Z0-9_\\-]{4,64}$")
    val HEX64_REGEX = Regex("^[a-f0-9]{64}$")

    private const val PREFS_NAME = "admin_session_prefs"
    private const val KEY_SESSION_ID = "session_id"
    private const val KEY_LIST_TOKEN = "list_token"
    private const val KEY_ADMIN_EMAIL = "admin_email"
    private const val KEY_PASS_VERSION = "password_version"
    private const val KEY_LOCKOUT_ATTEMPTS = "admin_lockout_attempts"
    private const val KEY_LOCKOUT_BLOCKED = "admin_lockout_blocked"
    private const val KEY_LOCKOUT_REASON = "admin_lockout_reason"

    fun sanitizeHttpUrl(raw: String): String {
      val trimmed = raw.trim().take(500)
      if (trimmed.isEmpty()) return ""
      val lower = trimmed.lowercase()
      return if (lower.startsWith("https://") || lower.startsWith("http://")) trimmed else ""
    }
  }
}
