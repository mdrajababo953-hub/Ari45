package com.example.firebase

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val AUTH_TAG = "Auth"

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
  val listener = FirebaseAuth.AuthStateListener { auth ->
    trySend(auth.currentUser)
  }
  addAuthStateListener(listener)
  awaitClose { removeAuthStateListener(listener) }
}

/**
 * Opens Google account picker listing all Gmail accounts on the device so the admin can sign in.
 * If the signed-in account is NOT an admin in Firebase, it signs out cleanly and invokes [onNotAdmin].
 */
fun onGoogleAdminLoginClicked(
  context: Context,
  credentialManager: CredentialManager,
  repo: VipAndPresenceRepository,
  scope: CoroutineScope,
  onAdminAuthSuccess: (email: String) -> Unit,
  onNotAdmin: (attemptedEmail: String) -> Unit,
  onAuthError: (String) -> Unit,
  onAuthCancelled: () -> Unit = {},
) {
  val clientId = try {
    context.getString(R.string.default_web_client_id)
  } catch (_: Exception) {
    onAuthError("Google Sign-In configuration missing: default_web_client_id not found")
    return
  }
  val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
  val request = GetCredentialRequest.Builder()
    .addCredentialOption(signInOption)
    .build()
  scope.launch {
    try {
      val activityContext = (context as? Activity) ?: context
      val cred = credentialManager.getCredential(activityContext, request).credential
      if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        val current = Firebase.auth.currentUser
        val email = current?.email?.takeIf { it.isNotBlank() }
          ?: current?.providerData?.firstOrNull { !it.email.isNullOrBlank() }?.email.orEmpty()
        val isAdmin = repo.checkIsAdmin()
        if (isAdmin) {
          onAdminAuthSuccess(email)
        } else {
          withContext(NonCancellable) {
            try {
              credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (_: Exception) {
            }
            Firebase.auth.signOut()
          }
          onNotAdmin(email)
        }
      } else {
        onAuthError("Unexpected credential type returned by Google Sign-In.")
      }
    } catch (e: GetCredentialCancellationException) {
      Log.w(AUTH_TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
      onAuthCancelled()
    } catch (e: NoCredentialException) {
      Log.w(AUTH_TAG, "No Google account available for sign-in: ${e.message}", e)
      onAuthError("ফোনে কোনো গুগল (Gmail) অ্যাকাউন্ট পাওয়া যায়নি। ফোনের Settings থেকে একটি Gmail লগইন করে আবার চেষ্টা করুন।")
    } catch (e: GetCredentialProviderConfigurationException) {
      Log.e(AUTH_TAG, "Credential provider configuration error: ${e.message}", e)
      onAuthError("Google Play Services বা Credential Manager আপডেট প্রয়োজন। Play Services আপডেট করে আবার চেষ্টা করুন।")
    } catch (e: Exception) {
      Log.e(AUTH_TAG, "Google Sign-In failed", e)
      onAuthError(e.localizedMessage ?: "Google Sign-In failed. Please try again.")
    }
  }
}

fun signOutFromFirebase(
  credentialManager: CredentialManager,
  scope: CoroutineScope,
  onSignOutComplete: () -> Unit = {},
) {
  scope.launch {
    withContext(NonCancellable) {
      try {
        credentialManager.clearCredentialState(ClearCredentialStateRequest())
      } catch (e: Exception) {
        Log.w(AUTH_TAG, "Failed to clear credential state: ${e.message}")
      } finally {
        Firebase.auth.signOut()
        onSignOutComplete()
      }
    }
  }
}
