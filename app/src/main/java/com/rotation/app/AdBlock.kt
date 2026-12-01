package com.rotation.app

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/** A small Brave-Shields-style blocker for YouTube ads and trackers inside the app. */
object AdBlock {
    private val HOSTS = listOf(
        "doubleclick.net", "googleadservices.com", "googlesyndication.com", "google-analytics.com",
        "googletagmanager.com", "googletagservices.com", "imasdk.googleapis.com", "adservice.google.com",
        "pagead2.googlesyndication.com", "ade.googlesyndication.com", "static.doubleclick.net",
        "ads.youtube.com", "s.youtube.com"
    )
    private val PATHS = listOf(
        "/pagead/", "/api/stats/ads", "/api/stats/atr", "/api/stats/qoe?adformat", "/get_midroll_",
        "/ptracking", "/pcs/activeview", "/youtubei/v1/player/ad_break", "/ad_data_204", "/generate_204?ad",
        "/csi_204", "/adview", "/ads?"
    )

    fun blocks(u: Uri): Boolean {
        val host = u.host?.lowercase() ?: return false
        if (HOSTS.any { host == it || host.endsWith(".$it") }) return true
        if (!(host.endsWith("youtube.com") || host.endsWith("youtube-nocookie.com") || host.endsWith("google.com"))) return false
        val path = (u.encodedPath ?: "") + (u.encodedQuery?.let { "?$it" } ?: "")
        return PATHS.any { path.contains(it) }
    }

    fun empty() = WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
}
