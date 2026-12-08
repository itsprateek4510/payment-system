package com.upi.meshpay.data.cloud

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.upi.meshpay.R
import com.upi.meshpay.data.SettingsStore
import com.upi.meshpay.data.network.ApiService
import com.upi.meshpay.data.network.GoogleAuthRequest
import com.upi.meshpay.data.network.apiCall
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/** Signed-in identity issued by the MeshPay backend. uid = the wallet VPA. */
data class SessionUser(val uid: String, val email: String?, val displayName: String?)

sealed interface AuthSignInResult {
    data class Success(val user: SessionUser) : AuthSignInResult
    data object Cancelled : AuthSignInResult
    data object NoCredential : AuthSignInResult
    data class Error(val message: String) : AuthSignInResult
}

class AuthRepository(
    private val appContext: Context,
    private val settings: SettingsStore,
    private val api: ApiService
) {
    private val tag = "AuthRepository"

    private fun SettingsStore.toUser(): SessionUser? = snapshot.value.let {
        if (it.isSignedIn) SessionUser(it.sessionVpa, it.sessionEmail.ifBlank { null }, it.sessionName.ifBlank { null }) else null
    }

    val currentUser: SessionUser?
        get() = settings.toUser()

    val authStateFlow: Flow<SessionUser?> = settings.snapshot
        .map { snap -> if (snap.isSignedIn) SessionUser(snap.sessionVpa, snap.sessionEmail.ifBlank { null }, snap.sessionName.ifBlank { null }) else null }
        .distinctUntilChanged()

    /** Swaps the Google ID token for a backend JWT + wallet (created on first sign-in). */
    private suspend fun exchangeIdToken(idToken: String): SessionUser {
        val r = apiCall { api.googleAuth(GoogleAuthRequest(idToken)) }
        settings.saveSession(r.token, r.vpa, r.holderName, r.email.orEmpty())
        return SessionUser(r.vpa, r.email, r.holderName)
    }

    fun getAppSigningSha1(): String? = runCatching {
        val pm = appContext.packageManager
        val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val pkgInfo = pm.getPackageInfo(
                appContext.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES
            )
            pkgInfo.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
                ?: pkgInfo.signingInfo?.signingCertificateHistory?.firstOrNull()?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            val pkgInfo = pm.getPackageInfo(appContext.packageName, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            pkgInfo.signatures?.firstOrNull()?.toByteArray()
        }
        certBytes?.let { bytes ->
            MessageDigest.getInstance("SHA-1")
                .digest(bytes)
                .joinToString(":") { "%02X".format(it) }
        }
    }.getOrNull()

    suspend fun trySilentAutoSignIn(activityContext: Context): AuthSignInResult {
        currentUser?.let { return AuthSignInResult.Success(it) }
        val activity = activityContext.findActivity() ?: return AuthSignInResult.NoCredential
        return runCatching {
            val webClientId = appContext.getString(R.string.default_web_client_id)
            val option = GetGoogleIdOption.Builder()
                .setServerClientId(webClientId)
                .setFilterByAuthorizedAccounts(true)
                .setAutoSelectEnabled(true)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build()
            val cm = CredentialManager.create(activity)
            val response = cm.getCredential(activity, request)
            val cred = response.credential
            if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                AuthSignInResult.Success(exchangeIdToken(googleCred.idToken))
            } else {
                AuthSignInResult.NoCredential
            }
        }.getOrElse { e ->
            when (e) {
                is GetCredentialCancellationException -> {
                    Log.w(tag, "Silent sign-in cancelled: ${e.message}", e)
                    AuthSignInResult.Cancelled
                }
                is NoCredentialException -> AuthSignInResult.NoCredential
                else -> {
                    Log.w(tag, "Auto sign-in skipped: ${e.message}")
                    AuthSignInResult.NoCredential
                }
            }
        }
    }

    suspend fun signInWithGoogle(activityContext: Context): AuthSignInResult {
        val activity = activityContext.findActivity()
            ?: return AuthSignInResult.Error("Unable to open Google Sign-In without an active screen.")
        return try {
            val webClientId = appContext.getString(R.string.default_web_client_id)
            val option = GetSignInWithGoogleOption.Builder(webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build()
            val cm = CredentialManager.create(activity)
            val response = cm.getCredential(activity, request)
            val cred = response.credential
            if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                AuthSignInResult.Success(exchangeIdToken(googleCred.idToken))
            } else {
                AuthSignInResult.Error("Unsupported credential type returned")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(tag, "Google Sign-In cancelled or dismissed: ${e.message}", e)
            AuthSignInResult.Cancelled
        } catch (e: NoCredentialException) {
            Log.w(tag, "No Google credential available: ${e.message}", e)
            AuthSignInResult.NoCredential
        } catch (e: GetCredentialException) {
            Log.e(tag, "Credential Manager error (${e.type}): ${e.message}", e)
            AuthSignInResult.Error(e.errorMessage?.toString() ?: e.localizedMessage ?: "Google Sign-In failed")
        } catch (e: Exception) {
            Log.e(tag, "Google sign-in failed", e)
            AuthSignInResult.Error(e.localizedMessage ?: "Google Sign-In failed")
        }
    }

    suspend fun signOut() {
        withContext(NonCancellable) {
            try {
                CredentialManager.create(appContext)
                    .clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(tag, "Failed to clear credential state: ${e.message}")
            } finally {
                settings.clearSession()
            }
        }
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
