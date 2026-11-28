package app.opah.tv.ui.views

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import app.opah.tv.R
import app.opah.tv.data.model.CameraPtzInfo
import app.opah.tv.data.network.PtzCommand
import app.opah.tv.data.network.PtzConnectionState
import app.opah.tv.data.network.PtzConnectionStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@SuppressLint("ViewConstructor", "SetTextI18n", "ClickableViewAccessibility")
internal class NativePtzSurface(
    private val activity: ComponentActivity,
    cameraTitle: String,
    private val cameraName: String,
    private val info: CameraPtzInfo,
    initialConnection: PtzConnectionState,
    initialError: String?,
    cachedBitmap: Bitmap?,
    refreshBitmap: suspend () -> Bitmap?,
    private val onCommand: (PtzCommand) -> Unit,
    private val onRetry: () -> Unit,
    private val onClose: () -> Unit,
) : LinearLayout(activity) {
    private val status = TextView(activity).apply {
        textSize = 14f
        setTextColor(NativeTheme.palette.secondaryText)
    }
    private var imageJob: Job? = null
    private var heldControl: View? = null

    init {
        orientation = VERTICAL
        setPadding(activity.dp(36), activity.dp(24), activity.dp(36), activity.dp(24))
        setBackgroundColor(NativeTheme.palette.background)
        addView(
            LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(
                    LinearLayout(activity).apply {
                        orientation = VERTICAL
                        addView(TextView(activity).apply {
                            text = cameraTitle
                            textSize = 24f
                            setTypeface(typeface, Typeface.BOLD)
                            setTextColor(NativeTheme.palette.text)
                        })
                        addView(status)
                    },
                    LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f),
                )
                addView(controlButton(activity.getString(R.string.native_close), R.drawable.ic_chevron_left, onClose))
            },
        )
        val preview = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = activity.nativeGlassPanelBackground(strong = true)
            clipToOutline = true
            setImageBitmap(cachedBitmap)
        }
        val controlPanel = LinearLayout(activity).apply {
            orientation = VERTICAL
            setPadding(activity.dp(14), activity.dp(12), activity.dp(14), activity.dp(18))
            addView(TextView(activity).apply {
                text = activity.getString(R.string.native_ptz_hold_hint)
                textSize = 13f
                setTextColor(NativeTheme.palette.secondaryText)
                setPadding(0, 0, 0, activity.dp(10))
                visibility = if (info.canMove || info.canZoom || info.canFocus) View.VISIBLE else View.GONE
            })
            if (info.canMove) {
                addView(TextView(activity).apply {
                    text = activity.getString(R.string.native_ptz_move_camera)
                    textSize = 16f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(NativeTheme.palette.text)
                })
                addView(
                    GridLayout(activity).apply {
                        columnCount = 3
                        addView(spacer())
                        addView(holdButton("↑", activity.getString(R.string.native_ptz_move_up), PtzCommand.MoveUp))
                        addView(spacer())
                        addView(holdButton("←", activity.getString(R.string.native_ptz_move_left), PtzCommand.MoveLeft))
                        addView(holdButton("■", activity.getString(R.string.native_ptz_stop), PtzCommand.Stop))
                        addView(holdButton("→", activity.getString(R.string.native_ptz_move_right), PtzCommand.MoveRight))
                        addView(spacer())
                        addView(holdButton("↓", activity.getString(R.string.native_ptz_move_down), PtzCommand.MoveDown))
                        addView(spacer())
                    },
                )
            }
            if (info.canZoom) {
                addView(controlRow(R.string.native_ptz_zoom, R.string.home_ptz_zoom_out, R.string.home_ptz_zoom_in, PtzCommand.ZoomOut, PtzCommand.ZoomIn))
            }
            if (info.canFocus) {
                addView(controlRow(R.string.native_ptz_focus, R.string.native_ptz_focus_out, R.string.native_ptz_focus_in, PtzCommand.FocusOut, PtzCommand.FocusIn))
            }
            if (info.presets.isNotEmpty()) {
                addView(TextView(activity).apply {
                    text = activity.getString(R.string.native_ptz_presets)
                    textSize = 15f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(NativeTheme.palette.text)
                    setPadding(0, activity.dp(10), 0, activity.dp(4))
                })
                info.presets.take(8).forEach { preset ->
                    addView(actionRow(preset) { onCommand(PtzCommand.Preset(preset)) })
                }
            }
            addView(actionRow(activity.getString(R.string.native_ptz_reconnect), onRetry).apply { tag = "retry" })
        }
        val controlScroller = ScrollView(activity).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
            background = activity.nativeGlassPanelBackground(strong = true)
            clipToOutline = true
            addView(controlPanel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        addView(
            LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(preview, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = activity.dp(18) })
                addView(controlScroller, LayoutParams(activity.dp(340), LayoutParams.MATCH_PARENT))
            },
            LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = activity.dp(10) },
        )
        update(initialConnection, initialError)
        if (cachedBitmap == null) {
            imageJob = activity.lifecycleScope.launch { refreshBitmap()?.let(preview::setImageBitmap) }
        }
        controlPanel.post { controlPanel.focusSearch(View.FOCUS_DOWN)?.requestFocus() }
    }

    fun update(connection: PtzConnectionState, error: String?) {
        status.text = error ?: when (connection.status) {
            PtzConnectionStatus.CONNECTED -> activity.getString(R.string.native_ptz_connected)
            PtzConnectionStatus.CONNECTING -> activity.getString(R.string.native_ptz_connecting)
            PtzConnectionStatus.FAILED -> connection.message ?: activity.getString(R.string.home_ptz_connect_failed)
            PtzConnectionStatus.DISCONNECTED -> activity.getString(R.string.native_ptz_disconnected)
        }
    }

    fun close() {
        imageJob?.cancel()
        heldControl?.isPressed = false
        heldControl = null
        onCommand(PtzCommand.Stop)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) stopHeldControl()
    }

    override fun onDetachedFromWindow() {
        stopHeldControl()
        super.onDetachedFromWindow()
    }

    private fun stopHeldControl() {
        val held = heldControl ?: return
        heldControl = null
        held.isPressed = false
        onCommand(PtzCommand.Stop)
    }

    private fun controlRow(labelRes: Int, outRes: Int, inRes: Int, decrease: PtzCommand, increase: PtzCommand) = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, activity.dp(7), 0, 0)
        addView(TextView(activity).apply {
            text = activity.getString(labelRes)
            textSize = 15f
            setTextColor(NativeTheme.palette.secondaryText)
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(holdButton("−", activity.getString(outRes), decrease))
        addView(holdButton("+", activity.getString(inRes), increase))
    }

    private fun holdButton(label: String, description: String, command: PtzCommand) =
        controlButton(label, action = { Unit }).apply {
        textSize = 24f
        setTypeface(typeface, Typeface.BOLD)
        contentDescription = description
        layoutParams = LayoutParams(activity.dp(72), activity.dp(40)).apply {
            marginStart = activity.dp(2)
            marginEnd = activity.dp(2)
        }
        onFocusChangeListener = OnFocusChangeListener { view, focused ->
            view.applyNativeFocusMotion(focused)
            if (!focused && heldControl === view) stopHeldControl()
        }
        setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    stopHeldControl()
                    heldControl = view
                    view.isPressed = true
                    onCommand(command)
                }
                MotionEvent.ACTION_UP -> { stopHeldControl(); view.performClick() }
                MotionEvent.ACTION_CANCEL -> stopHeldControl()
            }
            true
        }
        setOnKeyListener { view, keyCode, event ->
            if (keyCode != KeyEvent.KEYCODE_DPAD_CENTER && keyCode != KeyEvent.KEYCODE_ENTER &&
                keyCode != KeyEvent.KEYCODE_NUMPAD_ENTER
            ) return@setOnKeyListener false
            when (event.action) {
                KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                    stopHeldControl()
                    heldControl = view
                    view.isPressed = true
                    onCommand(command)
                }
                KeyEvent.ACTION_UP -> stopHeldControl()
            }
            true
        }
    }

    private fun controlButton(
        label: String,
        iconRes: Int? = null,
        action: () -> Unit,
    ) = TextView(activity).apply {
        text = label
        textSize = 13f
        gravity = Gravity.CENTER
        // Build 28: a focused button is a white plate, so its label and
        // icon must turn dark with it (stateful colours/tint).
        setTextColor(nativeFocusAwareTextColors(NativeTheme.palette.text))
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
        isFocusable = true
        isClickable = true
        background = activity.nativeFlatFocusableBackground()
        iconRes?.let { resource ->
            setCompoundDrawablesRelativeWithIntrinsicBounds(resource, 0, 0, 0)
            compoundDrawablePadding = activity.dp(5)
            compoundDrawableTintList = nativeFocusAwareTintList(NativeTheme.palette.text)
        }
        setPadding(activity.dp(10), activity.dp(5), activity.dp(10), activity.dp(5))
        layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, activity.dp(40)).apply {
            marginStart = activity.dp(2)
            marginEnd = activity.dp(2)
        }
        setOnClickListener { action() }
        onFocusChangeListener = OnFocusChangeListener { view, focused -> view.applyNativeFocusMotion(focused) }
    }

    private fun actionRow(label: String, action: () -> Unit) = TextView(activity).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER_VERTICAL
        // Build 28: a focused row is a white plate, so its label and
        // chevron must turn dark with it (stateful colours/tint).
        setTextColor(nativeFocusAwareTextColors(NativeTheme.palette.text))
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
        isFocusable = true
        isClickable = true
        background = activity.nativeFlatFocusableBackground()
        setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_chevron_right, 0)
        compoundDrawableTintList = nativeFocusAwareTintList(NativeTheme.palette.secondaryText)
        setPadding(activity.dp(10), activity.dp(5), activity.dp(8), activity.dp(5))
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, activity.dp(40))
        setOnClickListener { action() }
    }

    private fun spacer() = View(activity).apply {
        layoutParams = GridLayout.LayoutParams().apply { width = activity.dp(76); height = activity.dp(40) }
    }
}
