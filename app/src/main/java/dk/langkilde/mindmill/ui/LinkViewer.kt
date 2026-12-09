package dk.langkilde.mindmill.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.net.http.SslError
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageView
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import dk.langkilde.mindmill.remote.ChoiceOption
import dk.langkilde.mindmill.remote.ConnectionState
import dk.langkilde.mindmill.remote.LinkKind
import dk.langkilde.mindmill.remote.MacFile
import dk.langkilde.mindmill.remote.ReplyLink
import dk.langkilde.mindmill.remote.ReplyLinks
import dk.langkilde.mindmill.remote.ReplyParts
import dk.langkilde.mindmill.remote.text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import kotlin.math.ceil

/** Opens [url] outside the app, in whatever the phone opens links with; says so when nothing can. */
@Composable
fun rememberBrowserOpener(): (String) -> Unit {
    val app = LocalApp.current
    val context = LocalContext.current
    return remember(context) {
        { url ->
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
            } catch (_: ActivityNotFoundException) {
                app.done("No app on the phone opens this link.", error = true)
            }
        }
    }
}

fun linkKindIcon(kind: LinkKind): ImageVector = when (kind) {
    LinkKind.IMAGE -> Icons.Default.Image
    LinkKind.VIDEO -> Icons.Default.Movie
    LinkKind.PAGE -> Icons.Default.Language
}

/**
 * Under a reply the Mac sent no previews for: what it links to, each opening the viewer on its slide, and the files
 * it names on the Mac, which the phone can't fetch until the Mac's Mindmill serves previews.
 */
@Composable
fun LinkPreviewsCard(links: List<ReplyLink>, files: List<MacFile>, onOpen: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainer, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(end = 24.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Slideshow, contentDescription = null, tint = if (links.isEmpty()) cs.onSurfaceVariant else cs.primary,
                    modifier = Modifier.size(18.dp))
                Text(
                    when {
                        links.isEmpty() -> if (files.size == 1) "1 file on the Mac" else "${files.size} files on the Mac"
                        links.size == 1 -> "Preview 1 link"
                        else -> "Preview ${links.size} links"
                    },
                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp),
                )
            }
            links.forEachIndexed { i, l ->
                Row(
                    Modifier.fillMaxWidth().padding(top = 2.dp).clip(RoundedCornerShape(8.dp))
                        .clickable(onClickLabel = "Preview ${l.title}") { onOpen(i) }
                        .heightIn(min = 40.dp).padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(linkKindIcon(l.kind), contentDescription = null, tint = cs.primary, modifier = Modifier.size(16.dp))
                    Text(l.title, style = MaterialTheme.typography.bodySmall, color = cs.primary, modifier = Modifier.weight(1f).padding(start = 8.dp))
                }
            }
            files.forEach { f ->
                Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Computer, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    Text(
                        (f.title?.takeIf { it != f.name }?.let { "$it · " } ?: "") + "On the Mac: ${f.name}",
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                }
            }
            if (files.isNotEmpty()) {
                Text(
                    if (files.size == 1) "It can be viewed here once Mindmill on the Mac is updated."
                    else "They can be viewed here once Mindmill on the Mac is updated.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (links.isNotEmpty()) {
                FilledTonalButton(onClick = { onOpen(0) }, modifier = Modifier.padding(top = 8.dp)) {
                    Text(if (links.size == 1) "Look at it" else "Look at them")
                }
            }
        }
    }
}

/**
 * What a reply links to, one slide each, to swipe through: pictures to pinch and double-tap to zoom, videos to play,
 * pages in a web view. The reply is the last one in [session] whose text hashes to [reply]; the viewer starts on
 * slide [start]. A slide that shows one of the reply's options says which, and while the reply waits for an answer
 * it can choose that option, as the reply's own buttons do.
 */
