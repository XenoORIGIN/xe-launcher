package com.xenoorigin.xelauncher.news

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import com.xenoorigin.xelauncher.settings.ui.SettingsHeader
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.xenoorigin.xelauncher.R
import com.xenoorigin.xelauncher.design.GlassIconButton
import com.xenoorigin.xelauncher.design.GlassPillButton
import com.xenoorigin.xelauncher.design.GlassSwitch
import com.xenoorigin.xelauncher.design.LocalXeScheme
import com.xenoorigin.xelauncher.design.XeRow
import com.xenoorigin.xelauncher.design.XeType
import com.xenoorigin.xelauncher.settings.ui.SettingsGroup
import com.xenoorigin.xelauncher.settings.ui.SettingsPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The unread dot: a strong blue that reads on the sea glass in the dark and the light theme (the pale accent did not). */
val NewsUnreadDot = Color(0xFF0A84FF)

/** "en" or "th": the language Xenion is showing. */
@Composable
fun newsLang(): String = stringResource(R.string.news_lang)

/** The settings route a News notification asks for: "news/<id>" for one post, "news" for the list, else null. */
fun newsRoute(intent: Intent?): String? {
    intent ?: return null
    intent.getStringExtra(NewsNotifier.EXTRA_NEWS_ID)?.takeIf { it.isNotBlank() }?.let { return "news/$it" }
    return if (intent.getBooleanExtra(NewsNotifier.EXTRA_NEWS_LIST, false)) "news" else null
}

fun newsDate(published: Instant?, lang: String): String? = published?.let {
    runCatching { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.forLanguageTag(lang)).withZone(ZoneId.systemDefault()).format(it) }.getOrNull()
}

/**
 * Settings → News: the "News notifications" switch and every post, newest first. The posts are a lazy list, so
 * only the rows on screen are drawn (and their covers loaded). [onShown] runs once when the page opens.
 */
@Composable
fun NewsList(
    items: List<NewsItem>,
    unreadIds: Set<String>,
    onOpen: (NewsItem) -> Unit,
    onBack: () -> Unit,
    notifyOn: Boolean? = null,
    onNotify: (Boolean) -> Unit = {},
    onShown: suspend () -> Unit = {},
) {
    val lang = newsLang()
    val scheme = LocalXeScheme.current
    LaunchedEffect(Unit) { onShown() }
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "header") { SettingsHeader(stringResource(R.string.news), onBack) }
        if (notifyOn != null) item(key = "switch") {
            SettingsGroup {
                XeRow(stringResource(R.string.news_notify), icon = R.drawable.ti_bell, iconTint = com.xenoorigin.xelauncher.settings.ui.RowColors.Red, subtitle = stringResource(R.string.news_notify_desc)) {
                    GlassSwitch(notifyOn, onNotify, Modifier.testTag("news_notify_switch"))
                }
            }
        }
        if (items.isEmpty()) item(key = "empty") {
            SettingsGroup { Text(stringResource(R.string.news_empty), Modifier.padding(vertical = 18.dp), style = XeType.Body, color = scheme.textSecondary) }
        }
        items(items, key = { it.id }) { item ->
            // the same sea glass as the other settings cards
            com.xenoorigin.xelauncher.settings.ui.SeaGlass(RoundedCornerShape(26.dp), Modifier.fillMaxWidth()) {
                Box(Modifier.padding(horizontal = 16.dp)) { NewsRow(item, lang, item.id in unreadIds) { onOpen(item) } }
            }
        }
    }
}

