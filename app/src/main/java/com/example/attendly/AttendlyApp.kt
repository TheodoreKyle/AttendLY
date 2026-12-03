package com.example.attendly

import android.app.Activity
import android.app.Application
import android.os.Bundle

class AttendlyApp : Application(), Application.ActivityLifecycleCallbacks {

    override fun onCreate() {
        super.onCreate()
        NetworkManager.init(this)
        registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityResumed(activity: Activity) {
        NetworkManager.onActivityResumed(activity)
    }

    override fun onActivityPaused(activity: Activity) {
        NetworkManager.onActivityPaused(activity)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}