@Composable
fun LinkViewerScreen(nav: Nav, session: String, reply: Int, start: Int) {
    val app = LocalApp.current
    val chats = app.liveChat.chats
    val chat = remember(session) { chats.acquire(session) }
    DisposableEffect(chat) { onDispose { chats.release(chat.id) } }
    val version by chat.version.collectAsState()
    val conn by app.connection.state.collectAsState()
    LaunchedEffect(chat, conn is ConnectionState.Connected) { if (!chat.loaded && conn is ConnectionState.Connected) chat.fetch() }
    LaunchedEffect(session) {
        app.events.collect { e -> if (e.name == "session.changed" && e.data.text("id") == session) chat.fetch() }
    }
    val items = remember(chat, version) { chat.log.items }
    val at = remember(items, reply) { items.indexOfLast { it.role == "assistant" && it.text.hashCode() == reply } }
    val text = items.getOrNull(at)?.text
    if (text == null) {
        if (chat.loaded) ListEmptyState("This reply isn't in the session any more.") else SkeletonRows(3)
        return
    }
    val links = remember(text) { ReplyLinks.of(text).links }
    if (links.isEmpty()) {
        ListEmptyState("This reply links to nothing the phone can show.")
        return
    }
    val options = remember(text) { ReplyLinks.choicesOf(text)?.options.orEmpty() }
    val trailing = remember(text) { ReplyParts.trailing(text) }
    val answerable = remember(chat, version) { ReplyParts.activeIndex(items, chat.log.busy) == at } && sendLock() == null
    val choosable = if (answerable) trailing?.options.orEmpty() else emptyList()
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    LinkSlides(
        links, start, options,
        canChoose = { o -> o in choosable },
        sending = sending,
        onChoose = { o ->
            val choices = trailing ?: return@LinkSlides
            sending = true
            scope.launch {
                try {
                    chat.send(ReplyParts.answer(choices, listOf(o)))
                    nav.back()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    app.notSent(e)
                } finally {
                    sending = false
                }
            }
        },
    )
}

@Composable
private fun LinkSlides(
    links: List<ReplyLink>, start: Int, options: List<ChoiceOption>,
    canChoose: (ChoiceOption) -> Boolean, sending: Boolean, onChoose: (ChoiceOption) -> Unit,
) {
    val pager = rememberPagerState(initialPage = start.coerceIn(0, links.lastIndex)) { links.size }
    val scope = rememberCoroutineScope()
    val openOutside = rememberBrowserOpener()
    var zoomed by remember { mutableStateOf(false) }
    LaunchedEffect(pager.currentPage) { zoomed = false }
    val page = pager.currentPage.coerceIn(0, links.lastIndex)
    Column(Modifier.fillMaxSize()) {
        SlideBar(
            links[page], page, links.size,
            onPrevious = { scope.launch { pager.animateScrollToPage(page - 1) } },
            onNext = { scope.launch { pager.animateScrollToPage(page + 1) } },
            onOpen = { openOutside(links[page].url) },
        )
        HorizontalPager(
            pager, Modifier.weight(1f).fillMaxWidth(), pageSpacing = 12.dp, userScrollEnabled = !zoomed,
            key = { links[it].url },
        ) { i ->
            val link = links[i]
            val option = remember(link, options) { ReplyLinks.optionFor(link.title, link.url, options) }
            Column(Modifier.fillMaxSize()) {
                if (option != null) OptionStrip(option, canChoose(option), sending) { onChoose(option) }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Slide(link, onZoomed = { if (i == pager.currentPage) zoomed = it }, onOpen = { openOutside(link.url) })
                }
            }
        }
    }
}

/** The slide's title and site, where it is in the slideshow, and the way out to the browser. */
@Composable
private fun SlideBar(link: ReplyLink, page: Int, count: Int, onPrevious: () -> Unit, onNext: () -> Unit, onOpen: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Crossfade(link, animationSpec = tween(200), label = "slide", modifier = Modifier.weight(1f)) { l ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(linkKindIcon(l.kind), contentDescription = null, tint = cs.primary, modifier = Modifier.size(20.dp))
                Column(Modifier.padding(start = 8.dp)) {
                    Text(l.title, style = MaterialTheme.typography.titleSmall)
                    siteOf(l.url)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant) }
                }
            }
        }
        Text("${page + 1}/$count", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
        if (count > 1) {
            IconButton(onClick = onPrevious, enabled = page > 0) { Icon(Icons.Default.ChevronLeft, contentDescription = "Previous") }
            IconButton(onClick = onNext, enabled = page < count - 1) { Icon(Icons.Default.ChevronRight, contentDescription = "Next") }
        }
        IconButton(onClick = onOpen) { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open in browser") }
    }
}

private fun siteOf(url: String): String? = runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull()?.takeIf { it.isNotBlank() }

/** Which of the reply's options this slide shows, and, while the reply waits for an answer, a button to choose it. */
@Composable
private fun OptionStrip(option: ChoiceOption, canChoose: Boolean, sending: Boolean, onChoose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        ChipFlow(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Column(Modifier.heightIn(min = 40.dp), verticalArrangement = Arrangement.Center) {
                Text("Option", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                Text(option.label + if (option.recommended) " · Recommended" else "", style = MaterialTheme.typography.bodyMedium)
            }
            if (canChoose) {
                Button(onClick = onChoose, enabled = !sending) {
                    Crossfade(sending, animationSpec = tween(180), label = "choose") { s -> Text(if (s) "Sending…" else "Choose ${option.label}") }
                }
            }
        }
    }
}

