package app.interests

private val HASHTAG = Regex("""#([\p{L}\p{M}\p{N}_]+)""")

// These words only help a post to get more views. They do not tell what the post is about.
private const val GENERAL_WORDS =
    "fyp|fypage|foryou|foryoupage|foru|viral|virals|virality|trending|trend|trends|explore|explorepage|" +
        "explorar|page|reel|reels|reelsinstagram|reelitfeelit|insta|instagram|instagood|instadaily|" +
        "instamood|ig|igers|igdaily|video|videos|post|posts|postoftheday|photooftheday|picoftheday|" +
        "follow|followme|followforfollow|followers|like|likes|likeforlike|like4like|share|save|comment|" +
        "love|daily|new|tiktok|shorts|creator|contentcreator|ad|ads|sponsored|gifted|collab|influencer|" +
        "partner|algorithm"

// A general hashtag is one general word, or some of them together, such as #viralreelsindia.
private val GENERAL_HASHTAG = Regex("""(?:$GENERAL_WORDS|_|\d)+(?:india)?""", RegexOption.IGNORE_CASE)

fun usefulHashtags(text: String): List<String> =
    HASHTAG.findAll(text).map { it.groupValues[1] }.filterNot(GENERAL_HASHTAG::matches).distinct().toList()

fun removeHashtags(text: String): String = text.replace(HASHTAG, "").trim()
