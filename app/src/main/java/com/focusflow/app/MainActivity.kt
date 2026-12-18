package com.focusflow.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewAssetLoader
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Single-activity host for the bundled FocusFlow web app.
 *
 * The web assets (app/src/main/assets/index.html) are served through
 * [WebViewAssetLoader] on https://appassets.androidplatform.net/assets/index.html,
 * which gives the page a secure origin so localStorage, IndexedDB and
 * navigator.vibrate all behave the same as on the web.
 */
class MainActivity : ComponentActivity() {

    private lateinit var rootView: FrameLayout
    private lateinit var webView: WebView
    private lateinit var assetLoader: WebViewAssetLoader

    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null
    private var pendingLegacyDownload: PendingDownload? = null

    private data class PendingDownload(val bytes: ByteArray, val fileName: String)

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = fileChooserCallback
        fileChooserCallback = null
        if (callback == null) return@registerForActivityResult

        // The import control is a single-file input, so the first returned Uri is enough.
        val uris: Array<Uri>? = if (result.resultCode == RESULT_OK) {
            result.data?.data?.let { uri -> arrayOf(uri) }
        } else {
            null
        }
        callback.onReceiveValue(uris)
    }

    private val legacyStoragePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingLegacyDownload
        pendingLegacyDownload = null
        if (pending == null) return@registerForActivityResult
        if (granted) {
            saveToLegacyDownloads(pending.bytes, pending.fileName)
        } else {
            toast(getString(R.string.toast_storage_permission_needed))
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Edge-to-edge: draw behind the system bars and pad the WebView container
        // with the bar / cutout / IME insets so page content is never obscured.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }

        rootView = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(DEFAULT_BACKGROUND)
        }

        webView = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(DEFAULT_BACKGROUND)
            overScrollMode = View.OVER_SCROLL_NEVER
            setVerticalScrollBarEnabled(false)
            setHorizontalScrollBarEnabled(false)
        }
        rootView.addView(webView)
        setContentView(rootView)

        ViewCompat.setOnApplyWindowInsetsListener(rootView) { view, windowInsets ->
            val bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        assetLoader = WebViewAssetLoader.Builder()
            .setDomain(APP_ASSETS_DOMAIN)
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        configureWebView()
        applySystemBarAppearance(isLightTheme = true)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    // Let the system handle the exit (move task to back).
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        webView.loadUrl(APP_START_URL)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.allowFileAccess = false
        settings.setSupportZoom(false)
        settings.builtInZoomControls = false
        settings.displayZoomControls = false
        settings.textZoom = 100
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(false)
        settings.mediaPlaybackRequiresUserGesture = true

        webView.addJavascriptInterface(ThemeBridge(), "AndroidTheme")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? {
                return assetLoader.shouldInterceptRequest(request.url)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                // Keep the WebView pinned to the bundled assets; the app is fully offline.
                return request.url.host != APP_ASSETS_DOMAIN
            }

            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                injectThemeReporter(view)
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: WebChromeClient.FileChooserParams
            ): Boolean {
                fileChooserCallback?.onReceiveValue(null)
                fileChooserCallback = filePathCallback

                // Pick any file type: Android labels .json files inconsistently
                // (application/json, text/plain or application/octet-stream).
                // The page validates the selected backup before restoring.
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
                return try {
                    fileChooserLauncher.launch(intent)
                    true
                } catch (e: ActivityNotFoundException) {
                    fileChooserCallback = null
                    filePathCallback.onReceiveValue(null)
                    false
                }
            }
        }

        webView.setDownloadListener { url, _userAgent, contentDisposition, mimeType, _contentLength ->
            handleDownload(url, contentDisposition, mimeType)
        }
    }

    private fun injectThemeReporter(view: WebView) {
        val script = """
            (function () {
              try {
                if (window.__ffThemeBridgeInstalled) {
                  if (typeof window.__ffReportTheme === 'function') window.__ffReportTheme();
                  return;
                }
                window.__ffThemeBridgeInstalled = true;
                window.__ffReportTheme = function () {
                  try {
                    var html = document.documentElement;
                    var theme = (html && html.getAttribute('data-theme')) || 'light';
                    var meta = document.getElementById('metaThemeColor');
                    var bg = (meta && meta.content) || '#f4f6f9';
                    if (window.AndroidTheme && typeof window.AndroidTheme.onThemeChange === 'function') {
                      window.AndroidTheme.onThemeChange(theme, bg);
                    }
                  } catch (e) {}
                };
                if (typeof MutationObserver === 'function' && document.documentElement) {
                  new MutationObserver(window.__ffReportTheme).observe(document.documentElement, {
                    attributes: true,
                    attributeFilter: ['data-theme']
                  });
                }
                window.addEventListener('load', window.__ffReportTheme);
                window.__ffReportTheme();
              } catch (e) {}
            })();
        """.trimIndent()
        view.evaluateJavascript(script, null)
    }

    inner class ThemeBridge {
        @JavascriptInterface
        fun onThemeChange(theme: String?, backgroundHex: String?) {
            val safeTheme = theme ?: "light"
            val color = try {
                Color.parseColor(backgroundHex ?: DEFAULT_BG_HEX)
            } catch (e: IllegalArgumentException) {
                DEFAULT_BACKGROUND
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val isLight = safeTheme != "dark"
                rootView.setBackgroundColor(color)
                webView.setBackgroundColor(color)
                applySystemBarAppearance(isLight)
            }
        }
    }

    private fun applySystemBarAppearance(isLightTheme: Boolean) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = isLightTheme
        controller.isAppearanceLightNavigationBars = isLightTheme
    }

    private fun handleDownload(url: String?, contentDisposition: String?, mimeType: String?) {
        if (url.isNullOrEmpty()) return
        if (!url.startsWith("data:", ignoreCase = true)) {
            toast(getString(R.string.toast_download_unsupported))
            return
        }
        try {
            val commaIndex = url.indexOf(',')
            if (commaIndex < 0) throw IllegalArgumentException("Malformed data URL")

            val header = url.substring("data:".length, commaIndex)
            val payload = url.substring(commaIndex + 1)
            val headerParts = header.split(';')
            val headerMime = headerParts.firstOrNull()?.trim().orEmpty()
            val isBase64 = headerParts.any { it.trim().equals("base64", ignoreCase = true) }

            val bytes: ByteArray = if (isBase64) {
                Base64.decode(payload, Base64.DEFAULT)
            } else {
                URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
            }

            val resolvedMime = when {
                !mimeType.isNullOrBlank() && mimeType != "application/octet-stream" -> mimeType
                headerMime.isNotEmpty() -> headerMime
                else -> "application/json"
            }
            val fileName = resolveFileName(contentDisposition)
            saveDownload(bytes, fileName, resolvedMime)
        } catch (e: Exception) {
            toast(getString(R.string.toast_download_failed))
        }
    }

    private fun resolveFileName(contentDisposition: String?): String {
        val pattern = Regex("filename\\*?=(?:UTF-8''|\")?([^\";]+)", RegexOption.IGNORE_CASE)
        val fromHeader = contentDisposition
            ?.let { pattern.find(it)?.groupValues?.getOrNull(1) }
            ?.trim()
            ?.trim('"')
            ?.let { candidate ->
                try {
                    URLDecoder.decode(candidate, "UTF-8")
                } catch (e: Exception) {
                    candidate
                }
            }
            ?.takeIf { it.isNotBlank() }

        val rawName = fromHeader
            ?: ("focusflow-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".json")

        val cleaned = buildString {
            for (ch in rawName) {
                val isInvalid = ch.code < 32 || ch in "\\/:*?\"<>|"
                append(if (isInvalid) '_' else ch)
            }
        }.trim().trim('.')

        val safeName = cleaned.ifEmpty { "focusflow-backup.json" }
        return if (safeName.contains('.')) safeName else "$safeName.json"
    }

    private fun saveDownload(bytes: ByteArray, fileName: String, mimeType: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveViaMediaStore(bytes, fileName, mimeType)
            return
        }
        val permission = Manifest.permission.WRITE_EXTERNAL_STORAGE
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            saveToLegacyDownloads(bytes, fileName)
        } else {
            pendingLegacyDownload = PendingDownload(bytes, fileName)
            legacyStoragePermissionLauncher.launch(permission)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveViaMediaStore(bytes: ByteArray, fileName: String, mimeType: String) {
        val resolver = contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        var pendingUri: Uri? = null
        try {
            val newUri = resolver.insert(collection, values)
                ?: throw IllegalStateException("MediaStore insert failed")
            pendingUri = newUri
            val stream = resolver.openOutputStream(newUri)
                ?: throw IllegalStateException("Cannot open output stream")
            stream.use { out ->
                out.write(bytes)
                out.flush()
            }
            val publish = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(newUri, publish, null, null)
            toast(getString(R.string.toast_backup_saved, fileName))
        } catch (e: Exception) {
            pendingUri?.let { uri ->
                try {
                    resolver.delete(uri, null, null)
                } catch (ignored: Exception) {
                    // Best-effort cleanup of the pending row.
                }
            }
            toast(getString(R.string.toast_download_failed))
        }
    }

    @Suppress("DEPRECATION")
    private fun saveToLegacyDownloads(bytes: ByteArray, fileName: String) {
        try {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists() && !dir.mkdirs()) {
                throw IllegalStateException("Cannot create Downloads directory")
            }
            val file = uniqueFile(dir, fileName)
            FileOutputStream(file).use { out ->
                out.write(bytes)
                out.flush()
            }
            toast(getString(R.string.toast_backup_saved, file.name))
        } catch (e: Exception) {
            toast(getString(R.string.toast_download_failed))
        }
    }

    private fun uniqueFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val dot = fileName.lastIndexOf('.')
        val stem = if (dot > 0) fileName.substring(0, dot) else fileName
        val extension = if (dot > 0) fileName.substring(dot) else ""
        var index = 1
        while (candidate.exists()) {
            candidate = File(dir, "$stem ($index)$extension")
            index++
        }
        return candidate
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
        webView.resumeTimers()
    }

    override fun onPause() {
        webView.onPause()
        webView.pauseTimers()
        super.onPause()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.removeJavascriptInterface("AndroidTheme")
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }

    companion object {
        private const val APP_ASSETS_DOMAIN = "appassets.androidplatform.net"
        private const val APP_START_URL = "https://appassets.androidplatform.net/assets/index.html"
        private const val DEFAULT_BG_HEX = "#f4f6f9"
        private val DEFAULT_BACKGROUND: Int = Color.parseColor(DEFAULT_BG_HEX)
    }
}
