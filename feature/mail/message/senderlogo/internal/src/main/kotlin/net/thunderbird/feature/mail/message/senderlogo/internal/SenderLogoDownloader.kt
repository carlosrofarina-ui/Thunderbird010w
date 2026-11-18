package net.thunderbird.feature.mail.message.senderlogo.internal

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.IOException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Downloads the best icon published by the website of a domain: the icons declared in the home page first, then the
 * conventional `/apple-touch-icon.png` and `/favicon.ico`. Only HTTPS is used and responses are size-limited.
 */
internal class SenderLogoDownloader(
    private val okHttpClient: OkHttpClient,
) {

    @Suppress("ReturnCount")
    fun download(domain: String): Bitmap? {
        for (homePage in listOf("https://$domain/", "https://www.$domain/")) {
            val baseUrl = homePage.toHttpUrlOrNull() ?: continue
            val html = fetchText(baseUrl)
            val pageUrl = html?.first ?: baseUrl

            val candidates = buildList {
                html?.second?.let { page -> IconLinkParser.parse(page).forEach { add(it.href) } }
                add("/apple-touch-icon.png")
                add("/favicon.ico")
            }

            for (candidate in candidates.take(MAX_CANDIDATES)) {
                val url = pageUrl.resolve(candidate)?.takeIf { it.isHttps } ?: continue
                fetchBitmap(url)?.let { return it }
            }

            if (html != null) return null
        }
        return null
    }

    /** Returns the final URL after redirects and the page body, or `null` if the page couldn't be loaded. */
    private fun fetchText(url: HttpUrl): Pair<HttpUrl, String>? {
        return try {
            okHttpClient.newCall(request(url)).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body.source().use { source ->
                    source.request(MAX_HTML_BYTES)
                    source.buffer.readUtf8(minOf(source.buffer.size, MAX_HTML_BYTES))
                }
                response.request.url to body
            }
        } catch (ignored: IOException) {
            // Unreachable page: treated like a page without icons.
            null
        }
    }

    @Suppress("ReturnCount")
    private fun fetchBitmap(url: HttpUrl): Bitmap? {
        return try {
            okHttpClient.newCall(request(url)).execute().use { response ->
                if (!response.isSuccessful) return null
                val contentLength = response.body.contentLength()
                if (contentLength > MAX_IMAGE_BYTES) return null
                val bytes = response.body.source().use { source ->
                    source.request(MAX_IMAGE_BYTES + 1)
                    if (source.buffer.size > MAX_IMAGE_BYTES) return null
                    source.buffer.readByteArray()
                }
                decode(bytes)
            }
        } catch (ignored: IOException) {
            // Download failures fall back to the letter avatar.
            null
        } catch (ignored: IllegalArgumentException) {
            // Invalid image data falls back to the letter avatar.
            null
        }
    }

    @Suppress("ReturnCount")
    private fun decode(bytes: ByteArray): Bitmap? {
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        if (bitmap.width < MIN_ICON_SIZE || bitmap.height < MIN_ICON_SIZE) {
            bitmap.recycle()
            return null
        }
        return bitmap
    }

    private fun request(url: HttpUrl): Request {
        return Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,image/*;q=0.9,*/*;q=0.5")
            .build()
    }

    private companion object {
        const val MAX_HTML_BYTES = 512L * 1024
        const val MAX_IMAGE_BYTES = 512L * 1024
        const val MAX_CANDIDATES = 6
        const val MIN_ICON_SIZE = 16
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android) MandAI"
    }
}
