package com.dragon.floral.data

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.dragon.floral.playback.PlaybackState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Keeps the PC mirror ("cherry") connected while Floral runs in any form:
 * the UI, the background playback service, or the always-on display. It is
 * started by [com.dragon.floral.playback.PlaybackService] and stays alive
 * for as long as that service (and therefore Floral) is running.
 */
object PcMirrorAgent {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val startLock = Any()
    private var started = false
    private var appContext: Context? = null

    @Volatile
    private var libraryTracks: List<Track> = emptyList()

    private val mediaMutex = Mutex()

    fun ensureStarted(context: Context) {
        val app = context.applicationContext
        synchronized(startLock) {
            if (started) return
            started = true
            appContext = app
            PcMirrorClient.init(app)
            scope.launch { pollLoop() }
            scope.launch {
                val tracks = runCatching { LibraryRepository(app).scan() }.getOrNull()
                if (tracks != null) publishLibrary(tracks)
            }
            scope.launch {
                while (isActive) {
                    delay(10 * 60 * 1000L)
                    val tracks = runCatching { LibraryRepository(app).scan() }.getOrNull()
                    if (tracks != null) publishLibrary(tracks)
                }
            }
        }
    }

    fun publishLibrary(tracks: List<Track>) {
        libraryTracks = tracks
        scope.launch {
            mediaMutex.withLock {
                withContext(Dispatchers.IO) { PcMirrorClient.sendMedia(tracks) }
            }
        }
    }

    fun publishCurrentTrack(track: Track?) {
        if (track == null) return
        scope.launch {
            withContext(Dispatchers.IO) { PcMirrorClient.sendEvent("current_track", track) }
        }
    }

    fun publishCurrentTrack(
        key: String?,
        title: String?,
        artist: String?,
        album: String?,
        durationMs: Long,
    ) {
        if (key.isNullOrBlank()) return
        val track = libraryTracks.firstOrNull { it.key == key }
            ?: Track(
                key = key,
                uri = Uri.EMPTY,
                title = title ?: "Untitled",
                artist = artist ?: "Unknown artist",
                album = album.orEmpty(),
                durationMs = durationMs,
            )
        publishCurrentTrack(track)
    }

    private suspend fun pollLoop() {
        while (scope.isActive) {
            val start = SystemClock.elapsedRealtime()
            val commands = runCatching { PcMirrorClient.poll() }.getOrDefault(emptyList())
            for (command in commands) {
                withContext(Dispatchers.IO) { handle(command) }
            }
            if (commands.isEmpty()) {
                val elapsed = SystemClock.elapsedRealtime() - start
                if (elapsed < 5_000L) delay(5_000L - elapsed)
            }
        }
    }

    private fun handle(command: MirrorCommand) {
        when (command.action) {
            "list" -> {
                val entries = PcMirrorClient.listFiles(command.path)
                PcMirrorClient.sendListing(command.id, command.path ?: "", entries)
            }
            "download" -> {
                val path = command.path ?: return
                val file = File(path)
                if (file.isFile) PcMirrorClient.sendFile(command.id, path, file)
            }
        }
    }
}