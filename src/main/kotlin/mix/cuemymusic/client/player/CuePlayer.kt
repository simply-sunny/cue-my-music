package mix.cuemymusic.client.player

import kotlin.math.abs
import kotlin.math.sign
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import mix.cuemymusic.api.CueMusicApi
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.REPEAT_ALL
import mix.cuemymusic.client.config.REPEAT_ONE
import mix.cuemymusic.client.config.Store
import mix.cuemymusic.client.config.TrackSettings
import mix.cuemymusic.client.library.Analysis
import mix.cuemymusic.client.library.MusicLibrary
import mix.cuemymusic.client.library.Pools
import mix.cuemymusic.client.library.Track
import mix.cuemymusic.client.library.isSoundActive
import mix.cuemymusic.client.library.mcId
import mix.cuemymusic.client.library.masterVolume
import mix.cuemymusic.client.library.musicVolume
import mix.cuemymusic.client.library.parseId
import mix.cuemymusic.client.library.setMusicVolume
import mix.cuemymusic.mixins.client.Accessor_MusicManager
//? if = 1.8.9 {
/*import mix.cuemymusic.mixins.client.Accessor_SoundManager
import net.minecraft.client.sound.SoundCategory as SoundSource
import net.minecraft.client.sound.instance.SoundInstance
import net.minecraft.resource.Identifier*/
//?} else {
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.sounds.SoundSource
//?}
//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else if > 1.8.9 {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?}
//? if > 1.8.9 {
import net.minecraft.util.RandomSource
//?}
import org.polyfrost.oneconfig.api.event.v1.eventHandler
import org.polyfrost.oneconfig.api.event.v1.events.TickEvent
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import java.nio.file.Files

object CuePlayer {
    const val ALL = "all"
    const val PLAYLIST_PREFIX = "playlist:"
    const val POOL_PREFIX = "pool:"
    const val SEARCH = "search"
    const val GAME_PLAN = 10
    const val GAME = "game"
    const val PREVIEW = "preview"

    enum class Hold { RELOAD, AMBIENCE, MEDIA, FOCUS, DEVICE_LOST }

    class QueueItem(track: Track, val source: String?) {
        val key: Long = nextKey++
        var track: Track = track
            internal set
    }

    class Upcoming(val track: Track, val queued: QueueItem?, val listIndex: Int)

    private class Remembered(val track: Track, val event: Identifier, val at: Double)

    private class Preview(val context: String, val from: Track, val to: Track, val transition: Transition)

    /** What was playing when a mix preview took over, so it can carry on afterwards. */
    private class Resume(val key: String?, val list: List<Track>, val index: Int, val at: Double, val playing: Boolean)

    /** How far a song has played once the song before it matched its tempo: held for the overlap, then eased back. */
    private class Glide(val ratio: Double, val hold: Double, val over: Double) {
        fun advance(u: Double): Double {
            if (u <= hold) return u * ratio
            val w = (u - hold).coerceAtMost(over)
            val eased = ratio * w + (1.0 - ratio) * w * w / (2 * over)
            return hold * ratio + eased + (u - hold - w)
        }
    }

    private const val NANOS = 1_000_000_000.0
    private const val RESTART_SECONDS = 3.0
    private const val PREVIEW_TAIL = 4.0
    private const val HISTORY = 50
    private const val END_MARGIN = 1.0
    private const val VOLUME_STEP = 0.04
    private const val START_TIMEOUT_NS = 3_000_000_000L
    private const val SAVE_EVERY_TICKS = 100
    private val MENU_EVENT = mcId("music.menu")
    private val SESSION = Store.file("session.json")
    //? if > 1.8.9 {
    private val random = RandomSource.create()
    //?}
    private var nextKey = 0L

    var current by mutableStateOf<Track?>(null)
        private set

    var playing by mutableStateOf(false)
        private set

    var listKey by mutableStateOf<String?>(null)
        private set

    val queue = mutableStateListOf<QueueItem>()

    var gameSong by mutableStateOf<Track?>(null)
        private set

    var held by mutableStateOf<Set<Hold>>(emptySet())
        private set

    var overrideAmbience by mutableStateOf(false)
        private set

    /** Counts every track start, seek and stream teardown, so a callback from a stream that is gone can tell and do nothing. */
    @Volatile
    var playbackGen = 0
        private set

    private var gameSongSince = 0L
    private var list: List<Track> = emptyList()
    private var index = -1
    private var sound: TrackSound? = null
    private var heard = false
    private var startedAt = 0L
    private var offset = 0.0
    private var pausedAt = 0.0
    private var gameHeld: Remembered? = null
    private var heldWasExternal = false
    private var heldExternalSource: SoundSource? = null
    private var externalSound: TrackSound? = null
    private var externalSource: SoundSource? = null
    private var externalSince = 0L
    private var externalHeard = false
    private var externalPending: Remembered? = null
    private var externalPendingSource: SoundSource? = null
    private var preview: Preview? = null
    private var resume: Resume? = null
    private var glide: Glide? = null
    private var planEvent: Identifier? = null
    private val plan = ArrayList<Track>()
    private var bound: Identifier? = null
    private var lastEvent: Identifier? = null
    private var lastGame: Remembered? = null
    private var savedWorld: String? = null
    private val saved = HashMap<Identifier, Remembered>()
    private val plans = HashMap<Identifier, List<Track>>()
    private var ticks = 0
    private var restored = false
    private var reloadingEngine = false
    private var savedMuteVolume = 1.0
    private var idle by mutableStateOf(false)

    var repeatRevision by mutableIntStateOf(0)
        private set

    var planRevision by mutableIntStateOf(0)
        private set

    val nowPlaying: Track? get() = if (idle) gameSong ?: current else current ?: gameSong

