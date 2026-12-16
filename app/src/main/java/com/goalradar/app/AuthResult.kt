
package com.goalradar.app

data class AuthResult(
    val success: Boolean,
    val token: String? = null,
    val message: String? = null,
    val user: UserAccount? = null
)
