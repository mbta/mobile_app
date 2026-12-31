package com.mbta.tid.mbta_app.android

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.firebase.Firebase
import com.google.firebase.analytics.analytics
import com.google.firebase.installations.FirebaseInstallations
import com.mbta.tid.mbta_app.android.analytics.AnalyticsProvider
import com.mbta.tid.mbta_app.android.util.LocalLocationClient
import com.mbta.tid.mbta_app.android.util.fcmInstallationId
import com.mbta.tid.mbta_app.initializeSentry
import com.mbta.tid.mbta_app.routes.DeepLinkState
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    val deepLinkStateFlow: MutableStateFlow<DeepLinkState?> = MutableStateFlow(null)

    val deepLinkPathKey = "deep_link_path"

    fun handleIntent(intent: Intent?) {
        val notificationAnalyticsLabel = intent?.getStringExtra("analytics_label")
        if (notificationAnalyticsLabel != null) {
            AnalyticsProvider(Firebase.analytics).notificationClicked(notificationAnalyticsLabel)
        }
        val deepLinkPath =
            if (intent?.hasExtra(deepLinkPathKey) == true) {
                intent.getStringExtra(deepLinkPathKey)
            } else if (intent?.action == Intent.ACTION_VIEW) {
                intent.dataString
            } else {
                null
            }
        deepLinkStateFlow.value = deepLinkPath?.let { DeepLinkState.from(it) }
    }

    fun clearDeepLink() {
        deepLinkStateFlow.value = null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initSentry()
        getFCMInstallationId()
        handleIntent(intent)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }

        setContent {
            MyApplicationTheme {
                CompositionLocalProvider(LocalLocationClient provides fusedLocationClient) {
                    ContentView(deepLinkStateFlow, ::clearDeepLink)
                }
            }
        }
    }

    private fun initSentry() {
        val dsn = BuildConfig.SENTRY_DSN
        val env = BuildConfig.SENTRY_ENVIRONMENT

        if (dsn.isNotEmpty() && !BuildConfig.DEBUG) {
            initializeSentry(
                dsn,
                env.ifEmpty { "debug" },
                BuildConfig.VERSION_NAME,
                BuildConfig.VERSION_CODE.toString(),
            )
            Log.i("MainActivity", "Sentry initialized")
        } else {
            Log.w("MainActivity", "skipping sentry initialization")
        }
    }

    private fun getFCMInstallationId() {
        FirebaseInstallations.getInstance().id.addOnCompleteListener { task ->
            if (task.isSuccessful) {
                fcmInstallationId = task.result
            } else {
                Log.e("MainActivity", "Failed to get installation id")
            }
        }
    }
}
