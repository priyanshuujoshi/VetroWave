package me.kasvith.ytms.android.player

import java.util.concurrent.ConcurrentHashMap

/**
 * Maps resolved stream URIs (including HLS manifests) to their required InnerTube HTTP User-Agent
 * so Media3 ExoPlayer uses the exact User-Agent expected by `googlevideo.com`.
 */
object StreamHeaderRegistry {
  private val uriUserAgents = ConcurrentHashMap<String, String>()

  fun register(uri: String, userAgent: String) {
    if (uri.isNotBlank() && userAgent.isNotBlank()) {
      uriUserAgents[uri] = userAgent
    }
  }

  fun userAgentFor(uri: String): String? {
    uriUserAgents[uri]?.let { return it }
    val hostPrefix = uri.substringBefore('?')
    return uriUserAgents.entries.firstOrNull { hostPrefix.startsWith(it.key.substringBefore('?')) }?.value
  }
}
