package com.asbily.expensetracker

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.webkit.WebViewAssetLoader
import com.google.firebase.messaging.FirebaseMessaging
import com.unity3d.ads.IUnityAdsInitializationListener
import com.unity3d.ads.IUnityAdsLoadListener
import com.unity3d.ads.IUnityAdsShowListener
import com.unity3d.ads.UnityAds
import com.unity3d.ads.UnityAdsLoadOptions
import com.unity3d.ads.UnityAdsShowOptions
import com.unity3d.services.banners.BannerErrorInfo
import com.unity3d.services.banners.BannerView
import com.unity3d.services.banners.UnityBannerSize
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil

class MainActivity : AppCompatActivity() {

    private lateinit var rootContainer: FrameLayout
    private lateinit var webView: WebView
    private lateinit var webViewArea: FrameLayout
    private lateinit var contentColumn: LinearLayout
    private lateinit var adBannerDivider: View
    private lateinit var adBannerContainer: FrameLayout
    private lateinit var mrecClipContainer: FrameLayout
    private lateinit var mrecCardContainer: LinearLayout
    private lateinit var mrecLabelView: TextView
    private lateinit var mrecHolder: FrameLayout
    private lateinit var splashOverlay: FrameLayout
    private var splashTitleView: TextView? = null
    private var splashSubtitleView: TextView? = null
    private var splashSpinner: ProgressBar? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var splashDismissed = false
    private val splashTimeoutRunnable = Runnable { dismissSplashOverlay(immediate = false) }
    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var networkCallbackRegistered = false
    private var fcmInitialized = false

    private var unityInitialized = false
    private var unityBannerPlacement = "BP_Banner_Android"
    private var unityInterstitialPlacement = "BP_Interstitial_Android"
    private var unityRewardedPlacement = "BP_Rewarded_Android"

    private var htmlBannerActive = false
    private var htmlBannerSettled = false
    private var lastMainWebViewTouchElapsedMs = 0L

    private var unityBannerView: BannerView? = null
    private var isBannerLoaded = false
    private var bannerRetryCount = 0

    private var unityMrecView: BannerView? = null
    private var isMrecLoaded = false
    private var mrecRetryCount = 0
    private var isAdDarkTheme = false

    private var isUnityInterstitialLoaded = false
    private var isUnityInterstitialLoading = false
    private var unityInterstitialLoadStartedMs = 0L
    private var unityInterstitialRetryCount = 0
    private var coldSplashAdHandled = false
    private var hasLeftForeground = false
    private var backgroundEnteredElapsedMs = 0L
    private var suppressNextWarmAppOpen = false
    private var isFullScreenAdShowing = false

    private var isUnityRewardedLoaded = false
    private var isUnityRewardedLoading = false
    private var unityRewardedLoadStartedMs = 0L
    private var pendingRewardKey: String? = null
    private var rewardRetryCount = 0
    private var rewardTimeoutRunnable: Runnable? = null
    private var rewardRetryRunnable: Runnable? = null

    private var isPinLockedFromWeb = false
    private var isWebUiBusyFromWeb = false
    private var webBootSettled = false
    private var pendingNotifView = ""
    private var pendingNotifAction = ""
    private val notifIdSeq = AtomicInteger(100)
    private var adFreeUntilEpochMs = 0L
    private val appStartElapsedMs = SystemClock.elapsedRealtime()
    private var lastInterstitialShownElapsedMs = 0L

    private var pendingSaveBytes: ByteArray? = null
    private var pendingSaveFilename: String = "asbily-backup.json"
    private var pendingSaveMimeType: String = "application/json"

    private lateinit var fileChooserLauncher: ActivityResultLauncher<Intent>
    private lateinit var createDocumentLauncher: ActivityResultLauncher<Intent>
    private lateinit var openDocumentLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var requestNotificationPermissionLauncher: ActivityResultLauncher<String>

    companion object {
        private const val ASSET_ORIGIN = "appassets.androidplatform.net"
        private const val ENTRY_URL = "https://appassets.androidplatform.net/assets/www/index.html"
        private const val NOTIF_CHANNEL_ID = "asbily_alerts_v2"
        private const val NOTIF_CHANNEL_NAME = "Asbily Reminders & Alerts"
        private const val TAG_UNITY = "AsbilyUnityAds"
        private const val TAG_REWARDED = "AsbilyRewardedAd"
        private const val AD_TOUCH_WINDOW_MS = 2_500L
        private const val HTML_BANNER_SETTLE_TIMEOUT_MS = 5_500L
        private const val INTERSTITIAL_STARTUP_GRACE_MS = 25_000L
        private const val INTERSTITIAL_COOLDOWN_MS = 180_000L
        private const val APP_OPEN_BACKGROUND_MIN_MS = 90_000L
        private const val COLD_SPLASH_MAX_WAIT_MS = 5_000L
        private const val REWARDED_LOAD_TIMEOUT_MS = 15_000L
        private const val STUCK_LOAD_RESET_MS = 25_000L
        private const val MAX_BANNER_RETRIES = 3
        private const val MAX_MREC_RETRIES = 3
        private const val MAX_INTERSTITIAL_RETRIES = 3
        private const val MAX_REWARDED_RETRIES = 2
        private const val PREFS_ADS = "asbily_ads_prefs"
        private const val KEY_AD_FREE_UNTIL = "ad_free_until_ms"
        private const val KEY_AD_DARK = "ad_dark_theme"
        private val unityProcessConfigured = AtomicBoolean(false)
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        applySystemBarColors()
        createNotificationChannel()
        registerActivityLaunchers()

        val adPrefs = getSharedPreferences(PREFS_ADS, Context.MODE_PRIVATE)
        adFreeUntilEpochMs = adPrefs.getLong(KEY_AD_FREE_UNTIL, 0L)
        isAdDarkTheme = adPrefs.getBoolean(KEY_AD_DARK, false)

        val initialBgColor = Color.parseColor(if (isAdDarkTheme) "#0F1115" else "#F8F9FB")
        val initialCardColor = Color.parseColor(if (isAdDarkTheme) "#161920" else "#FFFFFF")
        val initialLabelColor = Color.parseColor(if (isAdDarkTheme) "#9CA3AF" else "#6B7280")
        val initialDividerColor = Color.parseColor(if (isAdDarkTheme) "#22262E" else "#E5E7EB")

        rootContainer = FrameLayout(this).apply {
            setBackgroundColor(initialBgColor)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        contentColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(initialBgColor)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        webViewArea = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        webView = WebView(this).apply {
            setBackgroundColor(initialBgColor)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        mrecClipContainer = FrameLayout(this).apply {
            clipChildren = true
            clipToPadding = true
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        mrecCardContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(initialCardColor)
            setPadding(dp(4), dp(8), dp(4), dp(12))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = dp(4)
                rightMargin = dp(4)
            }
        }

        mrecLabelView = TextView(this).apply {
            text = "Sponsored"
            setTextColor(initialLabelColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(Typeface.DEFAULT_BOLD)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(6)
            }
        }

        mrecHolder = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                adDp(300),
                adDp(250)
            )
        }

        mrecCardContainer.addView(mrecLabelView)
        mrecCardContainer.addView(mrecHolder)
        mrecClipContainer.addView(mrecCardContainer)

        webViewArea.addView(webView)
        webViewArea.addView(mrecClipContainer)

