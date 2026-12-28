package com.rickphobia.ricknotes.viewer

import android.annotation.SuppressLint
import android.content.Context
import android.view.InputDevice
import android.view.MotionEvent
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebViewRenderProcess
import android.webkit.WebViewRenderProcessClient
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream

/** What becomes of a drawing's page. Each comes on the main thread. */
internal interface DrawingEvents {
    /** The [page] has loaded. [DrawingView.reveal] is next. */
    fun loaded(page: DrawingView)

    /** All it had once loaded is on the screen. */
    fun shown()

    /** It can't be shown, for the reason [why]. */
    fun broken(why: String)

    /** Android took its process back for the memory. It can be loaded again. */
    fun lost()
}

/** Target that receives a single finger from [fingersOf] and answers whether the panel may scroll. */
internal interface DrawingPointerTarget {
    fun finger(
        action: Int,
        downMs: Long,
        atMs: Long,
        x: Float,
        y: Float,
    )

    fun askMayScroll(
        x: Float,
        y: Float,
        answer: (Boolean) -> Unit,
    )
}

/**
 * A Lesson's moving drawing. The page [html] was written by an AI, so it is shut in: its scripts run,
 * but it reaches no network, no file, no storage and nothing of the app. The app only asks it, at
 * each touch, whether the panel may scroll from there: [fingersOf].
 */
@SuppressLint("ViewConstructor") // Never made from a layout file.
internal class DrawingView(
    context: Context,
    html: ByteArray,
    private val events: DrawingEvents,
) : WebView(context),
    DrawingPointerTarget {
    init {
        shutIn()
        visibility = INVISIBLE
        // The page is as tall as what is on it, and the panel scrolls. A key press is the Document's.
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        isFocusable = false
        // A finger that rests on the machine selects no text.
        setOnLongClickListener { true }
        isHapticFeedbackEnabled = false
        webViewClient = ShutInPage(html, events) { events.loaded(this) }
        setWebViewRenderProcessClient(
            object : WebViewRenderProcessClient() {
                override fun onRenderProcessUnresponsive(
                    view: WebView,
                    renderer: WebViewRenderProcess?,
                ) {
                    events.broken("its scripts hang")
                    renderer?.terminate()
                }

                override fun onRenderProcessResponsive(
                    view: WebView,
                    renderer: WebViewRenderProcess?,
                ) = Unit
            },
        )
        closeNetwork(events) { loadUrl(PAGE_URL) }
    }

    @SuppressLint("SetJavaScriptEnabled") // The scripts are what moves. They are shut in by the rest here.
    private fun shutIn() =
        with(settings) {
            javaScriptEnabled = true
            blockNetworkLoads = true
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            setGeolocationEnabled(false)
            // It would ask Google about an address that is nowhere.
            safeBrowsingEnabled = false
            setSupportZoom(false)
        }

    /** Draws the loaded page. The first time holds up the main thread, for seconds on a slow tablet. */
    fun reveal() {
        visibility = VISIBLE
        postVisualStateCallback(
            0,
            object : VisualStateCallback() {
                override fun onComplete(requestId: Long) = drawAgain(FIRST_FRAMES)
            },
        )
    }

    // Android puts the page's ground on the screen, and what is on it a slow frame or two later.
    private fun drawAgain(times: Int) {
        if (times == 0) return events.shown()
        invalidate()
        postOnAnimation { drawAgain(times - 1) }
    }

    /**
     * Compose sends a view a whole gesture, the pen that writes beside it included, or nothing of it (decision
     * 0012). So this takes nothing from it, and [fingersOf] hands the page the one finger that is on it.
     */
    @SuppressLint("ClickableViewAccessibility") // The page does its own clicks, from [finger].
    override fun onTouchEvent(event: MotionEvent) = false

    /** The finger on the page did [action] at ([x], [y]). [downMs] is when it landed. */
    override fun finger(
        action: Int,
        downMs: Long,
        atMs: Long,
        x: Float,
        y: Float,
    ) {
        val event = MotionEvent.obtain(downMs, atMs, action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        super.onTouchEvent(event)
        event.recycle()
    }

    /** Asks the page whether the panel may scroll from ([x], [y]). The [answer] comes on the main thread. */
    override fun askMayScroll(
        x: Float,
        y: Float,
        answer: (Boolean) -> Unit,
    ) {
        val density = resources.displayMetrics.density
        evaluateJavascript(mayScrollFrom(x / density, y / density)) { answer(it != "false") }
    }
}

/**
 * Then [closed]. A page's policy and [android.webkit.WebSettings.setBlockNetworkLoads] miss two ways out.
 * "preconnect" would still call an address: every web view of the app, and drawings are the only ones, is
 * told to go through a proxy where nothing can listen. A WebRTC call takes no proxy: no page can make one.
 */
private fun WebView.closeNetwork(
    events: DrawingEvents,
    closed: () -> Unit,
) {
    if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(this, NO_CALLS, setOf("*"))
            val nowhere =
                ProxyConfig
                    .Builder()
                    .addProxyRule(DEAD_PROXY)
                    .removeImplicitRules()
                    .build()
            ProxyController.getInstance().setProxyOverride(nowhere, context.mainExecutor, closed)
            return
        }
    }
    // Not from inside the view's making, whose caller doesn't have it yet.
    context.mainExecutor.execute { events.broken("this web view can't be cut off the network") }
}

