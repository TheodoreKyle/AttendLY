package com.example.attendly

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.widget.AppCompatButton
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import kotlin.system.exitProcess

object NetworkManager {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val networkExecutor = Executors.newSingleThreadExecutor()

    private var appContext: Context? = null
    private var connectivityManager: ConnectivityManager? = null
    private var currentActivity: Activity? = null
    private var noInternetDialog: Dialog? = null
    private var isCheckingRetry: Boolean = false
    private var isCurrentlyOffline: Boolean = false
    private var onRestoredCallback: (() -> Unit)? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            verifyInternetAndSyncDialog()
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (hasInternet) {
                mainHandler.post { handleInternetRestored() }
            } else {
                verifyInternetAndSyncDialog()
            }
        }

        override fun onLost(network: Network) {
            verifyInternetAndSyncDialog()
        }
    }

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        connectivityManager =
            appContext?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

        try {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
        } catch (_: Exception) {
            // Fallback handled by active checks
        }
    }

    fun onActivityResumed(activity: Activity) {
        currentActivity = activity
        // SplashActivity controls its own initial check; all other screens check immediately
        if (activity !is SplashActivity) {
            verifyInternetAndSyncDialog()
        } else if (isCurrentlyOffline) {
            showNoInternetDialog(activity)
        }
    }

    fun onActivityPaused(activity: Activity) {
        if (currentActivity == activity) {
            dismissDialogSafely()
            currentActivity = null
        }
    }

    /**
     * Checks real internet access on a background thread (works across Wi-Fi, mobile data,
     * Bluetooth tethering, hotspot, VPN, etc.) and returns the result on the main thread.
     */
    fun checkRealInternet(callback: (Boolean) -> Unit) {
        networkExecutor.execute {
            val online = hasRealInternetSync()
            mainHandler.post {
                callback(online)
            }
        }
    }

    fun showOfflineDialogForActivity(activity: Activity, onRestored: (() -> Unit)? = null) {
        currentActivity = activity
        onRestoredCallback = onRestored
        isCurrentlyOffline = true
        showNoInternetDialog(activity)
    }

    private fun verifyInternetAndSyncDialog() {
        checkRealInternet { online ->
            if (online) {
                handleInternetRestored()
            } else {
                isCurrentlyOffline = true
                val activity = currentActivity
                if (activity != null && activity !is SplashActivity) {
                    showNoInternetDialog(activity)
                }
            }
        }
    }

    private fun handleInternetRestored() {
        isCurrentlyOffline = false
        isCheckingRetry = false
        dismissDialogSafely()
        val callback = onRestoredCallback
        onRestoredCallback = null
        callback?.invoke()
    }

    private fun hasActiveNetworkTransport(): Boolean {
        val cm = connectivityManager ?: return false
        val activeNetwork = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun hasRealInternetSync(): Boolean {
        if (!hasActiveNetworkTransport()) return false
        return try {
            val url = URL("https://clients3.google.com/generate_204")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2500
                readTimeout = 2500
                useCaches = false
            }
            val responseCode = connection.responseCode
            connection.disconnect()
            responseCode == 204
        } catch (_: Exception) {
            false
        }
    }

    private fun showNoInternetDialog(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (noInternetDialog?.isShowing == true) return

        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_no_internet)
        dialog.setCancelable(false)
        dialog.setCanceledOnTouchOutside(false)
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }

        val btnRetry = dialog.findViewById<AppCompatButton>(R.id.btnNoInternetRetry)
        val pbRetryLoading = dialog.findViewById<ProgressBar>(R.id.pbRetryLoading)
        val btnQuit = dialog.findViewById<AppCompatButton>(R.id.btnNoInternetQuit)

        btnRetry.setOnClickListener {
            if (isCheckingRetry) return@setOnClickListener
            isCheckingRetry = true
            btnRetry.isEnabled = false
            btnRetry.text = ""
            pbRetryLoading.visibility = View.VISIBLE

            checkRealInternet { online ->
                if (activity.isFinishing || activity.isDestroyed) return@checkRealInternet
                if (online) {
                    handleInternetRestored()
                } else {
                    isCheckingRetry = false
                    pbRetryLoading.visibility = View.GONE
                    btnRetry.text = "Retry"
                    btnRetry.isEnabled = true
                    Toast.makeText(activity, "Still no internet connection.", Toast.LENGTH_SHORT).show()
                }
            }
        }

        // Quit App stays clickable even while Retry is checking
        btnQuit.setOnClickListener {
            dismissDialogSafely()
            activity.finishAffinity()
            exitProcess(0)
        }

        noInternetDialog = dialog
        dialog.show()
    }

    private fun dismissDialogSafely() {
        try {
            if (noInternetDialog?.isShowing == true) {
                noInternetDialog?.dismiss()
            }
        } catch (_: Exception) {

        } finally {
            noInternetDialog = null
        }
    }
}