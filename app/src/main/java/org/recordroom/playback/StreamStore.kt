package org.recordroom.playback

import android.net.Uri
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.*
import androidx.media3.datasource.cache.*
import androidx.media3.datasource.okhttp.OkHttpDataSource
import java.io.IOException
import org.recordroom.RoomApp
import org.recordroom.sources.origins

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class StreamStore(private val app: RoomApp) {
    private val direct = OkHttpDataSource.Factory(app.catalog.streams)
    private val db by lazy { StandaloneDatabaseProvider(app) }
    private var max = 0
    private var disk: SimpleCache? = null
    private var readers = 0

    @Synchronized
    private fun cached(size: Int): DataSource {
        if (readers == 0 && max != size) {
            disk?.release()
            disk = null
        }
        if (disk == null) {
            disk =
                SimpleCache(
                    app.cacheDir.resolve("streams"),
                    LeastRecentlyUsedCacheEvictor(size * 1024L * 1024L),
                    db,
                )
            max = size
        }
        readers++
        return CacheDataSource.Factory()
            .setCache(requireNotNull(disk))
            .setUpstreamDataSourceFactory(direct)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .createDataSource()
    }

    @Synchronized
    private fun done() {
        readers--
    }

    @Synchronized
    fun clear(): Boolean {
        if (readers > 0) return false
        disk?.release()
        disk = null
        SimpleCache.delete(app.cacheDir.resolve("streams"), db)
        return true
    }

    val factory =
        DataSource.Factory {
            object : DataSource {
                private val listeners = mutableListOf<TransferListener>()
                private var source: DataSource? = null
                private var usingDisk = false

                override fun addTransferListener(listener: TransferListener) {
                    listeners.add(listener)
                }

                override fun open(spec: DataSpec): Long {
                    val l = app.db.state.value
                    val parts = spec.uri.pathSegments
                    val sourceConfig =
                        l.origins().find { it.enabled && it.id == parts.firstOrNull() }
                    if (
                        sourceConfig == null ||
                            parts.size != 3 ||
                            spec.uri.host != "sources.invalid"
                    )
                        throw IOException("音源不可用")
                    usingDisk =
                        l.flag("cache") && sourceConfig.type == "自定义" && parts[1] == "download"
                    val s =
                        if (usingDisk)
                            try {
                                cached(l.number("cacheMB", 256).coerceIn(32, 2048))
                            } catch (_: Exception) {
                                usingDisk = false
                                direct.createDataSource()
                            }
                        else direct.createDataSource()
                    source = s
                    listeners.forEach(s::addTransferListener)
                    return s.open(spec)
                }

                override fun getUri(): Uri? = source?.uri

                override fun getResponseHeaders() = source?.responseHeaders.orEmpty()

                override fun read(buffer: ByteArray, offset: Int, length: Int) =
                    checkNotNull(source).read(buffer, offset, length)

                override fun close() {
                    try {
                        source?.close()
                    } finally {
                        source = null
                        if (usingDisk) {
                            done()
                            usingDisk = false
                        }
                    }
                }
            }
        }
}
