package app.opah.tv.ui.views

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.core.view.isEmpty
import androidx.core.graphics.ColorUtils
import app.opah.tv.R
import app.opah.tv.setup.GuidedSetupStore
import app.opah.tv.setup.SetupProgress
import app.opah.tv.setup.SetupServices
import app.opah.tv.setup.SetupStatus
import app.opah.tv.setup.SetupStep
import app.opah.tv.setup.finishShowsCameras
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

/** The wizard never infers delivery from a preview or applies choices merely by revisiting a step. */
@SuppressLint("SetTextI18n")
internal class NativeGuidedSetup(
    private val activity: ComponentActivity,
    private val actions: GuidedSetupActions,
    private val store: GuidedSetupStore = GuidedSetupStore(activity),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var progress = store.read()
    private var status = actions.status()
    private var intro = progress.services != null || status.frigateSaved || status.haSaved
    private var closed = false
    private var working = false
    private var operation: Job? = null
    private var operationVersion = 0L
    private var renderedFrigateConnected: Boolean? = null
    private var frigate: NativeSetupForm? = null
    private var homeAssistant: NativeSetupForm? = null
    private var inlineShown = false
    private var popupShown = false
    private var checkedFrigate: Boolean? = null
    private var checkedHa: Boolean? = null
    private var checkBinding = status.binding
    private var checkEpoch = status.privacyEpoch
    private val labels = linkedMapOf<String, TextView>()
    private val buttons = linkedMapOf<String, Button>()
    private val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    val view: View get() = root
    private val heading = label("", 21f)
    private val position = label("", 12f).apply { tag = "setup:position" }
    private val body = FrameLayout(activity)
    private val feedback = label("", 13f).apply { tag = "setup:feedback" }
    private val back = button(activity.getString(R.string.settings_back), "back") { handleBack() }
    private val later = button(activity.getString(R.string.native_setup_later), "later") { advance() }
    private val next = button(activity.getString(R.string.native_continue), "continue") { continueStep() }
    private val lifecycle = LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_STOP) { cancelOperation(); frigate?.hide(); homeAssistant?.hide() }
    }

    init {
        root.addView(heading); root.addView(position)
        root.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(feedback)
        root.addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            for (control in listOf(back, later, next)) addView(control, LinearLayout.LayoutParams(0, activity.dp(42), 1f))
        })
        root.setPadding(activity.dp(8), 0, activity.dp(8), 0)
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) = close()
        })
        activity.lifecycle.addObserver(lifecycle)
        render()
        scope.launch {
            while (isActive) {
                if (activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) refresh()
                delay(600)
            }
        }
    }
    fun close() {
        if (closed) return
        closed = true; scope.cancel(); frigate?.close(); homeAssistant?.close(); actions.close()
        activity.lifecycle.removeObserver(lifecycle)
    }
    fun handleBack(): Boolean {
        if (closed) return false
        if (intro || progress.step == SetupStep.CHOOSE) { actions.finish(progress, false); return true }
        cancelOperation(); currentForm()?.hide()
        progress = progress.back(); save(); render()
        return true
    }
    private fun currentForm() = when (progress.step) {
        SetupStep.FRIGATE -> frigate
        SetupStep.HOME_ASSISTANT -> homeAssistant
        else -> null
    }
    private fun save() { if (!store.write(progress)) feedback.text = activity.getString(R.string.native_setup_save_failed) }
    private fun advance(cancelWork: Boolean = true) {
        if (closed || !actions.status().canManage) return
        if (cancelWork) cancelOperation()
        currentForm()?.hide()
        progress = progress.next(); save(); render()
    }
    private fun continueStep() {
        if (closed || working || currentForm()?.busy == true || !actions.status().canManage) return
        if (intro) return
        if (progress.step == SetupStep.FINISH) {
            progress = progress.copy(completed = true); save(); actions.finish(progress, true)
        } else if (progress.step == SetupStep.PERMISSIONS && notificationChoicesChanged()) {
            launchOperation {
                val issue = actions.applyNotifications(progress)
                refresh()
                if (issue == null) advance(cancelWork = false) else feedback.text = issue
            }
        } else advance()
    }
    private fun notificationChoicesChanged() =
        progress.services?.frigate == true && progress.frigateAlerts?.let { it != status.frigateAlerts } == true ||
            progress.services?.homeAssistant == true && progress.homeAssistantNotifications?.let { it != status.haNotifications } == true ||
            progress.popups?.let { it != status.popups } == true

    private fun render() {
        labels.clear(); buttons.clear(); body.removeAllViews(); feedback.text = ""
        status = actions.status()
        if (!status.canManage) { heading.text = activity.getString(R.string.native_setup_protected); close(); return }
        if (intro) { renderIntro(); return }
        heading.text = activity.getString(progress.step.titleRes)
        val steps = progress.steps()
        position.text = activity.getString(R.string.native_setup_step_of, steps.indexOf(progress.step) + 1, steps.size)
        val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        fun text(value: String) { column.addView(label(value, 14f)) }
        fun action(key: String, title: String, run: () -> Unit) { column.addView(button(title, key, run).also { buttons[key] = it }) }
        fun row(key: String, title: String) { column.addView(label(title, 14f).also { it.tag = "setup:status:$key"; labels[key] = it }) }
        when (progress.step) {
            SetupStep.CHOOSE -> {
                text(activity.getString(R.string.native_setup_choose_services))
                SetupServices.entries.forEach { service ->
                    action("services:${service.name}", when (service) { SetupServices.FRIGATE -> "Frigate"; SetupServices.HOME_ASSISTANT -> "Home Assistant"; SetupServices.BOTH -> activity.getString(R.string.native_setup_both) }) {
                        progress = progress.choose(service); save(); refresh()
                    }
                }
                action("order", activity.getString(R.string.native_setup_ha_first)) { progress = progress.copy(homeAssistantFirst = !progress.homeAssistantFirst); save(); refresh() }
                text(activity.getString(R.string.native_setup_independent))
            }
            SetupStep.FRIGATE -> {
                renderedFrigateConnected = status.frigateConnected
                if (status.frigateConnected) {
                    text(activity.getString(R.string.native_setup_frigate_connected))
                    action("check:frigate", activity.getString(R.string.native_setup_check_saved)) { launchOperation { checkedFrigate = actions.checkFrigate(); refresh() } }
                    row("frigate-check", "")
                } else {
                    frigate = frigate ?: actions.frigateForm()
                    mount(requireNotNull(frigate).view)
                }
            }
            SetupStep.HOME_ASSISTANT -> {
                homeAssistant = homeAssistant ?: actions.homeAssistantForm()
                mount(requireNotNull(homeAssistant).view)
            }
            SetupStep.NOTIFICATIONS -> {
                text(activity.getString(R.string.native_setup_choose_notifications))
                if (progress.services?.frigate == true) action("notifications:frigate", "") {
                    progress = progress.copy(frigateAlerts = !(progress.frigateAlerts ?: status.frigateAlerts)); save(); refresh()
                }
                if (progress.services?.homeAssistant == true) action("notifications:ha", "") {
                    progress = progress.copy(homeAssistantNotifications = !(progress.homeAssistantNotifications ?: status.haNotifications)); save(); refresh()
                }
                action("notifications:popups", "") { progress = progress.copy(popups = !(progress.popups ?: status.popups)); save(); refresh() }
                text(activity.getString(R.string.native_setup_popups_shared))
            }
            SetupStep.PRIVACY -> {
                text(activity.getString(R.string.native_setup_choose_privacy))
                row("privacy", "")
                action("text-only", activity.getString(R.string.native_setup_text_only_alerts)) { launchOperation { actions.textOnlyPrivacy(); refresh() } }
                if (progress.services?.homeAssistant == true) action("ha-details", "") { launchOperation { actions.messageDetails(!status.haDetails); refresh() } }
                row("pin", "")
                action("pin", if (status.pinConfigured) activity.getString(R.string.native_setup_manage_pin) else activity.getString(R.string.native_setup_protect_pin)) {
                    if (status.pinConfigured) actions.managePrivacy() else actions.configurePin()
                }
                text(activity.getString(R.string.native_setup_details_hidden))
            }
            SetupStep.PERMISSIONS -> {
                text(activity.getString(R.string.native_setup_allow_notifications_only))
                row("notifications-permission", ""); row("overlay-permission", "")
                action("notifications-permission", activity.getString(R.string.native_setup_allow_android_notifications)) {
                    actions.requestNotifications()?.let { feedback.text = it }
                }
                action("overlay-permission", activity.getString(R.string.ha_setup_allow_popups)) { actions.requestPopups() }
                text(activity.getString(R.string.native_setup_use_apply))
            }
            SetupStep.CHECKS -> {
                addChecks(column)
                action("run-checks", activity.getString(R.string.native_setup_run_checks)) { runChecks() }
                val previewHost = FrameLayout(activity)
                action("inline-preview", activity.getString(R.string.native_setup_preview_in_opah)) {
                    val preview = actions.inlinePreview()
                    previewHost.removeAllViews(); previewHost.addView(preview)
                    preview.post { if (!closed && preview.isAttachedToWindow) { inlineShown = true; refresh() } }
                }
                column.addView(previewHost)
                action("popup-preview", activity.getString(R.string.native_setup_fictional_popup)) { launchOperation {
                    popupShown = actions.popupPreview()
                    if (!popupShown) feedback.text = activity.getString(R.string.native_setup_popup_failed)
                    refresh()
                } }
                if (progress.services?.homeAssistant == true) {
                    action("delivery-check", activity.getString(R.string.native_setup_listen_ha_test)) {
                        if (actions.beginDeliveryCheck() == null) feedback.text = activity.getString(R.string.native_setup_turn_on_ha)
                        refresh()
                    }
                    row("delivery-instructions", "")
                }
                text(activity.getString(R.string.native_setup_fictional_note))
            }
            SetupStep.FINISH -> {
                text(activity.getString(R.string.native_setup_finish_text))
                addChecks(column)
            }
        }
        if (body.isEmpty()) mount(ScrollView(activity).apply { addView(column); isFillViewport = false })
        refresh()
        body.post { if (!closed) body.findViewWithTag<View>("setup:services:${progress.services?.name ?: SetupServices.FRIGATE.name}")?.requestFocus() }
    }
    private fun renderIntro() {
        heading.text = activity.getString(R.string.native_setup_heading); position.text = activity.getString(R.string.native_setup_subtitle)
        val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        if (progress.services != null && !progress.completed) column.addView(button(activity.getString(R.string.native_setup_resume), "resume") { intro = false; render() })
        column.addView(button(activity.getString(R.string.native_setup_start), "start") { progress = SetupProgress(); intro = false; save(); render() })
        column.addView(button(activity.getString(R.string.native_setup_check), "check-setup") {
            progress = SetupProgress(services = when { status.frigateSaved && !status.haSaved -> SetupServices.FRIGATE
                status.haSaved && !status.frigateSaved -> SetupServices.HOME_ASSISTANT; else -> SetupServices.BOTH }, step = SetupStep.CHECKS)
            intro = false; save(); render(); runChecks()
        })
        mount(column); next.visibility = View.GONE; later.visibility = View.GONE
    }
    private fun addChecks(column: LinearLayout) {
        fun row(key: String) { column.addView(label("", 14f).also { it.tag = "setup:status:$key"; labels[key] = it }) }
        if (progress.services?.frigate == true) { row("check:frigate"); row("check:frigate-notifications") }
        if (progress.services?.homeAssistant == true) { row("check:ha-signin"); row("check:ha-notifications"); row("check:ha-channel"); row("check:ha-delivery") }
        row("check:shared-pause"); row("check:permissions"); row("check:popups"); row("check:inline"); row("check:popup-preview")
    }
    private fun refresh() {
        if (closed) return
        status = actions.status()
        if (!status.canManage) { operation?.cancel(); close(); return }
        if (!intro) {
            val steps = progress.steps()
            position.text = activity.getString(R.string.native_setup_step_of, steps.indexOf(progress.step) + 1, steps.size)
        }
        if (checkBinding != status.binding || checkEpoch != status.privacyEpoch) {
            checkBinding = status.binding; checkEpoch = status.privacyEpoch; checkedFrigate = null; checkedHa = null
        }
        if (!status.overlayPermission || !status.popups) popupShown = false
        if (!intro && progress.step == SetupStep.FRIGATE && renderedFrigateConnected != status.frigateConnected) {
            if (!status.frigateConnected) { frigate?.close(); frigate = null }
            render(); return
        }
        fun row(key: String, value: String) { labels[key]?.text = value }
        fun toggle(key: String, title: String, on: Boolean) {
            buttons[key]?.text = activity.getString(
                R.string.native_setup_toggle_state,
                title,
                activity.getString(if (on) R.string.native_state_on else R.string.native_state_off),
            )
        }
        fun labelled(key: String, titleRes: Int, value: String) {
            row(key, activity.getString(R.string.native_setup_toggle_state, activity.getString(titleRes), value))
        }
        fun stateText(on: Boolean) = activity.getString(if (on) R.string.native_state_on else R.string.native_state_off)
        for (service in SetupServices.entries) buttons["services:${service.name}"]?.apply {
            isSelected = progress.services == service
            text = (if (isSelected) "✓ " else "") + when (service) { SetupServices.FRIGATE -> "Frigate"; SetupServices.HOME_ASSISTANT -> "Home Assistant"; SetupServices.BOTH -> activity.getString(R.string.native_setup_both) }
        }
        buttons["order"]?.apply { visibility = if (progress.services == SetupServices.BOTH) View.VISIBLE else View.GONE
            text = activity.getString(R.string.native_setup_first_connection, if (progress.homeAssistantFirst) "Home Assistant" else "Frigate") }
        toggle("notifications:frigate", activity.getString(R.string.native_setup_frigate_alerts), progress.frigateAlerts ?: status.frigateAlerts)
        toggle("notifications:ha", activity.getString(R.string.native_setup_ha_messages), progress.homeAssistantNotifications ?: status.haNotifications)
        toggle("notifications:popups", activity.getString(R.string.native_setup_tv_popups), progress.popups ?: status.popups)
        toggle("ha-details", activity.getString(R.string.native_setup_show_message_details), status.haDetails)
        buttons["pin"]?.text = if (status.pinConfigured) activity.getString(R.string.native_setup_manage_pin) else activity.getString(R.string.native_setup_protect_pin)
        labelled("privacy", R.string.native_setup_preview_privacy, status.previewPrivacy)
        row("pin", if (status.pinConfigured) activity.getString(R.string.native_setup_pin_configured) else activity.getString(R.string.native_setup_local_pin_not_set))
        row("frigate-check", when (checkedFrigate) { true -> activity.getString(R.string.native_setup_saved_checked); false -> activity.getString(R.string.native_connection_needs_attention); null -> activity.getString(R.string.native_setup_saved_not_checked) })
        val wanted = progress.services?.frigate == true && (progress.frigateAlerts ?: status.frigateAlerts) ||
            progress.services?.homeAssistant == true && (progress.homeAssistantNotifications ?: status.haNotifications)
        labelled("notifications-permission", R.string.native_setup_android_notifications, when {
            status.notificationPermission -> activity.getString(R.string.native_allowed)
            wanted -> activity.getString(R.string.native_setup_permission_needed)
            else -> activity.getString(R.string.native_setup_not_requested)
        })
        labelled("overlay-permission", R.string.native_setup_tv_popups, when {
            !(progress.popups ?: status.popups) -> stateText(false)
            status.overlayPermission -> activity.getString(R.string.native_allowed)
            else -> activity.getString(R.string.native_setup_permission_needed)
        })
        buttons["notifications-permission"]?.visibility = if (wanted) View.VISIBLE else View.GONE
        buttons["overlay-permission"]?.visibility = if (wanted && (progress.popups ?: status.popups)) View.VISIBLE else View.GONE
        buttons["popup-preview"]?.isEnabled = !working && status.overlayPermission && status.popups && !status.notificationsPaused
        row("check:frigate", activity.getString(R.string.native_frigate, when {
            checkedFrigate == true -> activity.getString(R.string.native_setup_connection_checked)
            checkedFrigate == false -> activity.getString(R.string.native_needs_attention)
            status.frigateConnected -> activity.getString(R.string.native_setup_connected_not_checked)
            status.frigateSaved -> activity.getString(R.string.native_setup_sign_in_needed)
            else -> activity.getString(R.string.native_not_connected)
        }))
        labelled("check:frigate-notifications", R.string.native_setup_frigate_alerts, stateText(status.frigateAlerts))
        labelled("check:ha-signin", R.string.native_setup_ha_signin, when {
            checkedHa == true -> activity.getString(R.string.native_setup_connection_checked)
            checkedHa == false -> activity.getString(R.string.native_needs_attention)
            status.haSaved -> activity.getString(R.string.native_setup_saved_not_checked_here)
            else -> activity.getString(R.string.native_not_connected)
        })
        labelled("check:ha-notifications", R.string.native_setup_ha_notifications, when {
            status.haNotifications && !status.homeAssistantChannelAllowed -> activity.getString(R.string.native_setup_blocked_in_android)
            status.haNotifications -> stateText(true)
            else -> stateText(false)
        })
        labelled("check:ha-channel", R.string.native_setup_ha_connection, when {
            status.haConnected -> activity.getString(R.string.native_connected)
            status.haNotifications -> activity.getString(R.string.native_setup_not_connected_yet)
            else -> activity.getString(R.string.native_notifications_off)
        })
        labelled("check:ha-delivery", R.string.native_setup_ha_delivery, status.delivery)
        labelled("check:shared-pause", R.string.native_setup_shared_pause, status.sharedPause)
        val receiving = progress.services?.frigate == true && status.frigateAlerts || progress.services?.homeAssistant == true && status.haNotifications
        labelled("check:permissions", R.string.native_setup_android_notifications, when {
            status.notificationPermission -> activity.getString(R.string.native_allowed)
            receiving -> activity.getString(R.string.native_setup_permission_needed)
            else -> activity.getString(R.string.native_setup_not_requested)
        })
        labelled("check:popups", R.string.native_setup_tv_popups, when {
            !status.popups -> stateText(false)
            status.overlayPermission -> activity.getString(R.string.native_allowed)
            receiving -> activity.getString(R.string.native_setup_permission_needed)
            else -> activity.getString(R.string.native_setup_not_requested)
        })
        labelled("check:inline", R.string.native_setup_in_app_preview, activity.getString(if (inlineShown) R.string.native_setup_preview_shown else R.string.native_setup_not_tested))
        labelled("check:popup-preview", R.string.native_setup_tv_popup_preview, activity.getString(if (popupShown) R.string.native_setup_preview_shown else R.string.native_setup_not_tested))
        row("delivery-instructions", status.deliveryInstruction?.let { activity.getString(R.string.native_setup_delivery_instructions, it) }
            ?: activity.getString(R.string.native_setup_real_message_required))
        next.visibility = if (intro) View.GONE else View.VISIBLE
        later.visibility = if (intro || progress.step in setOf(SetupStep.CHOOSE, SetupStep.FINISH)) View.GONE else View.VISIBLE
        next.text = if (progress.step == SetupStep.FINISH) { if (progress.finishShowsCameras(status)) activity.getString(R.string.native_setup_view_cameras) else activity.getString(R.string.native_done) }
            else if (progress.step == SetupStep.PERMISSIONS && notificationChoicesChanged()) activity.getString(R.string.native_setup_apply_choices) else activity.getString(R.string.native_continue)
        next.isEnabled = !working && currentForm()?.busy != true && (progress.services != null || intro)
        for ((key, button) in buttons) if (key != "popup-preview") button.isEnabled = !working
        buttons["ha-details"]?.isEnabled = !working && status.haSaved
        buttons["notifications-permission"]?.text = if (status.notificationPermission) activity.getString(R.string.native_android_notification_settings) else activity.getString(R.string.native_setup_allow_android_notifications)
        buttons["overlay-permission"]?.text = if (status.overlayPermission) activity.getString(R.string.native_setup_tv_popup_settings) else activity.getString(R.string.ha_setup_allow_popups)
    }
    private fun runChecks() = launchOperation {
        val expected = actions.status()
        val results = supervisorScope {
            val first = async { if (progress.services?.frigate == true && expected.frigateSaved) readCheck(actions::checkFrigate) else null }
            val second = async { if (progress.services?.homeAssistant == true && expected.haSaved) readCheck(actions::checkHomeAssistant) else null }
            first.await() to second.await()
        }
        if (!closed && actions.status().binding == expected.binding && actions.status().privacyEpoch == expected.privacyEpoch) {
            checkedFrigate = results.first; checkedHa = results.second; checkBinding = expected.binding
        }
        refresh()
    }
    private fun launchOperation(work: suspend () -> Unit) {
        if (closed || working || !actions.status().canManage) return
        val version = ++operationVersion
        operation = scope.launch {
            working = true; refresh()
            try { work() } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { if (!closed) feedback.text = activity.getString(R.string.native_setup_step_failed) }
            finally { if (operationVersion == version) { working = false; refresh() } }
        }
    }
    private fun cancelOperation() { operationVersion++; operation?.cancel(); operation = null; working = false }
    private suspend fun readCheck(read: suspend () -> Boolean): Boolean = try { read() }
        catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { false }
    private fun mount(child: View) {
        (child.parent as? ViewGroup)?.removeView(child)
        body.addView(child, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
    private fun label(value: String, size: Float) = TextView(activity).apply {
        // Build 33: glass tokens, not palette.text — this page sits on the
        // translucent liquid-glass detail panel, where dark palette text
        // reads as black labels (e.g. the "设置与检查连接" heading and the
        // check rows underneath it). The glass tokens fall back to palette
        // text when the wallpaper is Off, so this stays readable there too.
        text = value; textSize = size; setTextColor(NativeTheme.palette.glassText)
        setPadding(activity.dp(4), activity.dp(4), activity.dp(4), activity.dp(4))
    }
    private fun button(value: String, key: String, clicked: () -> Unit) = Button(activity).apply {
        text = value; tag = "setup:$key"; textSize = 14f; minHeight = 0; minimumHeight = 0; isAllCaps = false
        background = activity.nativeFlatFocusableBackground()
        // Build 28: a focused button is a white plate, so its label must
        // turn dark with it — the focused entry comes first so it wins
        // over the default (a focused button is never disabled).
        // Build 33: the resting/disabled entries use the glass tokens for
        // the same reason as label() above — palette.text read as black
        // on the translucent panel.
        setTextColor(ColorStateList(arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(NativeTheme.palette.onFocus, ColorUtils.setAlphaComponent(NativeTheme.palette.glassSecondaryText, 100), NativeTheme.palette.glassText)))
        setPadding(activity.dp(6), activity.dp(5), activity.dp(6), activity.dp(5))
        setOnClickListener { if (!closed && actions.status().canManage) clicked() }
    }
}
