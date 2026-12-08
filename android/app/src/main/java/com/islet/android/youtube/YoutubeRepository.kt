package com.islet.android.youtube

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamExtractor
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import timber.log.Timber
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * YouTube Music search, playlists and stream lookup, on top of NewPipeExtractor.
 * This is the part of the PixelPlay YouTube support that Islet needs: song search, public
 * playlists, and turning a video id into a playable audio URL.
 */
class YoutubeRepository(appScope: CoroutineScope) {

    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request()
            if (request.header("User-Agent").isNullOrBlank()) {
                chain.proceed(request.newBuilder().header("User-Agent", userAgentFor(request.url.toString())).build())
            } else {
                chain.proceed(request)
            }
        }
        .build()

    /** Used for stream lookups and for playback. */
    val httpClient: OkHttpClient = baseClient.newBuilder()
        .dispatcher(Dispatcher().apply { maxRequests = 16; maxRequestsPerHost = 8 })
        .connectionPool(ConnectionPool(4, 5, TimeUnit.MINUTES))
        .build()

    /** Downloads get their own dispatcher and pool, so a big playlist never queues ahead of playback. */
    val downloadClient: OkHttpClient = baseClient.newBuilder()
        .dispatcher(Dispatcher().apply { maxRequests = 8; maxRequestsPerHost = 4 })
        .connectionPool(ConnectionPool(4, 2, TimeUnit.MINUTES))
        .build()

    /** One lookup per track at a time, cached until the link expires; failures don't poison later lookups. */
    private val streamResolver = StreamResolver(
        backgroundScope = appScope,
        extract = ::extractAudioOnce,
        // A tapped song must not sit in "loading" for minutes: two quick attempts, then a clear error.
        attemptTimeoutMs = 15_000L,
        maxAttempts = 2
    )

    private val iosFallbackLock = Mutex()

    init {
        NewPipe.init(OkHttpDownloader(httpClient))
    }

    /** Songs matching [query] on YouTube Music, from the songs tab or the videos one. */
    suspend fun searchSongs(query: String, type: YtSearchType = YtSearchType.SONGS): Result<List<YtSong>> =
        searchWith("search") {
            itemsFor(query, type)
                .filterIsInstance<StreamInfoItem>()
                .mapNotNull { it.toSong() }
                .distinctBy { it.videoId }
        }

    /** Albums matching [query]. They are playlists on YouTube, so each one opens as a playlist. */
    suspend fun searchAlbums(query: String): Result<List<YtAlbum>> =
        searchWith("album") { itemsFor(query, YtSearchType.ALBUMS).toAlbums() }

    /** Public playlists matching [query]. */
    suspend fun searchPlaylists(query: String): Result<List<YtAlbum>> =
        searchWith("playlist") { itemsFor(query, YtSearchType.PLAYLISTS).toAlbums() }

    /** Artists (channels) matching [query]. */
    suspend fun searchArtists(query: String): Result<List<YtArtist>> =
        searchWith("artist") { itemsFor(query, YtSearchType.ARTISTS).toArtists() }

    /**
     * One query against every tab at once, so the search page can show songs, videos, albums,
     * artists and playlists together. A tab that fails is left empty; only a total failure is
     * reported, because that is a network problem rather than an empty result.
     */
    suspend fun searchAll(query: String): Result<YtSearchResults> = withContext(Dispatchers.IO) {
        val text = query.trim()
        if (text.isEmpty()) return@withContext Result.success(YtSearchResults())
        coroutineScope {
            val songs = async { attempt { itemsFor(text, YtSearchType.SONGS).toSongs() } }
            val videos = async { attempt { itemsFor(text, YtSearchType.VIDEOS).toSongs() } }
            val albums = async { attempt { itemsFor(text, YtSearchType.ALBUMS).toAlbums() } }
            val artists = async { attempt { itemsFor(text, YtSearchType.ARTISTS).toArtists() } }
            val playlists = async { attempt { itemsFor(text, YtSearchType.PLAYLISTS).toAlbums() } }
            val results = listOf(songs.await(), videos.await(), albums.await(), artists.await(), playlists.await())
            val failures = results.mapNotNull { it.exceptionOrNull() }
            if (failures.size == results.size) {
                Result.failure(failures.first().toOnlineException("search"))
            } else {
                Result.success(
                    YtSearchResults(
                        songs = songs.await().getOrElse { emptyList() },
                        videos = videos.await().getOrElse { emptyList() },
                        albums = albums.await().getOrElse { emptyList() },
                        artists = artists.await().getOrElse { emptyList() },
                        playlists = playlists.await().getOrElse { emptyList() }
                    )
                )
            }
        }
    }

    /**
     * Everything one artist has: their songs, albums and singles, playlists they appear on, and
     * videos. The name is searched in each tab, because that is where YouTube Music lists them.
     */
    suspend fun artistPage(artist: YtArtist): Result<YtArtistPage> = withContext(Dispatchers.IO) {
        val name = artist.name.trim()
        if (name.isEmpty()) {
            return@withContext Result.failure(OnlineException("This artist has no name to search for"))
        }
        coroutineScope {
            val songs = async { attempt { itemsFor(name, YtSearchType.SONGS).toSongs() } }
            val albums = async { attempt { itemsFor(name, YtSearchType.ALBUMS).toAlbums() } }
            val playlists = async { attempt { itemsFor(name, YtSearchType.PLAYLISTS).toAlbums() } }
            val videos = async { attempt { itemsFor(name, YtSearchType.VIDEOS).toSongs() } }
            val results = listOf(songs.await(), albums.await(), playlists.await(), videos.await())
            val failures = results.mapNotNull { it.exceptionOrNull() }
            if (failures.size == results.size) {
                Result.failure(failures.first().toOnlineException("artist"))
            } else {
                Result.success(
                    YtArtistPage(
                        artist = artist,
                        songs = songs.await().getOrElse { emptyList() },
                        albums = albums.await().getOrElse { emptyList() },
                        playlists = playlists.await().getOrElse { emptyList() },
                        videos = videos.await().getOrElse { emptyList() }
                    )
                )
            }
        }
    }

    /**
     * The items of one YouTube search, in the tab given by [type]. Empty text never reaches
     * YouTube, so a blank box is not a request.
     */
    private fun itemsFor(query: String, type: YtSearchType): List<InfoItem> {
        val text = query.trim()
        if (text.isEmpty()) return emptyList()
        val extractor = ServiceList.YouTube.getSearchExtractor(text, listOf(filterFor(type)), "")
        extractor.fetchPage()
        return extractor.initialPage.items
    }

    private fun filterFor(type: YtSearchType): String = when (type) {
        YtSearchType.SONGS -> YoutubeSearchQueryHandlerFactory.MUSIC_SONGS
        YtSearchType.VIDEOS -> YoutubeSearchQueryHandlerFactory.MUSIC_VIDEOS
        YtSearchType.ALBUMS -> YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS
        YtSearchType.ARTISTS -> YoutubeSearchQueryHandlerFactory.MUSIC_ARTISTS
        YtSearchType.PLAYLISTS -> YoutubeSearchQueryHandlerFactory.MUSIC_PLAYLISTS
    }

    /** Search work runs on the IO pool and reports a readable error instead of throwing. */
    private suspend fun <T> searchWith(subject: String, block: () -> T): Result<T> =
        withContext(Dispatchers.IO) { safeCall(block) }.recoverFailure(subject)

    /** Like [safeCall], but it keeps a coroutine cancellation and never turns it into a result. */
    private fun <T> attempt(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    private fun List<InfoItem>.toSongs(): List<YtSong> =
        filterIsInstance<StreamInfoItem>().mapNotNull { it.toSong() }.distinctBy { it.videoId }

    private fun List<InfoItem>.toAlbums(): List<YtAlbum> =
        filterIsInstance<PlaylistInfoItem>().mapNotNull { item ->
            // Mixes are generated per song and have no page of their own
            val id = YoutubeIds.playlistIdFromUrl(item.url) ?: return@mapNotNull null
            if (!YoutubeIds.isValidPlaylistId(id) || YoutubeIds.isMixPlaylistId(id)) return@mapNotNull null
            YtAlbum(
                id = id,
                title = item.name.orEmpty(),
                artist = item.uploaderName.orEmpty().removeSuffix(" - Topic"),
                thumbnailUrl = bestThumbnail(item.thumbnails),
                trackCount = item.streamCount
            )
        }.distinctBy { it.id }

    private fun List<InfoItem>.toArtists(): List<YtArtist> =
        filterIsInstance<ChannelInfoItem>()
            .map { YtArtist(it.name.orEmpty(), it.url, bestThumbnail(it.thumbnails)) }
            .filter { it.name.isNotBlank() }
            .distinctBy { it.channelUrl ?: it.name }

    /** Loads a public playlist and its tracks, following pages up to [MAX_PLAYLIST_TRACKS]. */
    suspend fun getPlaylist(playlistId: String): Result<YtPlaylist> = withContext(Dispatchers.IO) {
        if (!YoutubeIds.isValidPlaylistId(playlistId)) {
            return@withContext Result.failure(OnlineException("This playlist link isn't valid"))
        }
        safeCall {
            val url = YoutubeIds.playlistUrl(playlistId)
            val info = PlaylistInfo.getInfo(ServiceList.YouTube, url)
            val items = ArrayList<StreamInfoItem>(info.relatedItems)
            var page = info.nextPage
            var pagesLoaded = 0
            while (page != null && items.size < MAX_PLAYLIST_TRACKS && pagesLoaded < MAX_PLAYLIST_PAGES) {
                currentCoroutineContext().ensureActive()
                val more = PlaylistInfo.getMoreItems(ServiceList.YouTube, url, page)
                items += more.items
                page = more.nextPage
                pagesLoaded++
            }
            YtPlaylist(
                id = playlistId,
                title = info.name.orEmpty().ifBlank { "Playlist" },
                creator = info.uploaderName.orEmpty().removeSuffix(" - Topic"),
                thumbnailUrl = bestThumbnail(info.thumbnails),
                trackCount = info.streamCount,
                tracks = items.mapNotNull { it.toSong() }.distinctBy { it.videoId },
                isTruncated = page != null
            )
        }.recoverFailure("playlist")
    }

    /**
     * @param rejectedUrl a stream URL the caller just got HTTP 403/410 for; it is dropped from the cache.
     * @param forceRefresh ignore anything remembered and look the track up again (manual retry).
     */
    suspend fun getAudio(
        videoId: String,
        priority: ResolvePriority = ResolvePriority.INTERACTIVE,
        rejectedUrl: String? = null,
        forceRefresh: Boolean = false
    ): Result<YoutubeAudio> {
        if (!YoutubeIds.isValidVideoId(videoId)) {
            return Result.failure(OnlineException("That track link isn't valid"))
        }
        return safeCall {
            streamResolver.resolve(videoId, priority = priority, rejectedUrl = rejectedUrl, forceRefresh = forceRefresh)
        }.recoverFailure()
    }

    /**
     * Two tiers: the standard lookup first, and if that turns up nothing playable, the same lookup
     * with NewPipe's iOS client enabled, which exposes streams the default clients sometimes leave
     * out. Unavailable tracks and network failures skip the second tier, since asking again a
     * different way can't help.
     */
    private suspend fun extractAudioOnce(videoId: String): YoutubeAudio = withContext(Dispatchers.IO) {
        try {
            extractWith(videoId)
        } catch (e: ContentNotAvailableException) {
            throw e
        } catch (e: IOException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (first: Exception) {
            Timber.tag("YoutubeRepository").w(first, "Standard lookup found nothing playable; trying the iOS client")
            try {
                iosFallbackLock.withLock {
                    YoutubeStreamExtractor.setFetchIosClient(true)
                    try {
                        extractWith(videoId)
                    } finally {
                        YoutubeStreamExtractor.setFetchIosClient(false)
                    }
                }
            } catch (second: CancellationException) {
                throw second
            } catch (second: Exception) {
                // Report the first failure; it is the one that describes the normal path.
                first.addSuppressed(second)
                throw first
            }
        }
    }

    private fun extractWith(videoId: String): YoutubeAudio {
        val info = StreamInfo.getInfo(ServiceList.YouTube, YoutubeIds.watchUrl(videoId))
        val streams = info.audioStreams
        val index = YoutubeFormatPicker.pick(
            streams.map {
                YoutubeFormatPicker.Candidate(
                    isM4a = it.format == MediaFormat.M4A,
                    bitrate = it.averageBitrate,
                    isPlainUrl = it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP,
                    hasUrl = it.content.isNotBlank()
                )
            }
        ) ?: throw OnlineException("No playable audio found for this track")
        val best: AudioStream = streams[index]
        val isM4a = best.format == MediaFormat.M4A
        return YoutubeAudio(
            url = best.content,
            extension = if (isM4a) "m4a" else "webm",
            mimeType = if (isM4a) "audio/mp4" else "audio/webm",
            contentLength = YoutubeStreamUrls.contentLength(best.content),
            // YouTube puts the real expiry in the URL; caching to that beats a fixed guess.
            expiresAtMs = YoutubeStreamUrls.expiryMillis(best.content),
            userAgent = userAgentFor(best.content)
        )
    }

    private fun bestThumbnail(images: List<Image>, targetPx: Int = COVER_TARGET_PX): String? =
        YoutubeThumbnails.pickSharp(images.map { YoutubeThumbnails.Candidate(it.url, it.width, it.height) }, targetPx)

    private fun StreamInfoItem.toSong(): YtSong? {
        val videoId = YoutubeIds.videoIdFromUrl(url) ?: return null
        return YtSong(
            videoId = videoId,
            title = name.orEmpty(),
            artist = uploaderName.orEmpty().removeSuffix(" - Topic"),
            thumbnailUrl = bestThumbnail(thumbnails),
            durationMs = if (duration > 0) duration * 1000L else 0L
        )
    }

    /** Like runCatching, but never swallows coroutine cancellation. */
    private inline fun <T> safeCall(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    private fun <T> Result<T>.recoverFailure(subject: String = "track"): Result<T> =
        exceptionOrNull()?.let { Result.failure(it.toOnlineException(subject)) } ?: this

    companion object {
        /**
         * The User-Agent NewPipe's own player sends for YouTube streams. It uses a desktop browser
         * string for every client's URLs, and a dedicated one only for visionOS URLs.
         */
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

        fun userAgentFor(streamUrl: String): String =
            if (YoutubeParsingHelper.isVisionOsStreamingUrl(streamUrl)) {
                YoutubeParsingHelper.getVisionOsUserAgent(null)
            } else {
                WEB_USER_AGENT
            }

        private const val COVER_TARGET_PX = 544
        private const val MAX_PLAYLIST_TRACKS = 500
        private const val MAX_PLAYLIST_PAGES = 30
    }
}
