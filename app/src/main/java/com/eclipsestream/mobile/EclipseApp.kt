package com.eclipsestream.mobile

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.eclipsestream.mobile.data.CentralClient
import com.eclipsestream.mobile.data.LibraryStore
import com.eclipsestream.mobile.data.SyncClient
import com.eclipsestream.mobile.network.MediaRepository
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.TimeUnit

class EclipseApp : Application(), ImageLoaderFactory {
    companion object {
        private const val CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"
    }

    /** Prefer IPv4 first (matching server.ts ipv4first) to avoid dual-stack mobile/ISP stalls. */
    private val ipv4FirstDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val all = Dns.SYSTEM.lookup(hostname)
            val v4 = all.filterIsInstance<Inet4Address>()
            val rest = all.filter { it !is Inet4Address }
            return v4 + rest
        }
    }

    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(ipv4FirstDns)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val imageHttpClient: OkHttpClient by lazy {
        val refererInterceptor = Interceptor { chain ->
            val original = chain.request()
            val host = original.url.host.lowercase()
            val referer = when {
                host.endsWith("readdetectiveconan.com") || host.contains("mangapill") -> "https://mangapill.com/"
                host.endsWith("atsu.moe") -> "https://atsu.moe/"
                host.contains("mangadex") -> "https://mangadex.org/"
                else -> null
            }
            val builder = original.newBuilder()
            if (referer != null) {
                builder.header("Referer", referer)
                builder.header("User-Agent", if (host.endsWith("atsu.moe") || host.contains("readdetectiveconan")) CHROME_UA else "EclipseStream/2.0")
            }
            chain.proceed(builder.build())
        }
        httpClient.newBuilder()
            .addInterceptor(refererInterceptor)
            .build()
    }

    val libraryStore: LibraryStore by lazy { LibraryStore(this) }
    val syncClient: SyncClient by lazy { SyncClient(httpClient) }
    val centralClient: CentralClient by lazy { CentralClient(httpClient) }
    val repository: MediaRepository by lazy { MediaRepository(httpClient) }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { imageHttpClient }
            .crossfade(true)
            .build()
    }
}
