package app.areada.ui.reader

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val EpubRestoreMaxAttempts = 6

internal val EpubRestoreRetryDelaysMs = longArrayOf(0L, 60L, 160L, 320L, 550L, 900L)

internal class EpubScrollRestoreState(
    initialFraction: Float,
) {
    var targetFraction: Float = initialFraction.coerceIn(0f, 1f)
        private set
    var isPending: Boolean = targetFraction > 0f
        private set
    var cancelledByUser: Boolean = false
        private set
    var hasAppliedOnce: Boolean = false
        private set
    private var lastAppliedMaxScroll: Int = -1
    private var stableTicks: Int = 0
    private var attempt: Int = 0

    fun reset(fraction: Float) {
        targetFraction = fraction.coerceIn(0f, 1f)
        isPending = targetFraction > 0f
        cancelledByUser = false
        hasAppliedOnce = false
        lastAppliedMaxScroll = -1
        stableTicks = 0
        attempt = 0
    }

    fun cancelByUser() {
        cancelledByUser = true
        isPending = false
    }

    fun markScrollRequestHandled() {
        cancelledByUser = true
        isPending = false
    }

    fun shouldCancelOnDown(): Boolean = hasAppliedOnce

    fun prepareForPageFinished() {
        if (!cancelledByUser && targetFraction > 0f) {
            isPending = true
            attempt = 0
            stableTicks = 0
        }
    }

    fun onTick(maxScroll: Int, isFinalAttempt: Boolean): Boolean {
        if (!isPending || cancelledByUser) {
            return false
        }
        attempt += 1
        val shouldApply = maxScroll > 0
        if (shouldApply) {
            hasAppliedOnce = true
            if (maxScroll == lastAppliedMaxScroll) {
                stableTicks += 1
            } else {
                lastAppliedMaxScroll = maxScroll
                stableTicks = 0
            }
            if (stableTicks >= 1 && attempt >= 3) {
                isPending = false
            }
        }
        if (isFinalAttempt || attempt >= EpubRestoreMaxAttempts) {
            isPending = false
        }
        return shouldApply
    }
}

internal fun computeWebViewMaxScroll(range: Int, extent: Int): Int =
    (range - extent).coerceAtLeast(0)

internal fun computeWebViewScrollFraction(scrollY: Int, maxScroll: Int): Pair<Float, Boolean> {
    if (maxScroll <= 1) {
        return 0f to false
    }
    return (scrollY.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f) to true
}

internal fun computeTargetScrollY(maxScroll: Int, progress: Float): Int =
    (maxScroll.coerceAtLeast(0) * progress.coerceIn(0f, 1f)).roundToInt()

@Suppress("DEPRECATION")
internal fun webViewMaxScroll(webView: WebView): Int {
    if (webView is DictionarySelectionWebView) {
        val (range, extent) = webView.verticalScrollMetrics()
        if (range > 0 && extent > 0) {
            return computeWebViewMaxScroll(range, extent)
        }
    }
    val fullHeight = (webView.contentHeight * webView.scale).roundToInt()
    return computeWebViewMaxScroll(fullHeight, webView.height)
}

@Suppress("DEPRECATION")
internal fun restoreWebViewScroll(
    webView: WebView,
    fraction: Float,
) {
    if (fraction <= 0f) {
        return
    }

    val restore = {
        val maxScroll = webViewMaxScroll(webView)
        if (maxScroll > 0) {
            scrollWebViewToProgress(webView, fraction)
        }
    }

    webView.post(restore)
    webView.postDelayed(restore, 150L)
}

internal fun scrollWebViewToProgress(
    webView: WebView,
    progress: Float,
): Boolean {
    val maxScroll = webViewMaxScroll(webView)
    if (maxScroll <= 0) {
        if (progress <= 0f) {
            webView.scrollTo(webView.scrollX, 0)
        }
        return false
    }
    val targetY = computeTargetScrollY(maxScroll, progress)
    webView.scrollTo(webView.scrollX, targetY)
    return true
}

internal fun applyEpubScrollRequest(
    webView: WebView,
    progress: Float,
) {
    val scroll = Runnable {
        scrollWebViewToProgress(webView, progress)
    }
    scroll.run()
    webView.post(scroll)
    webView.postDelayed(scroll, 80L)
}

internal fun epubWebViewScrollState(webView: WebView): Pair<Float, Boolean> =
    computeWebViewScrollFraction(webView.scrollY, webViewMaxScroll(webView))

