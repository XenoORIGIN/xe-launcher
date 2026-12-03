package com.xenoorigin.xelauncher.news

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.xenoorigin.xelauncher.MainActivity
import com.xenoorigin.xelauncher.xeGraph

/**
 * Where a News notification's tap lands. It isn't exported, so only Xenion's own notifications can reach it:
 * it asks Home for the post (or the list), brings Home up and closes. MainActivity, which other apps can start,
 * never reads news extras itself.
 */
class NewsOpenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        newsRoute(intent)?.let { xeGraph.openRequest.value = it }
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
