package app.interests

import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.jsoup.Connection
import org.jsoup.HttpStatusException
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser

/** [title] and [imageUrl] are for the card. [details] is the JSON evidence for the AI. */
data class Preview(val title: String?, val imageUrl: String?, val details: String)

// Instagram sends an empty page to browser user agents, but it sends the preview tags to this one.
private const val USER_AGENT = "InterestsApp/1.0"
private const val TIMEOUT_MS = 20_000
private const val MAX_IMAGE_BYTES = 10 * 1024 * 1024
private const val MAX_TEXT = 4_000
private const val MEDIUM_TEXT = 500

fun fetchPreview(url: String): Preview {
    val source = sourceOf(url)
    return when {
        source == INSTAGRAM -> {
            val page = connect(url).get()
            parseInstagram(page, instagramUser(page)?.let(::fetchInstagramBio))
        }
        // The page of a tweet has no preview tags, so use the official embed service.
        source == TWITTER && "/status/" in url -> {
            val address = URLEncoder.encode(url, "UTF-8")
            parseTweet(
                connect("https://publish.x.com/oembed?omit_script=1&url=$address")
                    .ignoreContentType(true).execute().body(),
            )
        }
        source == MEDIUM -> parseMedium(url, fetchMediumFeed(url))
        else -> parsePage(url, connect(url).get())
    }
}

fun downloadImage(url: String): ByteArray =
    connect(url).ignoreContentType(true).maxBodySize(MAX_IMAGE_BYTES).execute().bodyAsBytes()

/**
 * Gives the evidence for each AI request, in sequence. The app uses the next one only if the AI
 * selects "Other". A reel with hashtags has two: only the hashtags, then only the description.
 */
fun evidenceSteps(details: String): List<String> {
    if (!JSONObject(details).has("hashtags")) return listOf(details)
    return listOf("description", "hashtags")
        .map { unused -> JSONObject(details).apply { remove(unused) }.toString() }
}

/** The AI gets the thumbnail only for Instagram evidence without hashtags. */
fun needsThumbnail(details: String): Boolean =
    JSONObject(details).let { it.optString("source") == INSTAGRAM && !it.has("hashtags") }

private fun connect(url: String): Connection =
    Jsoup.connect(url.replaceFirst("http://", "https://"))
        .userAgent(USER_AGENT).header("Accept-Language", "en-US").timeout(TIMEOUT_MS)

// Instagram

private val CAPTION = Regex(""" on Instagram: "(.*)"\s*$""", RegexOption.DOT_MATCHES_ALL)
private val POST_OWNER = Regex("""instagram\.com/([^/]+)/(?:p|reel|tv)/""")

fun instagramUser(page: Document): String? =
    page.meta("og:url")?.let { POST_OWNER.find(it)?.groupValues?.get(1) }

private fun fetchInstagramBio(user: String): String? = try {
    parseInstagramBio(connect("https://www.instagram.com/$user/").get())
} catch (e: IOException) {
    null // The bio is only additional evidence.
}

fun parseInstagramBio(profile: Document): String? =
    profile.meta("description")?.let { CAPTION.find(it)?.groupValues?.get(1) }

fun parseInstagram(page: Document, bio: String?): Preview {
    val title = page.meta("og:title")
    val caption = title?.let { CAPTION.find(it)?.groupValues?.get(1) } ?: page.meta("og:description")
    val hashtags = usefulHashtags(caption.orEmpty())
    val name = title?.substringBefore(" on Instagram")
    val user = instagramUser(page)?.let { "@$it" }
    return Preview(
        title,
        page.imageUrl(),
        detailsOf(
            INSTAGRAM,
            "hashtags" to hashtags,
            "description" to removeHashtags(caption.orEmpty()),
            "account" to account(listOfNotNull(name, user).joinToString(" "), bio),
        ),
    )
}

// Twitter

fun parseTweet(response: String): Preview {
    val tweet = try {
        JSONObject(response)
    } catch (e: JSONException) {
        throw IOException(e)
    }
    val text = Jsoup.parse(tweet.optString("html")).selectFirst("blockquote > p")
        ?.apply { select("a[href^=https://t.co/]").remove() }?.text().orEmpty()
    val name = tweet.optString("author_name")
    val user = tweet.optString("author_url").substringAfterLast('/')
    return Preview(
        text.ifEmpty { "$name on Twitter" },
        null,
        detailsOf(TWITTER, "description" to text, "account" to account("$name @$user", null)),
    )
}