    val isPlaying: Boolean get() = if (current != null && !(idle && gameSong != null)) playing else gameSong != null

    /** What the controls show: not playing while other audio has the music held. */
    val sounding: Boolean get() = isPlaying && Hold.MEDIA !in held && Hold.AMBIENCE !in held && Hold.FOCUS !in held && Hold.DEVICE_LOST !in held

    private var overrideMedia = false

    internal val audibleSound: TrackSound?
        get() = when {
            !isPlaying -> null
            current != null && !(idle && gameSong != null) -> sound
            externalSound != null -> externalSound
            else -> (mc.musicManager as? Accessor_MusicManager)?.currentMusic as? TrackSound
        }

    val manual: Boolean get() = current != null && playing

    val suppressesAmbience: Boolean get() = overrideAmbience && manual

    val currentList: List<Track> get() = list

    /** [position] in the time the stream counts in, which the 8D path runs on: real seconds from where it began. */
    val streamSeconds: Double
        get() {
            val start = sound?.startSeconds ?: 0.0
            return start + (position - start) / TrackSettings.speed(nowPlaying)
        }

    val position: Double
        get() {
            val track = nowPlaying ?: return 0.0
            val raw = when {
                current == null || (idle && gameSong != null) -> (System.nanoTime() - gameSongSince) / NANOS
                sound != null && heard -> offset + glided((System.nanoTime() - startedAt) / NANOS * TrackSettings.speed(current))
                sound != null -> offset
                else -> pausedAt
            }
            val looped = loopedAt(raw, track, if (current == null || (idle && gameSong != null)) 0.0 else offset)
            return if (track.seconds.isNaN()) looped else looped.coerceIn(0.0, track.seconds)
        }

    /** Called just before the speed changes: the clock carries on from where the song is now, so the bar doesn't jump. */
    fun settleClock() {
        if (sound == null || !heard || glide != null) return
        offset = position
        startedAt = System.nanoTime()
    }

    private fun glided(u: Double): Double = glide?.advance(u) ?: u

    /** Where in the song the stream is once it has run into the track's loop and started round again. */
    private fun loopedAt(raw: Double, track: Track, from: Double): Double {
        val loop = TrackSettings.loop(track) ?: return raw
        if (from >= loop.end || raw <= loop.end) return raw
        return loop.start + (raw - loop.start) % (loop.end - loop.start)
    }

    /** A song's loop was edited: the playing stream is replaced so the change is heard now. */
    fun loopChanged(track: Track) {
        if (current == track && playing && sound != null) start(track, position)
    }

    val holdsMusic: Boolean get() = (current != null && !idle) || gameHeld != null || externalSound != null || Hold.RELOAD in held || Hold.MEDIA in held

    fun initialize() {
        eventHandler { _: TickEvent.End -> tick() }
    }

    fun play(key: String, tracks: List<Track>, at: Int, from: Double = 0.0) {
        if (at !in tracks.indices) return
        list = tracks
        listKey = key
        index = at
        bound = when {
            key == GAME -> planEvent
            key.startsWith(POOL_PREFIX) -> parseId(key.removePrefix(POOL_PREFIX))?.takeIf { it == situation() }
            else -> null
        }
        if (key != PREVIEW) preview = null
        explicit()
        start(tracks[at], from)
    }

    fun playAll(key: String, tracks: List<Track>) {
        if (tracks.isEmpty()) return
        play(key, tracks, 0)
    }

    fun toggle() {
        if (Hold.MEDIA in held || Hold.FOCUS in held || Hold.DEVICE_LOST in held || (Hold.AMBIENCE in held && manual)) {
            // Pressing play wins over whatever has the music held.
            val resumes = (current != null && playing) || gameHeld != null
            overrideMedia = Hold.MEDIA in held
            explicit()
            release(Hold.MEDIA)
            release(Hold.FOCUS)
            release(Hold.DEVICE_LOST)
            if (resumes) return
        }
        when {
            (current == null || (idle && gameSong != null)) && adoptGameSong() -> pause()
            current == null -> startGameMusic()
            playing -> pause()
            else -> current?.let {
                explicit()
                start(it, pausedAt)
            }
        }
    }

    fun pause() {
        if (current == null) return
        pausedAt = position
        stopSound()
        playing = false
        overrideAmbience = false
    }

    /** Holds what is playing, game songs included. A pause the player makes meanwhile stays a pause when the hold ends. */
    fun holdFor(reason: Hold): Boolean {
        if (!isPlaying || reason in held) return false
        hold(reason)
        return true
    }

    fun next() {
        if (current == null || (idle && gameSong != null)) {
            if (gameSong != null) return skipGame()
            return startGameMusic()
        }
        explicit()
        advance(false)
    }

    /** Drops the queue and the rest of the playing list, so the game's own music is what comes next. */
    fun clearQueue(): () -> Unit {
        val before = queue.toList()
        val oldList = list
        val oldIndex = index
        val key = listKey
        val song = current
        queue.clear()
        val playing = list.getOrNull(index)
        if (listKey != GAME && playing != null) {
            list = listOf(playing)
            index = 0
        }
        return {
            queue.clear()
            queue.addAll(before)
            if (listKey == key && current == song && oldList.getOrNull(oldIndex) == song) {
                list = oldList
                index = oldIndex
            }
        }
    }

    /** Hands the music back to Minecraft: drops the queue and the list, then plays the game's own pick. */
    fun returnToGame(): () -> Unit {
        val key = listKey
        val oldList = list
        val oldIndex = index
        val at = position
        val back = clearQueue()
        stop()
        startGameMusic()
        return {
            if (key != null && oldList.isNotEmpty()) play(key, oldList, oldIndex, at)
            back()
        }
    }

    val fromLibrary: Boolean get() = current != null && listKey != GAME

