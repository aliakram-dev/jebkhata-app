package com.jebkhata.app.data

import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.jebkhata.app.BuildConfig

/** Shows Google's account picker and returns an ID token for Firebase. */
object GoogleSignIn {
    /** The user closed the picker. Not an error, so nothing is shown. */
    class Cancelled : Exception()

    /** Something went wrong. The message is plain and can be shown as is. */
    class Problem(message: String) : Exception(message)

    /** True when this build can offer Sign in with Google. */
    val available: Boolean get() = BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()

    /** After signing out: makes Google ask which account to use next time, instead of reusing the last one. */
    suspend fun forget(context: Context) {
        try {
            CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
        } catch (e: Exception) {
            Log.w("JebKhata", "Couldn't clear Google sign-in state", e)
        }
    }

    /** [activityContext] must be an Activity, because the picker opens on top of it. */
    suspend fun idToken(activityContext: Context): String {
        if (!available) throw Problem("Sign in with Google isn't turned on in Firebase yet.")
        val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val result = try {
            CredentialManager.create(activityContext).getCredential(activityContext, request)
        } catch (e: GetCredentialCancellationException) {
            throw Cancelled()
        } catch (e: NoCredentialException) {
            throw Problem("No Google account found on this phone. Add one in the phone's Settings, then try again.")
        } catch (e: GetCredentialException) {
            Log.e("JebKhata", "Google sign-in failed: ${e.type}", e)
            // Code 10 / 28444 means the app's SHA-1 or package name doesn't match what Firebase knows.
            val setup = e.message.orEmpty().let { "28444" in it || "Developer console" in it || "10:" in it }
            throw Problem(
                if (setup) "Google sign-in isn't set up right in Firebase. Check the app's SHA-1 fingerprint there."
                else "Google sign-in didn't work. Please try again."
            )
        }
        val credential = result.credential
        if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            return try {
                GoogleIdTokenCredential.createFrom(credential.data).idToken
            } catch (e: Exception) {
                Log.e("JebKhata", "Bad Google credential", e)
                throw Problem("Google sign-in didn't work. Please try again.")
            }
        }
        throw Problem("Google sign-in didn't work. Please try again.")
    }
}