@Composable
private fun NewsRow(item: NewsItem, lang: String, unread: Boolean, onClick: () -> Unit) {
    val scheme = LocalXeScheme.current
    Row(
        Modifier.testTag("news_row_${item.id}").fillMaxWidth().heightIn(min = 72.dp)
            .clickable(remember { MutableInteractionSource() }, null) { com.xenoorigin.xelauncher.sound.XeSound.tap(); onClick() }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(scheme.text.copy(alpha = .08f)), contentAlignment = Alignment.Center) {
            val cover = item.cover
            if (cover != null) NetImage(NewsFeed.mediaUrl(cover), Modifier.fillMaxSize(), NewsImages.ROW_PX)
            else Icon(painterResource(if (item.clip != null) R.drawable.ti_player_play else R.drawable.ti_news), null, Modifier.size(26.dp), tint = scheme.textSecondary)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.text(item.title, lang), style = XeType.Headline, color = scheme.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            newsDate(item.published, lang)?.let { Text(it, style = XeType.Caption, color = scheme.textSecondary) }
        }
        if (unread) Box(Modifier.padding(start = 10.dp).size(10.dp).background(NewsUnreadDot, CircleShape).testTag("news_unread_dot"))
    }
}

/** One post: its clip (or cover), title, date, text and button link. Opening it marks it read ([onRead]). */
@Composable
fun NewsPage(
    item: NewsItem,
    lang: String,
    player: @Composable (url: String) -> Unit = { ClipPlayer(it, item.cover?.let(NewsFeed::mediaUrl)) },
    onLink: (String) -> Unit,
    onBack: () -> Unit,
    onRead: (String) -> Unit = {},
) {
    val scheme = LocalXeScheme.current
    LaunchedEffect(item.id) { onRead(item.id) }
    SettingsPage(stringResource(R.string.news), onBack) {
        val clip = item.clip
        val cover = item.cover
        val media = Modifier.fillMaxWidth().aspectRatio(16 / 9f).clip(RoundedCornerShape(22.dp))
        if (clip != null) Box(media.background(Color.Black).testTag("news_clip")) { player(NewsFeed.mediaUrl(clip)) }
        else if (cover != null) NetImage(NewsFeed.mediaUrl(cover), media, NewsImages.PAGE_PX)
        if (clip != null || cover != null) Spacer(Modifier.height(10.dp))
        // the words sit on the same sea glass as the other settings cards, so they read over the busiest sky
        SettingsGroup {
            Column(Modifier.padding(vertical = 14.dp).testTag("news_text"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(item.text(item.title, lang), style = XeType.Title, color = scheme.text)
                newsDate(item.published, lang)?.let { Text(it, style = XeType.Caption, color = scheme.textSecondary) }
                Spacer(Modifier.height(6.dp))
                Text(item.text(item.body, lang), style = XeType.Body, color = scheme.text)
            }
        }
        item.linkUrl?.let { url ->
            Spacer(Modifier.height(12.dp))
            GlassPillButton(
                item.text(item.linkLabel, lang).ifEmpty { stringResource(R.string.news_open) }, { onLink(url) },
                Modifier.fillMaxWidth().testTag("news_link"), icon = R.drawable.ti_external_link,
            )
        }
    }
}

/**
 * A news clip, streamed. Nothing loads or plays until the play button is pressed; then it plays with sound and
 * the usual controls. It pauses when Xenion goes to the background and is released when the page closes.
 * A clip that can't be played (missing, no network) shows a short message instead.
 */
@Composable
fun ClipPlayer(url: String, cover: String? = null) {
    var started by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            failed -> Text(
                stringResource(R.string.news_clip_error), Modifier.testTag("news_clip_error").padding(24.dp),
                style = XeType.Body, color = Color.White.copy(alpha = .85f),
            )
            !started -> {
                if (cover != null) NetImage(cover, Modifier.fillMaxSize(), NewsImages.PAGE_PX)
                GlassIconButton(R.drawable.ti_player_play, stringResource(R.string.news_play), { started = true }, Modifier.testTag("news_clip_play"), size = 64.dp)
            }
            else -> {
                val ctx = LocalContext.current
                val player = remember(url) {
                    newsPlayer(ctx).apply {
                        addListener(object : Player.Listener {
                            override fun onPlayerError(error: PlaybackException) { failed = true }
                        })
                        setMediaItem(MediaItem.fromUri(url))
                        playWhenReady = true
                        prepare()
                    }
                }
                val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
                DisposableEffect(player, lifecycle) {
                    val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) player.pause() }
                    lifecycle.addObserver(obs)
                    onDispose { lifecycle.removeObserver(obs); player.release() }
                }
                AndroidView({ PlayerView(it).apply { this.player = player; useController = true } }, Modifier.fillMaxSize())
            }
        }
    }
}