@Composable
private fun Slide(link: ReplyLink, onZoomed: (Boolean) -> Unit, onOpen: () -> Unit) {
    when (link.kind) {
        LinkKind.IMAGE -> ImageSlide(link, onZoomed, onOpen)
        LinkKind.VIDEO -> WebSlide(link.url, videoPage(link.url), onOpen)
        LinkKind.PAGE -> WebSlide(link.url, null, onOpen)
    }
}

private sealed interface Picture {
    data object Loading : Picture
    data class Still(val bitmap: ImageBitmap) : Picture
    data class Moving(val drawable: Drawable) : Picture
    /** An SVG, which the web view draws. */
    data object Vector : Picture
    /** Not a picture after all: the link shows as a page. */
    data object Page : Picture
    data class Failed(val why: String) : Picture
}

@Composable
private fun ImageSlide(link: ReplyLink, onZoomed: (Boolean) -> Unit, onOpen: () -> Unit) {
    var attempt by remember(link.url) { mutableIntStateOf(0) }
    var picture by remember(link.url) { mutableStateOf<Picture>(Picture.Loading) }
    LaunchedEffect(link.url, attempt) {
        picture = Picture.Loading
        picture = loadPicture(link.url)
    }
    Crossfade(picture, animationSpec = tween(220), label = "picture") { p ->
        when (p) {
            Picture.Loading -> Column(Modifier.fillMaxSize()) {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp))
                Text("Loading the picture…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp))
            }
            is Picture.Still -> Zoomable(onZoomed) {
                Image(p.bitmap, contentDescription = link.title, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
            is Picture.Moving -> Zoomable(onZoomed) {
                AndroidView(
                    factory = { ctx ->
                        ImageView(ctx).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            contentDescription = link.title
                            setImageDrawable(p.drawable)
                            (p.drawable as? AnimatedImageDrawable)?.start()
                        }
                    },
                    onRelease = { (p.drawable as? AnimatedImageDrawable)?.stop() },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Picture.Vector -> WebSlide(link.url, picturePage(link.url), onOpen)
            Picture.Page -> WebSlide(link.url, null, onOpen)
            is Picture.Failed -> SlideProblem("Couldn't load the picture", p.why, onOpen) { attempt++ }
        }
    }
}

private val pictureClient: OkHttpClient by lazy {
    OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).callTimeout(60, TimeUnit.SECONDS).build()
}

private const val MAX_PICTURE_BYTES = 40L * 1024 * 1024
private const val MAX_SIDE = 4096

private suspend fun loadPicture(url: String): Picture = withContext(Dispatchers.IO) {
    try {
        pictureClient.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) return@withContext Picture.Failed("The site answered ${r.code}.")
            val type = r.header("Content-Type").orEmpty().lowercase()
            when {
                "svg" in type || (type.isEmpty() && url.substringBefore('?').lowercase().endsWith(".svg")) -> Picture.Vector
                type.startsWith("text/") || type.contains("html") -> Picture.Page
                r.body.contentLength() > MAX_PICTURE_BYTES -> Picture.Failed("It's too big to show here.")
                else -> decode(r.body.bytes())
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Picture.Failed(e.message ?: "It couldn't be fetched.")
    }
}

private fun decode(bytes: ByteArray): Picture = try {
    val drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val longest = maxOf(info.size.width, info.size.height)
        if (longest > MAX_SIDE) decoder.setTargetSampleSize(ceil(longest / MAX_SIDE.toDouble()).toInt())
    }
    when (drawable) {
        is BitmapDrawable -> Picture.Still(drawable.bitmap.let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }.asImageBitmap())
        else -> Picture.Moving(drawable)
    }
} catch (_: Exception) {
    Picture.Page
}

/**
 * Pinch to zoom (up to 5×) and pan, double-tap to zoom in where tapped or back out. At 1× one finger is left to the
 * slideshow, so swiping still moves between slides; zoomed in, it pans, and [onZoomed] tells the slideshow to stay.
 */
