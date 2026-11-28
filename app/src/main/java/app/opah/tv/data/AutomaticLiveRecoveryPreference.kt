package app.opah.tv.data

import app.opah.tv.data.model.ConnectionProfile
import app.opah.tv.playback.canOfferHttpLive
import app.opah.tv.playback.isLocalHttpLiveBase
import java.security.MessageDigest
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** One saved-server opt-in. Unknown, absent and old values remain off. No address is duplicated. */
data class AutomaticLiveRecoveryPreference(val binding: String? = null) {
    fun enabledFor(profile: ConnectionProfile?): Boolean = profile != null &&
        binding != null && binding == automaticLiveRecoveryBinding(profile)
}

internal fun automaticLiveRecoveryBinding(profile: ConnectionProfile): String? {
    // A blank username is the same "no login" the factory stores as
    // "anonymous"; a profile stored with "" (by older code, or by a
    // hand-written DataStore value) must not lose the toggle. The hash
    // uses the effective username so the binding stays stable when the
    // stored profile is later normalised to "anonymous".
    val username = profile.username.ifBlank { "anonymous" }
    if (!canOfferHttpLive(profile.apiBaseUrl) ||
        (isLocalHttpLiveBase(profile.apiBaseUrl) && username != "anonymous")) return null
    val base = profile.apiBaseUrl.toHttpUrlOrNull() ?: return null
    val parts = listOf(base.toString().trimEnd('/'), username,
        profile.rtspHostOverride.orEmpty(), profile.rtspPort.toString())
    val input = parts.joinToString("") { "${it.length}:$it" }.toByteArray(Charsets.UTF_8)
    return "v1:" + MessageDigest.getInstance("SHA-256").digest(input).joinToString("") { "%02x".format(it) }
}
