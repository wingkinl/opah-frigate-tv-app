package app.opah.tv.ui.views

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import androidx.core.view.isVisible
import androidx.core.graphics.ColorUtils
import app.opah.tv.R
import app.opah.tv.data.model.ConnectionProfile
import app.opah.tv.ui.ConnectionFormSubmission
import kotlinx.coroutines.Job

internal interface NativeSetupForm {
    val view: View
    val busy: Boolean
    fun hide()
    fun close()
}

/** Fields live only for the open wizard. Going Back retains them; leaving clears the password. */
@SuppressLint("SetTextI18n")
internal class NativeFrigateSetup(context: Context, initial: ConnectionProfile?,
    private val canManage: () -> Boolean,
    private val submit: (Boolean, List<String>, (Result<String>) -> Unit) -> Job?,
) : NativeSetupForm {
    private val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(context.dp(8), 0, context.dp(8), 0) }
    override val view = ScrollView(context).apply { addView(column); isFillViewport = false }
    override var busy = false
        private set
    private val fields = mutableListOf<EditText>()
    private val controls = mutableListOf<Button>()
    private var closed = false
    private var connected = false
    private val feedback = TextView(context).apply { textSize = 14f; setTextColor(NativeTheme.palette.text); tag = "setup:frigate:feedback" }
    private val submission = ConnectionFormSubmission(onStatus = { working, message ->
        busy = working
        // Fork change (2026-11-26): credential fields are never disabled by
        // port any more — blank username/password means "no login", on any port.
        fields.forEach { field -> field.isEnabled = !working }
        controls.forEach { it.isEnabled = !working }
        feedback.text = message.trimEnd('.')
    }, onConnected = { connected = true; fields[2].text?.clear(); fields.forEach { it.isEnabled = false }; controls.forEach { it.isEnabled = false }
        feedback.text = context.getString(R.string.native_frigate_connected) })

    init {
        fun label(text: String) = TextView(context).apply { this.text = text; textSize = 13f; setTextColor(NativeTheme.palette.secondaryText) }
        fun field(name: String, value: String, hint: String, type: Int = InputType.TYPE_CLASS_TEXT, parent: LinearLayout = column): EditText {
            parent.addView(label(name))
            return EditText(context).apply {
                setText(value); this.hint = hint; inputType = type; isSingleLine = true; textSize = 15f
                filters = arrayOf(InputFilter.LengthFilter(2_048)); setSelectAllOnFocus(true)
                isSaveEnabled = false
                tag = "setup:frigate:field:${fields.size}"; fields += this
                setTextColor(NativeTheme.palette.text)
                setHintTextColor(NativeTheme.palette.secondaryText)
                background = context.nativeFlatFieldBackground()
                setPadding(context.dp(10), context.dp(6), context.dp(10), context.dp(6))
                parent.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(42)))
            }
        }
        field(context.getString(R.string.native_frigate_address), initial?.apiBaseUrl.orEmpty(), "https://frigate.example:8971", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        field(context.getString(R.string.home_username), initial?.username.orEmpty(), context.getString(R.string.native_frigate_hint_account))
        field(context.getString(R.string.native_frigate_password), "", context.getString(R.string.native_frigate_hint_password), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val notice = label(context.getString(R.string.native_frigate_no_account_notice)).apply { visibility = View.GONE }
        column.addView(notice)
        fields[0].doAfterTextChanged {
            // Fork change (2026-11-26): the "no account" notice follows the
            // username field (blank or "anonymous"), not the port.
            val noAccount = fields[1].text.toString().trim().let { it.isEmpty() || it == "anonymous" }
            notice.visibility = if (noAccount) View.VISIBLE else View.GONE
        }
        fields[0].setText(fields[0].text.toString())
        fun button(name: String, action: () -> Unit) = Button(context).apply {
            text = name; textSize = 14f; minHeight = 0; minimumHeight = 0; isAllCaps = false
            background = context.nativeFlatFocusableBackground()
            // Build 28: a focused button is a white plate, so its label must
            // turn dark with it — the focused entry comes first so it wins
            // over the default (a focused button is never disabled).
            setTextColor(ColorStateList(arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                intArrayOf(NativeTheme.palette.onFocus, ColorUtils.setAlphaComponent(NativeTheme.palette.text, 100), NativeTheme.palette.text)))
            setOnClickListener { if (!closed && canManage()) action() }; controls += this
            column.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(42)))
        }
        val advanced = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        button(context.getString(R.string.native_frigate_advanced)) { advanced.isVisible = !advanced.isVisible }.tag = "setup:frigate:advanced"
        field(context.getString(R.string.native_live_video_host), initial?.rtspHostOverride.orEmpty(), context.getString(R.string.native_frigate_hint_host), parent = advanced)
        field(context.getString(R.string.native_live_video_port), (initial?.rtspPort ?: 8554).toString(), "8554", InputType.TYPE_CLASS_NUMBER, advanced)
        column.addView(advanced)
        column.addView(feedback)
        button(context.getString(R.string.native_frigate_check)) { run(test = true) }.tag = "setup:frigate:test"
        button(context.getString(R.string.native_frigate_sign_in_save)) { run(test = false) }.tag = "setup:frigate:connect"
    }
    private fun run(test: Boolean) {
        if (connected) return
        submission.submit(test) { callback -> submit(test, fields.map { it.text.toString() }, callback) }
    }
    override fun hide() { submission.cancelPending() }
    override fun close() { closed = true; submission.close(); fields[2].text?.clear() }
}