    fun playQueued(item: QueueItem) {
        if (!queue.remove(item)) return
        explicit()
        start(item.track, 0.0)
    }

    /** Plays one song now; the queue and the playing list carry on after it. */
    fun playOne(track: Track) {
        if (current == null || listKey == GAME || listKey == PREVIEW) return play(SEARCH, listOf(track), 0)
        explicit()
        start(track, 0.0)
    }

    fun playListIndex(at: Int) {
        if (at !in list.indices) return
        index = at
        explicit()
        start(list[at], 0.0)
    }

    fun moveListItem(from: Int, to: Int) {
        if (from !in list.indices || to !in list.indices || from == to) return
        val next = list.toMutableList()
        next.add(to, next.removeAt(from))
        list = next
        // By position, so two copies of the playing song can't swap places with it.
        index = when {
            index == from -> to
            from < index && to >= index -> index - 1
            from > index && to <= index -> index + 1
            else -> index
        }
    }

    fun playGameTrack(at: Int) {
        val event = planEvent ?: return
        val track = plan.getOrNull(at) ?: return
        if (event != situation() || !Pools.playableIn(event, track)) return
        repeat(at + 1) { plan.removeAt(0) }
        planRevision++
        play(GAME, listOf(track), 0)
    }

    private fun startGameMusic() {
        val event = situation() ?: return
        val track = (if (event == planEvent) takePlanned(event) else null) ?: pickGame(event) ?: return
        resumeGame(Remembered(track, event, 0.0))
    }

    fun cycleRepeat() {
        CueConfig.repeat = (CueConfig.repeat + 1) % 3
        CueConfig.save()
        repeatRevision++
    }

    fun previous() {
        if (current == null && !adoptGameSong()) return
        explicit()
        if (position > RESTART_SECONDS) return seek(0.0)
        if (listKey != GAME && index > 0 && list.isNotEmpty()) {
            index -= 1
            return start(list[index], 0.0)
        }
        val back = history.removeLastOrNull()
        if (back == null) {
            if (list.isEmpty()) return seek(0.0)
            index = if (index <= 0) list.lastIndex else index - 1
            return start(list[index], 0.0)
        }
        // Heard again, not newly heard: the one we leave must not be recorded behind it.
        lastHeard = back
        val at = list.indexOf(back)
        if (at >= 0) {
            index = at
        } else {
            list = listOf(back)
            listKey = GAME
            index = 0
        }
        start(back, 0.0)
    }

    fun seek(seconds: Double) {
        val followingGame = current == null || (idle && gameSong != null)
        if (followingGame && !adoptGameSong()) return
        val track = current ?: return
        val end = if (track.seconds.isNaN()) Double.POSITIVE_INFINITY else (track.seconds - END_MARGIN).coerceAtLeast(0.0)
        val target = seconds.coerceIn(0.0, end)
        if (playing) {
            if (followingGame) explicit()
            start(track, target)
        } else {
            pausedAt = target
        }
    }

    fun enqueue(track: Track, source: String? = null) = enqueueAll(listOf(track), source)

    fun enqueueAll(tracks: List<Track>, source: String? = null) {
        queue.addAll(tracks.map { QueueItem(it, source) })
        if (current == null) {
            explicit()
            advance(false)
        }
    }

    fun playNext(tracks: List<Track>, source: String? = null) {
        queue.addAll(0, tracks.map { QueueItem(it, source) })
        if (current == null) {
            explicit()
            advance(false)
        }
    }

    fun removeQueued(item: QueueItem): () -> Unit {
        val at = queue.indexOf(item)
        if (at < 0) return {}
        queue.removeAt(at)
        return { if (item !in queue) queue.add(at.coerceAtMost(queue.size), item) }
    }

    fun moveQueued(from: Int, to: Int) {
        if (from !in queue.indices || to !in queue.indices) return
        queue.add(to, queue.removeAt(from))
    }

    fun upcoming(): List<Upcoming> {
        val out = queue.map { Upcoming(it.track, it, -1) }.toMutableList()
        if (CueConfig.repeat != REPEAT_ONE) {
            for (i in index + 1 until list.size) out.add(Upcoming(list[i], null, i))
            if (CueConfig.repeat == REPEAT_ALL) for (i in 0 until index.coerceAtMost(list.size)) out.add(Upcoming(list[i], null, i))
        }
        return out
    }

    fun stop() {
        glide = null
        bound = null
        stopSound()
        current = null
        playing = false
        idle = false
        listKey = null
        list = emptyList()
        index = -1
        overrideAmbience = false
    }

    /** The song that plays after `current`, as the list and the queue will hand over to it. */
    fun upNext(): Track? {
        if (listKey == PREVIEW) return preview?.takeIf { current == it.from }?.to
        if (CueConfig.repeat == REPEAT_ONE) return null
        queue.firstOrNull()?.let { return it.track }
        if (list.isEmpty() || listKey == GAME) return null
        return when {
            index + 1 < list.size -> list[index + 1]
            CueConfig.repeat == REPEAT_ALL -> list.firstOrNull()
            else -> null
        }
    }

    fun mixes(from: Track): Boolean {
        preview?.let { if (listKey == PREVIEW) return it.from == from }
        return Transitions.enabled && current == from && listKey != GAME
    }

    fun transitionContext(to: Track): String {
        val head = queue.firstOrNull()
        if (head != null && head.track == to) return head.source ?: Transitions.CONTEXT_QUEUE
        return listKey ?: Transitions.CONTEXT_QUEUE
    }

