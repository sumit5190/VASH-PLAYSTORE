package com.max.assistant

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.tasks.await

data class AuthResult(
    val success: Boolean,
    val errorMessage: String? = null,
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    val isSubscribed: Boolean = false
)

/**
 * Handles Firebase Authentication (Email/Password + Google Gmail Sign-In)
 * and syncs user profile & subscription state to Firebase Realtime Database.
 */
object AuthManager {
    private const val TAG = "AuthManager"
    private const val USERS_NODE = "users"

    fun isFirebaseConfigured(context: Context): Boolean {
        return try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context) != null
            } else {
                true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Firebase not configured yet: ${e.message}")
            false
        }
    }

    private fun getAuthOrNull(context: Context): FirebaseAuth? {
        return if (isFirebaseConfigured(context)) {
            try {
                FirebaseAuth.getInstance()
            } catch (e: Exception) {
                Log.e(TAG, "FirebaseAuth error: ${e.message}")
                null
            }
        } else null
    }

    private fun getDbOrNull(context: Context): FirebaseDatabase? {
        return if (isFirebaseConfigured(context)) {
            try {
                FirebaseDatabase.getInstance(AppConfig.FIREBASE_DATABASE_URL)
            } catch (e: Exception) {
                Log.e(TAG, "FirebaseDatabase error: ${e.message}")
                null
            }
        } else null
    }

    /**
     * Sign up with Name, Email, and Password.
     */
    suspend fun signUpWithEmail(
        context: Context,
        name: String,
        email: String,
        password: String
    ): AuthResult {
        val cleanName = name.trim()
        val cleanEmail = email.trim()
        if (cleanName.isBlank()) return AuthResult(false, "Please enter your name.")
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) return AuthResult(false, "Please enter a valid email address.")
        if (password.length < 6) return AuthResult(false, "Password must be at least 6 characters.")

        val auth = getAuthOrNull(context)
            ?: return AuthResult(false, "Firebase is not configured. Please add google-services.json to app/ folder.")

        return try {
            val result = auth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user ?: return AuthResult(false, "Account creation failed.")

            val profileUpdates = UserProfileChangeRequest.Builder()
                .setDisplayName(cleanName)
                .build()
            runCatching { user.updateProfile(profileUpdates).await() }

            saveUserToFirebase(context, user, cleanName, "email", isNewUser = true)
            cacheSession(context, user.uid, cleanName, cleanEmail, "email", false, 0L)

            AuthResult(
                success = true,
                uid = user.uid,
                name = cleanName,
                email = cleanEmail,
                isSubscribed = false
            )
        } catch (e: Exception) {
            Log.e(TAG, "signUpWithEmail error: ${e.message}", e)
            AuthResult(false, e.localizedMessage ?: "Sign up failed. Please try again.")
        }
    }

    /**
     * Login with Email and Password.
     */
    suspend fun signInWithEmail(
        context: Context,
        email: String,
        password: String
    ): AuthResult {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) return AuthResult(false, "Please enter a valid email address.")
        if (password.isBlank()) return AuthResult(false, "Please enter your password.")

        val auth = getAuthOrNull(context)
            ?: return AuthResult(false, "Firebase is not configured. Please add google-services.json to app/ folder.")

        return try {
            val result = auth.signInWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user ?: return AuthResult(false, "Login failed.")

            val synced = syncUserFromFirebase(context, user, "email")
            AuthResult(
                success = true,
                uid = user.uid,
                name = synced.first,
                email = user.email ?: cleanEmail,
                isSubscribed = synced.second
            )
        } catch (e: Exception) {
            Log.e(TAG, "signInWithEmail error: ${e.message}", e)
            AuthResult(false, e.localizedMessage ?: "Invalid email or password.")
        }
    }

    /**
     * Login with Google (Gmail) ID token from Play Services GoogleSignInAccount.
     */
    suspend fun signInWithGoogleIdToken(
        context: Context,
        idToken: String
    ): AuthResult {
        val auth = getAuthOrNull(context)
            ?: return AuthResult(false, "Firebase is not configured. Please add google-services.json to app/ folder.")

        return try {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            val result = auth.signInWithCredential(credential).await()
            val user = result.user ?: return AuthResult(false, "Google Sign-In failed.")

            val isNew = result.additionalUserInfo?.isNewUser == true
            val displayName = user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore("@")
                ?: "Boss"

            if (isNew) {
                saveUserToFirebase(context, user, displayName, "google", isNewUser = true)
            }
            val synced = syncUserFromFirebase(context, user, "google")

            AuthResult(
                success = true,
                uid = user.uid,
                name = synced.first.ifBlank { displayName },
                email = user.email ?: "",
                isSubscribed = synced.second
            )
        } catch (e: Exception) {
            Log.e(TAG, "signInWithGoogleIdToken error: ${e.message}", e)
            AuthResult(false, e.localizedMessage ?: "Google Sign-In failed.")
        }
    }

    /**
     * Send password reset email.
     */
    suspend fun sendPasswordReset(context: Context, email: String): Pair<Boolean, String> {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            return Pair(false, "Enter your registered email first.")
        }
        val auth = getAuthOrNull(context)
            ?: return Pair(false, "Firebase is not configured.")
        return try {
            auth.sendPasswordResetEmail(cleanEmail).await()
            Pair(true, "Password reset link sent to $cleanEmail")
        } catch (e: Exception) {
            Pair(false, e.localizedMessage ?: "Failed to send reset email.")
        }
    }

    /**
     * Refresh current user's subscription state from Firebase on app launch/resume.
     */
    suspend fun refreshSessionIfLoggedIn(context: Context) {
        val auth = getAuthOrNull(context) ?: return
        val user = auth.currentUser ?: return
        runCatching {
            syncUserFromFirebase(context, user, AppPreferences(context).authProvider.ifBlank { "email" })
        }
    }

    /**
     * Update subscription status in Firebase Realtime Database + local prefs.
     */
    suspend fun updateSubscriptionStatus(
        context: Context,
        isSubscribed: Boolean,
        expiryMs: Long,
        productId: String = AppConfig.SUBSCRIPTION_PRODUCT_ID,
        purchaseToken: String = ""
    ) {
        val prefs = AppPreferences(context)
        prefs.isSubscribed = isSubscribed
        prefs.subscriptionExpiryMs = expiryMs

        val uid = getAuthOrNull(context)?.currentUser?.uid ?: prefs.userUid
        if (uid.isBlank()) return

        val db = getDbOrNull(context) ?: return
        try {
            val updates = mapOf(
                "isSubscribed" to isSubscribed,
                "subscriptionExpiryMs" to expiryMs,
                "subscriptionProductId" to productId,
                "lastPurchaseToken" to purchaseToken,
                "subscriptionUpdatedAt" to System.currentTimeMillis()
            )
            db.getReference(USERS_NODE).child(uid).updateChildren(updates).await()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update subscription in Firebase: ${e.message}")
        }
    }

    fun signOut(context: Context) {
        runCatching { getAuthOrNull(context)?.signOut() }
        AppPreferences(context).clearAuthSession()
    }

    suspend fun deleteAccount(context: Context): Pair<Boolean, String> {
        val auth = getAuthOrNull(context)
            ?: return Pair(false, "Firebase is not configured.")
        val user = auth.currentUser ?: return Pair(false, "No user signed in.")
        return try {
            val uid = user.uid
            runCatching { getDbOrNull(context)?.getReference(USERS_NODE)?.child(uid)?.removeValue()?.await() }
            user.delete().await()
            AppPreferences(context).clearAuthSession()
            Pair(true, "Account deleted.")
        } catch (e: Exception) {
            Pair(false, e.localizedMessage ?: "Please re-login before deleting your account.")
        }
    }

    private suspend fun saveUserToFirebase(
        context: Context,
        user: FirebaseUser,
        name: String,
        provider: String,
        isNewUser: Boolean
    ) {
        val db = getDbOrNull(context) ?: return
        try {
            val ref = db.getReference(USERS_NODE).child(user.uid)
            val now = System.currentTimeMillis()
            val data = mutableMapOf<String, Any>(
                "uid" to user.uid,
                "name" to name,
                "email" to (user.email ?: ""),
                "authProvider" to provider,
                "lastLoginAt" to now
            )
            if (isNewUser) {
                data["createdAt"] = now
                data["isSubscribed"] = false
                data["subscriptionExpiryMs"] = 0L
            }
            ref.updateChildren(data).await()
        } catch (e: Exception) {
            Log.e(TAG, "saveUserToFirebase error: ${e.message}")
        }
    }

    private suspend fun syncUserFromFirebase(
        context: Context,
        user: FirebaseUser,
        provider: String
    ): Pair<String, Boolean> {
        val fallbackName = user.displayName?.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore("@")
            ?: "Boss"
        val db = getDbOrNull(context)
        if (db == null) {
            cacheSession(context, user.uid, fallbackName, user.email ?: "", provider, false, 0L)
            return Pair(fallbackName, false)
        }

        return try {
            val ref = db.getReference(USERS_NODE).child(user.uid)
            val snap = ref.get().await()
            if (!snap.exists()) {
                saveUserToFirebase(context, user, fallbackName, provider, isNewUser = true)
                cacheSession(context, user.uid, fallbackName, user.email ?: "", provider, false, 0L)
                Pair(fallbackName, false)
            } else {
                val remoteName = snap.child("name").getValue(String::class.java)?.takeIf { it.isNotBlank() } ?: fallbackName
                val remoteSub = snap.child("isSubscribed").getValue(Boolean::class.java) ?: false
                val remoteExpiry = snap.child("subscriptionExpiryMs").getValue(Long::class.java) ?: 0L
                val isSubActive = remoteSub && (remoteExpiry == 0L || remoteExpiry > System.currentTimeMillis())

                runCatching { ref.child("lastLoginAt").setValue(System.currentTimeMillis()).await() }
                cacheSession(context, user.uid, remoteName, user.email ?: "", provider, isSubActive, remoteExpiry)
                Pair(remoteName, isSubActive)
            }
        } catch (e: Exception) {
            Log.e(TAG, "syncUserFromFirebase error: ${e.message}")
            cacheSession(context, user.uid, fallbackName, user.email ?: "", provider, false, 0L)
            Pair(fallbackName, false)
        }
    }

    private fun cacheSession(
        context: Context,
        uid: String,
        name: String,
        email: String,
        provider: String,
        isSubscribed: Boolean,
        expiryMs: Long
    ) {
        val prefs = AppPreferences(context)
        prefs.isLoggedIn = true
        prefs.userUid = uid
        prefs.accountName = name
        prefs.userEmail = email
        prefs.authProvider = provider
        prefs.isSubscribed = isSubscribed
        prefs.subscriptionExpiryMs = expiryMs
    }
}
