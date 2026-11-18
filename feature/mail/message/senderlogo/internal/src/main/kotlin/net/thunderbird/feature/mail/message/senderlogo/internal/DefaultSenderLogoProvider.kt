package net.thunderbird.feature.mail.message.senderlogo.internal

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.LruCache
import java.util.concurrent.ConcurrentHashMap
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.core.featureflag.keys.GeneratedFeatureFlagKey
import net.thunderbird.feature.mail.message.senderlogo.SenderLogoProvider

internal class DefaultSenderLogoProvider(
    private val featureFlagProvider: FeatureFlagProvider,
    private val downloader: SenderLogoDownloader,
    private val diskCache: SenderLogoDiskCache,
) : SenderLogoProvider {

    /** One lock per domain, so the message list doesn't download the same logo several times in parallel. */
    private val locks = ConcurrentHashMap<String, Any>()

    /** Recently used logos and domains without a logo, so scrolling the list doesn't hit the disk for every row. */
    private val memoryCache = LruCache<String, Bitmap>(MEMORY_CACHE_ENTRIES)
    private val domainsWithoutLogo: MutableSet<String> = ConcurrentHashMap.newKeySet()

    @Suppress("ReturnCount")
    override fun loadLogo(emailAddress: String, sizeInPx: Int): Bitmap? {
        if (sizeInPx <= 0) return null
        if (!featureFlagProvider.provide(GeneratedFeatureFlagKey.SENDER_LOGOS).isEnabled()) return null

        val domain = LogoDomainResolver.resolve(emailAddress) ?: return null
        val logo = synchronized(locks.getOrPut(domain) { Any() }) { loadDomainLogo(domain) } ?: return null

        return renderAvatar(logo, sizeInPx)
    }

    @Suppress("ReturnCount")
    private fun loadDomainLogo(domain: String): Bitmap? {
        memoryCache.get(domain)?.let { return it }
        if (domain in domainsWithoutLogo) return null

        val logo = when (val cached = diskCache.get(domain)) {
            is SenderLogoDiskCache.Entry.Logo -> cached.bitmap
            SenderLogoDiskCache.Entry.NoLogo -> null
            null -> downloadLogo(domain)
        }

        if (logo == null) {
            domainsWithoutLogo.add(domain)
        } else {
            memoryCache.put(domain, logo)
        }
        return logo
    }

    private fun downloadLogo(domain: String): Bitmap? {
        val downloaded = downloader.download(domain)
        if (downloaded == null) {
            diskCache.putNoLogo(domain)
            return null
        }

        val normalized = scaleDown(downloaded)
        diskCache.putLogo(domain, normalized)
        return normalized
    }

    private fun scaleDown(bitmap: Bitmap): Bitmap {
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= STORED_LOGO_SIZE) return bitmap

        val scale = STORED_LOGO_SIZE.toFloat() / largest
        val scaled = Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    /** Draws the logo centered on a white square; the message list crops it to a circle like the letter avatars. */
    private fun renderAvatar(logo: Bitmap, sizeInPx: Int): Bitmap {
        val avatar = Bitmap.createBitmap(sizeInPx, sizeInPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(avatar)
        canvas.drawColor(Color.WHITE)

        val box = sizeInPx * LOGO_FRACTION
        val scale = box / maxOf(logo.width, logo.height)
        val width = logo.width * scale
        val height = logo.height * scale
        val left = (sizeInPx - width) / 2f
        val top = (sizeInPx - height) / 2f

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(
            logo,
            Rect(0, 0, logo.width, logo.height),
            RectF(left, top, left + width, top + height),
            paint,
        )
        return avatar
    }

    private companion object {
        const val STORED_LOGO_SIZE = 256
        const val LOGO_FRACTION = 0.68f
        const val MEMORY_CACHE_ENTRIES = 64
    }
}
