package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent

/**
 * Launches external authentication and code-writing URLs strictly in Chrome Custom Tabs
 * or the system browser. NEVER embeds Google login or aistudio.google.com in a WebView.
 */
object CustomTabsLauncher {
    const val AI_STUDIO_URL = "https://aistudio.google.com/"
    const val GITHUB_DEVICE_URL = "https://github.com/login/device"
    const val GITHUB_TOKEN_CREATE_URL = "https://github.com/settings/tokens/new?scopes=repo,workflow&description=StuGem-Android-IDE"

    fun openExternalUrl(context: Context, url: String): Boolean {
        val uri = Uri.parse(url)
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") return false

        return runCatching {
            val colorParams = CustomTabColorSchemeParams.Builder()
                .setToolbarColor(0xFF0B0E14.toInt())
                .setNavigationBarColor(0xFF0B0E14.toInt())
                .build()
            val intent = CustomTabsIntent.Builder()
                .setDefaultColorSchemeParams(colorParams)
                .setShowTitle(true)
                .build()
            intent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            intent.launchUrl(context, uri)
            true
        }.getOrElse {
            runCatching {
                val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
                true
            }.getOrDefault(false)
        }
    }
}
