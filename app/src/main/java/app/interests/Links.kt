package app.interests

import java.net.URI

const val INSTAGRAM = "Instagram"
const val YOUTUBE = "YouTube"
const val TWITTER = "Twitter"
const val SUBSTACK = "Substack"
const val MEDIUM = "Medium"

private val TWEET_PATH = Regex("""^/(?:i/web|(\w+))/status/(\d+)""")
private val URL_PATTERN = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
private val TRACKING_PARAMS = setOf("fbclid", "gclid", "igsh", "igshid", "si")

/** Finds the first link in the text that another app shared. */
fun extractUrl(text: String): String? =
    URL_PATTERN.find(text)?.value?.trimEnd('.', ',', ';', '!', ')', ']', '\'')

/** Removes tracking data, so that the same video or page is saved only one time. */
fun normalizeUrl(url: String): String {
    val uri = runCatching { URI(url) }.getOrNull() ?: return url
    val host = uri.host?.lowercase() ?: return url
    val path = uri.rawPath.orEmpty()
    val params = uri.rawQuery?.split('&').orEmpty().filter { it.isNotEmpty() }

    if (isHost(host, "youtu.be")) {
        return "https://www.youtube.com/watch?v=${path.trim('/')}"
    }
    if (isHost(host, "youtube.com") && path == "/watch") {
        val id = params.firstOrNull { it.startsWith("v=") }
        if (id != null) return "https://www.youtube.com/watch?$id"
    }
    if (isHost(host, "instagram.com")) {
        return "https://www.instagram.com${path.trimEnd('/')}/"
    }
    if (sourceOf(url) == TWITTER) {
        TWEET_PATH.find(path)?.destructured?.let { (user, id) ->
            return "https://x.com/${user.ifEmpty { "i" }}/status/$id"
        }
    }
    if (isHost(host, "substack.com")) return "https://$host$path"
    val kept = params.filterNot {
        val name = it.substringBefore('=').lowercase()
        name in TRACKING_PARAMS || name.startsWith("utm_") ||
            (name == "source" && isHost(host, "medium.com"))
    }
    val query = if (kept.isEmpty()) "" else kept.joinToString("&", prefix = "?")
    val fragment = uri.rawFragment?.let { "#$it" }.orEmpty()
    return "${uri.scheme.lowercase()}://${uri.rawAuthority}$path$query$fragment"
}

/** Gives the name of the site to show on the card. */
fun sourceOf(url: String): String {
    val host = runCatching { URI(url).host }.getOrNull()?.lowercase() ?: return "Website"
    return when {
        isHost(host, "instagram.com") -> INSTAGRAM
        isHost(host, "youtube.com") -> YOUTUBE
        isHost(host, "twitter.com") || isHost(host, "x.com") -> TWITTER
        isHost(host, "substack.com") -> SUBSTACK
        isHost(host, "medium.com") -> MEDIUM
        else -> host.removePrefix("www.")
    }
}

private fun isHost(host: String, domain: String) = host == domain || host.endsWith(".$domain")
