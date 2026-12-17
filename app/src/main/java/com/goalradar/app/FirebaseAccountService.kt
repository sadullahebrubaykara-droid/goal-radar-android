package com.goalradar.app

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.UserProfileChangeRequest

/**
 * Firebase Email/Password authentication.
 * The Firebase project must have Email/Password sign-in enabled in Console.
 */
object FirebaseAccountService {
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }

    fun currentEmail(): String? = auth.currentUser?.email
    fun currentName(): String = auth.currentUser?.displayName.orEmpty()
    fun isSignedIn(): Boolean = auth.currentUser != null

    fun register(
        name: String,
        email: String,
        password: String,
        callback: (Boolean, String) -> Unit
    ) {
        if (name.isBlank() || !email.contains("@") || password.length < 8) {
            callback(false, "Ad, geçerli e-posta ve en az 8 karakterli şifre gerekli.")
            return
        }
        auth.createUserWithEmailAndPassword(email.trim(), password)
            .addOnCompleteListener { task ->
                if (!task.isSuccessful) {
                    callback(false, task.exception?.localizedMessage ?: "Kayıt oluşturulamadı.")
                    return@addOnCompleteListener
                }
                val profile = UserProfileChangeRequest.Builder()
                    .setDisplayName(name.trim())
                    .build()
                auth.currentUser?.updateProfile(profile)
                    ?.addOnCompleteListener { update ->
                        callback(
                            true,
                            if (update.isSuccessful) "Hesabın oluşturuldu."
                            else "Hesap açıldı; profil adı daha sonra güncellenebilir."
                        )
                    } ?: callback(true, "Hesabın oluşturuldu.")
            }
    }

    fun login(
        email: String,
        password: String,
        callback: (Boolean, String) -> Unit
    ) {
        if (email.isBlank() || password.isBlank()) {
            callback(false, "E-posta ve şifre gerekli.")
            return
        }
        auth.signInWithEmailAndPassword(email.trim(), password)
            .addOnCompleteListener { task ->
                callback(
                    task.isSuccessful,
                    if (task.isSuccessful) "Giriş başarılı."
                    else task.exception?.localizedMessage ?: "Giriş yapılamadı."
                )
            }
    }

    fun signOut() = auth.signOut()
}
