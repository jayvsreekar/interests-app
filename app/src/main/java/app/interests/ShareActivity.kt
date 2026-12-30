package app.interests

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/** Receives a link from the share menu, saves it, and closes immediately. */
class ShareActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra(Intent.EXTRA_TEXT)?.let(::extractUrl)?.let(::normalizeUrl)
        val message = if (url == null) {
            "No link found"
        } else {
            val id = Store.get(this).add(url)
            if (id != null) SaveWorker.start(this, id)
            if (id != null) "Saved to Interests" else "Already in Interests"
        }
        Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        finish()
    }
}