@Suppress("DEPRECATION")
internal fun resetWebViewZoom(webView: WebView) {
    val currentScale = webView.scale.takeIf { it > 0f } ?: 1f
    val zoomFactor = (1f / currentScale).coerceIn(0.2f, 5f)
    if (abs(currentScale - 1f) > 0.02f) {
        webView.zoomBy(zoomFactor)
    }
}

@Suppress("DEPRECATION")
internal fun scrollByWebView(webView: WebView, deltaX: Int, deltaY: Int) {
    webView.scrollBy(deltaX, deltaY)
}

internal class NoteBridge(
    private val onNoteOpen: (String) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun open(note: String?) {
        val cleanNote = note?.trim().orEmpty()
        if (cleanNote.isBlank()) {
            return
        }

        mainHandler.post {
            onNoteOpen(cleanNote)
        }
    }
}

internal class DictionarySelectionBridge(
    private val onWordSelected: (String) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun define(word: String?) {
        val cleanWord = word
            ?.trim()
            ?.replace(Regex("[^\\p{L}\\p{N}'-]+"), " ")
            ?.trim()
            ?.substringBefore(' ')
            .orEmpty()
        if (cleanWord.isBlank()) return
        mainHandler.post { onWordSelected(cleanWord) }
    }
}

internal fun injectDictionarySelectionHandler(webView: WebView) {
    webView.evaluateJavascript(
        """
        (function() {
          if (window.__areadaDictionarySelectionHandlerInstalled) return;
          window.__areadaDictionarySelectionHandlerInstalled = true;

          var lookupTimer = 0;
          var lastSelection = '';
          function scheduleLookup() {
            if (lookupTimer) window.clearTimeout(lookupTimer);
            lookupTimer = window.setTimeout(function() {
              var selected = (window.getSelection ? window.getSelection().toString() : '').trim();
              if (!selected || selected.length > 64) {
                lastSelection = '';
                return;
              }
              if (selected === lastSelection) return;
              lastSelection = selected;
              AreadaDictionary.define(selected);
            }, 400);
          }

          document.addEventListener('selectionchange', scheduleLookup);
          document.addEventListener('touchend', scheduleLookup);
          document.addEventListener('mouseup', scheduleLookup);
        })();
        """.trimIndent(),
        null,
    )
}

internal fun injectNoteHandler(webView: WebView) {
    webView.evaluateJavascript(
        """
        (function() {
          if (window.__areadaNoteHandlerInstalled) return;
          window.__areadaNoteHandlerInstalled = true;

          function findAnchor(start) {
            var node = start;
            while (node && node.tagName !== 'A') {
              node = node.parentElement;
            }
            return node;
          }

          function noteFor(targetId, fallback) {
            if (!targetId) return fallback || '';
            var node = document.getElementById(targetId) ||
              document.querySelector('[name="' + targetId.replace(/"/g, '\\"') + '"]');
            if (!node) return fallback || '';
            return (node.innerText || node.textContent || fallback || '').trim();
          }

          document.addEventListener('click', function(event) {
            var anchor = findAnchor(event.target);
            if (!anchor) return;

            var href = anchor.getAttribute('href') || '';
            var hash = '';
            try {
              hash = new URL(href, window.location.href).hash || '';
            } catch (error) {
              var hashIndex = href.indexOf('#');
              if (hashIndex >= 0) hash = href.substring(hashIndex);
            }
            if (!hash || hash.length < 2) return;

            var targetId = decodeURIComponent(hash.substring(1));
            var fallback = (anchor.getAttribute('title') || anchor.innerText || anchor.textContent || '').trim();
            var note = noteFor(targetId, fallback);
            if (note && window.AreadaNote) {
              event.preventDefault();
              window.AreadaNote.open(note);
            }
          }, true);
        })();
        """.trimIndent(),
        null,
    )
}

internal fun openChapterNote(
    webView: WebView,
    fragment: String,
    onNoteOpen: (String) -> Unit,
) {
    val quotedFragment = JSONObject.quote(fragment)
    val script = """
        (function() {
          var id = $quotedFragment;
          var node = document.getElementById(id) || document.querySelector('[name="' + id.replace(/"/g, '\\"') + '"]');
          return node ? node.innerText : '';
        })();
    """.trimIndent()

    webView.evaluateJavascript(script) { result ->
        val note = decodeJavascriptString(result).trim()
        if (note.isNotBlank()) {
            onNoteOpen(note)
        }
    }
}

internal fun decodeJavascriptString(value: String?): String {
    if (value.isNullOrBlank() || value == "null") {
        return ""
    }

    return runCatching {
        JSONArray("[$value]").optString(0)
    }.getOrDefault("")
}
