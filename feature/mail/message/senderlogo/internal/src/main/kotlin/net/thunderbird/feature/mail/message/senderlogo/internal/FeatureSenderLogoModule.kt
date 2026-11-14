package net.thunderbird.feature.mail.message.senderlogo.internal

import android.content.Context
import java.io.File
import java.util.concurrent.TimeUnit
import net.thunderbird.feature.mail.message.senderlogo.SenderLogoProvider
import okhttp3.OkHttpClient
import org.koin.dsl.module

private const val TIMEOUT_SECONDS = 8L

val featureSenderLogoModule = module {
    single<SenderLogoProvider> {
        DefaultSenderLogoProvider(
            featureFlagProvider = get(),
            downloader = SenderLogoDownloader(
                okHttpClient = OkHttpClient.Builder()
                    .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .callTimeout(TIMEOUT_SECONDS * 2, TimeUnit.SECONDS)
                    .followSslRedirects(false)
                    .build(),
            ),
            diskCache = SenderLogoDiskCache(directory = File(get<Context>().cacheDir, "sender_logos")),
        )
    }
}
