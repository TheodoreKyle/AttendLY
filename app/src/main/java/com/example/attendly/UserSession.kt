package com.example.attendly

object UserSession {
    var username: String? = null
    var role: String = "user"

    val isAdmin: Boolean
        get() = role.equals("admin", ignoreCase = true)

    fun clear() {
        username = null
        role = "user"
    }
}