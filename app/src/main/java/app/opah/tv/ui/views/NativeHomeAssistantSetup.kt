package app.opah.tv.ui.views

import android.Manifest
import android.annotation.SuppressLint
import android.app.Dialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.http.SslError
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.text.InputFilter
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebStorage
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.isVisible
import app.opah.tv.BuildConfig
import app.opah.tv.OpahApplication
import app.opah.tv.homeassistant.HomeAssistantConnectionPhase
import app.opah.tv.homeassistant.HomeAssistantConnection
import app.opah.tv.homeassistant.HomeAssistantSession
import app.opah.tv.homeassistant.HomeAssistantDevice
import app.opah.tv.homeassistant.HomeAssistantException
import app.opah.tv.homeassistant.HomeAssistantSignIn
import app.opah.tv.homeassistant.homeAssistantBaseUrl
import app.opah.tv.homeassistant.safeNotificationText
import app.opah.tv.homeassistant.android.HomeAssistantForegroundService
import app.opah.tv.notifications.android.TvAlertOverlayPermission
import app.opah.tv.notifications.android.TvAlertOverlaySettingsStore
import app.opah.tv.notifications.android.AndroidNotificationChannels
import app.opah.tv.notifications.android.OpahNotificationSettings
import app.opah.tv.R
import java.io.ByteArrayInputStream
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

// The platform can detect missing providers on API 26+. Older TVs use the
// guarded WebView constructor below, without adding an AndroidX WebKit dependency.
@SuppressLint("WebViewApiAvailability")
private fun homeAssistantSignInAvailable(): Boolean =
    Build.VERSION.SDK_INT < 26 || WebView.getCurrentWebViewPackage() != null

