package com.goalradar.app

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.messaging.FirebaseMessaging
import org.json.JSONObject

/**
 * Firebase Email/Password authentication.
 * Firebase Console > Authentication > Sign-in method bölümünde
 * Email/Password sağlayıcısı etkin olmalıdır.
 */
object FirebaseAccountService {
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }

    fun currentEmail(): String? = auth.currentUser?.email
    fun currentName(): String = auth.currentUser?.displayName.orEmpty()
    fun isSignedIn(): Boolean = auth.currentUser != null

    fun refreshPremiumClaim(callback: (Boolean) -> Unit) {
        val user = auth.currentUser
        if (user == null) {
            callback(false)
            return
        }
        user.getIdToken(true).addOnCompleteListener { task ->
            val claims = if (task.isSuccessful) task.result?.claims else null
            callback(
                claims?.get("premium") == true &&
                    claims["premium_plan"] == "lifetime"
            )
        }
    }

    private fun readableAuthError(error: Exception?, action: String): String {
        val firebaseError = error as? FirebaseAuthException
        val code = firebaseError?.errorCode.orEmpty()
        val detail = error?.message.orEmpty().lowercase()

        return when {
            code == "ERROR_EMAIL_ALREADY_IN_USE" ->
                "Bu e-posta adresiyle zaten hesap var. Giriş yapmayı dene."
            code == "ERROR_INVALID_EMAIL" ->
                "E-posta adresi geçersiz. Kontrol edip tekrar dene."
            code == "ERROR_WEAK_PASSWORD" ->
                "Şifre çok zayıf. En az 8 karakterli, daha güçlü bir şifre kullan."
            code == "ERROR_OPERATION_NOT_ALLOWED" ->
                "Firebase e-posta/şifre sağlayıcısı bu uygulama için etkin değil. Firebase Console'daki sağlayıcı ayarını ve Android uygulama kaydını kontrol et."
            code == "ERROR_TOO_MANY_REQUESTS" ->
                "Çok fazla deneme yapıldı. Bir süre bekleyip tekrar dene."
            code == "ERROR_NETWORK_REQUEST_FAILED" ->
                "İnternet bağlantısı kurulamadı. Bağlantını kontrol et."
            code == "ERROR_USER_DISABLED" ->
                "Bu hesap devre dışı bırakılmış. Destek ekibiyle iletişime geç."
            code == "ERROR_USER_NOT_FOUND" || code == "ERROR_WRONG_PASSWORD" ||
                code == "ERROR_INVALID_CREDENTIAL" ->
                "E-posta veya şifre hatalı."
            detail.contains("configuration_not_found") ||
                detail.contains("configuration not found") ->
                "Firebase projesinde e-posta/şifre sağlayıcısı uygulamaya doğru bağlanamıyor (CONFIGURATION_NOT_FOUND). Proje kimliğini ve Android uygulama kaydını kontrol et."
            detail.contains("internal error") ->
                "Firebase kayıt sırasında iç hata verdi (kod: ${code.ifBlank { "INTERNAL_ERROR" }}). Ayrıntı: ${error?.message?.take(180) ?: "bilinmiyor"}. Firebase proje yapılandırması kontrol edilmeli."
            !code.isBlank() ->
                "$action başarısız oldu (Firebase: $code)."
            else ->
                error?.localizedMessage ?: "$action işlemi tamamlanamadı."
        }
    }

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
                    callback(false, readableAuthError(task.exception, "Kayıt"))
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
                    else readableAuthError(task.exception, "Giriş")
                )
            }
    }

    fun deleteAccount(callback: (Boolean, String) -> Unit) {
        val user = auth.currentUser
        if (user == null) {
            callback(false, "Hesap silmek için önce giriş yapmalısın.")
            return
        }

        user.getIdToken(true).addOnCompleteListener { tokenTask ->
            val idToken = if (tokenTask.isSuccessful) tokenTask.result?.token else null
            if (idToken.isNullOrBlank()) {
                callback(false, "Hesap doğrulaması yapılamadı. Yeniden giriş yapıp tekrar dene.")
                return@addOnCompleteListener
            }

            FirebaseMessaging.getInstance().token.addOnCompleteListener { fcmTask ->
                val fcmToken = if (fcmTask.isSuccessful) fcmTask.result.orEmpty() else ""
                Backend.postAuthenticated(
                    "/api/account/delete",
                    JSONObject().put("fcmToken", fcmToken),
                    idToken
                ) { response ->
                    if (response?.optBoolean("success") == true &&
                        response.optBoolean("accountDeleted") == true
                    ) {
                        auth.signOut()
                        callback(true, "Hesabın ve ilişkili kişisel verilerin silindi.")
                    } else {
                        callback(
                            false,
                            response?.optString("error")?.takeIf { it.isNotBlank() }
                                ?: "Hesap silme işlemi tamamlanamadı. Lütfen tekrar dene."
                        )
                    }
                }
            }
        }
    }

    fun signOut() = auth.signOut()
}
