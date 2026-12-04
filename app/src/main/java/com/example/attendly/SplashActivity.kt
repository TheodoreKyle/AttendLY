package com.example.attendly

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class SplashActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private var hasNavigated = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)

        // Show splash briefly while checking internet connectivity
        handler.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            verifyInternetAndProceed()
        }, 1200L)
    }

    private fun verifyInternetAndProceed() {
        NetworkManager.checkRealInternet { isOnline ->
            if (isFinishing || isDestroyed) return@checkRealInternet
            if (isOnline) {
                loadUserAndNavigate()
            } else {
                NetworkManager.showOfflineDialogForActivity(this) {
                    if (!isFinishing && !isDestroyed) {
                        loadUserAndNavigate()
                    }
                }
            }
        }
    }

    private fun loadUserAndNavigate() {
        val currentUser = FirebaseAuth.getInstance().currentUser
        if (currentUser == null) {
            UserSession.clear()
            navigateTo(MainActivity::class.java)
            return
        }

        // Preload username before entering MainPage so it displays immediately
        FirebaseFirestore.getInstance()
            .collection("users")
            .document(currentUser.uid)
            .get()
            .addOnSuccessListener { document ->
                if (isFinishing || isDestroyed) return@addOnSuccessListener
                val name = document?.getString("username")
                UserSession.username = if (!name.isNullOrEmpty()) name else "User"
                UserSession.role = document?.getString("role") ?: "user"
                navigateTo(MainPage::class.java)
            }
            .addOnFailureListener {
                if (isFinishing || isDestroyed) return@addOnFailureListener
                navigateTo(MainPage::class.java)
            }
    }

    private fun navigateTo(target: Class<*>) {
        if (hasNavigated) return
        hasNavigated = true

        val intent = Intent(this, target).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
    }
}