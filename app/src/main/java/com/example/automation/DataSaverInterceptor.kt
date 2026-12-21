package com.example.automation

import java.net.URI

/**
 * Pure-Kotlin request filter designed to cut PR-Turbo mobile data consumption drastically
 * (blocking Instagram Reels/videos, audio streams, analytics/tracking beacons, fonts, and
 * heavy profile/post media images when Data Saver is enabled) while keeping Instagram's core
 * JS/CSS bundles and PR Social UI/Captchas working reliably.
 */
object DataSaverInterceptor {

  private val MEDIA_STREAM_EXTENSIONS = listOf(
    ".mp4", ".m4a", ".m4v", ".m3u8", ".mpd", ".webm", ".ts", ".mp3", ".ogg", ".wav", ".flv", ".mov",
  )

  private val IMAGE_EXTENSIONS = listOf(
    ".jpg", ".jpeg", ".png", ".webp", ".gif", ".avif", ".heic", ".bmp",
  )

  private val FONT_EXTENSIONS = listOf(
    ".woff2", ".woff", ".ttf", ".otf", ".eot",
  )

  private val IG_CORE_SCRIPT_STYLE_EXTENSIONS = listOf(
    ".js", ".mjs", ".css",
  )

  private val TRACKING_AND_TELEMETRY_PATTERNS = listOf(
    "ajax/bz",
    "/bz?",
    "logging_client_events",
    "client_events",
    "falco",
    "/logging",
    "error_reporting",
    "graph.facebook.com",
    "connect.facebook.net",
    "pixel.facebook.com",
    "facebook.com/tr",
    "doubleclick.net",
    "googlesyndication.com",
    "google-analytics.com",
    "googletagmanager.com",
    "hotjar.com",
    "clarity.ms",
    "sentry.io",
    "intercom.io",
    "/api/v1/ads/",
    "/api/v1/clips/",
    "/api/v1/feed/reels",
    "/api/v1/reels/",
    "/api/v1/discover/",
    "/rupload_igvideo/",
    "/rupload_igphoto/",
  )

  private val VIDEO_PATH_AND_QUERY_PATTERNS = listOf(
    "/video/",
    "/videos/",
    "video_",
    "bytestart=",
    "byteend=",
    "mime=video",
    "mime=audio",
    "efg=ey",
    "oe=",
  )

  private val IG_MEDIA_HOST_KEYWORDS = listOf(
    "scontent",
    "igsonar",
    "fbcdn.net/v/",
    "cdninstagram.com/v/",
  )

  /**
   * Returns true if an Instagram WebView sub-resource request should be blocked to save data.
   *
   * CRITICAL: Always allows `.js`, `.mjs`, and `.css` bundles from `static.cdninstagram.com`
   * (and other IG hosts) so the Instagram React app boots and renders the Follow button!
   */
  fun shouldBlockInstagramRequest(rawUrl: String?, dataSaverEnabled: Boolean): Boolean {
    if (rawUrl.isNullOrBlank()) return false
    val lower = rawUrl.trim().lowercase()
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false

    val host = extractHost(lower)
    val pathNoQuery = lower.substringBefore('?').substringBefore('#')

    // Never block Instagram's core React JS/CSS bundles on static CDN or main site!
    val isCoreStaticBundle = IG_CORE_SCRIPT_STYLE_EXTENSIONS.any { pathNoQuery.endsWith(it) } &&
      (host.contains("cdninstagram.com") || host.contains("instagram.com") || host.contains("fbcdn.net"))
    if (isCoreStaticBundle) return false

    // Always block tracking, ads, telemetry, and Reels/Clips APIs
    if (TRACKING_AND_TELEMETRY_PATTERNS.any { lower.contains(it) }) return true

    // Always block video & audio streams (biggest contributor to 400 MB / 5 min drain!)
    if (MEDIA_STREAM_EXTENSIONS.any { pathNoQuery.endsWith(it) }) return true
    if (lower.contains("bytestart=") || lower.contains("byteend=") ||
      lower.contains("mime=video") || lower.contains("mime=audio") ||
      lower.contains("/video/") || lower.contains("/videos/")
    ) {
      return true
    }

    if (!dataSaverEnabled) return false

    // Data Saver ON: block webfonts
    if (FONT_EXTENSIONS.any { pathNoQuery.endsWith(it) }) return true

    // Data Saver ON: block heavy profile/post/reel images & avatars
    if (IMAGE_EXTENSIONS.any { pathNoQuery.endsWith(it) }) return true
    if (IG_MEDIA_HOST_KEYWORDS.any { lower.contains(it) }) return true
    if (host.contains("fbcdn.net") && VIDEO_PATH_AND_QUERY_PATTERNS.any { lower.contains(it) }) return true

    // Never block favicons/manifest/HTML/GraphQL/API needed for login & Follow action
    return false
  }

  /**
   * Returns true if a PR Social / task WebView sub-resource request should be blocked.
   * Keeps PR Social UI icons and Captchas visible; blocks only heavy media & trackers.
   */
  fun shouldBlockTaskSiteRequest(rawUrl: String?, dataSaverEnabled: Boolean): Boolean {
    if (rawUrl.isNullOrBlank()) return false
    val lower = rawUrl.trim().lowercase()
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false

    val host = extractHost(lower)
    // Never interfere with Captcha or Cloudflare challenge assets
    if (host.contains("hcaptcha") || host.contains("recaptcha") || host.contains("cloudflare") || host.contains("gstatic.com")) {
      return false
    }

    val pathNoQuery = lower.substringBefore('?').substringBefore('#')

    if (TRACKING_AND_TELEMETRY_PATTERNS.any { lower.contains(it) }) return true
    if (MEDIA_STREAM_EXTENSIONS.any { pathNoQuery.endsWith(it) }) return true
    if (lower.contains("mime=video") || lower.contains("mime=audio") || lower.contains("bytestart=")) return true

    if (dataSaverEnabled && FONT_EXTENSIONS.any { pathNoQuery.endsWith(it) }) return true

    return false
  }

  /**
   * Lightweight JS injected into Instagram WebView to immediately pause and strip
   * `<video>` and `<audio>` tags so zero media bytes buffer.
   */
  fun buildInstagramMediaKillerScript(dataSaverEnabled: Boolean): String {
    val stripSrcJs = if (dataSaverEnabled) "true" else "false"
    return """
      (function() {
        try {
          var killMedia = function() {
            var els = document.querySelectorAll('video, audio');
            for (var i = 0; i < els.length; i++) {
              var m = els[i];
              try {
                m.autoplay = false;
                m.loop = false;
                m.muted = true;
                m.preload = 'none';
                m.pause();
                if ($stripSrcJs && m.getAttribute('src')) {
                  m.removeAttribute('src');
                  m.removeAttribute('poster');
                  var srcs = m.querySelectorAll('source');
                  for (var j = 0; j < srcs.length; j++) srcs[j].remove();
                  m.load();
                }
              } catch (e) {}
            }
          };
          killMedia();
          if (!window.__prDataSaverObserver && window.MutationObserver && document.documentElement) {
            window.__prDataSaverObserver = new MutationObserver(killMedia);
            window.__prDataSaverObserver.observe(document.documentElement, { childList: true, subtree: true });
          }
        } catch (e) {}
      })();
    """.trimIndent()
  }

  private fun extractHost(lowerUrl: String): String =
    runCatching { URI(lowerUrl).host.orEmpty().lowercase() }.getOrDefault("")
}
