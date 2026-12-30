# Interests

Interests is an Android app that saves links and sorts them into categories.
You share a link from another app, and an AI model selects the category. You can correct it.

The app works with Instagram, YouTube, Twitter, Substack, Medium and other websites.

## Features

- Save a link from the Android share menu.
- See the title, the thumbnail and the category of each link.
- Filter the links by category.
- Change a category, or add a new one.
- Save each link only one time. The app removes tracking data from the address.

The app has no account and no server. It keeps your links on your phone.

## Install

You need Android 8.0 or later, JDK 21 and the Android SDK (platform 37.2).

1. Build the app:

   ```bash
   ./gradlew assembleDebug
   ```

2. Copy `app/build/outputs/apk/debug/app-debug.apk` to your phone.
3. Open the file on your phone and install it.

If the build does not find the Android SDK, set `ANDROID_HOME`, or set `sdk.dir` in `local.properties`.

## Set up the AI

1. Create an API key at [openrouter.ai/settings/keys](https://openrouter.ai/settings/keys).
2. Open the app and tap **Settings**.
3. Enter the key and tap **Save**.

The app uses the free model `perplexity/pplx-decider-flash-v1.3:free`.
OpenRouter sets a daily limit for free models. To use a different decision model, change `MODEL` in `Classifier.kt`.

## Use

1. Open a reel, a video or a page in any app.
2. Tap **Share** and select **Interests**.
3. Open Interests to see the link and its category.

To correct a link, tap **⋮** and then **Change category**.
If a link is unsorted, tap **⋮** and then **Try again**.

## How the app selects a category

The app reads the public preview of the link. It then sends this evidence to the AI:

| Source | Evidence |
|---|---|
| Instagram | Hashtags, account name and bio |
| YouTube | Title, description, keywords, channel name |
| Twitter | Tweet text, account name |
| Substack | Title, description, author, publication |
| Medium | Title, tags, first 500 characters, author |
| Other websites | Address, title, description, keywords |

For Instagram, the app removes general hashtags such as `#fyp` and `#viral`.
If no useful hashtags remain, or if the AI selects "Other", the app sends the description and the thumbnail instead of the hashtags.

## Privacy

- The app sends the evidence in the table to OpenRouter and to the provider of the model.
- The app gets the previews directly from each website.
- Android can include your saved links in its own backup, if backup is on.
- The API key stays in the private storage of the app. It is not in Android backups. The app sends it only to OpenRouter.

## Limits

- Private posts have no preview, so you select the category yourself.
- Twitter gives no bio and no images without a login.
- The Medium feed has only the newest posts. For an older post, the app uses the title from the address.
- A website can change its preview data at any time. The preview of that website can then stop.

## Development

Run the unit tests:

```bash
./gradlew testDebugUnitTest
```

The code is in `app/src/main/java/app/interests`:

| File | Function |
|---|---|
| `ShareActivity.kt` | Receives a link from the share menu |
| `SaveWorker.kt` | Gets the preview and the category in the background |
| `Links.kt` | Cleans the address and finds the source |
| `Preview.kt` | Gets the preview and makes the evidence for the AI |
| `Hashtags.kt` | Removes general hashtags |
| `Classifier.kt` | Sends the request to OpenRouter |
| `Store.kt` | Keeps the links, the categories and the settings |
| `MainActivity.kt` | Shows the app screen |

## License

This project uses the [MIT License](LICENSE).
