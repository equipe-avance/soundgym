package com.soundgym.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream

/**
 * Versão de teste do Soundgym para Android.
 * O app inteiro (index.html, em app/src/main/assets) roda dentro de um WebView,
 * sem precisar de internet.
 */
class MainActivity : Activity() {

    private lateinit var web: WebView
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        web = WebView(this)
        web.setBackgroundColor(0xFFD4D4D4.toInt())
        web.overScrollMode = View.OVER_SCROLL_NEVER
        web.isVerticalScrollBarEnabled = false
        web.isHorizontalScrollBarEnabled = false
        setContentView(web)

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true            // curtidas, playlists e configurações ficam salvas
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = true
            cacheMode = WebSettings.LOAD_DEFAULT
            textZoom = 100                      // não deixa o tamanho de fonte do sistema bagunçar o layout
        }

        // Ponte para o app ler as músicas do celular (Minhas músicas)
        web.addJavascriptInterface(NativeBridge(), "SoundgymNative")

        // Links externos abrem no navegador do celular; o app em si fica no WebView
        web.webViewClient = object : WebViewClient() {
            // Toca as músicas do celular: https://soundgym.media/a/<id> vira o arquivo de áudio
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val url = request.url
                if (url.host != MEDIA_HOST) return null
                val id = url.lastPathSegment?.toLongOrNull() ?: return notFound()
                return serveAudio(id, request.requestHeaders)
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.scheme == "file") return false
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, url))
                    true
                } catch (e: Exception) {
                    true
                }
            }
        }

        // Permite escolher arquivos (músicas em "Minhas músicas", fotos de capa e papel de parede)
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    val types = params.acceptTypes.filter { it.contains("/") }
                    type = when {
                        types.any { it.startsWith("image/") } -> "image/*"
                        types.any { it.startsWith("audio/") } -> "audio/*"
                        else -> "*/*"
                    }
                    if (params.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                }
                return try {
                    startActivityForResult(Intent.createChooser(intent, "Escolher arquivo"), PICK_FILES)
                    true
                } catch (e: Exception) {
                    fileCallback = null
                    Toast.makeText(this@MainActivity, "Nenhum app de arquivos encontrado.", Toast.LENGTH_SHORT).show()
                    false
                }
            }
        }

        if (savedInstanceState != null) {
            web.restoreState(savedInstanceState)
        } else {
            web.loadUrl("file:///android_asset/index.html")
        }
    }

    @Deprecated("Usado para devolver os arquivos escolhidos ao WebView")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != PICK_FILES) {
            super.onActivityResult(requestCode, resultCode, data)
            return
        }
        val cb = fileCallback ?: return
        fileCallback = null
        if (resultCode != RESULT_OK || data == null) {
            cb.onReceiveValue(null)
            return
        }
        val uris = mutableListOf<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) uris += clip.getItemAt(i).uri
        } else {
            data.data?.let { uris += it }
        }
        cb.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
    }

    // ---------- Músicas do celular ----------

    private val audioPermission: String
        get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun hasAudioPermission(): Boolean =
        Build.VERSION.SDK_INT < 23 || checkSelfPermission(audioPermission) == PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == ASK_AUDIO && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            web.evaluateJavascript("window.sgDeviceReady && window.sgDeviceReady()", null)
        }
    }

    inner class NativeBridge {
        @JavascriptInterface
        fun hasPermission(): Boolean = hasAudioPermission()

        @JavascriptInterface
        fun requestPermission() {
            runOnUiThread {
                if (!hasAudioPermission() && Build.VERSION.SDK_INT >= 23) requestPermissions(arrayOf(audioPermission), ASK_AUDIO)
            }
        }

        /** Lista as músicas do celular (título, artista, duração em ms) como JSON */
        @JavascriptInterface
        fun listAudio(): String {
            if (!hasAudioPermission()) return "[]"
            val out = JSONArray()
            val cols = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.DURATION
            )
            try {
                contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols,
                    "${MediaStore.Audio.Media.IS_MUSIC} != 0", null,
                    "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
                )?.use { c ->
                    while (c.moveToNext()) {
                        out.put(JSONObject().apply {
                            put("id", c.getLong(0))
                            put("title", c.getString(1) ?: "")
                            put("artist", c.getString(2) ?: "")
                            put("duration", c.getLong(3))
                        })
                    }
                }
            } catch (e: Exception) { }
            return out.toString()
        }
    }

    private fun notFound() = WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), null)

    /** Entrega o arquivo de áudio ao WebView, com suporte a "Range" para poder arrastar a música */
    private fun serveAudio(id: Long, headers: Map<String, String>): WebResourceResponse {
        if (!hasAudioPermission()) return notFound()
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
        return try {
            val type = contentResolver.getType(uri) ?: "audio/mpeg"
            val size = contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            val range = headers.entries.firstOrNull { it.key.equals("Range", true) }?.value
            val input: InputStream = contentResolver.openInputStream(uri) ?: return notFound()
            val cors = mapOf("Access-Control-Allow-Origin" to "*", "Accept-Ranges" to "bytes")
            if (range != null && size > 0) {
                val m = Regex("bytes=(\\d*)-(\\d*)").find(range)
                var start = m?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                var end = m?.groupValues?.get(2)?.toLongOrNull() ?: (size - 1)
                if (end >= size) end = size - 1
                if (start > end) start = 0
                var skipped = 0L
                while (skipped < start) { val k = input.skip(start - skipped); if (k <= 0) break; skipped += k }
                val len = end - start + 1
                WebResourceResponse(type, null, 206, "Partial Content", cors + mapOf(
                    "Content-Range" to "bytes $start-$end/$size",
                    "Content-Length" to len.toString()
                ), LimitedStream(input, len))
            } else {
                WebResourceResponse(type, null, 200, "OK",
                    if (size > 0) cors + mapOf("Content-Length" to size.toString()) else cors, input)
            }
        } catch (e: Exception) {
            notFound()
        }
    }

    /** Lê só "limit" bytes de um arquivo (para respostas de pedaços da música) */
    private class LimitedStream(private val src: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int {
            if (left <= 0) return -1
            val b = src.read(); if (b >= 0) left--; return b
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val n = src.read(b, off, minOf(len.toLong(), left).toInt())
            if (n > 0) left -= n
            return n
        }
        override fun close() = src.close()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }

    companion object {
        private const val PICK_FILES = 4101
        private const val ASK_AUDIO = 4102
        private const val MEDIA_HOST = "soundgym.media"
    }
}