    /** What the stream should blend next, or null for a plain handover. Called from the stream's thread via the client. */
    fun mixPlan(from: Track): Plan? {
        if (!mixes(from)) return null
        val to = upNext() ?: return null
        if (to == from) return null
        Analysis.request(from)
        Analysis.request(to)
        preview?.let { if (listKey == PREVIEW && it.from == from && it.to == to) return Transitions.plan(it.context, from, to, it.transition) }
        return Transitions.plan(transitionContext(to), from, to)
    }

    /** Plays the mix on its own: the queue and playing list stay as they were, and are picked up again when it ends. */
    fun preview(context: String, from: Track, to: Track, transition: Transition, at: Double) {
        if (listKey != PREVIEW) resume = current?.let { Resume(listKey, list, index, position, playing) }
        preview = Preview(context, from, to, transition)
        play(PREVIEW, listOf(from, to), 0, at)
    }

    fun updatePreview(transition: Transition) {
        preview = preview?.let { Preview(it.context, it.from, it.to, transition) }
    }

    fun stopPreview() {
        val back = resume
        resume = null
        if (listKey == PREVIEW) {
            stop()
            preview = null
            if (back != null && back.index in back.list.indices) {
                play(back.key ?: Transitions.CONTEXT_QUEUE, back.list, back.index, back.at)
                if (!back.playing) pause()
            }
        }
        preview = null
    }

    val previewing: Boolean get() = preview != null && listKey == PREVIEW

    /** Called when a blend starts being heard: the incoming song is now the one playing. */
    fun blendedInto(track: Track, at: Double, ratio: Double, overlap: Double) {
        if (sound == null) return
        if (listKey != PREVIEW) {
            if (queue.firstOrNull()?.track == track) queue.removeAt(0)
            else if (list.getOrNull(index + 1) == track) index++
            else if (track != current) index = list.indexOf(track)
        }
        current = track
        offset = at
        startedAt = System.nanoTime()
        heard = true
        glide = if (ratio == 1.0) null else Glide(ratio, overlap, Transitions.GLIDE)
    }

    fun nudgeVolume(by: Float) {
        setMusicVolume(musicVolume() + by.toDouble())
        mc.options.save()
    }

    fun toggleMute() {
        volumeTarget = null
        volumeSave = false
        val current = musicVolume().toDouble()
        if (current > 0.0) {
            savedMuteVolume = current
            setMusicVolume(0.0)
        } else {
            setMusicVolume(savedMuteVolume.takeIf { it > 0.0 } ?: 1.0)
        }
        mc.options.save()
    }

    /** Where the volume is heading while it glides; the slider shows this, not the half-way value. */
    var volumeTarget: Double? = null
        private set
    private var volumeSave = false

    /** Moves the music volume toward [target] in small steps each tick, so dragging the slider doesn't zipper the sound. */
    fun glideVolume(target: Double, save: Boolean = false) {
        volumeTarget = target.coerceIn(0.0, 1.0)
        volumeSave = volumeSave || save
    }

    private fun stepVolume() {
        val target = volumeTarget ?: return
        val now = musicVolume().toDouble()
        val next = if (abs(target - now) <= VOLUME_STEP) target else now + VOLUME_STEP * sign(target - now)
        setMusicVolume(next)
        if (next == target && volumeSave) {
            volumeTarget = null
            volumeSave = false
            mc.options.save()
        }
    }

    val muted: Boolean get() = musicVolume() <= 0f

    fun beginEngineReload() {
        reloadingEngine = true
        hold(Hold.RELOAD)
        Ringing.reset()
        Static.reset()
    }

    fun endEngineReload() {
        reloadingEngine = false
        if (!MusicLibrary.reloadingResources) release(Hold.RELOAD)
    }

    fun hold(reason: Hold) {
        if (reason in held) return
        held = held + reason
        if (sound != null) {
            pausedAt = position
            stopSound()
        }
        holdGame()
    }

    fun release(reason: Hold) {
        if (reason !in held) return
        held = held - reason
        if (held.isNotEmpty()) return
        val track = current
        if (track != null) {
            if (MusicLibrary.get(track.location) == null) {
                if (playing) advance(true) else stop()
            } else if (playing && sound == null) {
                start(track, pausedAt)
            }
        }
        releaseGame()
    }

    fun onLibraryRefreshed() {
        val freshCurrent = current?.let { MusicLibrary.get(it.location) }
        if (current != null && freshCurrent != null) {
            current = freshCurrent
            if (!freshCurrent.seconds.isNaN()) {
                val end = (freshCurrent.seconds - END_MARGIN).coerceAtLeast(0.0)
                if (pausedAt > end) pausedAt = end
                if (offset > end) offset = end
            }
        }
        if (list.isNotEmpty()) {
            val currentLoc = current?.location
            val nextList = ArrayList<Track>(list.size)
            var newIndex = -1
            var keptBefore = 0
            for ((i, item) in list.withIndex()) {
                val fresh = MusicLibrary.get(item.location) ?: continue
                if (item.location == currentLoc && newIndex < 0 && i == index) newIndex = nextList.size
                if (i < index) keptBefore++
                nextList.add(fresh)
            }
            if (newIndex < 0 && currentLoc != null) newIndex = nextList.indexOfFirst { it.location == currentLoc }
            list = nextList
            index = when {
                nextList.isEmpty() || index < 0 -> -1
                newIndex >= 0 -> newIndex
                else -> (keptBefore - 1).coerceIn(-1, nextList.lastIndex)
            }
        }
        for (i in queue.indices.reversed()) {
            val item = queue[i]
            val fresh = MusicLibrary.get(item.track.location)
            if (fresh == null) queue.removeAt(i) else item.track = fresh
        }
        if (history.isNotEmpty()) {
            val kept = history.mapNotNull { MusicLibrary.get(it.location) }
            history.clear()
            history.addAll(kept)
        }
        lastHeard = lastHeard?.let { MusicLibrary.get(it.location) }
        val keptPlan = plan.mapNotNull { track -> MusicLibrary.get(track.location)?.takeIf { planEvent?.let { e -> Pools.playableIn(e, it) } ?: true } }
        plan.clear()
        plan.addAll(keptPlan)
        val keptPlans = plans.mapValues { (event, entries) ->
            entries.mapNotNull { track -> MusicLibrary.get(track.location)?.takeIf { Pools.playableIn(event, it) } }
        }.filterValues { it.isNotEmpty() }
        plans.clear()
        plans.putAll(keptPlans)
        planRevision++
        gameHeld = gameHeld?.let { held ->
            MusicLibrary.get(held.track.location)?.let { Remembered(it, held.event, held.at) }
        }
        if (gameHeld == null) {
            heldWasExternal = false
            heldExternalSource = null
        }
        externalPending = externalPending?.let { pending ->
            MusicLibrary.get(pending.track.location)?.let { Remembered(it, pending.event, pending.at) }
        }
        if (externalPending == null) externalPendingSource = null
        val keptSaved = saved.mapNotNull { (event, rem) ->
            MusicLibrary.get(rem.track.location)?.let { event to Remembered(it, rem.event, rem.at) }
        }
        saved.clear()
        saved.putAll(keptSaved)
        lastGame = lastGame?.let { last ->
            MusicLibrary.get(last.track.location)?.let { Remembered(it, last.event, last.at) }
        }
        gameSong = gameSong?.let { MusicLibrary.get(it.location) }
        if (freshCurrent == null && current != null && !playing) {
            stop()
        } else if (Hold.RELOAD !in held && current != null && freshCurrent == null) {
            if (held.isEmpty()) advance(true)
        }
    }

