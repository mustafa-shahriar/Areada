package app.areada.ui.reader

import android.content.Context
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.areada.R
import org.jsoup.Jsoup
import org.jsoup.safety.Safelist

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DictionaryWebView(
    word: String,
    definition: String?,
    isLoading: Boolean,
    noDefinitionLabel: String,
    loadingLabel: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val sheetHeight = LocalConfiguration.current.screenHeightDp.dp * 0.84f
    val backgroundColor = colors.surface.toArgb()
    val html = remember(
        word,
        definition,
        isLoading,
        noDefinitionLabel,
        loadingLabel,
        colors.surface,
        colors.onSurface,
        colors.primary,
    ) {
        buildDictionaryHtml(
            definition = definition,
            isLoading = isLoading,
            noDefinitionLabel = noDefinitionLabel,
            loadingLabel = loadingLabel,
            foreground = colors.onSurface.toCssHex(),
            accent = colors.primary.toCssHex(),
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface,
        sheetGesturesEnabled = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(sheetHeight),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = word,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.dictionary),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.close),
                    )
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            AndroidView(
                factory = { createDictionaryWebView(context, backgroundColor) },
                update = { webView ->
                    if (webView.tag != html) {
                        webView.tag = html
                        webView.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
        }
    }
}

private fun createDictionaryWebView(context: Context, backgroundColor: Int): WebView =
    WebView(context).apply {
        settings.javaScriptEnabled = false
        settings.blockNetworkLoads = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        setBackgroundColor(backgroundColor)
        webViewClient = WebViewClient()
    }

private fun buildDictionaryHtml(
    definition: String?,
    isLoading: Boolean,
    noDefinitionLabel: String,
    loadingLabel: String,
    foreground: String,
    accent: String,
): String {
    val entry = when {
        isLoading -> "<p class=\"empty\">${loadingLabel.toHtmlEscaped()}</p>"
        definition.isNullOrBlank() -> "<p class=\"empty\">${noDefinitionLabel.toHtmlEscaped()}</p>"
        else -> definition.toDictionaryHtml()
    }
    return """
        <!doctype html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1">
          <style>
            * { box-sizing: border-box; }
            body {
              margin: 0;
              padding: 18px 24px 36px;
              background: transparent;
              color: $foreground;
              font-family: sans-serif;
              -webkit-text-size-adjust: 100%;
            }
            .entry { font-size: 15px; line-height: 1.55; overflow-wrap: anywhere; }
            .entry p { margin: 0 0 12px; }
            .entry ol, .entry ul { padding-left: 22px; margin: 8px 0 16px; }
            .entry li { padding-left: 3px; margin: 0 0 6px; }
            .entry li::marker { color: $accent; }
            .entry .part-of-speech {
              margin: 20px 0 8px;
              color: $accent;
              font-size: 15px;
              font-style: italic;
              font-weight: 600;
            }
            .entry b, .entry strong { color: $foreground; font-weight: 600; }
            .entry i, .entry em { color: $foreground; }
            .entry a { color: $accent; }
            .empty { color: $foreground; opacity: .72; }
          </style>
        </head>
        <body>
          <main class="entry">$entry</main>
        </body>
        </html>
    """.trimIndent()
}

private fun String.toDictionaryHtml(): String {
    val containsHtml = Regex("<[A-Za-z/][^>]*>").containsMatchIn(this)
    if (!containsHtml) {
        return toHtmlEscaped().replace("\n", "<br>")
    }
    val body = Jsoup.parseBodyFragment(Jsoup.clean(this, DictionaryHtmlSafelist)).body()
    body.select("p").forEach { paragraph ->
        val child = paragraph.children().singleOrNull()
        if (child != null && child.normalName() in setOf("b", "strong")) {
            paragraph.addClass("part-of-speech")
        }
    }
    return body.html()
}

private val DictionaryHtmlSafelist = Safelist.basic()
    .addTags("div", "span", "font", "small", "abbr", "h1", "h2", "h3", "dl", "dt", "dd")
    .addAttributes("font", "color", "face", "size")
    .addAttributes("span", "class")

private fun String.toHtmlEscaped(): String =
    replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")