/** Serves the page [html] from memory, and nothing else to anyone. */
private class ShutInPage(
    private val html: ByteArray,
    private val events: DrawingEvents,
    private val loaded: () -> Unit,
) : WebViewClient() {
    // Not on the main thread.
    override fun shouldInterceptRequest(
        view: WebView,
        request: WebResourceRequest,
    ): WebResourceResponse =
        if (request.isForMainFrame && request.url.toString() == PAGE_URL) {
            answer(OK, "OK", mapOf("Content-Security-Policy" to PAGE_POLICY), html)
        } else {
            answer(FORBIDDEN, "Forbidden", emptyMap(), ByteArray(0))
        }

    private fun answer(
        status: Int,
        reason: String,
        headers: Map<String, String>,
        body: ByteArray,
    ) = WebResourceResponse("text/html", "utf-8", status, reason, headers, ByteArrayInputStream(body))

    // A link in it leads nowhere, and never opens another app.
    override fun shouldOverrideUrlLoading(
        view: WebView,
        request: WebResourceRequest,
    ) = true

    // Its first frame is only its ground: what is on it comes from its scripts, seconds later for a big one.
    override fun onPageFinished(
        view: WebView,
        url: String,
    ) = loaded()

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceError,
    ) {
        if (request.isForMainFrame) events.broken("error ${error.errorCode}")
    }

    // Anything but true here ends the app too.
    override fun onRenderProcessGone(
        view: WebView,
        detail: RenderProcessGoneDetail,
    ): Boolean {
        if (detail.didCrash()) events.broken("its process crashed") else events.lost()
        return true
    }
}

// An address that can't exist anywhere: names under .invalid never do.
private const val PAGE_URL = "https://drawing.invalid/"

// An app may not listen on a port this low.
private const val DEAD_PROXY = "http://127.0.0.1:1"

private const val FIRST_FRAMES = 5

// Runs before the page's own scripts, and in every frame a script makes.
private const val NO_CALLS =
    "for (const name of ['RTCPeerConnection', 'webkitRTCPeerConnection']) " +
        "Object.defineProperty(window, name, { value: undefined })"
private const val OK = 200
private const val FORBIDDEN = 403

// What is in the page itself and nothing more. "sandbox" makes it a stranger even to its own address,
// without storage, windows or forms.
private const val PAGE_POLICY =
    "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: blob:; " +
        "font-src data:; media-src data: blob:; connect-src 'none'; frame-src 'none'; worker-src 'none'; " +
        "form-action 'none'; base-uri 'none'; sandbox allow-scripts"

// CSS tells it: "touch-action" on what moves under a finger. What is around it counts too.
private fun mayScrollFrom(
    x: Float,
    y: Float,
) = """
    (() => {
      for (let e = document.elementFromPoint($x, $y); e; e = e.parentElement) {
        if (!/auto|manipulation|pan-y|pan-up|pan-down/.test(getComputedStyle(e).touchAction)) return false;
      }
      return true;
    })()
    """.trimIndent()