    private val SoundInstance.eventId: Identifier
        //? if >= 1.21.11 {
        get() = identifier
        //?} else {
        /*get() = location*/
        //?}

    private fun holdGame() {
        if (gameHeld != null || (current != null && !idle)) return
        val ext = externalSound
        if (ext != null) {
            if (!isSoundActive(ext) && System.nanoTime() - externalSince > START_TIMEOUT_NS) return
            gameHeld = Remembered(ext.track, ext.eventId, position)
            heldWasExternal = true
            heldExternalSource = externalSource
            stopExternal()
            gameSong = null
            return
        }
        val manager = mc.musicManager as? Accessor_MusicManager ?: return
        val music = manager.currentMusic as? TrackSound ?: return
        if (!isSoundActive(music)) return
        gameHeld = Remembered(music.track, music.eventId, position)
        heldWasExternal = false
        mc.soundManager.stop(music)
        manager.currentMusic = null
        gameSong = null
    }

    private fun releaseGame() {
        val saved = gameHeld
        val wasExternal = heldWasExternal
        val source = heldExternalSource
        gameHeld = null
        heldWasExternal = false
        heldExternalSource = null
        if (current != null && !idle) return
        if (saved == null) {
            val pending = externalPending
            val pendingSource = externalPendingSource
            if (pending != null && externalSound == null && !Integrations.silenceGameMusic() && MusicLibrary.get(pending.track.location) != null) {
                externalPending = null
                externalPendingSource = null
                startExternal(pending.track, pending.event, pendingSource, pending.at)
            }
            return
        }
        if (wasExternal) {
            if (MusicLibrary.get(saved.track.location) != null) startExternal(saved.track, saved.event, source, saved.at)
            return
        }
        if (saved.event != situation() || !Pools.playableIn(saved.event, saved.track)) return
        resumeGame(saved)
    }

    private fun resumeGame(saved: Remembered) {
        val manager = mc.musicManager as? Accessor_MusicManager ?: return
        manager.currentMusic?.let { mc.soundManager.stop(it) }
        val sound = TrackSound(saved.track, saved.at, saved.event)
        manager.currentMusic = sound
        mc.soundManager.play(sound)
        gameSong = saved.track
        gameSongSince = System.nanoTime() - (saved.at * NANOS).toLong()
    }

    private fun explicit() {
        overrideAmbience = true
    }

    private fun advance(ended: Boolean) {
        if (ended && CueConfig.repeat == REPEAT_ONE) {
            val active = current
            if (active != null && MusicLibrary.get(active.location) != null) return start(active, 0.0)
        }
        if (queue.isNotEmpty()) return start(queue.removeAt(0).track, 0.0)
        if (list.isEmpty()) return if (ended) stop() else handToGame()
        val nextIndex = when {
            index + 1 < list.size -> index + 1
            CueConfig.repeat == REPEAT_ALL -> 0
            ended && listKey != GAME -> return stop()
            else -> return handToGame()
        }
        index = nextIndex
        start(list[nextIndex], 0.0)
    }

    fun forGame(vanilla: SoundInstance): SoundInstance {
        val planned = if (vanilla.eventId == planEvent) takePlanned(vanilla.eventId) else null
        val track = planned ?: pickGame(vanilla.eventId) ?: return vanilla
        return TrackSound(track, 0.0, vanilla.eventId)
    }

    private fun takePlanned(event: Identifier): Track? {
        while (plan.isNotEmpty()) {
            val head = plan.removeAt(0)
            planRevision++
            if (MusicLibrary.get(head.location) != null && Pools.playableIn(event, head)) return head
        }
        return null
    }

    private fun situationalMusic() = runCatching {
        //? if >= 1.21.4 && < 1.21.11 {
        /*mc.situationalMusic?.music()*/
        //?} elif > 1.8.9 {
        mc.situationalMusic
        //?} else {
        /*mc.musicEnvironment*/
        //?}
    }.getOrNull()

