package com.example.data.web

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.parser.CounterTextParser
import com.example.model.CounterReading
import com.example.model.FetchCounterResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlin.coroutines.resume

interface CounterFetcher {
    suspend fun fetchCounter(url: String, customSelector: String): FetchCounterResult
}

/**
 * Uses a headless Android WebView on the main thread so JavaScript-rendered Angular/React
 * content on eshop.vodafone.com.eg executes completely and reveals the bottom numbers counter.
 */
class WebViewCounterFetcher(private val context: Context) : CounterFetcher {

    companion object {
        private const val MOBILE_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        private const val TOTAL_TIMEOUT_MS = 28_000L
        private const val POLL_INTERVAL_MS = 650L
        private const val MAX_POLL_ATTEMPTS = 24
    }

    override suspend fun fetchCounter(url: String, customSelector: String): FetchCounterResult {
        if (!hasNetworkConnection()) {
            return FetchCounterResult.Failure("لا يوجد اتصال بالإنترنت حالياً")
        }

        val result = withTimeoutOrNull(TOTAL_TIMEOUT_MS) {
            withContext(Dispatchers.Main) {
                executeWebViewFetch(url, customSelector)
            }
        }

        return result
            ?: FetchCounterResult.Failure("انتهت مهلة تحميل الصفحة والعداد من الموقع")
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun executeWebViewFetch(
        url: String,
        customSelector: String,
    ): FetchCounterResult {
        val webView = WebView(context.applicationContext)
        try {
            webView.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                loadsImagesAutomatically = false
                blockNetworkImage = true
                cacheMode = WebSettings.LOAD_NO_CACHE
                userAgentString = MOBILE_USER_AGENT
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }

            val pageLoaded = awaitPageLoad(webView, url)
            if (pageLoaded != null) {
                return FetchCounterResult.Failure(pageLoaded)
            }

            // Poll inside the rendered SPA DOM until the bottom counter appears
            val script = VodafoneCounterScript.buildExtractCounterJs(customSelector)
            var lastDiagSource = ""

            repeat(MAX_POLL_ATTEMPTS) {
                val rawJson = evaluateJs(webView, script)
                if (rawJson != null) {
                    val parsed = parseJsEvaluationResult(rawJson, url, customSelector.isNotBlank())
                    if (parsed is FetchCounterResult.Success) {
                        return parsed
                    }
                    if (parsed is FetchCounterResult.Failure && parsed.rawSnippet.isNotBlank()) {
                        lastDiagSource = parsed.rawSnippet
                    }
                }
                delay(POLL_INTERVAL_MS)
            }

            val hint = if (customSelector.isNotBlank()) {
                "تعذر العثور على العداد بالمحدد المحفوظ ($customSelector). جرّب تحديث التحديد من تبويب الصفحة والعداد."
            } else if (lastDiagSource == "NUMBERS_LOADED_NO_COUNTER") {
                "تم تحميل الأرقام لكن تعذر قراءة نص العداد أسفلها. افتح تبويب «الصفحة والعداد» لتحديد العداد يدوياً باللمس."
            } else {
                "لم يظهر عداد الأرقام في الصفحة خلال المهلة. تأكد من فتح الصفحة وتحديد العداد من تبويب «الصفحة والعداد»."
            }
            return FetchCounterResult.Failure(hint)
        } finally {
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        }
    }

    private suspend fun awaitPageLoad(webView: WebView, url: String): String? =
        suspendCancellableCoroutine { cont ->
            var resumed = false
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                    if (!resumed && finishedUrl != "about:blank") {
                        resumed = true
                        cont.resume(null)
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    if (!resumed && request?.isForMainFrame == true) {
                        resumed = true
                        val desc = error?.description?.toString() ?: "خطأ في الاتصال بالموقع"
                        cont.resume("تعذر فتح الموقع: $desc")
                    }
                }
            }
            cont.invokeOnCancellation {
                webView.stopLoading()
            }
            webView.loadUrl(url)
        }

    private suspend fun evaluateJs(webView: WebView, script: String): String? =
        suspendCancellableCoroutine { cont ->
            webView.evaluateJavascript(script) { value ->
                if (cont.isActive) {
                    cont.resume(value)
                }
            }
        }

    internal fun parseJsEvaluationResult(
        rawJsResult: String,
        url: String,
        isCustomSelector: Boolean,
    ): FetchCounterResult {
        val unquoted = unquoteJsString(rawJsResult) ?: return FetchCounterResult.Failure("استجابة غير صالحة")
        return try {
            val json = JSONObject(unquoted)
            val found = json.optBoolean("found", false)
            val rawText = json.optString("rawText", "").trim()
            val source = json.optString("source", "DOM_BELOW_NUMBERS")
            val selector = json.optString("selector", "")

            if (!found || rawText.isBlank()) {
                return FetchCounterResult.Failure("قيد التحميل", rawSnippet = source)
            }

            val parsedCount = CounterTextParser.parseTotalCount(
                rawText = rawText,
                allowStandaloneInteger = isCustomSelector,
            )

            if (parsedCount != null) {
                FetchCounterResult.Success(
                    CounterReading(
                        totalCount = parsedCount,
                        rawCounterText = rawText,
                        extractionSource = source,
                        cssSelector = selector,
                        pageUrl = url,
                    )
                )
            } else {
                FetchCounterResult.Failure(
                    reason = "تم العثور على نص ($rawText) لكن تعذر استخراج الرقم الإجمالي منه",
                    rawSnippet = rawText,
                )
            }
        } catch (e: Exception) {
            FetchCounterResult.Failure("تعذر تحليل نتيجة الصفحة")
        }
    }

    private fun unquoteJsString(raw: String): String? {
        if (raw.isBlank() || raw == "null") return null
        return try {
            JSONObject("{\"v\":$raw}").getString("v")
        } catch (_: Exception) {
            raw.trim('"')
        }
    }

    private fun hasNetworkConnection(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
