package com.droidwall.studio

import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.widget.EditText
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {
    private lateinit var web: WebView

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = true
        web.webChromeClient = object : WebChromeClient() {
            override fun onJsPrompt(
                view: WebView?, url: String?, message: String?, defaultValue: String?,
                result: JsPromptResult
            ): Boolean {
                val input = EditText(this@MainActivity).apply { setText(defaultValue.orEmpty()) }
                AlertDialog.Builder(this@MainActivity)
                    .setTitle(message ?: "Enter a name")
                    .setView(input)
                    .setPositiveButton("OK") { _, _ -> result.confirm(input.text.toString()) }
                    .setNegativeButton("Cancel") { _, _ -> result.cancel() }
                    .setOnCancelListener { result.cancel() }
                    .show()
                return true
            }

            override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message ?: "Are you sure?")
                    .setPositiveButton("Yes") { _, _ -> result.confirm() }
                    .setNegativeButton("No") { _, _ -> result.cancel() }
                    .setOnCancelListener { result.cancel() }
                    .show()
                return true
            }
        }
        web.webViewClient = WebViewClient()
        web.addJavascriptInterface(WallpaperBridge(this), "AndroidWallpaper")
        setContentView(web)
        web.loadUrl("file:///android_asset/editor.html")
    }

    override fun onDestroy() {
        if (::web.isInitialized) {
            web.removeJavascriptInterface("AndroidWallpaper")
            web.destroy()
        }
        super.onDestroy()
    }

    private class WallpaperBridge(private val activity: Activity) {
        private val prefs get() = activity.getSharedPreferences("wallpaper", Context.MODE_PRIVATE)

        @JavascriptInterface
        fun saveDesign(json: String) {
            try {
                val data = JSONObject(json)
                prefs.edit().putString("design", data.toString()).apply()
            } catch (_: Exception) { }
        }

        @JavascriptInterface
        fun saveNamedDesign(name: String, json: String): Boolean {
            val cleanName = name.trim().take(48)
            if (cleanName.isEmpty()) return false
            return try {
                val design = JSONObject(json)
                val all = try { JSONObject(prefs.getString("designs", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
                all.put(cleanName, design)
                prefs.edit()
                    .putString("designs", all.toString())
                    .putString("design", design.toString())
                    .apply()
                true
            } catch (_: Exception) { false }
        }

        @JavascriptInterface
        fun listSavedDesigns(): String {
            return try {
                val all = JSONObject(prefs.getString("designs", "{}") ?: "{}")
                val names = JSONArray()
                val iterator = all.keys()
                while (iterator.hasNext()) names.put(iterator.next())
                names.toString()
            } catch (_: Exception) { "[]" }
        }

        @JavascriptInterface
        fun loadNamedDesign(name: String): String {
            return try {
                val all = JSONObject(prefs.getString("designs", "{}") ?: "{}")
                all.optJSONObject(name)?.toString() ?: ""
            } catch (_: Exception) { "" }
        }

        @JavascriptInterface
        fun deleteNamedDesign(name: String): Boolean {
            return try {
                val all = JSONObject(prefs.getString("designs", "{}") ?: "{}")
                if (!all.has(name)) return false
                all.remove(name)
                prefs.edit().putString("designs", all.toString()).apply()
                true
            } catch (_: Exception) { false }
        }

        @JavascriptInterface
        fun saveMedia(dataUrl: String, originalName: String): String {
            return try {
                val comma = dataUrl.indexOf(',')
                if (comma < 0) return ""
                val encoded = dataUrl.substring(comma + 1)
                if (encoded.length > 18_000_000) return ""
                val bytes = Base64.decode(encoded, Base64.DEFAULT)
                if (bytes.size > 12 * 1024 * 1024) return ""
                val ext = if (dataUrl.startsWith("data:image/jpeg", ignoreCase = true)) "jpg" else "png"
                val file = File(activity.filesDir, "wallpaper-background-${System.currentTimeMillis()}.$ext")
                file.writeBytes(bytes)
                file.absolutePath
            } catch (_: Exception) { "" }
        }

        @JavascriptInterface
        fun loadMediaPreview(path: String): String {
            return try {
                val file = File(path).canonicalFile
                val privateDir = activity.filesDir.canonicalFile
                if (file.parentFile != privateDir || !file.name.startsWith("wallpaper-background-") ||
                    !file.isFile || file.length() > 12L * 1024L * 1024L) return ""
                val mime = if (file.extension.equals("jpg", true)) "image/jpeg" else "image/png"
                "data:$mime;base64," + Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            } catch (_: Exception) { "" }
        }

        @JavascriptInterface
        fun applyWallpaper() {
            activity.runOnUiThread {
                val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
                    putExtra(
                        WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                        ComponentName(activity, DroidWallWallpaperService::class.java)
                    )
                }
                activity.startActivity(intent)
            }
        }
    }
}
