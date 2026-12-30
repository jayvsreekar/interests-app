package app.interests

import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InterestsTest {
    @Test
    fun `finds the link in shared text`() {
        assertEquals("https://a.com/x", extractUrl("Look at this: https://a.com/x."))
        assertNull(extractUrl("no link here"))
    }

    @Test
    fun `gives one address for each form of the same link`() {
        val video = "https://www.youtube.com/watch?v=abc123"
        assertEquals(video, normalizeUrl("https://youtu.be/abc123?si=track"))
        assertEquals(video, normalizeUrl("https://m.youtube.com/watch?app=desktop&v=abc123&t=5"))
        assertEquals(
            "https://youtube.com/shorts/abc123",
            normalizeUrl("https://youtube.com/shorts/abc123?si=track"),
        )
        assertEquals(
            "https://www.instagram.com/reel/XyZ/",
            normalizeUrl("https://www.instagram.com/reel/XyZ/?igsh=track"),
        )
    }

    @Test
    fun `gives one address for tweets, Substack posts and Medium posts`() {
        val tweet = "https://x.com/jack/status/20"
        assertEquals(tweet, normalizeUrl("https://twitter.com/jack/status/20?s=20&t=abc"))
        assertEquals(tweet, normalizeUrl("https://mobile.twitter.com/jack/status/20/photo/1"))
        assertEquals("https://x.com/i/status/20", normalizeUrl("https://x.com/i/web/status/20"))
        assertEquals(
            "https://open.substack.com/pub/a/p/b",
            normalizeUrl("https://open.substack.com/pub/a/p/b?r=x&utm_medium=web"),
        )
        assertEquals(
            "https://medium.com/@a/b-a64152b37c35?sk=friend",
            normalizeUrl("https://medium.com/@a/b-a64152b37c35?source=app&sk=friend"),
        )
    }

    @Test
    fun `keeps the parameters that a website needs`() {
        assertEquals(
            "https://a.com/p?id=7#top",
            normalizeUrl("https://a.com/p?utm_source=x&id=7&fbclid=y#top"),
        )
    }

    @Test
    fun `names the source without false matches`() {
        assertEquals("Instagram", sourceOf("https://www.instagram.com/reel/a/"))
        assertEquals("YouTube", sourceOf("https://youtube.com/shorts/a"))
        assertEquals("Twitter", sourceOf("https://x.com/a/status/1"))
        assertEquals("netflix.com", sourceOf("https://www.netflix.com/a"))
        assertEquals("Substack", sourceOf("https://a.substack.com/p/b"))
        assertEquals("Medium", sourceOf("https://a.medium.com/b"))
        assertEquals("notyoutube.com", sourceOf("https://notyoutube.com/a"))
    }

    @Test
    fun `reads preview tags and falls back to the page title`() {
        val full = parsePage(
            "https://a.com/p",
            Jsoup.parse(
                """<title>T</title><meta property="og:title" content="Pasta &amp; sauce">
                <meta name="description" content="D"><meta property="og:image" content="/i.jpg">""",
                "https://a.com/p",
            ),
        )
        assertEquals("Pasta & sauce", full.title)
        assertEquals("https://a.com/i.jpg", full.imageUrl)
        val details = JSONObject(full.details)
        assertEquals("a.com", details.getString("source"))
        assertEquals("D", details.getString("description"))
        assertFalse(details.has("keywords"))
        assertEquals("T", parsePage("https://a.com/p", Jsoup.parse("<title>T</title>")).title)
        assertNull(parsePage("https://a.com/p", Jsoup.parse("<p>x</p>")).title)
    }

    private fun reel(caption: String) = Jsoup.parse(
        """<meta property="og:title" content='Jeremy on Instagram: "$caption"'>
        <meta property="og:url" content="https://www.instagram.com/scheckeats/reel/CR1uysbiA4y/">
        <meta property="og:image" content="https://a.com/i.jpg">""",
    )

    @Test
    fun `uses the hashtags of a reel first, then the description and the thumbnail`() {
        val preview = parseInstagram(reel("Wait for it #pasta #FYP #viralreels\n#homemade_pasta"), "I cook")
        val (first, second) = evidenceSteps(preview.details)
        val details = JSONObject(first)
        assertEquals("""["pasta","homemade_pasta"]""", details.getJSONArray("hashtags").toString())
        assertFalse(details.has("description"))
        assertFalse(details.has("title"))
        assertEquals("Jeremy @scheckeats", details.getJSONObject("account").getString("name"))
        assertEquals("I cook", details.getJSONObject("account").getString("bio"))
        assertFalse(needsThumbnail(first))
        assertEquals("Wait for it", JSONObject(second).getString("description"))
        assertFalse(JSONObject(second).has("hashtags"))
        assertTrue(needsThumbnail(second))
    }

    @Test
    fun `uses the description and the thumbnail of a reel without useful hashtags`() {
        val preview = parseInstagram(reel("Cinnamon \"matcha\" latte #fyp #reelsindia".replace("\"", "&quot;")), null)
        val details = JSONObject(preview.details)
        assertEquals("Cinnamon \"matcha\" latte", details.getString("description"))
        assertFalse(details.has("hashtags"))
        assertFalse(details.getJSONObject("account").has("bio"))
        assertEquals(listOf(preview.details), evidenceSteps(preview.details))
        assertTrue(needsThumbnail(preview.details))
    }

    @Test
    fun `removes only general hashtags`() {
        val text = "#fyp #ForYouPage #trendingreels #explorepage #2026 #explorejapan #cookingreels #दिल्ली"
        assertEquals(listOf("explorejapan", "cookingreels", "दिल्ली"), usefulHashtags(text))
    }

    @Test
    fun `reads the bio from an Instagram profile`() {
        val profile = Jsoup.parse(
            """<meta property="og:description" content="1M Followers - See Instagram photos">
            <meta name="description" content='1M Followers, 2 Posts - Jo (@jo) on Instagram: "Chef. &quot;Eat&quot; well"'>""",
        )
        assertEquals("""Chef. "Eat" well""", parseInstagramBio(profile))
    }

    @Test
    fun `reads a tweet`() {
        val html = """<blockquote><p>New Moon photos <a href=\"https://t.co/x\">pic.twitter.com/x</a></p>&mdash; NASA</blockquote>"""
        val preview = parseTweet(
            """{"author_name":"NASA","author_url":"https:\/\/x.com\/NASA","html":"$html"}""",
        )
        assertEquals("New Moon photos", preview.title)
        val details = JSONObject(preview.details)
        assertEquals("New Moon photos", details.getString("description"))
        assertEquals("NASA @NASA", details.getJSONObject("account").getString("name"))
    }

    @Test
    fun `finds the Medium feed of the author`() {
        assertEquals("https://medium.com/feed/@a", mediumFeedUrl("https://medium.com/@a/b-a64152b37c35"))
        assertEquals("https://medium.com/feed/@a", mediumFeedUrl("https://a.medium.com/b-a64152b37c35"))
        assertNull(mediumFeedUrl("https://medium.com/p/a64152b37c35"))
    }

    @Test
    fun `reads a Medium post from the feed or from the address`() {
        val url = "https://medium.com/@a/software-2-0-a64152b37c35"
        val feed = Jsoup.parse(
            """<rss><channel><item><title><![CDATA[Software 2.0]]></title>
            <guid>https://medium.com/p/a64152b37c35</guid><category><![CDATA[programming]]></category>
            <dc:creator><![CDATA[Andrej]]></dc:creator>
            <content:encoded><![CDATA[<p>Text</p><img src="https://a.com/i.png">]]></content:encoded>
            </item></channel></rss>""",
            Parser.xmlParser(),
        )
        val preview = parseMedium(url, feed)
        assertEquals("Software 2.0", preview.title)
        assertEquals("https://a.com/i.png", preview.imageUrl)
        val details = JSONObject(preview.details)
        assertEquals("""["programming"]""", details.getJSONArray("tags").toString())
        assertEquals("Text", details.getString("description"))
        assertEquals("Andrej", details.getJSONObject("account").getString("name"))
        assertEquals("software 2 0", parseMedium(url, null).title)
        assertNull(parseMedium("https://medium.com/p/a64152b37c35", null).title)
    }

    @Test
    fun `reads a Substack post on a custom domain`() {
        val page = Jsoup.parse(
            """<title>T</title><link href="https://substackcdn.com/a.css"><meta name="author" content="Scott">
            <script type="application/ld+json">{"publisher":{"name":"Codex","description":"About"}}</script>""",
        )
        val details = JSONObject(parsePage("https://www.codex.com/p/t", page).details)
        assertEquals("Substack", details.getString("source"))
        assertEquals("Scott", details.getString("author"))
        assertEquals("Codex", details.getJSONObject("publication").getString("name"))
    }

    @Test
    fun `builds the AI request`() {
        val categories = mapOf("Travel" to "Trips", "Mine" to null)
        val body = JSONObject(buildRequest("""{"source":"a.com"}""", null, categories))
        val question = body.getJSONObject("questions").getJSONObject("category")
        assertEquals("choice", question.getString("type"))
        assertEquals("Trips", question.getJSONObject("criteria").getString("Travel"))
        assertTrue(question.getJSONObject("criteria").isNull("Mine"))
        assertFalse("thumbnail" in question.getString("instructions"))
        assertEquals("a.com", body.getJSONObject("state").getString("source"))
    }

    @Test
    fun `adds the thumbnail to the AI request`() {
        val body = JSONObject(buildRequest("""{"source":"Instagram"}""", byteArrayOf(1), mapOf("A" to null)))
        val instructions =
            body.getJSONObject("questions").getJSONObject("category").getString("instructions")
        assertTrue("Prefer the description over the thumbnail" in instructions)
        val image = body.getJSONArray("state").getJSONObject(2).getJSONObject("image_url")
        assertEquals("data:image/jpeg;base64,AQ==", image.getString("url"))
    }

    @Test
    fun `reads the AI answer`() {
        val response = """{"model":"m","answers":{"category":{"type":"choice",
            "choice":"Travel","confidence":0.9,"probabilities":{"Travel":0.9,"Other":0.1}}},
            "usage":{"input_tokens":1,"output_tokens":1}}"""
        assertEquals("Travel", parseChoice(response))
    }
}
