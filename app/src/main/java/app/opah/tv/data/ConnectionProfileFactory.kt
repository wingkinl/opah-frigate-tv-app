package app.opah.tv.data

import app.opah.tv.data.model.ConnectionProfile
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object ConnectionProfileFactory {
    /**
     * Fork change (2026-11-26): the port no longer decides authentication.
     *
     * Upstream treated only Frigate's direct port 5000 as unauthenticated and
     * required a username everywhere else, which broke no-login reverse
     * proxies (e.g. http://192.168.x.x:25000 -> Frigate :5000). Authentication
     * is now decided by the profile itself: a blank username means "no login",
     * stored as "anonymous" (see [ConnectionProfile.usesUnauthenticatedFrigatePort]).
     * Any port, any scheme the user types, works with or without credentials.
     *
     * Retained for call-site compatibility; always returns false now that no
     * port is special. Callers must not gate credential fields on the port.
     */
    fun targetsUnauthenticatedFrigatePort(@Suppress("UNUSED_PARAMETER") rawApiBaseUrl: String): Boolean = false

    fun create(
        rawApiBaseUrl: String,
        username: String,
        rtspHostOverride: String? = null,
        rtspPort: Int = 8554,
    ): Result<ConnectionProfile> = runCatching {
        require(rtspPort in 1..65535) { "RTSP port must be between 1 and 65535." }

        val withScheme = rawApiBaseUrl.trim().let { input ->
            require(input.isNotBlank()) { "Frigate URL is required." }
            // Fork change: a bare address defaults to http on every port.
            // Upstream defaulted bare non-5000 addresses to https, which broke
            // plain-HTTP LAN reverse proxies. Type https:// explicitly for TLS.
            if ("://" in input) input else "http://$input"
        }
        val parsed = withScheme.toHttpUrlOrNull()
            ?: error("Enter a valid Frigate HTTP or HTTPS URL")
        require(parsed.scheme == "https" || parsed.scheme == "http") {
            "Frigate URL must use HTTPS or HTTP."
        }
        require(parsed.username.isEmpty() && parsed.password.isEmpty()) {
            "Do not embed credentials in the Frigate URL."
        }
        // Fork change: username is optional on every port. Blank means the
        // server/proxy has no login; the profile is then unauthenticated.
        val trimmedUsername = username.trim()
        val unauthenticated = trimmedUsername.isEmpty()

        val normalizedPath = parsed.encodedPath
            .trimEnd('/')
            .removeSuffix("/api")
            .ifEmpty { "/" }
        val normalized = parsed.newBuilder()
            .encodedPath(normalizedPath)
            .query(null)
            .fragment(null)
            .build()
            .toString()
            .trimEnd('/')

        val hostOverride = rtspHostOverride
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.removePrefix("[")
            ?.removeSuffix("]")

        ConnectionProfile(
            apiBaseUrl = normalized,
            username = if (unauthenticated) "anonymous" else trimmedUsername,
            rtspHostOverride = hostOverride,
            rtspPort = rtspPort,
        )
    }
}