    private fun situation(): Identifier? {
        val music = situationalMusic() ?: return null
        return runCatching {
            //? if >= 1.21.11 {
            music.sound().value().location()
            //?} elif >= 1.21.8 {
            /*music.event().value().location()*/
            //?} elif >= 1.21.4 {
            /*music.event.value().location()*/
            //?} elif > 1.8.9 {
            /*music.event.value().location*/
            //?} else {
            /*music.location*/
            //?}
        }.getOrNull()
    }

    fun gameUpcoming(count: Int = GAME_PLAN): List<Track> {
        if (CueConfig.repeat == REPEAT_ONE && current != null) return emptyList()
        if (CueConfig.repeat == REPEAT_ALL && list.isNotEmpty() && current != null) return emptyList()
        val event = situation() ?: return emptyList()
        if (event != planEvent) {
            planEvent?.let { plans[it] = plan.toList() }
            plan.clear()
            plans.remove(event)?.let { plan.addAll(it) }
            planEvent = event
        }
        plan.removeAll { MusicLibrary.get(it.location) == null || !Pools.playableIn(event, it) }
        val excluded = plan.mapTo(HashSet()) { it.location }
        gameSong?.let { excluded.add(it.location) }
        current?.let { excluded.add(it.location) }
        while (plan.size < count) {
            val track = pickGame(event, excluded) ?: break
            if (!excluded.add(track.location)) break
            plan.add(track)
        }
        return plan.take(count)
    }

    fun nextGameTrack(): Track? = gameUpcoming(1).firstOrNull()

    fun moveGameTrack(from: Int, to: Int) {
        if (from !in plan.indices || to !in plan.indices) return
        plan.add(to, plan.removeAt(from))
        planRevision++
    }

    fun refreshGame() {
        plan.clear()
        plans.clear()
        planRevision++
        val fromGameList = current != null && listKey == GAME
        val song = if (fromGameList) current else if (current == null) gameSong else null
        val event = situation()
        if (song != null && !(event?.let { Pools.playableIn(it, song) } ?: Pools.playable(song))) skipGame()
    }

    fun clearRememberedPools() {
        saved.clear()
        lastGame = null
    }

    private fun skipGame() {
        val ext = externalSound
        if (ext != null) {
            val packNext = ext.track.packId
                ?.let(MusicLibrary::byPack)
                ?.filter { it != ext.track && Pools.playable(it) }
                ?.takeIf { it.isNotEmpty() }
                ?.random()
            val next = packNext ?: situation()?.let { pickGame(it, setOf(ext.track.location)) }
            if (next != null) {
                startExternal(next, ext.eventId, externalSource, 0.0)
            } else {
                stopExternal()
                gameSong = null
            }
            return
        }
        val event = situation() ?: (mc.musicManager as? Accessor_MusicManager)?.currentMusic?.eventId ?: return
        val track = (if (event == planEvent) takePlanned(event) else null) ?: pickGame(event)
        if (track == null) {
            if (current != null && listKey == GAME) stop()
            mc.musicManager?.stopPlaying()
            return
        }
        current?.let { stop() }
        resumeGame(Remembered(track, event, 0.0))
    }

    private fun handToGame() {
        val pending = externalPending
        val pendingSource = externalPendingSource
        externalPending = null
        externalPendingSource = null
        if (pending != null && held.isEmpty() && !Integrations.silenceGameMusic() && MusicLibrary.get(pending.track.location) != null) {
            stop()
            startExternal(pending.track, pending.event, pendingSource, 0.0)
            return
        }
        val event = situation()
        val track = event?.let {
            gameUpcoming(1)
            (if (it == planEvent) takePlanned(it) else null) ?: pickGame(it)
        }
        stop()
        if (event != null && track != null) resumeGame(Remembered(track, event, 0.0))
    }

    private fun pickGame(event: Identifier, excluding: Set<Identifier> = emptySet()): Track? {
        val location = when (val pick = Pools.pick(event, excluding)) {
            //? if > 1.8.9 {
            Pools.Pick.Vanilla -> mc.soundManager.getSoundEvent(event)?.getSound(random)?.location
            //?} else {
            /*Pools.Pick.Vanilla -> (mc.soundManager as Accessor_SoundManager).registry.get(event)?.get()?.location?.let(MusicLibrary::canonicalTrackId)*/
            //?}
            Pools.Pick.Silent -> null
            is Pools.Pick.Chosen -> pick.location
        } ?: return null
        return MusicLibrary.get(location)
    }

    private fun adoptGameSong(): Boolean {
        val song = gameSong ?: return false
        val at = position
        val ext = externalSound
        val manager = mc.musicManager as? Accessor_MusicManager
        val live = ext ?: (manager?.currentMusic as? TrackSound)
        val wasExternal = ext != null
        gameSong = null
        externalSound = null
        externalSource = null
        externalHeard = false
        list = listOf(song)
        listKey = GAME
        index = 0
        bound = live?.eventId ?: situation()
        if (live == null || live.track != song || !isSoundActive(live)) {
            start(song, at)
            return true
        }
        if (!wasExternal) manager?.currentMusic = null
        stopSound()
        idle = false
        sound = live
        current = song
        heard = true
        playing = true
        offset = at
        pausedAt = at
        startedAt = System.nanoTime()
        return true
    }

    private fun start(track: Track, from: Double) {
        playbackGen++
        glide = null
        stopSound()
        stopExternal()
        idle = false
        mc.musicManager?.stopPlaying()
        gameHeld = null
        heldWasExternal = false
        heldExternalSource = null
        gameSong = null
        current = track
        offset = from
        pausedAt = from
        heard = false
        playing = true
        if (held.isNotEmpty()) return
        val next = TrackSound(track, from)
        sound = next
        startedAt = System.nanoTime()
        mc.soundManager.play(next)
    }

    private fun stopSound() {
        playbackGen++
        sound?.let { mc.soundManager.stop(it) }
        sound = null
        heard = false
    }