@Composable
private fun Zoomable(onZoomed: (Boolean) -> Unit, content: @Composable () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val scope = rememberCoroutineScope()
    val zoomedIn = scale > 1.01f
    LaunchedEffect(zoomedIn) { onZoomed(zoomedIn) }
    fun bounded(o: Offset, s: Float, size: IntSize): Offset {
        val x = size.width * (s - 1f) / 2f
        val y = size.height * (s - 1f) / 2f
        return Offset(o.x.coerceIn(-x, x), o.y.coerceIn(-y, y))
    }
    Box(
        Modifier.fillMaxSize().clipToBounds()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { tap ->
                    val fromScale = scale
                    val fromOffset = offset
                    val toScale = if (fromScale > 1.01f) 1f else 2.5f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val toOffset = if (toScale == 1f) Offset.Zero else bounded((center - tap) * (toScale - 1f), toScale, size)
                    scope.launch {
                        animate(0f, 1f, animationSpec = tween(260)) { t, _ ->
                            scale = lerp(fromScale, toScale, t)
                            offset = lerp(fromOffset, toOffset, t)
                        }
                    }
                })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers > 1 || scale > 1.01f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = false)
                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                            val k = if (centroid == Offset.Unspecified) Offset.Zero else centroid - Offset(size.width / 2f, size.height / 2f)
                            offset = bounded((offset - k) * (newScale / scale) + k + pan, newScale, size)
                            scale = newScale
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    if (scale <= 1.01f) {
                        scale = 1f
                        offset = Offset.Zero
                    }
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    ) { content() }
}

/**
 * A web view filling the slide: [url] itself, or [html] (a small page around a video or SVG) with [url] as its base.
 * A thin bar shows it loading; when the page can't load, the slide says why and offers the browser.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebSlide(url: String, html: String?, onOpen: () -> Unit) {
    var progress by remember(url) { mutableIntStateOf(0) }
    var failed by remember(url) { mutableStateOf<String?>(null) }
    var attempt by remember(url) { mutableIntStateOf(0) }
    val openOutside = rememberBrowserOpener()
    val loading = progress < 100 && failed == null
    val barAlpha by animateFloatAsState(if (loading) 1f else 0f, tween(300), label = "loading")
    Column(Modifier.fillMaxSize()) {
        LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth().height(3.dp).alpha(barAlpha))
        Crossfade(failed, animationSpec = tween(220), label = "page", modifier = Modifier.weight(1f)) { why ->
            if (why != null) {
                SlideProblem("Couldn't open the page", why, onOpen) {
                    failed = null
                    progress = 0
                    attempt++
                }
            } else key(attempt) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView, newProgress: Int) { progress = newProgress }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val scheme = request.url.scheme?.lowercase()
                                    if (scheme == "http" || scheme == "https") return false
                                    openOutside(request.url.toString())
                                    return true
                                }

                                override fun onPageFinished(view: WebView, url: String?) { progress = 100 }

                                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                    if (request.isForMainFrame) failed = error.description?.toString()?.takeIf { it.isNotBlank() } ?: "It didn't load."
                                }

                                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                                    if (request.isForMainFrame && html == null && errorResponse.statusCode >= 400) {
                                        failed = "The site answered ${errorResponse.statusCode}."
                                    }
                                }

                                @SuppressLint("WebViewClientOnReceivedSslError")
                                override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                                    handler.cancel()
                                    failed = "Its certificate isn't trusted."
                                }
                            }
                            if (html != null) loadDataWithBaseURL(url, html, "text/html", "utf-8", null) else loadUrl(url)
                        }
                    },
                    onRelease = { it.stopLoading(); it.destroy() },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/** A slide that couldn't show: what went wrong, the browser, and another try. Top-aligned, like every empty state. */
@Composable
private fun SlideProblem(title: String, why: String, onOpen: () -> Unit, onRetry: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = cs.error, modifier = Modifier.size(20.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp))
        }
        Text(why, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        ChipFlow(Modifier.padding(top = 4.dp)) {
            Button(onClick = onOpen) { Text("Open in browser") }
            OutlinedButton(onClick = onRetry) { Text("Try again") }
        }
    }
}

private fun attribute(url: String) = url.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")

private const val FIT_PAGE = "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, maximum-scale=5, user-scalable=yes\">" +
    "<style>html,body{margin:0;height:100%;background:transparent;display:flex;align-items:center;justify-content:center}" +
    "img,video{max-width:100%;max-height:100%}p{font:14px sans-serif;color:#888;padding:16px}</style>"

private fun videoPage(url: String) =
    "<!DOCTYPE html><html><head>$FIT_PAGE</head><body><video src=\"${attribute(url)}\" controls playsinline preload=\"metadata\"></video></body></html>"

private fun picturePage(url: String) =
    "<!DOCTYPE html><html><head>$FIT_PAGE</head><body><img src=\"${attribute(url)}\" alt=\"\" " +
        "onerror=\"document.body.innerHTML='<p>The picture didn\\'t load. Open it in the browser.</p>'\"></body></html>"