/** A player for news clips: played as a film, pausing other audio while it plays (and pausing for calls). */
fun newsPlayer(ctx: Context): ExoPlayer = ExoPlayer.Builder(ctx)
    .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
    .setHandleAudioBecomingNoisy(true)
    .build()

/** A picture from the website (cover), decoded at about [maxPx] on its long side; nothing while it loads or when it can't. */
@Composable
fun NetImage(url: String, modifier: Modifier = Modifier, maxPx: Int = NewsImages.PAGE_PX) {
    val ctx = LocalContext.current
    val image by produceState<ImageBitmap?>(NewsImages.cached(url, maxPx), url, maxPx) {
        if (value == null) value = withContext(Dispatchers.IO) { NewsImages.load(ctx, url, maxPx) }
    }
    image?.let { Image(it, null, modifier, contentScale = ContentScale.Crop) } ?: Box(modifier)
}

/**
 * Covers: the file (≤ 2 MB) is kept in the cache folder, and pictures decoded at the size they are shown
 * ([ROW_PX] in the list, [PAGE_PX] on a post) are kept in memory up to [MEMORY_BYTES].
 */
object NewsImages {
    const val ROW_PX = 256
    const val PAGE_PX = 1080
    const val MEMORY_BYTES = 8 * 1024 * 1024
    private val memory = object : android.util.LruCache<String, ImageBitmap>(MEMORY_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    fun memoryBytes(): Int = memory.size()
    fun clearMemory() = memory.evictAll()

    fun cached(url: String, maxPx: Int): ImageBitmap? = memory.get("$maxPx@$url")

    fun load(ctx: Context, url: String, maxPx: Int): ImageBitmap? = runCatching {
        val file = cacheFile(ctx, url)
        val bytes = if (file.exists()) file.readBytes() else download(url)?.also { runCatching { file.writeBytes(it) } }
        bytes?.let { decode(it, maxPx) }?.asImageBitmap()?.also { memory.put("$maxPx@$url", it) }
    }.getOrNull()

    /** Where the picture at [url] is kept on the phone. */
    fun cacheFile(ctx: Context, url: String): File =
        File(File(ctx.cacheDir, "news_img").apply { mkdirs() }, Integer.toHexString(url.hashCode()) + "_" + url.length)

    private fun download(url: String): ByteArray? = runCatching {
        (URL(url).openConnection() as HttpURLConnection).run {
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("User-Agent", "XeLauncher")
            try { if (responseCode == 200) NewsNotifier.readCapped(inputStream, NewsNotifier.MAX_COVER_BYTES) else null } finally { disconnect() }
        }
    }.getOrNull()

    /**
     * [bytes] decoded no bigger than [maxPx] on the long side: read at a power-of-two fraction first (so a big
     * photo never sits in memory at full size), then scaled to fit. Null when it isn't a picture.
     */
    fun decode(bytes: ByteArray, maxPx: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val long = maxOf(bounds.outWidth, bounds.outHeight)
        if (long <= 0) return@runCatching null
        var sample = 1
        while (long / (sample * 2) >= maxPx) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return@runCatching null
        val now = maxOf(bmp.width, bmp.height)
        if (now <= maxPx) bmp
        else {
            val f = maxPx.toFloat() / now
            Bitmap.createScaledBitmap(bmp, (bmp.width * f).toInt().coerceAtLeast(1), (bmp.height * f).toInt().coerceAtLeast(1), true).also { if (it !== bmp) bmp.recycle() }
        }
    }.getOrNull()
}
