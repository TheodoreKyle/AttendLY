package com.example.attendly

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth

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
                navigateNext()
            } else {
                NetworkManager.showOfflineDialogForActivity(this) {
                    if (!isFinishing && !isDestroyed) {
                        navigateNext()
                    }
                }
            }
        }
    }

    private fun navigateNext() {
        if (hasNavigated) return
        hasNavigated = true

        val nextActivity = if (FirebaseAuth.getInstance().currentUser != null) {
            MainPage::class.java
        } else {
            MainActivity::class.java
        }

        val intent = Intent(this, nextActivity).apply {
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