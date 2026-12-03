package com.xenoorigin.xelauncher.news

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.xenoorigin.xelauncher.MainActivity
import com.xenoorigin.xelauncher.R
import com.xenoorigin.xelauncher.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/**
 * Reads the news feed now and then and announces new posts with one notification: the post itself, or
 * "N new posts" when several arrived together. Nothing is shown, and nothing is said, when the feed can't be read.
 */
class NewsNotifier(
    private val settings: SettingsStore,
    private val store: NewsStore,
    private val fetch: suspend () -> List<NewsItem>? = { NewsFeed.fetch() },
    /** Shows the notification; true only when it was really shown (false while Android blocks Xenion's notifications). */
    private val post: (List<NewsItem>) -> Boolean,
    private val now: () -> Instant = Instant::now,
) {
    private val lock = Mutex()

    suspend fun checkNow() = lock.withLock {
        val items = fetch() ?: return@withLock
        withContext(Dispatchers.IO) {
            store.setItems(items)
            val s = settings.current()
            val seen = s.newsSeen.toSet()
            val t = now()
            val due = NewsLogic.toNotify(items, seen, s.newsFirstCheck, t)
            // Posts that will never be announced (old, quiet, or the switch is off) are remembered right away, so
            // they can't come back as a burst later. Due posts are remembered only once their notification is shown.
            val shown = when {
                due.isEmpty() -> emptyList()
                !s.newsNotify -> due
                runCatching { post(due) }.getOrDefault(false) -> due
                else -> emptyList()
            }
            val remember = items.filter { it.id !in seen && it !in due }.map { it.id } + shown.map { it.id }
            settings.update {
                it.copy(
                    newsSeen = if (remember.isEmpty()) it.newsSeen else NewsLogic.remember(it.newsSeen, remember),
                    newsFirstCheck = if (it.newsFirstCheck == 0L) t.toEpochMilli() else it.newsFirstCheck,
                )
            }
        }
    }

    /** Reads the news unless that was done in the last hour (by the wall clock); true when it did. */
    suspend fun checkIfDue(nowMs: Long = System.currentTimeMillis()): Boolean {
        var due = false
        settings.update {
            val gap = nowMs - it.newsLastCheck
            if (it.newsLastCheck != 0L && gap in 0 until MIN_GAP_MS) it else { due = true; it.copy(newsLastCheck = nowMs) }
        }
        if (due) runCatching { checkNow() }
        return due
    }

    companion object {
        const val MIN_GAP_MS = 60 * 60_000L
        const val CHANNEL_ID = "news"
        const val NOTIFICATION_ID = 7101
        const val MAX_COVER_BYTES = 2 * 1024 * 1024
        /** On MainActivity's intent: open this post's page. */
        const val EXTRA_NEWS_ID = "com.xenoorigin.xelauncher.NEWS_ID"
        /** On MainActivity's intent: open the News list. */
        const val EXTRA_NEWS_LIST = "com.xenoorigin.xelauncher.NEWS_LIST"

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, context.getString(R.string.news_channel), NotificationManager.IMPORTANCE_DEFAULT))
        }

        /** "en" or "th": the language Xenion is showing. */
        fun lang(context: Context): String = context.getString(R.string.news_lang)

        /** At most [max] bytes from [input], or null when there are more (then it stops reading). */
        fun readCapped(input: InputStream, max: Int): ByteArray? {
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            input.use {
                while (true) {
                    val n = it.read(buf); if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > max) return null
                }
            }
            return out.toByteArray()
        }

        private fun download(url: String): ByteArray? = runCatching {
            (URL(url).openConnection() as HttpURLConnection).run {
                connectTimeout = 10_000; readTimeout = 10_000
                setRequestProperty("User-Agent", "XeLauncher")
                try {
                    if (responseCode != 200 || contentLengthLong > MAX_COVER_BYTES) null else readCapped(inputStream, MAX_COVER_BYTES)
                } finally { disconnect() }
            }
        }.getOrNull()

        /** Opens Xenion on one post's page ([id]) or on the News list (null). */
        fun openIntent(context: Context, id: String?): PendingIntent {
            val i = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (id != null) i.putExtra(EXTRA_NEWS_ID, id) else i.putExtra(EXTRA_NEWS_LIST, true)
            return PendingIntent.getActivity(context, 7101 + (id?.hashCode() ?: 0) % 1000, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        /**
         * Posts the news notification. Must run off the main thread (it downloads the cover through [cover]).
         * One post: its title, text and cover picture. Several: "N new posts", opening the list.
         */
        fun systemPoster(context: Context, cover: (String) -> ByteArray? = ::download): (List<NewsItem>) -> Boolean = poster@{ items ->
            if (items.isEmpty() || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return@poster false
            ensureChannel(context)
            val lang = lang(context)
            val b = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            if (items.size == 1) {
                val item = items.single()
                val title = item.text(item.title, lang)
                val text = item.text(item.body, lang)
                b.setContentTitle(title).setContentText(text).setContentIntent(openIntent(context, item.id))
                val picture = item.cover?.let { c ->
                    cover(NewsFeed.mediaUrl(c))?.takeIf { it.size <= MAX_COVER_BYTES }
                        ?.let { bytes -> runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull() }
                }
                if (picture != null) {
                    b.setLargeIcon(picture).setStyle(NotificationCompat.BigPictureStyle().bigPicture(picture).bigLargeIcon(null as android.graphics.Bitmap?).setSummaryText(text))
                } else {
                    b.setStyle(NotificationCompat.BigTextStyle().bigText(text))
                }
            } else {
                val inbox = NotificationCompat.InboxStyle()
                items.take(5).forEach { inbox.addLine(it.text(it.title, lang)) }
                b.setContentTitle(context.getString(R.string.news_notif_many, items.size))
                    .setContentText(context.getString(R.string.news_notif_many_text))
                    .setStyle(inbox)
                    .setContentIntent(openIntent(context, null))
            }
            val nm = context.getSystemService(NotificationManager::class.java)
            runCatching { nm.notify(NOTIFICATION_ID, b.build()) }.isSuccess
        }
    }
}
