package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.data.parser.CounterTextParser
import com.example.data.web.VodafoneCounterScript
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SignalEmerald
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

private class PickerJsBridge(
    private val onPicked: (selector: String, text: String) -> Unit,
) {
    @JavascriptInterface
    fun onElementPicked(selector: String, text: String) {
        onPicked(selector, text)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LiveWebViewScreen(
    targetUrl: String,
    customCssSelector: String,
    onLiveReadingDetected: (totalCount: Int, rawText: String, source: String) -> Unit,
    onElementPicked: (cssSelector: String, text: String) -> Unit,
    onResetToAuto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isLoading by remember { mutableStateOf(true) }
    var pickerMode by remember { mutableStateOf(false) }
    var detectedRawText by remember { mutableStateOf("") }
    var detectedCount by remember { mutableStateOf<Int?>(null) }
    var detectedSelector by remember { mutableStateOf("") }

    val webView = remember(context) {
        WebView(context).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                cacheMode = WebSettings.LOAD_DEFAULT
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
        }
    }

    fun runInspectAndHighlight(activeSelector: String) {
        val js = VodafoneCounterScript.buildExtractCounterJs(activeSelector)
        webView.evaluateJavascript(js) { rawResult ->
            if (rawResult != null && rawResult != "null") {
                try {
                    val unquoted = JSONObject("{\"v\":$rawResult}").getString("v")
                    val json = JSONObject(unquoted)
                    val found = json.optBoolean("found", false)
                    val text = json.optString("rawText", "")
                    val selector = json.optString("selector", "")
                    val source = json.optString("source", "DOM_BELOW_NUMBERS")
                    if (found && text.isNotBlank()) {
                        detectedRawText = text
                        detectedSelector = selector
                        val count = CounterTextParser.parseTotalCount(
                            rawText = text,
                            allowStandaloneInteger = activeSelector.isNotBlank(),
                        )
                        detectedCount = count
                        if (count != null) {
                            onLiveReadingDetected(count, text, source)
                        }
                        if (selector.isNotBlank()) {
                            webView.evaluateJavascript(
                                VodafoneCounterScript.buildHighlightJs(selector),
                                null,
                            )
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    DisposableEffect(webView) {
        val bridge = PickerJsBridge { selector, text ->
            webView.post {
                pickerMode = false
                webView.evaluateJavascript(VodafoneCounterScript.buildPickerModeJs(false), null)
                detectedRawText = text
                detectedSelector = selector
                detectedCount = CounterTextParser.parseTotalCount(text, allowStandaloneInteger = true)
                onElementPicked(selector, text)
            }
        }
        webView.addJavascriptInterface(bridge, "AndroidCounterBridge")
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                isLoading = false
                scope.launch {
                    // Wait for Angular/React inventory fetch, then highlight bottom counter
                    repeat(5) {
                        delay(1400L)
                        if (detectedCount == null) {
                            runInspectAndHighlight(customCssSelector)
                        }
                    }
                }
            }
        }
        webView.loadUrl(targetUrl)

        onDispose {
            webView.removeJavascriptInterface("AndroidCounterBridge")
            webView.stopLoading()
            webView.destroy()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (customCssSelector.isNotBlank()) {
                            stringResource(R.string.mode_locked_label)
                        } else {
                            stringResource(R.string.mode_auto_label)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (customCssSelector.isNotBlank()) SignalEmerald
                        else MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (customCssSelector.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                onResetToAuto()
                                detectedCount = null
                                runInspectAndHighlight("")
                            },
                            modifier = Modifier.height(40.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.RestartAlt,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("تلقائي")
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = {
                            isLoading = true
                            detectedCount = null
                            webView.reload()
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("webview_reload_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "تحديث الصفحة",
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    FilledTonalButton(
                        onClick = { runInspectAndHighlight(customCssSelector) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("webview_autodetect_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.btn_auto_detect),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Button(
                        onClick = {
                            val next = !pickerMode
                            pickerMode = next
                            webView.evaluateJavascript(
                                VodafoneCounterScript.buildPickerModeJs(next),
                                null,
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("webview_pick_element_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (pickerMode) SignalEmerald
                            else MaterialTheme.colorScheme.primary,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.TouchApp,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (pickerMode) {
                                stringResource(R.string.btn_cancel_pick)
                            } else {
                                stringResource(R.string.btn_pick_element)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (pickerMode) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = SignalEmerald.copy(alpha = 0.14f),
                        ),
                        border = BorderStroke(1.dp, SignalEmerald),
                    ) {
                        Text(
                            text = stringResource(R.string.picker_instruction),
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        if (isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Box(modifier = Modifier.weight(1f)) {
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize(),
            )
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 4.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (detectedRawText.isNotBlank()) {
                            "العداد المكتشف: \"$detectedRawText\""
                        } else {
                            "مرّر للأسفل أسفل الأرقام ثم اضغط «اكتشاف العداد» أو «تحديد يدوي»"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (detectedSelector.isNotBlank()) {
                        Text(
                            text = detectedSelector,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (detectedCount != null) {
                    Spacer(modifier = Modifier.width(10.dp))
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primary,
                    ) {
                        Text(
                            text = detectedCount.toString(),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
            }
        }
    }
}