        adBannerDivider = View(this).apply {
            setBackgroundColor(initialDividerColor)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1)
            )
        }

        adBannerContainer = FrameLayout(this).apply {
            setBackgroundColor(initialBgColor)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        contentColumn.addView(webViewArea)
        contentColumn.addView(adBannerDivider)
        contentColumn.addView(adBannerContainer)

        splashOverlay = createSplashOverlay()

        rootContainer.addView(contentColumn)
        rootContainer.addView(splashOverlay)
        setContentView(rootContainer)

        val assetLoader = WebViewAssetLoader.Builder()
            .setDomain(ASSET_ORIGIN)
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            builtInZoomControls = false
            displayZoomControls = false
            setSupportZoom(false)
            useWideViewPort = true
            loadWithOverviewMode = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(true)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }

        webView.overScrollMode = WebView.OVER_SCROLL_NEVER
        webView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_UP) {
                lastMainWebViewTouchElapsedMs = SystemClock.elapsedRealtime()
            }
            false
        }
        webView.addJavascriptInterface(AndroidBridge(), "Android")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? {
                return assetLoader.shouldInterceptRequest(request.url)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                if (!request.isForMainFrame) {
                    return false
                }
                val uri = request.url ?: return false
                val host = uri.host ?: ""
                if (host == ASSET_ORIGIN) {
                    return false
                }
                val scheme = uri.scheme?.lowercase() ?: ""
                if (scheme != "http" && scheme != "https") {
                    return true
                }
                val recentTouch = request.hasGesture() ||
                    (SystemClock.elapsedRealtime() - lastMainWebViewTouchElapsedMs <= AD_TOUCH_WINDOW_MS)
                if (recentTouch) {
                    openExternalUri(uri)
                } else {
                    Log.w(TAG_UNITY, "Blocked non-gesture WebView redirect: $uri")
                }
                return true
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                mainHandler.postDelayed({
                    if (!splashDismissed) {
                        dismissSplashOverlay(immediate = false)
                    }
                }, 420L)
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val hasRecentTouch = isUserGesture ||
                    (SystemClock.elapsedRealtime() - lastMainWebViewTouchElapsedMs <= AD_TOUCH_WINDOW_MS)
                if (!hasRecentTouch) {
                    Log.w(TAG_UNITY, "Blocked non-gesture WebView popup window")
                    return false
                }
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val tempWebView = WebView(this@MainActivity).apply {
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            v: WebView,
                            request: WebResourceRequest
                        ): Boolean {
                            val targetUri = request.url
                            val scheme = targetUri?.scheme?.lowercase() ?: ""
                            if (targetUri != null && (scheme == "http" || scheme == "https")) {
                                openExternalUri(targetUri)
                            }
                            mainHandler.post {
                                try {
                                    v.stopLoading()
                                    v.destroy()
                                } catch (_: Exception) {
                                }
                            }
                            return true
                        }
                    }
                }
                mainHandler.postDelayed({
                    try {
                        tempWebView.stopLoading()
                        tempWebView.destroy()
                    } catch (_: Exception) {
                    }
                }, 15_000L)
                transport.webView = tempWebView
                resultMsg.sendToTarget()
                return true
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                fileChooserCallback?.onReceiveValue(null)
                fileChooserCallback = filePathCallback
                return try {
                    val intent = fileChooserParams?.createIntent()
                        ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                        }
                    suppressNextWarmAppOpen = true
                    fileChooserLauncher.launch(intent)
                    true
                } catch (_: Exception) {
                    suppressNextWarmAppOpen = false
                    fileChooserCallback = null
                    false
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                webView.evaluateJavascript(
                    "(function(){try{if(typeof handleBackStep==='function'){handleBackStep();}else{window.Android&&window.Android.exitApp();}}catch(e){window.Android&&window.Android.exitApp();}})();",
                    null
                )
            }
        })

        if (savedInstanceState != null) {
            coldSplashAdHandled = true
            webView.restoreState(savedInstanceState)
            dismissSplashOverlay(immediate = true)
        } else {
            mainHandler.postDelayed(splashTimeoutRunnable, 2400L)
            webView.loadUrl(ENTRY_URL)
        }

        val onlineAtBoot = isNetworkAvailable()
        val bannerSettleDelay = if (onlineAtBoot) HTML_BANNER_SETTLE_TIMEOUT_MS else 1_200L
        mainHandler.postDelayed({
            if (!isFinishing && !isDestroyed && !htmlBannerSettled) {
                htmlBannerSettled = true
                updateBannerContainerVisibility()
            }
        }, bannerSettleDelay)

        registerNetworkObserver()
        maybeRequestNotificationPermission()
        if (onlineAtBoot) {
            initFirebaseMessaging()
            initUnityAds()
        } else {
            coldSplashAdHandled = true
            Log.i(TAG_UNITY, "Offline launch detected; deferring Unity Ads and FCM until network is available")
        }
        captureNotificationIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureNotificationIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        if (hasLeftForeground) {
            hasLeftForeground = false
            val suppressed = suppressNextWarmAppOpen
            suppressNextWarmAppOpen = false
            val awayMs = SystemClock.elapsedRealtime() - backgroundEnteredElapsedMs
            if (!suppressed && awayMs >= APP_OPEN_BACKGROUND_MIN_MS) {
                maybeShowAppOpenAd(isWarmReturn = true)
            }
        } else {
            suppressNextWarmAppOpen = false
        }
    }

    override fun onResume() {
        super.onResume()
        applySystemBarColors()
        applyAdFreeVisibility()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            hasLeftForeground = true
            backgroundEnteredElapsedMs = SystemClock.elapsedRealtime()
        }
    }

    override fun onDestroy() {
        unregisterNetworkObserver()
        cancelRewardTimeout()
        cancelRewardRetry()
        try {
            unityBannerView?.destroy()
        } catch (_: Exception) {
        }
        try {
            unityMrecView?.destroy()
        } catch (_: Exception) {
        }
        unityBannerView = null
        unityMrecView = null
        mainHandler.removeCallbacksAndMessages(null)
        try {
            webView.stopLoading()
            webViewArea.removeView(webView)
            webView.removeAllViews()
            webView.destroy()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    private fun adDp(value: Int): Int {
        return ceil(value * resources.displayMetrics.density).toInt()
    }

    private fun createSplashOverlay(): FrameLayout {
        val bgHex = if (isAdDarkTheme) "#0F1115" else "#F8F9FB"
        val titleHex = if (isAdDarkTheme) "#F1F3F7" else "#111315"
        val subHex = if (isAdDarkTheme) "#9CA3AF" else "#5F6368"
        val spinnerHex = if (isAdDarkTheme) "#E5E7EB" else "#111315"

        val overlay = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor(bgHex))
            isClickable = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }

        val logoView = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            contentDescription = "Asbily Logo"
            layoutParams = LinearLayout.LayoutParams(dp(76), dp(76))
        }

        val titleView = TextView(this).apply {
            text = "Asbily"
            setTextColor(Color.parseColor(titleHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTypeface(Typeface.DEFAULT_BOLD)
            letterSpacing = -0.02f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(16)
            }
        }
        splashTitleView = titleView

        val subtitleView = TextView(this).apply {
            text = "Expense Tracker"
            setTextColor(Color.parseColor(subHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(2)
            }
        }
        splashSubtitleView = subtitleView

        val spinner = ProgressBar(this).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(Color.parseColor(spinnerHex))
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply {
                topMargin = dp(22)
            }
        }
        splashSpinner = spinner

        container.addView(logoView)
        container.addView(titleView)
        container.addView(subtitleView)
        container.addView(spinner)
        overlay.addView(container)
        return overlay
    }

    private fun dismissSplashOverlay(immediate: Boolean) {
        if (splashDismissed) return
        splashDismissed = true
        mainHandler.removeCallbacks(splashTimeoutRunnable)
        if (immediate) {
            splashOverlay.visibility = View.GONE
            return
        }
        splashOverlay.animate()
            .alpha(0f)
            .setDuration(160L)
            .withEndAction {
                splashOverlay.visibility = View.GONE
            }
            .start()
    }

    private fun isNetworkAvailable(): Boolean {
        return try {
            val cm = connectivityManager ?: getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            connectivityManager = cm
            val active = cm?.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            true
        }
    }

    private fun registerNetworkObserver() {
        if (networkCallbackRegistered) return
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            connectivityManager = cm
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    mainHandler.post {
                        onNetworkRestored()
                    }
                }
            }
            cm.registerDefaultNetworkCallback(cb)
            networkCallback = cb
            networkCallbackRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun unregisterNetworkObserver() {
        if (!networkCallbackRegistered) return
        networkCallbackRegistered = false
        try {
            networkCallback?.let { connectivityManager?.unregisterNetworkCallback(it) }
        } catch (_: Exception) {
        }
        networkCallback = null
    }

    private fun onNetworkRestored() {
        if (isFinishing || isDestroyed) return
        if (!fcmInitialized) {
            initFirebaseMessaging()
        }
        webView.evaluateJavascript(
            "if(typeof window.onAndroidNetworkRestored==='function'){window.onAndroidNetworkRestored();}",
            null
        )
        bannerRetryCount = 0
        mrecRetryCount = 0
        unityInterstitialRetryCount = 0
        rewardRetryCount = 0
        if (!unityInitialized) {
            initUnityAds()
        } else {
            applyAdFreeVisibility()
        }
    }

    private fun captureNotificationIntent(targetIntent: Intent?) {
        val src = targetIntent ?: return
        val view = src.getStringExtra(AsbilyFirebaseMessagingService.EXTRA_NOTIF_VIEW)?.trim().orEmpty()
        val action = src.getStringExtra(AsbilyFirebaseMessagingService.EXTRA_NOTIF_ACTION)?.trim().orEmpty()
        if (view.isBlank() && action.isBlank()) return
        src.removeExtra(AsbilyFirebaseMessagingService.EXTRA_NOTIF_VIEW)
        src.removeExtra(AsbilyFirebaseMessagingService.EXTRA_NOTIF_ACTION)
        pendingNotifView = view
        pendingNotifAction = action
        if (webBootSettled) {
            dispatchPendingNotificationTarget()
        }
    }

    private fun dispatchPendingNotificationTarget() {
        if (!webBootSettled) return
        val v = pendingNotifView
        val a = pendingNotifAction
        if (v.isBlank() && a.isBlank()) return
        pendingNotifView = ""
        pendingNotifAction = ""
        val vJson = JSONObject.quote(v)
        val aJson = JSONObject.quote(a)
        runOnUiThread {
            if (!isFinishing && !isDestroyed) {
                webView.evaluateJavascript(
                    "if(typeof window.openAsbilyNotifTarget==='function'){window.openAsbilyNotifTarget($vJson,$aJson);}",
                    null
                )
            }
        }
    }

    private fun applySystemBarColors() {
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = false
        insetsController.isAppearanceLightNavigationBars = false
    }

    private fun registerActivityLaunchers() {
        fileChooserLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
            fileChooserCallback?.onReceiveValue(uris)
            fileChooserCallback = null
        }

        createDocumentLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            val bytes = pendingSaveBytes
            pendingSaveBytes = null
            val uri = result.data?.data
            if (result.resultCode != RESULT_OK || uri == null || bytes == null) {
                notifyDocumentSaved(false, "Save cancelled.")
                return@registerForActivityResult
            }
            try {
                contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(bytes)
                    stream.flush()
                } ?: throw IllegalStateException("Unable to open output stream")
                notifyDocumentSaved(true, "")
            } catch (e: Exception) {
                notifyDocumentSaved(false, e.message ?: "Unable to save file.")
            }
        }

        openDocumentLauncher = registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri == null) {
                notifyDocumentOpened(null, false)
                return@registerForActivityResult
            }
            try {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (bytes == null) {
                    notifyDocumentOpened(null, false)
                    return@registerForActivityResult
                }
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                notifyDocumentOpened(b64, true)
            } catch (_: Exception) {
                notifyDocumentOpened(null, false)
            }
        }

        requestNotificationPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { }
    }

    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                suppressNextWarmAppOpen = true
                requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun initFirebaseMessaging() {
        if (fcmInitialized) return
        try {
            fcmInitialized = true
            FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                if (!token.isNullOrBlank()) {
                    getSharedPreferences(AsbilyFirebaseMessagingService.PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString(AsbilyFirebaseMessagingService.KEY_FCM_TOKEN, token)
                        .apply()
                }
            }
            FirebaseMessaging.getInstance().subscribeToTopic("all")
        } catch (_: Exception) {
            fcmInitialized = false
        }
    }

    private fun isAdFreeActive(): Boolean {
        return adFreeUntilEpochMs > System.currentTimeMillis()
    }

    private fun updateBannerContainerVisibility() {
        val adFree = isAdFreeActive()
        if (adFree || htmlBannerActive || !htmlBannerSettled) {
            unityBannerView?.visibility = View.GONE
            adBannerDivider.visibility = View.GONE
            adBannerContainer.visibility = View.GONE
            return
        }

        val banner = unityBannerView
        if (banner != null && isBannerLoaded) {
            banner.visibility = View.VISIBLE
            adBannerDivider.visibility = View.VISIBLE
            adBannerContainer.visibility = View.VISIBLE
        } else {
            banner?.visibility = View.GONE
            adBannerDivider.visibility = View.GONE
            adBannerContainer.visibility = View.GONE
        }
    }

    private fun applyAdFreeVisibility() {
        val adFree = isAdFreeActive()
        if (adFree) {
            mrecClipContainer.visibility = View.GONE
            updateBannerContainerVisibility()
            return
        }

        updateBannerContainerVisibility()
        if (unityInitialized && unityBannerView != null && !isBannerLoaded && bannerRetryCount == 0) {
            unityBannerView?.load()
        }

        if (unityInitialized && unityMrecView != null) {
            if (isMrecLoaded) {
                notifyMrecReadyToWeb(true)
            } else if (mrecRetryCount == 0) {
                unityMrecView?.load()
            }
        }

        if (unityInitialized && !isUnityInterstitialLoading && !isUnityInterstitialLoaded && unityInterstitialRetryCount == 0) {
            preloadUnityInterstitialAd(showOnColdLoad = false)
        }

        if (unityInitialized && !isUnityRewardedLoading && !isUnityRewardedLoaded && rewardRetryCount == 0) {
            preloadUnityRewardedAd()
        }
    }

    private fun initUnityAds() {
        val gameId = try {
            getString(R.string.unity_game_id).trim()
        } catch (_: Exception) {
            ""
        }
        unityBannerPlacement = try {
            getString(R.string.unity_banner_placement).trim().ifBlank { "BP_Banner_Android" }
        } catch (_: Exception) {
            "BP_Banner_Android"
        }
        unityInterstitialPlacement = try {
            getString(R.string.unity_interstitial_placement).trim().ifBlank { "BP_Interstitial_Android" }
        } catch (_: Exception) {
            "BP_Interstitial_Android"
        }
        unityRewardedPlacement = try {
            getString(R.string.unity_rewarded_placement).trim().ifBlank { "BP_Rewarded_Android" }
        } catch (_: Exception) {
            "BP_Rewarded_Android"
        }

        if (gameId.isBlank()) {
            Log.w(TAG_UNITY, "Missing unity_game_id; skipping Unity Ads initialization")
            return
        }

        val isDebugBuild = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        UnityAds.debugMode = isDebugBuild

        if (UnityAds.isInitialized) {
            Log.d(TAG_UNITY, "Unity Ads already initialized (gameId=$gameId, testMode=$isDebugBuild, sdkVersion=${UnityAds.version})")
            unityInitialized = true
            onUnityAdsReady()
            return
        }

        if (!unityProcessConfigured.compareAndSet(false, true)) {
            mainHandler.postDelayed({
                if (!isFinishing && !isDestroyed && UnityAds.isInitialized && !unityInitialized) {
                    unityInitialized = true
                    onUnityAdsReady()
                }
            }, 600L)
            return
        }

        try {
            Log.i(TAG_UNITY, "Initializing Unity Ads SDK: gameId=$gameId, testMode=$isDebugBuild, sdkVersion=${UnityAds.version}")
            UnityAds.initialize(applicationContext, gameId, isDebugBuild, object : IUnityAdsInitializationListener {
                override fun onInitializationComplete() {
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed && !unityInitialized) {
                            unityInitialized = true
                            Log.i(TAG_UNITY, "Unity Ads initialization complete")
                            onUnityAdsReady()
                        }
                    }
                }

                override fun onInitializationFailed(error: UnityAds.UnityAdsInitializationError?, message: String?) {
                    unityProcessConfigured.set(false)
                    runOnUiThread {
                        unityInitialized = false
                        coldSplashAdHandled = true
                        Log.e(TAG_UNITY, "Unity Ads initialization failed: error=$error, message=$message")
                    }
                }
            })
        } catch (e: Exception) {
            unityProcessConfigured.set(false)
            coldSplashAdHandled = true
            Log.e(TAG_UNITY, "Unity Ads initialization exception: ${e.message}", e)
        }
    }

    private fun onUnityAdsReady() {
        setupUnityBanner()
        setupUnityMrec()
        preloadUnityInterstitialAd(showOnColdLoad = !coldSplashAdHandled)
        preloadUnityRewardedAd()
    }

    private fun setupUnityBanner() {
        if (!unityInitialized || unityBannerView != null) return
        try {
            val banner = BannerView(this, unityBannerPlacement, UnityBannerSize(320, 50))
            banner.listener = object : BannerView.IListener {
                override fun onBannerLoaded(bannerAdView: BannerView?) {
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        isBannerLoaded = true
                        bannerRetryCount = 0
                        Log.i(TAG_UNITY, "Unity Banner loaded ($unityBannerPlacement, 320x50)")
                        updateBannerContainerVisibility()
                    }
                }

                override fun onBannerShown(bannerAdView: BannerView?) {
                    Log.d(TAG_UNITY, "Unity Banner shown ($unityBannerPlacement)")
                }

                override fun onBannerClick(bannerAdView: BannerView?) {
                    Log.d(TAG_UNITY, "Unity Banner clicked ($unityBannerPlacement)")
                }

                override fun onBannerFailedToLoad(bannerAdView: BannerView?, errorInfo: BannerErrorInfo?) {
                    runOnUiThread {
                        isBannerLoaded = false
                        Log.w(TAG_UNITY, "Unity Banner failed ($unityBannerPlacement): code=${errorInfo?.errorCode}, msg=${errorInfo?.errorMessage}")
                        updateBannerContainerVisibility()
                        if (bannerRetryCount < MAX_BANNER_RETRIES && !isFinishing && !isDestroyed && !isAdFreeActive() && isNetworkAvailable()) {
                            bannerRetryCount += 1
                            val delayMs = 15_000L + (bannerRetryCount - 1) * 10_000L
                            mainHandler.postDelayed({
                                if (!isFinishing && !isDestroyed && !isAdFreeActive() && unityInitialized && isNetworkAvailable()) {
                                    Log.i(TAG_UNITY, "Retrying Unity Banner load (attempt=$bannerRetryCount)")
                                    unityBannerView?.load()
                                }
                            }, delayMs)
                        }
                    }
                }

                override fun onBannerLeftApplication(bannerAdView: BannerView?) {}
            }
            val lp = FrameLayout.LayoutParams(
                adDp(320),
                adDp(50),
                Gravity.CENTER_HORIZONTAL
            )
            banner.visibility = View.GONE
            unityBannerView?.let { adBannerContainer.removeView(it) }
            adBannerContainer.addView(banner, lp)
            unityBannerView = banner
            updateBannerContainerVisibility()
            Log.i(TAG_UNITY, "Requesting Unity Banner ($unityBannerPlacement, 320x50)")
            banner.load()
        } catch (e: Exception) {
            Log.e(TAG_UNITY, "Unity Banner setup exception: ${e.message}", e)
        }
    }

    private fun setupUnityMrec() {
        if (!unityInitialized || unityMrecView != null) return
        try {
            val mrec = BannerView(this, unityBannerPlacement, UnityBannerSize(300, 250))
            mrec.listener = object : BannerView.IListener {
                override fun onBannerLoaded(bannerAdView: BannerView?) {
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        isMrecLoaded = true
                        mrecRetryCount = 0
                        Log.i(TAG_UNITY, "Unity MREC loaded ($unityBannerPlacement, 300x250)")
                        if (isAdFreeActive()) {
                            mrecClipContainer.visibility = View.GONE
                            notifyMrecReadyToWeb(false)
                        } else {
                            notifyMrecReadyToWeb(true)
                        }
                    }
                }

                override fun onBannerShown(bannerAdView: BannerView?) {
                    Log.d(TAG_UNITY, "Unity MREC shown")
                }

                override fun onBannerClick(bannerAdView: BannerView?) {
                    Log.d(TAG_UNITY, "Unity MREC clicked")
                }

                override fun onBannerFailedToLoad(bannerAdView: BannerView?, errorInfo: BannerErrorInfo?) {
                    runOnUiThread {
                        isMrecLoaded = false
                        mrecClipContainer.visibility = View.GONE
                        notifyMrecReadyToWeb(false)
                        Log.w(TAG_UNITY, "Unity MREC failed ($unityBannerPlacement): code=${errorInfo?.errorCode}, msg=${errorInfo?.errorMessage}")
                        if (mrecRetryCount < MAX_MREC_RETRIES && !isFinishing && !isDestroyed && !isAdFreeActive() && isNetworkAvailable()) {
                            mrecRetryCount += 1
                            val delayMs = 20_000L + (mrecRetryCount - 1) * 10_000L
                            mainHandler.postDelayed({
                                if (!isFinishing && !isDestroyed && !isAdFreeActive() && unityInitialized && isNetworkAvailable()) {
                                    Log.i(TAG_UNITY, "Retrying Unity MREC load (attempt=$mrecRetryCount)")
                                    unityMrecView?.load()
                                }
                            }, delayMs)
                        }
                    }
                }

                override fun onBannerLeftApplication(bannerAdView: BannerView?) {}
            }
            val lp = FrameLayout.LayoutParams(
                adDp(300),
                adDp(250),
                Gravity.CENTER_HORIZONTAL
            )
            mrecHolder.removeAllViews()
            mrecHolder.addView(mrec, lp)
            unityMrecView = mrec
            Log.i(TAG_UNITY, "Requesting Unity MREC ($unityBannerPlacement, 300x250)")
            mrec.load()
        } catch (e: Exception) {
            Log.e(TAG_UNITY, "Unity MREC setup exception: ${e.message}", e)
        }
    }

    private fun preloadUnityInterstitialAd(showOnColdLoad: Boolean = false) {
        if (!unityInitialized || isUnityInterstitialLoaded) {
            if (showOnColdLoad && !coldSplashAdHandled && isUnityInterstitialLoaded) {
                tryColdAppOpenIfEligible()
            }
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (isUnityInterstitialLoading) {
            if (now - unityInterstitialLoadStartedMs < STUCK_LOAD_RESET_MS) return
            Log.w(TAG_UNITY, "Resetting stalled Unity Interstitial load after ${now - unityInterstitialLoadStartedMs}ms")
            isUnityInterstitialLoading = false
        }

        try {
            isUnityInterstitialLoading = true
            unityInterstitialLoadStartedMs = now
            Log.i(TAG_UNITY, "Requesting Unity Interstitial ($unityInterstitialPlacement, showOnColdLoad=$showOnColdLoad, retryCount=$unityInterstitialRetryCount)")
            UnityAds.load(unityInterstitialPlacement, UnityAdsLoadOptions(), object : IUnityAdsLoadListener {
                override fun onUnityAdsAdLoaded(placementId: String?) {
                    runOnUiThread {
                        isUnityInterstitialLoading = false
                        isUnityInterstitialLoaded = true
                        unityInterstitialRetryCount = 0
                        Log.i(TAG_UNITY, "Unity Interstitial loaded ($placementId)")
                        if (showOnColdLoad && !coldSplashAdHandled) {
                            tryColdAppOpenIfEligible()
                        }
                    }
                }

                override fun onUnityAdsFailedToLoad(placementId: String?, error: UnityAds.UnityAdsLoadError?, message: String?) {
                    runOnUiThread {
                        isUnityInterstitialLoading = false
                        isUnityInterstitialLoaded = false
                        coldSplashAdHandled = true
                        Log.w(TAG_UNITY, "Unity Interstitial failed ($placementId): error=$error, msg=$message")
                        if (unityInterstitialRetryCount < MAX_INTERSTITIAL_RETRIES && !isFinishing && !isDestroyed && !isAdFreeActive() && isNetworkAvailable()) {
                            unityInterstitialRetryCount += 1
                            val delayMs = 20_000L * unityInterstitialRetryCount
                            mainHandler.postDelayed({
                                if (isNetworkAvailable()) {
                                    preloadUnityInterstitialAd(showOnColdLoad = false)
                                }
                            }, delayMs)
                        }
                    }
                }
            })
        } catch (e: Exception) {
            isUnityInterstitialLoading = false
            isUnityInterstitialLoaded = false
            coldSplashAdHandled = true
            Log.e(TAG_UNITY, "Unity Interstitial load exception: ${e.message}", e)
        }
    }

    private fun tryColdAppOpenIfEligible() {
        if (coldSplashAdHandled) return
        val elapsed = SystemClock.elapsedRealtime() - appStartElapsedMs
        if (elapsed > COLD_SPLASH_MAX_WAIT_MS) {
            Log.d(TAG_UNITY, "Cold App-Open skipped: exceeded wait window (${elapsed}ms)")
            coldSplashAdHandled = true
            return
        }
        if (!webBootSettled) {
            mainHandler.postDelayed({
                if (!isFinishing && !isDestroyed && !coldSplashAdHandled) {
                    tryColdAppOpenIfEligible()
                }
            }, 180L)
            return
        }
        maybeShowAppOpenAd(isWarmReturn = false)
    }

    private fun maybeShowAppOpenAd(isWarmReturn: Boolean) {
        if (isFinishing || isDestroyed || isFullScreenAdShowing || isAdFreeActive() || isPinLockedFromWeb || isWebUiBusyFromWeb) {
            Log.d(
                TAG_UNITY,
                "App-Open skipped (warm=$isWarmReturn, showing=$isFullScreenAdShowing, adFree=${isAdFreeActive()}, pinLocked=$isPinLockedFromWeb, uiBusy=$isWebUiBusyFromWeb)"
            )
            if (!isWarmReturn && (isPinLockedFromWeb || isWebUiBusyFromWeb || isAdFreeActive())) {
                coldSplashAdHandled = true
            }
            return
        }
        if (!isWarmReturn) {
            if (!webBootSettled || coldSplashAdHandled) return
            coldSplashAdHandled = true
        }

        val now = SystemClock.elapsedRealtime()
        if (isWarmReturn && lastInterstitialShownElapsedMs != 0L && now - lastInterstitialShownElapsedMs < INTERSTITIAL_COOLDOWN_MS) {
            Log.d(TAG_UNITY, "Warm App-Open skipped: cooldown active")
            return
        }

        if (unityInitialized && isUnityInterstitialLoaded) {
            showUnityInterstitial(source = if (isWarmReturn) "warm_app_open" else "cold_app_open")
        } else {
            Log.d(TAG_UNITY, "App-Open ad not ready yet (unityReady=$unityInitialized, loaded=$isUnityInterstitialLoaded)")
            preloadUnityInterstitialAd(showOnColdLoad = false)
        }
    }

    private fun showInterstitialIfReady() {
        if (isFinishing || isDestroyed || isFullScreenAdShowing || isAdFreeActive() || isPinLockedFromWeb || isWebUiBusyFromWeb) {
            Log.d(
                TAG_UNITY,
                "Interstitial skipped (showing=$isFullScreenAdShowing, adFree=${isAdFreeActive()}, pinLocked=$isPinLockedFromWeb, uiBusy=$isWebUiBusyFromWeb)"
            )
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - appStartElapsedMs < INTERSTITIAL_STARTUP_GRACE_MS) {
            Log.d(TAG_UNITY, "Interstitial skipped: startup grace active")
            return
        }
        if (lastInterstitialShownElapsedMs != 0L && now - lastInterstitialShownElapsedMs < INTERSTITIAL_COOLDOWN_MS) {
            Log.d(TAG_UNITY, "Interstitial skipped: cooldown active")
            return
        }

        if (unityInitialized && isUnityInterstitialLoaded) {
            showUnityInterstitial(source = "interstitial_trigger")
        } else {
            Log.d(TAG_UNITY, "Interstitial not ready when triggered (unityReady=$unityInitialized, loaded=$isUnityInterstitialLoaded)")
            unityInterstitialRetryCount = 0
            preloadUnityInterstitialAd(showOnColdLoad = false)
        }
    }

    private fun showUnityInterstitial(source: String) {
        if (!unityInitialized || !isUnityInterstitialLoaded || isFullScreenAdShowing || isFinishing || isDestroyed || isAdFreeActive() || isPinLockedFromWeb || isWebUiBusyFromWeb) {
            return
        }
        isUnityInterstitialLoaded = false
        isFullScreenAdShowing = true
        suppressNextWarmAppOpen = true
        try {
            Log.i(TAG_UNITY, "Showing Unity Interstitial ($unityInterstitialPlacement, source=$source)")
            UnityAds.show(this, unityInterstitialPlacement, UnityAdsShowOptions(), object : IUnityAdsShowListener {
                override fun onUnityAdsShowFailure(placementId: String?, error: UnityAds.UnityAdsShowError?, message: String?) {
                    runOnUiThread {
                        isFullScreenAdShowing = false
                        suppressNextWarmAppOpen = false
                        Log.w(TAG_UNITY, "Unity Interstitial show failure ($placementId): error=$error, msg=$message")
                        preloadUnityInterstitialAd(showOnColdLoad = false)
                    }
                }

                override fun onUnityAdsShowStart(placementId: String?) {
                    runOnUiThread {
                        lastInterstitialShownElapsedMs = SystemClock.elapsedRealtime()
                        Log.i(TAG_UNITY, "Unity Interstitial started ($placementId)")
                    }
                }

                override fun onUnityAdsShowClick(placementId: String?) {
                    Log.d(TAG_UNITY, "Unity Interstitial clicked ($placementId)")
                }

                override fun onUnityAdsShowComplete(placementId: String?, state: UnityAds.UnityAdsShowCompletionState?) {
                    runOnUiThread {
                        isFullScreenAdShowing = false
                        lastInterstitialShownElapsedMs = SystemClock.elapsedRealtime()
                        Log.i(TAG_UNITY, "Unity Interstitial complete ($placementId, state=$state)")
                        preloadUnityInterstitialAd(showOnColdLoad = false)
                    }
                }
            })
        } catch (e: Exception) {
            isFullScreenAdShowing = false
            suppressNextWarmAppOpen = false
            Log.e(TAG_UNITY, "Unity Interstitial show exception: ${e.message}", e)
            preloadUnityInterstitialAd(showOnColdLoad = false)
        }
    }

    private fun cancelRewardTimeout() {
        rewardTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        rewardTimeoutRunnable = null
    }

    private fun cancelRewardRetry() {
        rewardRetryRunnable?.let { mainHandler.removeCallbacks(it) }
        rewardRetryRunnable = null
    }

    private fun scheduleRewardedRetryIfEligible() {
        if (isFinishing || isDestroyed || isAdFreeActive() || !unityInitialized || !isNetworkAvailable()) return
        if (rewardRetryCount >= MAX_REWARDED_RETRIES) return
        rewardRetryCount += 1
        val delayMs = if (rewardRetryCount == 1) 10_000L else 25_000L
        cancelRewardRetry()
        val runnable = Runnable {
            rewardRetryRunnable = null
            if (!isFinishing && !isDestroyed && !isAdFreeActive() && unityInitialized && isNetworkAvailable()) {
                Log.i(TAG_REWARDED, "Retrying Unity Rewarded Video preload (attempt=$rewardRetryCount)")
                preloadUnityRewardedAd()
            }
        }
        rewardRetryRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun preloadUnityRewardedAd() {
        if (!unityInitialized) {
            Log.w(TAG_REWARDED, "preloadUnityRewardedAd skipped: Unity Ads not initialized yet")
            return
        }
        if (isUnityRewardedLoaded) {
            Log.d(TAG_REWARDED, "preloadUnityRewardedAd skipped: ad already loaded")
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (isUnityRewardedLoading) {
            if (now - unityRewardedLoadStartedMs < STUCK_LOAD_RESET_MS) {
                Log.d(TAG_REWARDED, "preloadUnityRewardedAd skipped: load already in progress")
                return
            }
            Log.w(TAG_REWARDED, "Resetting stalled Unity Rewarded load after ${now - unityRewardedLoadStartedMs}ms")
            isUnityRewardedLoading = false
        }

        cancelRewardRetry()
        try {
            isUnityRewardedLoading = true
            unityRewardedLoadStartedMs = now
            val loadStartMs = now
            Log.i(TAG_REWARDED, "Requesting Unity Rewarded Video ad (placement=$unityRewardedPlacement, pendingKey=$pendingRewardKey, retryCount=$rewardRetryCount)")
            UnityAds.load(unityRewardedPlacement, UnityAdsLoadOptions(), object : IUnityAdsLoadListener {
                override fun onUnityAdsAdLoaded(placementId: String?) {
                    runOnUiThread {
                        val elapsedMs = SystemClock.elapsedRealtime() - loadStartMs
                        isUnityRewardedLoading = false
                        isUnityRewardedLoaded = true
                        rewardRetryCount = 0
                        Log.i(TAG_REWARDED, "Unity Rewarded ad loaded in ${elapsedMs}ms (placement=$placementId, pendingKey=$pendingRewardKey)")
                        val waitingKey = pendingRewardKey
                        if (waitingKey != null) {
                            pendingRewardKey = null
                            cancelRewardTimeout()
                            displayLoadedUnityRewardedAd(waitingKey)
                        }
                    }
                }

                override fun onUnityAdsFailedToLoad(placementId: String?, error: UnityAds.UnityAdsLoadError?, message: String?) {
                    runOnUiThread {
                        val elapsedMs = SystemClock.elapsedRealtime() - loadStartMs
                        isUnityRewardedLoading = false
                        isUnityRewardedLoaded = false
                        Log.w(TAG_REWARDED, "Unity Rewarded failed in ${elapsedMs}ms (placement=$placementId, error=$error, msg=$message, pendingKey=$pendingRewardKey)")
                        val waitingKey = pendingRewardKey
                        if (waitingKey != null) {
                            pendingRewardKey = null
                            cancelRewardTimeout()
                            notifyRewardedResultToWeb(false, waitingKey, "no_fill")
                        }
                        scheduleRewardedRetryIfEligible()
                    }
                }
            })
        } catch (e: Exception) {
            isUnityRewardedLoading = false
            isUnityRewardedLoaded = false
            Log.e(TAG_REWARDED, "Exception loading Unity Rewarded Video ad: ${e.message}", e)
            val waitingKey = pendingRewardKey
            if (waitingKey != null) {
                pendingRewardKey = null
                cancelRewardTimeout()
                notifyRewardedResultToWeb(false, waitingKey, "error")
            }
        }
    }

    private fun showRewardedAdNow(rewardKey: String) {
        Log.i(
            TAG_REWARDED,
            "User requested Unity Rewarded Video (key=$rewardKey, unityReady=$unityInitialized, loaded=$isUnityRewardedLoaded, loading=$isUnityRewardedLoading, showing=$isFullScreenAdShowing, pinLocked=$isPinLockedFromWeb)"
        )
        if (!isNetworkAvailable()) {
            Log.w(TAG_REWARDED, "Cannot show Rewarded Video while offline")
            notifyRewardedResultToWeb(false, rewardKey, "offline")
            return
        }
        if (!unityInitialized) {
            Log.w(TAG_REWARDED, "Cannot show Rewarded Video: Unity Ads SDK not initialized yet")
            initUnityAds()
            notifyRewardedResultToWeb(false, rewardKey, "not_ready")
            return
        }
        if (isFinishing || isDestroyed || isPinLockedFromWeb || isFullScreenAdShowing) {
            Log.w(TAG_REWARDED, "Cannot show Rewarded Video: pinLocked=$isPinLockedFromWeb, showing=$isFullScreenAdShowing, finishing=$isFinishing")
            notifyRewardedResultToWeb(false, rewardKey, "unavailable")
            return
        }

        cancelRewardTimeout()
        cancelRewardRetry()

        if (isUnityRewardedLoaded) {
            pendingRewardKey = null
            displayLoadedUnityRewardedAd(rewardKey)
            return
        }

        pendingRewardKey = rewardKey
        rewardRetryCount = 0
        preloadUnityRewardedAd()

        val timeoutTask = Runnable {
            rewardTimeoutRunnable = null
            val stillWaiting = pendingRewardKey
            if (stillWaiting == rewardKey && !isUnityRewardedLoaded) {
                pendingRewardKey = null
                Log.w(
                    TAG_REWARDED,
                    "Unity Rewarded ad wait timed out after ${REWARDED_LOAD_TIMEOUT_MS}ms (loading=$isUnityRewardedLoading)"
                )
                notifyRewardedResultToWeb(false, rewardKey, "timeout")
            }
        }
        rewardTimeoutRunnable = timeoutTask
        mainHandler.postDelayed(timeoutTask, REWARDED_LOAD_TIMEOUT_MS)
    }

    private fun displayLoadedUnityRewardedAd(rewardKey: String) {
        cancelRewardTimeout()
        if (!unityInitialized || !isUnityRewardedLoaded || isFullScreenAdShowing || isFinishing || isDestroyed || isPinLockedFromWeb) {
            Log.w(TAG_REWARDED, "displayLoadedUnityRewardedAd aborted: unityReady=$unityInitialized, loaded=$isUnityRewardedLoaded, showing=$isFullScreenAdShowing, pinLocked=$isPinLockedFromWeb")
            isUnityRewardedLoaded = false
            notifyRewardedResultToWeb(false, rewardKey, "unavailable")
            preloadUnityRewardedAd()
            return
        }

        isUnityRewardedLoaded = false
        isFullScreenAdShowing = true
        suppressNextWarmAppOpen = true
        var resultDispatched = false
        try {
            Log.i(TAG_REWARDED, "Calling UnityAds.show for Rewarded Video (placement=$unityRewardedPlacement, key=$rewardKey)")
            UnityAds.show(this, unityRewardedPlacement, UnityAdsShowOptions(), object : IUnityAdsShowListener {
                override fun onUnityAdsShowFailure(placementId: String?, error: UnityAds.UnityAdsShowError?, message: String?) {
                    runOnUiThread {
                        isFullScreenAdShowing = false
                        suppressNextWarmAppOpen = false
                        Log.w(TAG_REWARDED, "Unity Rewarded show failure ($placementId): error=$error, msg=$message")
                        if (!resultDispatched) {
                            resultDispatched = true
                            notifyRewardedResultToWeb(false, rewardKey, "unavailable")
                        }
                        preloadUnityRewardedAd()
                    }
                }

                override fun onUnityAdsShowStart(placementId: String?) {
                    runOnUiThread {
                        lastInterstitialShownElapsedMs = SystemClock.elapsedRealtime()
                        Log.i(TAG_REWARDED, "Unity Rewarded started ($placementId)")
                    }
                }

                override fun onUnityAdsShowClick(placementId: String?) {
                    Log.d(TAG_REWARDED, "Unity Rewarded clicked ($placementId)")
                }

                override fun onUnityAdsShowComplete(placementId: String?, state: UnityAds.UnityAdsShowCompletionState?) {
                    runOnUiThread {
                        isFullScreenAdShowing = false
                        lastInterstitialShownElapsedMs = SystemClock.elapsedRealtime()
                        val earned = (state == UnityAds.UnityAdsShowCompletionState.COMPLETED)
                        Log.i(TAG_REWARDED, "Unity Rewarded completed ($placementId): state=$state, earned=$earned")
                        if (!resultDispatched) {
                            resultDispatched = true
                            notifyRewardedResultToWeb(
                                earned,
                                rewardKey,
                                if (earned) "completed" else "cancelled"
                            )
                        }
                        preloadUnityRewardedAd()
                    }
                }
            })
        } catch (e: Exception) {
            isFullScreenAdShowing = false
            suppressNextWarmAppOpen = false
            Log.e(TAG_REWARDED, "Exception displaying Unity Rewarded Video ad: ${e.message}", e)
            if (!resultDispatched) {
                resultDispatched = true
                notifyRewardedResultToWeb(false, rewardKey, "error")
            }
            preloadUnityRewardedAd()
        }
    }

    private fun notifyMrecReadyToWeb(ready: Boolean) {
        runOnUiThread {
            webView.evaluateJavascript(
                "if(typeof window.onAndroidMrecReady==='function'){window.onAndroidMrecReady(${if (ready) "true" else "false"});}",
                null
            )
        }
    }

    private fun notifyRewardedResultToWeb(rewarded: Boolean, rewardKey: String, reason: String) {
        val keyJson = JSONObject.quote(rewardKey)
        val reasonJson = JSONObject.quote(reason)
        runOnUiThread {
            webView.evaluateJavascript(
                "if(typeof window.onAndroidRewardedAdResult==='function'){window.onAndroidRewardedAdResult(${if (rewarded) "true" else "false"},$keyJson,$reasonJson);}",
                null
            )
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.deleteNotificationChannel(AsbilyFirebaseMessagingService.LEGACY_CHANNEL_ID)

            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val audioAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val channel = NotificationChannel(
                NOTIF_CHANNEL_ID,
                NOTIF_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Asbily Expense Tracker announcements, updates & reminders"
                setSound(soundUri, audioAttrs)
                enableLights(true)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 180L, 90L, 180L)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun openExternalUri(uri: Uri) {
        try {
            suppressNextWarmAppOpen = true
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (_: Exception) {
            suppressNextWarmAppOpen = false
        }
    }

    private fun notifyDocumentSaved(success: Boolean, message: String) {
        val msgJson = JSONObject.quote(message)
        runOnUiThread {
            webView.evaluateJavascript(
                "if(typeof window.onAndroidDocumentSaved==='function'){window.onAndroidDocumentSaved(${if (success) "true" else "false"},$msgJson);}",
                null
            )
        }
    }

    private fun notifyDocumentOpened(content: String?, isBase64: Boolean) {
        val contentArg = if (content == null) "null" else JSONObject.quote(content)
        runOnUiThread {
            webView.evaluateJavascript(
                "if(typeof window.onAndroidDocumentOpened==='function'){window.onAndroidDocumentOpened($contentArg,${if (isBase64) "true" else "false"});}",
                null
            )
        }
    }

    private fun launchCreateDocument(filename: String, mimeType: String, bytes: ByteArray) {
        pendingSaveFilename = filename.ifBlank { "asbily-export" }
        pendingSaveMimeType = mimeType.ifBlank { "application/octet-stream" }
        pendingSaveBytes = bytes

        runOnUiThread {
            try {
                suppressNextWarmAppOpen = true
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = pendingSaveMimeType
                    putExtra(Intent.EXTRA_TITLE, pendingSaveFilename)
                }
                createDocumentLauncher.launch(intent)
            } catch (e: Exception) {
                suppressNextWarmAppOpen = false
                pendingSaveBytes = null
                notifyDocumentSaved(false, e.message ?: "Unable to open file picker.")
            }
        }
    }

    inner class AndroidBridge {

        @SuppressLint("MissingPermission")
        @JavascriptInterface
        fun showNotification(title: String?, body: String?, view: String?, action: String?) {
            val safeTitle = title?.takeIf { it.isNotBlank() } ?: "Asbily Expense Tracker"
            val safeBody = body ?: ""
            val safeView = view?.trim().orEmpty()
            val safeAction = action?.trim().orEmpty()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }

            val notifId = notifIdSeq.incrementAndGet().let { if (it > 0) it else 101 }
            val tapIntent = Intent(this@MainActivity, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                if (safeView.isNotBlank()) putExtra(AsbilyFirebaseMessagingService.EXTRA_NOTIF_VIEW, safeView)
                if (safeAction.isNotBlank()) putExtra(AsbilyFirebaseMessagingService.EXTRA_NOTIF_ACTION, safeAction)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val pendingIntent = PendingIntent.getActivity(this@MainActivity, notifId, tapIntent, flags)
            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

            val notification = NotificationCompat.Builder(this@MainActivity, NOTIF_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notif_asbily)
                .setContentTitle(safeTitle)
                .setContentText(safeBody)
                .setStyle(NotificationCompat.BigTextStyle().bigText(safeBody))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setSound(soundUri)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            NotificationManagerCompat.from(this@MainActivity).notify(notifId, notification)
        }

        @JavascriptInterface
        fun getFcmToken(): String {
            return getSharedPreferences(AsbilyFirebaseMessagingService.PREFS_NAME, Context.MODE_PRIVATE)
                .getString(AsbilyFirebaseMessagingService.KEY_FCM_TOKEN, "") ?: ""
        }

        @JavascriptInterface
        fun exitApp() {
            runOnUiThread { finish() }
        }

        @JavascriptInterface
        fun shareApp(title: String?, text: String?, url: String?) {
            val shareTitle = title?.takeIf { it.isNotBlank() } ?: "Asbily Expense Tracker"
            val parts = listOfNotNull(
                text?.takeIf { it.isNotBlank() },
                url?.takeIf { it.isNotBlank() }
            ).joinToString("\n")
            val body = parts.ifBlank { shareTitle }
            runOnUiThread {
                suppressNextWarmAppOpen = true
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, shareTitle)
                    putExtra(Intent.EXTRA_TEXT, body)
                }
                startActivity(Intent.createChooser(intent, shareTitle))
            }
        }

        @JavascriptInterface
        fun shareText(fullText: String?) {
            val body = fullText?.takeIf { it.isNotBlank() } ?: return
            runOnUiThread {
                suppressNextWarmAppOpen = true
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, body)
                }
                startActivity(Intent.createChooser(intent, "Share Asbily Expense Tracker"))
            }
        }

        @JavascriptInterface
        fun createDocument(filename: String?, mimeType: String?, content: String?) {
            val bytes = (content ?: "").toByteArray(StandardCharsets.UTF_8)
            launchCreateDocument(
                filename ?: "asbily-export.txt",
                mimeType ?: "text/plain",
                bytes
            )
        }

        @JavascriptInterface
        fun saveFile(filename: String?, mimeType: String?, content: String?) {
            createDocument(filename, mimeType, content)
        }

        @JavascriptInterface
        fun createDocumentBase64(filename: String?, mimeType: String?, base64Content: String?) {
            val cleaned = (base64Content ?: "").trim()
            val bytes = try {
                Base64.decode(cleaned, Base64.DEFAULT)
            } catch (_: Exception) {
                ByteArray(0)
            }
            launchCreateDocument(
                filename ?: "asbily-export.bin",
                mimeType ?: "application/octet-stream",
                bytes
            )
        }

        @JavascriptInterface
        fun openDocument(mimeType: String?) {
            val type = mimeType?.takeIf { it.isNotBlank() } ?: "*/*"
            runOnUiThread {
                try {
                    suppressNextWarmAppOpen = true
                    openDocumentLauncher.launch(arrayOf(type, "*/*"))
                } catch (_: Exception) {
                    suppressNextWarmAppOpen = false
                    notifyDocumentOpened(null, false)
                }
            }
        }

        @JavascriptInterface
        fun openBackup() {
            openDocument("application/json")
        }

        @Suppress("UNUSED_PARAMETER")
        @JavascriptInterface
        fun maybeShowInterstitial(trigger: String?) {
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    showInterstitialIfReady()
                }
            }
        }

        @JavascriptInterface
        fun onWebAppReady() {
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                webBootSettled = true
                dismissSplashOverlay(immediate = false)
                dispatchPendingNotificationTarget()
            }
        }

        @JavascriptInterface
        fun setAdTheme(isDark: Boolean) {
            runOnUiThread {
                isAdDarkTheme = isDark
                getSharedPreferences(PREFS_ADS, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_AD_DARK, isDark)
                    .apply()
                val bgColor = Color.parseColor(if (isDark) "#0F1115" else "#F8F9FB")
                val cardColor = Color.parseColor(if (isDark) "#161920" else "#FFFFFF")
                val labelColor = Color.parseColor(if (isDark) "#9CA3AF" else "#6B7280")
                val dividerColor = Color.parseColor(if (isDark) "#22262E" else "#E5E7EB")
                rootContainer.setBackgroundColor(bgColor)
                contentColumn.setBackgroundColor(bgColor)
                webView.setBackgroundColor(bgColor)
                adBannerContainer.setBackgroundColor(bgColor)
                adBannerDivider.setBackgroundColor(dividerColor)
                mrecCardContainer.setBackgroundColor(cardColor)
                mrecLabelView.setTextColor(labelColor)
                if (!splashDismissed) {
                    splashOverlay.setBackgroundColor(bgColor)
                    splashTitleView?.setTextColor(Color.parseColor(if (isDark) "#F1F3F7" else "#111315"))
                    splashSubtitleView?.setTextColor(labelColor)
                    splashSpinner?.indeterminateTintList = ColorStateList.valueOf(
                        Color.parseColor(if (isDark) "#E5E7EB" else "#111315")
                    )
                }
            }
        }

        @JavascriptInterface
        fun setPinLockState(locked: Boolean) {
            runOnUiThread {
                isPinLockedFromWeb = locked
                webBootSettled = true
                if (locked) {
                    mrecClipContainer.visibility = View.GONE
                }
            }
        }

        @JavascriptInterface
        fun setUiBusyState(busy: Boolean) {
            runOnUiThread {
                isWebUiBusyFromWeb = busy
                webBootSettled = true
                if (busy) {
                    mrecClipContainer.visibility = View.GONE
                }
            }
        }

        @JavascriptInterface
        fun setAdFreeUntil(epochMs: Long) {
            runOnUiThread {
                adFreeUntilEpochMs = epochMs
                getSharedPreferences(PREFS_ADS, Context.MODE_PRIVATE)
                    .edit()
                    .putLong(KEY_AD_FREE_UNTIL, epochMs)
                    .apply()
                applyAdFreeVisibility()
            }
        }

        @JavascriptInterface
        fun setHtmlBannerActive(active: Boolean) {
            runOnUiThread {
                htmlBannerSettled = true
                htmlBannerActive = active
                updateBannerContainerVisibility()
            }
        }

        @JavascriptInterface
        fun isMrecReady(): Boolean {
            return isMrecLoaded && !isAdFreeActive()
        }

        @JavascriptInterface
        fun syncMrecSlot(visible: Boolean, slotTopCss: Float, headerBottomCss: Float, navTopCss: Float, dpr: Float) {
            runOnUiThread {
                if (!visible || !isMrecLoaded || isAdFreeActive() || isPinLockedFromWeb) {
                    mrecClipContainer.visibility = View.GONE
                    return@runOnUiThread
                }
                val scale = if (dpr > 0f) dpr else resources.displayMetrics.density
                val areaH = webViewArea.height
                if (areaH <= 0) {
                    mrecClipContainer.visibility = View.GONE
                    return@runOnUiThread
                }
                val topPx = (headerBottomCss * scale).toInt().coerceIn(0, areaH)
                val navTopPx = (navTopCss * scale).toInt().coerceIn(topPx, areaH)
                val bottomMarginPx = (areaH - navTopPx).coerceAtLeast(0)
                if (navTopPx - topPx < dp(40)) {
                    mrecClipContainer.visibility = View.GONE
                    return@runOnUiThread
                }
                val cardH = if (mrecCardContainer.height > 0) mrecCardContainer.height else dp(286)
                val slotTopPx = (slotTopCss * scale).toInt()
                if (slotTopPx + cardH <= topPx || slotTopPx >= navTopPx) {
                    mrecClipContainer.visibility = View.GONE
                    return@runOnUiThread
                }
                val lp = mrecClipContainer.layoutParams as FrameLayout.LayoutParams
                if (lp.topMargin != topPx || lp.bottomMargin != bottomMarginPx) {
                    lp.topMargin = topPx
                    lp.bottomMargin = bottomMarginPx
                    mrecClipContainer.layoutParams = lp
                }
                mrecCardContainer.translationY = (slotTopPx - topPx).toFloat()
                if (mrecClipContainer.visibility != View.VISIBLE) {
                    mrecClipContainer.visibility = View.VISIBLE
                }
            }
        }

        @JavascriptInterface
        fun openExternalUrl(url: String?) {
            val raw = url?.trim() ?: return
            val parsed = try {
                Uri.parse(raw)
            } catch (_: Exception) {
                null
            } ?: return
            val scheme = parsed.scheme?.lowercase() ?: ""
            if (scheme != "http" && scheme != "https" && scheme != "mailto") return
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    openExternalUri(parsed)
                }
            }
        }

        @JavascriptInterface
        fun showRewardedAd(rewardKey: String?) {
            val safeKey = rewardKey?.takeIf { it.isNotBlank() } ?: "adfree_24h"
            runOnUiThread {
                showRewardedAdNow(safeKey)
            }
        }
    }
}