// Medium

private val MEDIUM_POST = Regex("""^(?:(.*)-)?([0-9a-f]{10,12})$""")

/** Medium blocks apps from its pages, but it permits them to read the feed of each author. */
private fun fetchMediumFeed(url: String): Document? {
    val feed = mediumFeedUrl(url) ?: return null
    return try {
        connect(feed).parser(Parser.xmlParser()).maxBodySize(0).get()
    } catch (e: HttpStatusException) {
        null
    }
}

fun mediumFeedUrl(url: String): String? {
    val uri = URI(url)
    val owner = if (uri.host.removePrefix("www.") == "medium.com") {
        uri.path.trim('/').split('/').takeIf { it.size > 1 }?.first()
    } else {
        "@" + uri.host.substringBefore('.')
    }
    return owner?.takeIf { it != "p" }?.let { "https://medium.com/feed/$it" }
}

/** The feed has only the newest posts. For an older post, the title comes from the address. */
fun parseMedium(url: String, feed: Document?): Preview {
    val (slug, id) = MEDIUM_POST.find(URI(url).path.trimEnd('/').substringAfterLast('/'))
        ?.destructured ?: return Preview(null, null, detailsOf(MEDIUM))
    val post = feed?.select("item")?.firstOrNull { it.selectFirst("guid")?.text()?.endsWith("/$id") == true }
    val content = post?.selectFirst("content|encoded")?.text()?.let { Jsoup.parse(it) }
    val title = post?.selectFirst("title")?.text() ?: slug.replace('-', ' ').ifEmpty { null }
    return Preview(
        title,
        content?.selectFirst("img[src]")?.attr("src"),
        detailsOf(
            MEDIUM,
            "title" to title,
            "tags" to post?.select("category")?.eachText(),
            "description" to content?.text()?.take(MEDIUM_TEXT),
            "account" to account(post?.selectFirst("dc|creator")?.text(), null),
        ),
    )
}

// YouTube, Substack and all other websites

fun parsePage(url: String, page: Document): Preview {
    val title = page.meta("og:title") ?: page.meta("twitter:title") ?: page.title().trim().ifEmpty { null }
    val description = page.meta("og:description") ?: page.meta("description")
    val isSubstack = sourceOf(url) == SUBSTACK ||
        page.selectFirst("link[href*=substackcdn.com], script[src*=substackcdn.com]") != null
    val details = when {
        sourceOf(url) == YOUTUBE -> detailsOf(
            YOUTUBE,
            "title" to title,
            "description" to description,
            "keywords" to page.meta("keywords"),
            "channel" to page.selectFirst("link[itemprop=name]")?.attr("content"),
        )
        isSubstack -> {
            val publication = substackPublication(page)
            detailsOf(
                SUBSTACK,
                "title" to title,
                "description" to description,
                "author" to page.meta("author"),
                "publication" to account(publication?.optString("name"), publication?.optString("description")),
            )
        }
        else -> detailsOf(
            sourceOf(url),
            "url" to url,
            "title" to title,
            "description" to description,
            "keywords" to page.meta("keywords"),
        )
    }
    return Preview(title, page.imageUrl(), details)
}

private fun substackPublication(page: Document): JSONObject? = try {
    page.selectFirst("script[type=application/ld+json]")?.let { JSONObject(it.data()).optJSONObject("publisher") }
} catch (e: JSONException) {
    null
}

// Shared functions

private fun Document.meta(name: String, attribute: String = "content"): String? =
    select("meta[property=$name], meta[name=$name]")
        .firstNotNullOfOrNull { it.attr(attribute).trim().ifEmpty { null } }

private fun Document.imageUrl() = meta("og:image", "abs:content") ?: meta("twitter:image", "abs:content")

private fun account(name: String?, bio: String?) = JSONObject().putText("name", name).putText("bio", bio)

private fun JSONObject.putText(key: String, value: String?) = apply {
    if (!value.isNullOrBlank()) put(key, value.trim().take(MAX_TEXT))
}

/** Makes the JSON evidence, without the empty fields. */
private fun detailsOf(source: String, vararg fields: Pair<String, Any?>): String {
    val details = JSONObject().put("source", source)
    fields.forEach { (key, value) ->
        when (value) {
            is String -> details.putText(key, value)
            is List<*> -> if (value.isNotEmpty()) details.put(key, JSONArray(value))
            is JSONObject -> if (value.length() > 0) details.put(key, value)
        }
    }
    return details.toString()
}