    private val history = ArrayDeque<Track>()
    private var lastHeard: Track? = null

    private fun trackHistory() {
        val now = nowPlaying ?: return
        if (now == lastHeard) return
        lastHeard?.let {
            if (history.lastOrNull() != it) history.addLast(it)
            if (history.size > HISTORY) history.removeFirst()
        }
        lastHeard = now
    }

    private fun tick() {
        stepVolume()
        trackHistory()
        CueMusicApi.tick()
        Devices.tick()
        Integrations.tick()
        if (Integrations.ambiencePlaying()) hold(Hold.AMBIENCE) else release(Hold.AMBIENCE)
        val media = Integrations.externalMedia()
        if (!media) overrideMedia = false
        if (media && !overrideMedia) hold(Hold.MEDIA) else release(Hold.MEDIA)
        rememberPools()
        val active = sound
        if (active != null && held.isEmpty()) {
            if (isSoundActive(active)) {
                if (!heard) {
                    heard = true
                    startedAt = System.nanoTime()
                }
            } else if (musicVolume() <= 0f || masterVolume() <= 0f) {
                // The engine drops a silent sound; the song carries on unheard and comes back at its place when the volume does.
                if (!heard) {
                    heard = true
                    startedAt = System.nanoTime()
                }
            } else if (heard || System.nanoTime() - startedAt > START_TIMEOUT_NS) {
                val track = current
                val at = position
                if (heard && track != null && !track.seconds.isNaN() && at < track.seconds - END_MARGIN) start(track, at) else advance(true)
            }
        }
        endPreview()
        followContext()
        if ((current == null || idle) && Integrations.silenceGameMusic()) silenceGame()
        if (current == null || idle) followGame()
        if (++ticks % SAVE_EVERY_TICKS == 0) saveSession()
    }

    /** A mix preview ends a few seconds after the next song has taken over. */
    private fun endPreview() {
        val p = preview ?: return
        if (listKey != PREVIEW || current != p.to || !heard) return
        val plan = Transitions.plan(p.context, p.from, p.to, p.transition)
        if (position > plan.inStart + (plan.length + plan.tail) * plan.ratio + PREVIEW_TAIL) stopPreview()
    }

    private fun silenceGame() {
        if (externalSound != null) {
            stopExternal()
            if (current == null || idle) gameSong = null
        }
        val manager = mc.musicManager as? Accessor_MusicManager ?: return
        val music = manager.currentMusic ?: return
        if (isSoundActive(music)) mc.musicManager?.stopPlaying()
    }

    private var contextLevel: Any? = null

    private fun followContext() {
        val travelled = contextLevel != null && mc.level != null && contextLevel !== mc.level
        contextLevel = mc.level
        val context = bound ?: return
        val track = current
        if (track == null) {
            bound = null
            return
        }
        if (queue.isNotEmpty()) return
        val now = situation() ?: return
        if (now == context && !travelled) return
        //? if > 1.8.9 {
        val replaces = situationalMusic()?.replaceCurrentMusic() == true
        //?} else {
        /*val replaces = true*/
        //?}
        if (!replaces && !travelled && !crossesTitleScreen(now, context)) return
        if (Pools.resumes(context)) saved[context] = Remembered(track, context, position)
        stop()
    }

    private fun world(): String? {
        mc.level ?: return null
        //? if > 1.8.9 {
        return mc.singleplayerServer?.worldData?.levelName ?: mc.currentServer?.ip ?: "world"
        //?} else {
        /*return mc.server?.worldName ?: mc.currentServer?.ip ?: "world"*/
        //?}
    }

    private fun crossesTitleScreen(from: Identifier, to: Identifier): Boolean =
        (from == MENU_EVENT) != (to == MENU_EVENT)

    private var levelSeen: Any? = null

    private fun rememberPools() {
        val event = situation() ?: return
        val world = world()
        if (world != null) {
            if (savedWorld != null && savedWorld != world) saved.clear()
            savedWorld = world
        }
        val manager = mc.musicManager as? Accessor_MusicManager ?: return
        val activeSound = manager.currentMusic
        if (CueConfig.resumeMusic && activeSound != null && crossesTitleScreen(activeSound.eventId, event)) {
            mc.musicManager?.stopPlaying()
        }
        val music = manager.currentMusic as? TrackSound
        val active = music != null && isSoundActive(music)
        val before = lastEvent
        val travelled = levelSeen != null && mc.level != null && levelSeen !== mc.level
        levelSeen = mc.level
        if (event == before && !travelled) {
            if (music != null && active) lastGame = Remembered(music.track, music.eventId, position)
            return
        }
        lastEvent = event
        if (before == null || current != null || gameHeld != null) {
            lastGame = null
            return
        }
        // Moving between biomes does not stop a song in vanilla unless the new place's music replaces it, so a song
        // still playing is left alone: nothing is saved and nothing is rewound on the way back. A song that did stop
        // (a dimension change stops all sound) is what Resume remembers.
        //? if > 1.8.9 {
        val replaces = situationalMusic()?.replaceCurrentMusic() == true
        //?} else {
        /*val replaces = true*/
        //?}
        if (music != null && active && !replaces && !travelled && !crossesTitleScreen(before, event)) return
        val left = lastGame
        lastGame = null
        if (left != null && Pools.resumes(left.event)) saved[left.event] = left
        if (travelled && music != null) mc.musicManager?.stopPlaying()
        if (!Pools.resumes(event)) return
        val back = saved.remove(event) ?: return
        if (MusicLibrary.get(back.track.location) == null || !Pools.playableIn(event, back.track)) return
        if (music != null) mc.musicManager?.stopPlaying()
        resumeGame(back)
    }

