package com.smartalign.player

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.webkit.*
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null

    /* ── Activity Result Launchers ── */

    // เปิด file picker สำหรับ LOAD ENGINE (.html)
    private val engineFileLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let { loadEngineFromUri(it) }
    }

    // เปิด file picker สำหรับ WebChromeClient (import .txt/.csv)
    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris = if (result.resultCode == Activity.RESULT_OK) {
            result.data?.let { data ->
                if (data.clipData != null) {
                    Array(data.clipData!!.itemCount) { i -> data.clipData!!.getItemAt(i).uri }
                } else {
                    data.data?.let { arrayOf(it) } ?: emptyArray()
                }
            } ?: emptyArray()
        } else emptyArray()
        fileChooserCallback?.onReceiveValue(uris)
        fileChooserCallback = null
    }

    // ขอ permission mic
    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(this, "Microphone permission required for SmartAlign", Toast.LENGTH_LONG).show()
        }
    }

    /* ── onCreate ── */

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        setupWebView()

        // ขอ mic permission ทันที
        requestMicPermission()

        // โหลด Player HTML จาก assets
        webView.loadUrl("file:///android_asset/index.html")
    }

    /* ── WebView Setup ── */

    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled          = true
            domStorageEnabled          = true
            allowFileAccess            = true
            allowContentAccess         = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode           = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            databaseEnabled            = true
            setSupportMultipleWindows(false)
        }

        // JavaScript Interface สำหรับ save file
        webView.addJavascriptInterface(AndroidBridge(), "AndroidBridge")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                // Intercept blob: download (AppMint ทำไม่ได้ — เราทำได้)
                if (url.startsWith("blob:")) {
                    // ดึง content ผ่าน JS แล้วส่งให้ Bridge
                    view.evaluateJavascript("""
                        (function(){
                          var xhr = new XMLHttpRequest();
                          xhr.open('GET','$url',true);
                          xhr.responseType='blob';
                          xhr.onload=function(){
                            var reader=new FileReader();
                            reader.onloadend=function(){
                              AndroidBridge.onBlobReady(reader.result,'download.txt');
                            };
                            reader.readAsDataURL(xhr.response);
                          };
                          xhr.send();
                        })();
                    """.trimIndent(), null)
                    return true
                }
                return false
            }
        }

        webView.webChromeClient = object : WebChromeClient() {

            // ✅ File Chooser — AppMint มักไม่ implement อันนี้
            override fun onShowFileChooser(
                webView: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                fileChooserCallback?.onReceiveValue(null)
                fileChooserCallback = callback

                val intent = params.createIntent()
                try {
                    fileChooserLauncher.launch(intent)
                } catch (e: Exception) {
                    fileChooserCallback = null
                    Toast.makeText(this@MainActivity, "Cannot open file picker", Toast.LENGTH_SHORT).show()
                    return false
                }
                return true
            }

            // ✅ Mic / Camera permission
            override fun onPermissionRequest(request: PermissionRequest) {
                val perms = request.resources
                val toGrant = mutableListOf<String>()

                for (perm in perms) {
                    when (perm) {
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                            if (ContextCompat.checkSelfPermission(
                                    this@MainActivity, Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                            ) toGrant.add(perm)
                        }
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                            if (ContextCompat.checkSelfPermission(
                                    this@MainActivity, Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                            ) toGrant.add(perm)
                        }
                    }
                }

                if (toGrant.isNotEmpty()) {
                    request.grant(toGrant.toTypedArray())
                } else {
                    request.deny()
                    // ขอ permission แล้ว retry
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }

            // Progress
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                if (newProgress == 100) {
                    supportActionBar?.subtitle = "SmartAlign Player"
                }
            }
        }

        // ✅ Download listener สำหรับ non-blob URL
        webView.setDownloadListener { url, _, contentDisposition, mimetype, _ ->
            if (url.startsWith("data:")) {
                saveDataUri(url, contentDisposition ?: "download.txt")
            }
        }
    }

    /* ── Android Bridge (JS Interface) ── */

    inner class AndroidBridge {

        // รับ download request จาก SmartAlign Player
        @JavascriptInterface
        fun saveFile(filename: String, content: String) {
            runOnUiThread {
                try {
                    val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    dir.mkdirs()
                    val file = File(dir, sanitizeFilename(filename))
                    FileOutputStream(file).use { it.write(content.toByteArray()) }
                    Toast.makeText(this@MainActivity, "✅ Saved: ${file.name}", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, "❌ Save failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

        // รับ blob data จาก JS
        @JavascriptInterface
        fun onBlobReady(base64Data: String, filename: String) {
            runOnUiThread {
                try {
                    val base64 = base64Data.substringAfter(",")
                    val bytes  = android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
                    val dir    = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    dir.mkdirs()
                    val file   = File(dir, sanitizeFilename(filename))
                    FileOutputStream(file).use { it.write(bytes) }
                    Toast.makeText(this@MainActivity, "✅ Downloaded: ${file.name}", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, "❌ Download failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

        // Load engine file — เรียกจาก Player JS
        @JavascriptInterface
        fun openEnginePicker() {
            runOnUiThread { engineFileLauncher.launch("text/html") }
        }
    }

    /* ── Load Engine from URI ── */

    private fun loadEngineFromUri(uri: Uri) {
        try {
            val content = contentResolver.openInputStream(uri)
                ?.bufferedReader()?.readText() ?: return
            val name = getFileName(uri)
            // ส่งกลับเข้า Player JS
            val escaped = content
                .replace("\\", "\\\\")
                .replace("`", "\\`")
                .replace("$", "\\$")
            webView.evaluateJavascript(
                "if(window.loadEngineFromNative) window.loadEngineFromNative(`$escaped`, `$name`);",
                null
            )
        } catch (e: Exception) {
            Toast.makeText(this, "Failed to read file: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    /* ── Helpers ── */

    private fun requestMicPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun saveDataUri(dataUri: String, contentDisposition: String) {
        try {
            val base64 = dataUri.substringAfter(",")
            val bytes  = android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
            val ts     = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val dir    = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val file   = File(dir, "SmartAlign_$ts.txt")
            FileOutputStream(file).use { it.write(bytes) }
            Toast.makeText(this, "✅ Saved: ${file.name}", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Save failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun sanitizeFilename(name: String): String {
        val clean = name.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
        return if (clean.isEmpty()) "SmartAlign_export.txt" else clean
    }

    private fun getFileName(uri: Uri): String {
        var name = "SmartAlign.html"
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val col = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && col >= 0) name = cursor.getString(col)
        }
        return name
    }

    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }
}
