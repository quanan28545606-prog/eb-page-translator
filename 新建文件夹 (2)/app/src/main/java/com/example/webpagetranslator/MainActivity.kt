package com.example.webpagetranslator

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.webpagetranslator.databinding.ActivityMainBinding
import com.example.webpagetranslator.databinding.DialogSettingsBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var settings: SettingsStore
    private lateinit var engine: TranslationEngine

    private var isTranslated = false
    private var lastOriginalUrl: String? = null
    private var translatorJsCache: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        settings = SettingsStore(this)
        engine = TranslationEngine(settings)
        translatorJsCache = assets.open("translator.js").bufferedReader(Charsets.UTF_8).use { it.readText() }

        setupWebView()
        setupControls()
        setupBackNavigation()
        updateToolbarLabels()

        val startUrl = extractUrlFromIntent(intent) ?: "https://en.wikipedia.org/wiki/Translation"
        loadUrl(startUrl)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val url = extractUrlFromIntent(intent)
        if (!url.isNullOrBlank()) {
            loadUrl(url)
        }
    }

    private fun extractUrlFromIntent(intent: Intent?): String? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> {
                val shared = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return null
                Regex("https?://\S+").find(shared)?.value
            }
            else -> null
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        binding.webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = WebSettings.LOAD_DEFAULT
        }

        binding.webView.addJavascriptInterface(TranslatorBridge(), "AndroidTranslator")

        binding.webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                binding.progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                binding.progressBar.progress = newProgress
            }
        }

        binding.webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                return !(url.startsWith("http://") || url.startsWith("https://"))
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (!url.isNullOrBlank() && !url.startsWith("https://translate.google.com/translate")) {
                    lastOriginalUrl = url
                    binding.etUrl.setText(url)
                    isTranslated = false
                    updateTranslateButton()
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                binding.btnBack.alpha = if (binding.webView.canGoBack()) 1f else 0.35f
                binding.btnForward.alpha = if (binding.webView.canGoForward()) 1f else 0.35f

                if (settings.autoTranslate &&
                    !url.isNullOrBlank() &&
                    !url.startsWith("https://translate.google.com/translate") &&
                    !isTranslated
                ) {
                    triggerTranslate()
                }
            }
        }
    }

    private fun setupControls() {
        binding.btnGo.setOnClickListener { navigateFromAddressBar() }

        binding.etUrl.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                navigateFromAddressBar()
                true
            } else {
                false
            }
        }

        binding.btnBack.setOnClickListener {
            if (binding.webView.canGoBack()) binding.webView.goBack()
        }

        binding.btnForward.setOnClickListener {
            if (binding.webView.canGoForward()) binding.webView.goForward()
        }

        binding.btnReload.setOnClickListener {
            binding.webView.reload()
        }

        binding.btnTranslate.setOnClickListener {
            if (isTranslated) {
                restoreOriginal()
            } else {
                triggerTranslate()
            }
        }

        binding.btnMode.setOnClickListener {
            settings.displayMode = if (settings.displayMode == DisplayMode.BILINGUAL) {
                DisplayMode.REPLACE
            } else {
                DisplayMode.BILINGUAL
            }
            updateToolbarLabels()
            if (isTranslated && settings.engine != EngineType.GOOGLE_PROXY) {
                triggerTranslate()
            }
        }

        binding.btnLang.setOnClickListener {
            showLanguagePicker()
        }

        binding.btnSettings.setOnClickListener {
            showSettingsDialog()
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.webView.canGoBack()) {
                    binding.webView.goBack()
                } else {
                    finish()
                }
            }
        })
    }

    private fun navigateFromAddressBar() {
        val raw = binding.etUrl.text?.toString()?.trim().orEmpty()
        if (raw.isEmpty()) return

        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.etUrl.windowToken, 0)
        binding.etUrl.clearFocus()

        val url = when {
            raw.startsWith("http://") || raw.startsWith("https://") -> raw
            raw.contains(".") && !raw.contains(" ") -> "https://$raw"
            else -> "https://www.google.com/search?q=${URLEncoder.encode(raw, "UTF-8")}"
        }
        loadUrl(url)
    }

    private fun loadUrl(url: String) {
        binding.etUrl.setText(url)
        binding.webView.loadUrl(url)
    }

    private fun triggerTranslate() {
        val currentUrl = binding.webView.url ?: return

        if (settings.engine == EngineType.GOOGLE_PROXY) {
            lastOriginalUrl = currentUrl
            val proxyUrl = engine.buildGoogleProxyUrl(currentUrl, settings.targetLang)
            isTranslated = true
            updateTranslateButton()
            binding.webView.loadUrl(proxyUrl)
            return
        }

        if (settings.engine == EngineType.OPENAI && settings.apiKey.isBlank()) {
            Toast.makeText(this, "请先在设置中填写 API Key，或切换为免费引擎", Toast.LENGTH_LONG).show()
            showSettingsDialog()
            return
        }

        isTranslated = true
        updateTranslateButton()

        val target = settings.targetLang
        val mode = settings.displayMode.id
        binding.webView.evaluateJavascript(translatorJsCache) {
            val invoke = "window.__wptStartTranslate(${JSONObject.quote(target)}, ${JSONObject.quote(mode)});"
            binding.webView.evaluateJavascript(invoke, null)
        }
    }

    private fun restoreOriginal() {
        isTranslated = false
        updateTranslateButton()

        if (settings.engine == EngineType.GOOGLE_PROXY && !lastOriginalUrl.isNullOrBlank()) {
            binding.webView.loadUrl(lastOriginalUrl!!)
        } else {
            binding.webView.evaluateJavascript("window.__wptRestore && window.__wptRestore();", null)
        }
    }

    private fun updateToolbarLabels() {
        binding.btnMode.text = settings.displayMode.label
        binding.btnLang.text = SupportedLanguages.byCode(settings.targetLang).shortLabel
        updateTranslateButton()
    }

    private fun updateTranslateButton() {
        binding.btnTranslate.text = getString(if (isTranslated) R.string.btn_restore else R.string.btn_translate)
    }

    private fun showLanguagePicker() {
        val items = SupportedLanguages.all.map { "${it.fullName} (${it.code})" }.toTypedArray()
        val currentIdx = SupportedLanguages.all.indexOfFirst { it.code == settings.targetLang }.coerceAtLeast(0)

        MaterialAlertDialogBuilder(this)
            .setTitle("选择目标语言")
            .setSingleChoiceItems(items, currentIdx) { dialog, which ->
                settings.targetLang = SupportedLanguages.all[which].code
                updateToolbarLabels()
                dialog.dismiss()
                if (isTranslated) triggerTranslate()
            }
            .show()
    }

    private fun showSettingsDialog() {
        val dialogBinding = DialogSettingsBinding.inflate(LayoutInflater.from(this))

        when (settings.engine) {
            EngineType.MYMEMORY -> dialogBinding.rbMyMemory.isChecked = true
            EngineType.GOOGLE_PROXY -> dialogBinding.rbGoogleProxy.isChecked = true
            EngineType.OPENAI -> dialogBinding.rbOpenAI.isChecked = true
        }

        dialogBinding.layoutCustomApi.visibility =
            if (settings.engine == EngineType.OPENAI) View.VISIBLE else View.GONE

        dialogBinding.rgEngine.setOnCheckedChangeListener { _, checkedId ->
            dialogBinding.layoutCustomApi.visibility =
                if (checkedId == R.id.rbOpenAI) View.VISIBLE else View.GONE
        }

        dialogBinding.etApiUrl.setText(settings.apiBaseUrl)
        dialogBinding.etApiKey.setText(settings.apiKey)
        dialogBinding.etApiModel.setText(settings.apiModel)
        dialogBinding.switchAutoTranslate.isChecked = settings.autoTranslate

        dialogBinding.btnClearCache.setOnClickListener {
            engine.clearCache()
            Toast.makeText(this, "已清空翻译缓存", Toast.LENGTH_SHORT).show()
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_title)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.save) { _, _ ->
                settings.engine = when (dialogBinding.rgEngine.checkedRadioButtonId) {
                    R.id.rbGoogleProxy -> EngineType.GOOGLE_PROXY
                    R.id.rbOpenAI -> EngineType.OPENAI
                    else -> EngineType.MYMEMORY
                }
                val url = dialogBinding.etApiUrl.text?.toString()?.trim().orEmpty()
                if (url.isNotEmpty()) settings.apiBaseUrl = url
                settings.apiKey = dialogBinding.etApiKey.text?.toString()?.trim().orEmpty()
                settings.apiModel = dialogBinding.etApiModel.text?.toString()?.trim().orEmpty()
                settings.autoTranslate = dialogBinding.switchAutoTranslate.isChecked
                Toast.makeText(this, "设置已保存", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onDestroy() {
        binding.webView.apply {
            stopLoading()
            removeJavascriptInterface("AndroidTranslator")
            destroy()
        }
        super.onDestroy()
    }

    private inner class TranslatorBridge {
        @JavascriptInterface
        fun translateBatch(requestId: String, jsonTexts: String, targetLang: String) {
            lifecycleScope.launch {
                val translatedJson = withContext(Dispatchers.IO) {
                    val inputs = mutableListOf<String>()
                    try {
                        val arr = JSONArray(jsonTexts)
                        for (i in 0 until arr.length()) {
                            inputs.add(arr.optString(i, ""))
                        }
                    } catch (_: Exception) {
                        return@withContext "[]"
                    }

                    val outputs = engine.translateBatch(inputs, targetLang)
                    JSONArray(outputs).toString()
                }

                val js = "window.__wptReceiveTranslation(${JSONObject.quote(requestId)}, ${JSONObject.quote(translatedJson)});"
                binding.webView.evaluateJavascript(js, null)
            }
        }
    }
}