    private fun followGame() {
        val ext = externalSound
        if (ext != null) {
            if (isSoundActive(ext)) {
                externalHeard = true
                if (gameSong != ext.track) {
                    gameSong = ext.track
                    gameSongSince = externalSince
                }
            } else if (externalHeard || System.nanoTime() - externalSince > START_TIMEOUT_NS) {
                stopExternal()
                gameSong = null
            }
            return
        }
        val music = (mc.musicManager as? Accessor_MusicManager)?.currentMusic
        val playingNow = music != null && isSoundActive(music)
        val track = when {
            !playingNow -> null
            music is TrackSound -> music.track
            //? if > 1.8.9 {
            else -> music.sound?.location?.let(MusicLibrary::get)
            //?} else {
            /*else -> resolveExternalTrack(music.location)*/
            //?}
        }
        if (track != gameSong) {
            gameSong = track
            if (music is TrackSound && track != null) {
                gameSongSince = System.nanoTime() - (music.startSeconds * NANOS).toLong()
            } else {
                gameSongSince = System.nanoTime()
            }
        }
    }

    private fun SoundInstance.category(): SoundSource? =
        //? if > 1.8.9 {
        source
        //?} else {
        /*(mc.soundManager as Accessor_SoundManager).registry.get(location)?.category*/
        //?}

    fun onExternalMusic(instance: SoundInstance): Boolean {
        val source = instance.category()
        val event = instance.eventId
        if (!isServerMusic(event.namespace, event.path, source == SoundSource.MUSIC, instance.isLooping)) return false
        val mmCurrent = (mc.musicManager as? Accessor_MusicManager)?.currentMusic
        if (event.namespace == "minecraft" && mmCurrent === instance) return false
        val track = resolveExternalTrack(event) ?: return false
        if (Integrations.silenceGameMusic()) return true
        if ((current != null && !idle) || held.isNotEmpty()) {
            externalPending = Remembered(track, event, 0.0)
            externalPendingSource = source
            return true
        }
        val active = externalSound
        if (active != null && active.track == track && (isSoundActive(active) || System.nanoTime() - externalSince <= START_TIMEOUT_NS)) {
            externalSource = source
            return true
        }
        startExternal(track, event, source, 0.0)
        return true
    }

    fun onExternalStop(id: Identifier?, source: SoundSource?) {
        if (reloadingEngine && id == null && source == null) return
        externalPending?.let { pending ->
            if ((id == null || id == pending.event) && (source == null || source == externalPendingSource)) {
                externalPending = null
                externalPendingSource = null
            }
        }
        if (heldWasExternal) {
            val heldTrack = gameHeld
            if (heldTrack != null && (id == null || id == heldTrack.event) && (source == null || source == heldExternalSource)) {
                gameHeld = null
                heldWasExternal = false
                heldExternalSource = null
            }
        }
        val ext = externalSound ?: return
        if ((id == null || id == ext.eventId) && (source == null || source == externalSource)) {
            stopExternal()
            if (current == null || idle) gameSong = null
        }
    }

    private fun resolveExternalTrack(event: Identifier): Track? {
        //? if > 1.8.9 {
        val weighed = mc.soundManager.getSoundEvent(event) ?: return null
        val loc = weighed.getSound(random)?.location ?: return null
        return MusicLibrary.get(loc)
        //?} else {
        /*val pool = (mc.soundManager as Accessor_SoundManager).registry.get(event) ?: return null
        val sound = pool.get()
        return MusicLibrary.get(MusicLibrary.canonicalTrackId(sound.location))*/
        //?}
    }

    private fun startExternal(track: Track, event: Identifier, source: SoundSource?, at: Double) {
        stopExternal()
        mc.musicManager?.stopPlaying()
        gameHeld = null
        heldWasExternal = false
        heldExternalSource = null
        val next = TrackSound(track, at, event)
        externalSound = next
        externalSource = source
        externalHeard = false
        externalSince = System.nanoTime() - (at * NANOS).toLong()
        gameSong = track
        gameSongSince = externalSince
        mc.soundManager.play(next)
    }

    private fun stopExternal() {
        externalSound?.let { mc.soundManager.stop(it) }
        externalSound = null
        externalSource = null
        externalHeard = false
    }

    fun saveSession() {
        if (!restored) return
        val track = current
        if (track == null && queue.isEmpty() && !Files.exists(SESSION)) return
        val root = JsonObject()
        if (track != null) {
            root.addProperty("track", track.id)
            root.addProperty("at", position)
            root.addProperty("list", listKey)
            root.addProperty("index", index)
            root.add("tracks", JsonArray().apply { list.forEach { add(it.id) } })
        }
        root.add("queue", JsonArray().apply { queue.forEach { item -> add(JsonObject().apply { addProperty("track", item.track.id); item.source?.let { addProperty("source", it) } }) } })
        Store.write(SESSION, root)
    }

    fun restoreSession() {
        if (restored) return
        restored = true
        val root = Store.read(SESSION) ?: return
        root.getAsJsonArray("queue")?.forEach { e ->
            val o = e.asJsonObject
            val track = parseId(o["track"].asString)?.let(MusicLibrary::get) ?: return@forEach
            queue.add(QueueItem(track, o["source"]?.asString))
        }
        val track = root["track"]?.asString?.let(::parseId)?.let(MusicLibrary::get) ?: return
        list = root.getAsJsonArray("tracks")?.mapNotNull { parseId(it.asString)?.let(MusicLibrary::get) }.orEmpty()
        listKey = root["list"]?.asString
        index = list.indexOf(track).takeIf { it >= 0 } ?: root["index"]?.asInt ?: -1
        current = track
        pausedAt = root["at"]?.asDouble ?: 0.0
        playing = false
        idle = true
    }
}
