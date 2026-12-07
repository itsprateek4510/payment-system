package com.upi.meshpay.data.cloud

import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.upi.meshpay.R
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

sealed interface AuthSignInResult {
    data class Success(val user: FirebaseUser) : AuthSignInResult
    data object Cancelled : AuthSignInResult
    data object NoCredential : AuthSignInResult
    data class Error(val message: String) : AuthSignInResult
}

class AuthRepository(private val appContext: Context) {
    private val tag = "AuthRepository"
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()

    val currentUser: FirebaseUser?
        get() = auth.currentUser

    val authStateFlow: Flow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser)
        }
        auth.addAuthStateListener(listener)
        trySend(auth.currentUser)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    suspend fun trySilentAutoSignIn(activityContext: Context): AuthSignInResult {
        if (auth.currentUser != null) return AuthSignInResult.Success(auth.currentUser!!)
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
            val cm = CredentialManager.create(activityContext)
            val response = cm.getCredential(activityContext, request)
            val cred = response.credential
            if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                val firebaseUser = auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(googleCred.idToken, null)
                ).await().user ?: throw IllegalStateException("Firebase user null after sign-in")
                AuthSignInResult.Success(firebaseUser)
            } else {
                AuthSignInResult.NoCredential
            }
        }.getOrElse { e ->
            when (e) {
                is GetCredentialCancellationException -> AuthSignInResult.Cancelled
                is NoCredentialException -> AuthSignInResult.NoCredential
                else -> {
                    Log.w(tag, "Auto sign-in skipped: ${e.message}")
                    AuthSignInResult.NoCredential
                }
            }
        }
    }

    suspend fun signInWithGoogle(activityContext: Context): AuthSignInResult {
        return try {
            val webClientId = appContext.getString(R.string.default_web_client_id)
            val option = GetSignInWithGoogleOption.Builder(webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build()
            val cm = CredentialManager.create(activityContext)
            val response = cm.getCredential(activityContext, request)
            val cred = response.credential
            if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                val firebaseUser = auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(googleCred.idToken, null)
                ).await().user ?: throw IllegalStateException("Firebase sign-in returned no user")
                AuthSignInResult.Success(firebaseUser)
            } else {
                AuthSignInResult.Error("Unsupported credential type returned")
            }
        } catch (_: GetCredentialCancellationException) {
            AuthSignInResult.Cancelled
        } catch (_: NoCredentialException) {
            AuthSignInResult.NoCredential
        } catch (e: Exception) {
            Log.e(tag, "Google sign-in failed", e)
            AuthSignInResult.Error(e.localizedMessage ?: "Google Sign-In failed")
        }
    }

    suspend fun signOut() {
        withContext(NonCancellable) {
            auth.signOut()
            runCatching {
                CredentialManager.create(appContext)
                    .clearCredentialState(ClearCredentialStateRequest())
            }
        }
    }
}