/** A connection form shared by the Connections page and the local presentation checks. */
@SuppressLint("SetTextI18n")
internal class NativeHomeAssistantSetup(
    private val activity: ComponentActivity,
    private val dialog: Dialog? = null,
    private val connection: HomeAssistantConnection = (activity.application as OpahApplication).container.homeAssistantConnection,
    private val readSavedSession: () -> HomeAssistantSession? = { (activity.application as OpahApplication).container.homeAssistantSecretStore.read() },
    private val canManage: () -> Boolean = { true },
    private val confirmDisconnect: ((() -> Unit) -> Unit) = { it() },
    private val signInAvailable: Boolean = homeAssistantSignInAvailable(),
    private val changePopupDuration: ((() -> Unit) -> Unit)? = null,
    private val canEnableActions: () -> Boolean = {
        (activity.application as? OpahApplication)?.container?.homeAssistantRichPolicy()?.actionsProtected == true
    },
    private val setupOnly: Boolean = false,
    private val closeWhenDetached: Boolean = true,
    private val manageNotificationPause: (() -> Unit)? = null,
) {
    private var embedded = false
    private var built = false
    private var enableAfterPermission = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val root = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(activity.dp(22), activity.dp(16), activity.dp(22), activity.dp(16))
        background = activity.nativeGlassPanelBackground(strong = true)
    }
    private val form = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val formScroll = object : ScrollView(activity) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val maximum = (activity.resources.displayMetrics.heightPixels - activity.dp(150)).coerceAtLeast(activity.dp(120))
            super.onMeasure(widthMeasureSpec, if (embedded) heightMeasureSpec else
                MeasureSpec.makeMeasureSpec(maximum, MeasureSpec.AT_MOST))
        }
    }.apply { isFillViewport = false; addView(form) }
    private val address = field("Server address", "https://homeassistant.example", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
    private val deviceName = field("TV name", "Opah ${Build.MODEL}".take(64), InputType.TYPE_CLASS_TEXT)
    private val status = label(activity.getString(R.string.ha_setup_connect_intro), 14f)
    private val signIn = button(activity.getString(R.string.ha_setup_sign_in)) { beginSignIn() }
    private val enabled = button(activity.getString(R.string.ha_setup_receive_notifications)) { enableOrDisable() }
    private val details = button(activity.getString(R.string.ha_setup_details_off)) {
        if (!allowed()) return@button
        scope.launch {
            try { connection.setShowDetails(!connection.showDetails()); render() }
            catch (_: Exception) { status.text = activity.getString(R.string.ha_setup_could_not_save) }
        }
    }
    private val disconnect = button(activity.getString(R.string.ha_setup_disconnect)) {
        if (!allowed()) return@button
        confirmDisconnect {
            if (allowed()) scope.launch {
                try { connection.disconnect(); HomeAssistantForegroundService.stop(activity); render() }
                catch (_: Exception) { status.text = activity.getString(R.string.ha_setup_could_not_disconnect) }
            }
        }
    }
    private val pictures = button(activity.getString(R.string.ha_setup_pictures_off)) {
        if (!allowed()) return@button
        scope.launch {
            try { connection.setRichNotifications(images = !connection.showImages()); render() }
            catch (_: Exception) { status.text = activity.getString(R.string.ha_setup_could_not_save) }
        }
    }
    private val actions = button(activity.getString(R.string.ha_setup_actions_off)) {
        if (!allowed()) return@button
        fun save(value: Boolean) { scope.launch {
            if (!allowed() || value && !canEnableActions()) return@launch
            try { connection.setRichNotifications(actions = value); render() }
            catch (_: Exception) { status.text = activity.getString(R.string.ha_setup_could_not_save) }
        } }
        if (connection.allowActions()) save(false)
        else if (!canEnableActions()) status.text = activity.getString(R.string.ha_setup_pin_required)
        else android.app.AlertDialog.Builder(activity).setTitle(activity.getString(R.string.ha_setup_allow_buttons_title))
            .setMessage(activity.getString(R.string.ha_setup_allow_buttons_message))
            .setNegativeButton(activity.getString(R.string.ha_setup_keep_off), null).setPositiveButton(activity.getString(R.string.ha_setup_allow_buttons)) { _, _ -> save(true) }.show()
    }
    private val popups = button(activity.getString(R.string.ha_setup_allow_popups)) {
        if (!allowed()) return@button
        runCatching { activity.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${activity.packageName}".toUri())) }
            .onFailure { status.text = activity.getString(R.string.ha_setup_open_android_settings) }
    }
    private val notificationPermission = button(activity.getString(R.string.ha_setup_allow_notifications)) {
        if (!allowed()) return@button
        requestNotifications(enableAfter = false)
    }
    private val popupDuration = button(activity.getString(R.string.ha_setup_popup_duration)) {
        if (allowed()) changePopupDuration?.invoke { if (!closed) render() }
    }
    private val insecureNotice = label(activity.getString(R.string.ha_setup_insecure_notice), 13f).apply { visibility = View.GONE }
    private val continueInsecure = button(activity.getString(R.string.ha_setup_continue_private)) { beginSignIn(allowHttp = true) }.apply { visibility = View.GONE }
    private val cancelInsecure = button(activity.getString(R.string.ha_action_cancel)) { showInsecureConfirmation(false); signIn.requestFocus() }.apply { visibility = View.GONE }
    private var browser: WebView? = null
    private var signInJob: kotlinx.coroutines.Job? = null
    private var attempt: HomeAssistantSignIn? = null
    private var callbackTaken = false
    private var closed = false
    private val lifecycleObserver = LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_STOP) {
            if (dialog != null) dialog.dismiss() else if (browser != null) endLogin(activity.getString(R.string.ha_setup_sign_in_cancelled))
        } else if (event == Lifecycle.Event.ON_START && !closed) {
            connection.loadState()
            render()
        }
    }
    private val permission = activity.activityResultRegistry.register("opah-ha-${UUID.randomUUID()}", ActivityResultContracts.RequestPermission()) { granted ->
        if (allowed()) {
            val enable = enableAfterPermission
            enableAfterPermission = false
            if (granted && enable && !connection.enabled()) enableOrDisable()
            else if (granted) render()
            else status.text = activity.getString(R.string.ha_setup_allow_notifications_android)
        }
    }

    fun show() {
        check(dialog != null)
        initialize(embedded = false)
        dialog.setContentView(root)
        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && browser != null) {
                if (event.action == KeyEvent.ACTION_UP) endLogin(activity.getString(R.string.ha_setup_sign_in_cancelled))
                true
            } else false
        }
        dialog.show()
        resize(login = false)
    }

    val view: View get() = root

    fun createContent(): View {
        initialize(embedded = true)
        return root
    }

    private fun initialize(embedded: Boolean) {
        check(!built)
        built = true
        this.embedded = embedded
        if (embedded) {
            root.setBackgroundColor(Color.TRANSPARENT)
            root.setPadding(activity.dp(2), 0, activity.dp(2), activity.dp(2))
            // Build 31: lets the settings surface recognise this form so
            // Left/Back inside it can return focus to the Home Assistant
            // category row instead of going to Frigate.
            root.tag = "ha:setup"
        }
        connection.loadState()
        val saved = runCatching { readSavedSession() }.getOrNull()
        if (saved != null) { address.setText(saved.server); deviceName.setText(saved.deviceName) }
        else deviceName.setText("Opah ${Build.MODEL}".take(64))
        if (!embedded) root.addView(label("Home Assistant", 22f))
        root.addView(formScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            if (embedded) 0 else ViewGroup.LayoutParams.WRAP_CONTENT, if (embedded) 1f else 0f))
        form.addView(label(activity.getString(R.string.ha_setup_server_address), 13f)); form.addView(address)
        form.addView(label(activity.getString(R.string.ha_setup_tv_name), 13f)); form.addView(deviceName)
        form.addView(status)
        form.addView(signIn); form.addView(insecureNotice); form.addView(continueInsecure); form.addView(cancelInsecure)
        form.addView(enabled); form.addView(details); form.addView(pictures); form.addView(actions)
        if (!setupOnly) form.addView(label(activity.getString(R.string.ha_setup_pictures_hint), 12f))
        form.addView(notificationPermission); form.addView(popups); form.addView(popupDuration); form.addView(disconnect)
        if (!setupOnly && manageNotificationPause != null) form.addView(button(activity.getString(R.string.ha_setup_pause_all)) { manageNotificationPause.invoke() })
        if (!setupOnly) form.addView(label(activity.getString(R.string.ha_setup_messages_hint), 12f))
        if (!embedded) root.addView(button(activity.getString(R.string.ha_setup_done)) { dialog?.dismiss() })
        if (embedded) applyEmbeddedGlassTextColors(form)
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                if (closeWhenDetached) close()
            }
        })
        activity.lifecycle.addObserver(lifecycleObserver)
        resize(login = false)
        scope.launch { connection.state.collect { if (browser == null) render() } }
        render()
        // Build 31: only auto-focus a field when this form is a standalone
        // dialog opened for entry. Embedded in the Connections page, the
        // form used to steal focus into the Server address box the moment
        // the Home Assistant category was shown (Down from Frigate landed
        // in the edit box, and the category row could not be reached) —
        // so embedded, leave focus on the category row; Right into the
        // form focuses its first field explicitly instead.
        if (!embedded) {
            if (saved == null) address.requestFocus() else enabled.requestFocus()
        }
    }

    fun close() {
        if (closed) return
        closed = true
        disposeBrowser()
        permission.unregister()
        activity.lifecycle.removeObserver(lifecycleObserver)
        scope.cancel()
    }

    fun handleBack(): Boolean {
        if (browser == null) return false
        endLogin(activity.getString(R.string.ha_setup_sign_in_cancelled))
        return true
    }

    private fun allowed() = !closed && canManage()

    /**
     * Build 31: embedded in the Connections page the form sits on the
     * translucent liquid-glass detail panel, where dark palette text reads
     * as black labels (e.g. 服务器地址) — so embedded text uses the glass
     * tokens instead. The standalone dialog keeps palette text for its
     * opaque panel. This runs here, not in the label()/field()/button()
     * helpers, which run at construction before `embedded` is known.
     */
    private fun applyEmbeddedGlassTextColors(view: View) {
        when (view) {
            is EditText -> {
                // Build 33: do NOT use the glass tokens here. The field
                // background (nativeFlatFieldBackground) is palette-derived
                // — opaque white in Light mode — so near-white glass text
                // on it is invisible (light grey text on a white field,
                // the build-32 report). Palette text is derived from the
                // same palette as the field fill, so it reads on the field
                // in both modes: dark on the white Light field, near-white
                // on the dark Dark field. Labels (plain TextViews below)
                // sit directly on the translucent detail panel, where the
                // glass tokens are the right colours.
                view.setTextColor(NativeTheme.palette.text)
                view.setHintTextColor(NativeTheme.palette.secondaryText)
            }
            is Button -> view.setTextColor(nativeFocusAwareTextColors(NativeTheme.palette.glassText))
            is TextView -> view.setTextColor(NativeTheme.palette.glassText)
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) applyEmbeddedGlassTextColors(view.getChildAt(index))
        }
    }
    val signingIn: Boolean get() = browser != null || !connection.hasSession() && connection.state.value.phase == HomeAssistantConnectionPhase.CONNECTING
    fun leaveSetupStep() {
        signInJob?.cancel(); signInJob = null
        if (browser != null) endLogin(activity.getString(R.string.ha_setup_sign_in_cancelled))
    }

    private fun render() {
        if (closed) return
        val state = connection.state.value
        val configured = connection.hasSession()
        address.isEnabled = !configured
        deviceName.isEnabled = !configured
        signIn.visibility = if (configured || !signInAvailable || insecureNotice.isVisible) View.GONE else View.VISIBLE
        enabled.visibility = if (configured) View.VISIBLE else View.GONE
        details.visibility = enabled.visibility
        pictures.visibility = enabled.visibility
        actions.visibility = enabled.visibility
        disconnect.visibility = if (configured || state.phase == HomeAssistantConnectionPhase.ERROR) View.VISIBLE else View.GONE
        popups.visibility = if (TvAlertOverlayPermission.isGranted(activity)) View.GONE else View.VISIBLE
        notificationPermission.visibility = if (configured && !notificationsAllowed()) View.VISIBLE else View.GONE
        popupDuration.visibility = if (configured && changePopupDuration != null) View.VISIBLE else View.GONE
        val seconds = TvAlertOverlaySettingsStore(activity).load().displayDurationSeconds
        popupDuration.text = if (seconds == 0) activity.getString(R.string.ha_setup_popups_off) else activity.getString(R.string.ha_setup_popup_duration_seconds, seconds)
        val busy = !configured && state.phase == HomeAssistantConnectionPhase.CONNECTING
        signIn.isEnabled = !busy && allowed()
        enabled.isEnabled = !busy && allowed()
        details.isEnabled = !busy && allowed()
        pictures.isEnabled = !busy && allowed()
        actions.isEnabled = !busy && allowed()
        disconnect.isEnabled = !busy && allowed()
        popups.isEnabled = !busy && allowed()
        popupDuration.isEnabled = !busy && allowed()
        notificationPermission.isEnabled = !busy && allowed()
        if (setupOnly) listOf(enabled, details, pictures, actions, disconnect, popups, popupDuration, notificationPermission).forEach { it.visibility = View.GONE }
        enabled.text = if (state.enabled) activity.getString(R.string.ha_setup_receive_on) else activity.getString(R.string.ha_setup_receive_off)
        details.text = if (connection.showDetails()) activity.getString(R.string.ha_setup_details_on) else activity.getString(R.string.ha_setup_details_off)
        pictures.text = if (connection.showImages()) activity.getString(R.string.ha_setup_pictures_on) else activity.getString(R.string.ha_setup_pictures_off)
        actions.text = if (connection.allowActions()) activity.getString(R.string.ha_setup_actions_on) else activity.getString(R.string.ha_setup_actions_off)
        status.text = if (!configured && !signInAvailable) activity.getString(R.string.ha_setup_sign_in_unavailable)
        else state.message ?: when (state.phase) {
            HomeAssistantConnectionPhase.DISCONNECTED -> activity.getString(R.string.ha_setup_connect_intro)
            HomeAssistantConnectionPhase.READY -> if (state.enabled) activity.getString(R.string.ha_setup_starting) else if (setupOnly) activity.getString(R.string.ha_setup_signed_in_continue) else activity.getString(R.string.ha_setup_signed_in_turn_on)
            HomeAssistantConnectionPhase.CONNECTING -> activity.getString(R.string.ha_setup_connecting)
            HomeAssistantConnectionPhase.CONNECTED -> activity.getString(R.string.ha_setup_connected)
            HomeAssistantConnectionPhase.RETRYING -> activity.getString(R.string.ha_setup_reconnecting)
            HomeAssistantConnectionPhase.SIGN_IN_REQUIRED -> if (setupOnly) activity.getString(R.string.ha_setup_reconnect_in_connections) else activity.getString(R.string.ha_setup_disconnect_sign_in_again)
            HomeAssistantConnectionPhase.ERROR -> activity.getString(R.string.ha_setup_needs_attention)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun beginSignIn(allowHttp: Boolean = false) {
        if (!allowed() || !signInAvailable) return
        val pending = try {
            val name = deviceName.text.toString().safeNotificationText(64).replace('\n', ' ').takeIf(String::isNotBlank)
                ?: run { status.text = activity.getString(R.string.ha_setup_enter_tv_name); return }
            val server = homeAssistantBaseUrl(address.text.toString())
            if (server.scheme == "http" && !allowHttp) {
                showInsecureConfirmation(true)
                continueInsecure.requestFocus()
                return
            }
            HomeAssistantSignIn(server, name, SystemClock.elapsedRealtime())
        } catch (error: HomeAssistantException) { status.text = error.problem.explanation; return }
        showInsecureConfirmation(false)
        attempt = pending
        callbackTaken = false
        formScroll.visibility = View.GONE
        status.text = activity.getString(R.string.ha_setup_sign_in_page)
        val web = try { WebView(activity).apply {
            // Build 31: lets the settings surface tell the sign-in browser
            // apart from the form, so Back while signing in still reaches
            // the controller (end sign-in) instead of returning to the
            // category row.
            tag = "ha:browser"
            setBackgroundColor(Color.WHITE)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.setGeolocationEnabled(false)
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val url = request.url.toString()
                    if (pending.isCallback(url)) {
                        if (request.isForMainFrame) finishSignIn(pending, url)
                        return true
                    }
                    if (!pending.allowsLoginNavigation(url)) {
                        if (request.isForMainFrame) endLogin(activity.getString(R.string.ha_setup_sign_in_method_unavailable))
                        return true
                    }
                    return false
                }
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    val url = request.url.toString()
                    if (!pending.isCallback(url)) return null
                    if (request.isForMainFrame) view.post { finishSignIn(pending, url) }
                    return WebResourceResponse("text/plain", "utf-8", 204, "No Content", emptyMap(), ByteArrayInputStream(byteArrayOf()))
                }
                override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                    handler.cancel()
                    if (browser === view) endLogin(activity.getString(R.string.ha_setup_check_certificate))
                }
                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame && browser === view) endLogin(activity.getString(R.string.ha_setup_sign_in_page_failed))
                }
            }
        } } catch (_: RuntimeException) {
            endLogin(activity.getString(R.string.ha_setup_sign_in_open_failed))
            return
        }
        browser = web
        root.addView(web, root.childCount - 1, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        resize(login = true)
        web.loadUrl(pending.authorizeUrl.toString())
        web.requestFocus()
    }

    private fun finishSignIn(pending: HomeAssistantSignIn, url: String) {
        if (!allowed() || callbackTaken || attempt !== pending) return
        callbackTaken = true
        val code = try { pending.takeCode(url, SystemClock.elapsedRealtime()) }
        catch (error: HomeAssistantException) { endLogin(error.problem.explanation); return }
        disposeBrowser()
        formScroll.visibility = View.VISIBLE
        resize(login = false)
        signInJob = scope.launch {
            try {
                connection.connect(pending, code, HomeAssistantDevice(Build.MANUFACTURER, Build.MODEL, Build.VERSION.RELEASE, BuildConfig.VERSION_NAME), canManage)
                render()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { status.text = activity.getString(R.string.ha_setup_finish_failed) }
        }
    }

    private fun endLogin(message: String) {
        disposeBrowser()
        formScroll.visibility = View.VISIBLE
        resize(login = false)
        render()
        status.text = message
        signIn.requestFocus()
    }

    private fun disposeBrowser() {
        attempt = null
        browser?.let { web ->
            browser = null
            web.stopLoading()
            root.removeView(web)
            web.clearHistory()
            web.clearCache(true)
            web.destroy()
            CookieManager.getInstance().removeAllCookies(null)
            WebStorage.getInstance().deleteAllData()
        }
    }

    private fun enableOrDisable() {
        if (!allowed()) return
        if (!connection.enabled()) {
            if (!notificationsAllowed()) {
                requestNotifications(enableAfter = true)
                return
            }
            if (!TvAlertOverlayPermission.isGranted(activity) && TvAlertOverlaySettingsStore(activity).load().displayDurationSeconds > 0) {
                status.text = activity.getString(R.string.ha_setup_popups_first)
                popups.requestFocus()
                return
            }
        }
        scope.launch {
            try {
                val next = !connection.enabled()
                if (connection.setEnabled(next)) {
                    if (next) {
                        if (!HomeAssistantForegroundService.start(activity)) {
                            connection.setEnabled(false)
                            connection.deliveryUnavailable()
                        }
                    } else HomeAssistantForegroundService.stop(activity)
                }
                render()
            } catch (_: Exception) { status.text = activity.getString(R.string.ha_setup_could_not_change) }
        }
    }

    private fun resize(login: Boolean) {
        if (embedded || dialog == null) { root.requestLayout(); return }
        val metrics = activity.resources.displayMetrics
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout(if (login) metrics.widthPixels - activity.dp(48) else minOf(activity.dp(650), metrics.widthPixels - activity.dp(48)),
            if (login) metrics.heightPixels - activity.dp(36) else ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun notificationsAllowed(): Boolean {
        if (!NotificationManagerCompat.from(activity).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        return Build.VERSION.SDK_INT < 26 || activity.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(AndroidNotificationChannels.HOME_ASSISTANT_CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    private fun requestNotifications(enableAfter: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            enableAfterPermission = enableAfter
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else OpahNotificationSettings.open(activity).guidance?.let { status.text = it }
    }

    private fun showInsecureConfirmation(show: Boolean) {
        insecureNotice.visibility = if (show) View.VISIBLE else View.GONE
        continueInsecure.visibility = insecureNotice.visibility
        cancelInsecure.visibility = insecureNotice.visibility
        render()
        resize(login = false)
    }

    private fun label(value: String, size: Float) = TextView(activity).apply {
        text = value; textSize = size; setTextColor(NativeTheme.palette.text)
        setPadding(0, activity.dp(5), 0, activity.dp(5))
    }
    private fun field(tagValue: String, placeholder: String, type: Int) = EditText(activity).apply {
        tag = "ha:$tagValue"; hint = placeholder; inputType = type; setSingleLine(true)
        filters = arrayOf(InputFilter.LengthFilter(if (tagValue == "Server address") 2_048 else 64))
        setTextColor(NativeTheme.palette.text); setHintTextColor(NativeTheme.palette.secondaryText)
        background = activity.nativeFlatFieldBackground()
        setPadding(activity.dp(10), activity.dp(6), activity.dp(10), activity.dp(6))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(44))
    }
    private fun button(value: String, action: () -> Unit) = Button(activity).apply {
        text = value; isAllCaps = false; textSize = 14f
        // Build 28: a focused button is a white plate, so its label must
        // turn dark with it (stateful colours).
        setTextColor(nativeFocusAwareTextColors(NativeTheme.palette.text)); background = activity.nativeFlatFocusableBackground()
        setPadding(activity.dp(10), 0, activity.dp(10), 0)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(40)).apply { topMargin = activity.dp(4) }
        setOnClickListener { action() }
    }
}
