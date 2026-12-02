package mix.cuemymusic.client.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.REPEAT_ALL
import mix.cuemymusic.client.config.REPEAT_ONE
import mix.cuemymusic.client.config.Store
import mix.cuemymusic.client.config.TrackSettings
import mix.cuemymusic.client.library.Analysis
import mix.cuemymusic.client.library.MusicLibrary
import mix.cuemymusic.client.library.Pools
import mix.cuemymusic.client.library.Track
import mix.cuemymusic.mixins.client.Accessor_MusicManager
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.resources.Identifier
import net.minecraft.sounds.SoundSource
import net.minecraft.util.RandomSource
import org.polyfrost.oneconfig.api.event.v1.eventHandler
import org.polyfrost.oneconfig.api.event.v1.events.TickEvent
import org.polyfrost.oneconfig.utils.v1.dsl.mc

object CuePlayer {
    const val ALL = "all"
    const val PLAYLIST_PREFIX = "playlist:"
    const val POOL_PREFIX = "pool:"
    const val SEARCH = "search"
    const val GAME_PLAN = 10
    const val GAME = "game"
    const val PREVIEW = "preview"

    enum class Hold { RELOAD, AMBIENCE }

    class QueueItem(val track: Track, val source: String?) {
        val key: Long = nextKey++
    }

    class Upcoming(val track: Track, val queued: QueueItem?, val listIndex: Int)

    private class Remembered(val track: Track, val event: Identifier, val at: Double)

    private class Preview(val context: String, val from: Track, val to: Track, val transition: Transition)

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
    private const val HISTORY = 50
    private const val END_MARGIN = 1.0
    private const val START_TIMEOUT_NS = 3_000_000_000L
    private const val SAVE_EVERY_TICKS = 100
    private val MENU_EVENT = Identifier.withDefaultNamespace("music.menu")
    private val SESSION = Store.file("session.json")
    private val random = RandomSource.create()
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

    private var gameSongSince = 0L
    private var list: List<Track> = emptyList()
    private var index = -1
    private var sound: TrackSound? = null
    private var heard = false
    private var startedAt = 0L
    private var offset = 0.0
    private var pausedAt = 0.0
    private var gameHeld: Remembered? = null
    private var preview: Preview? = null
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
    private var savedMuteVolume = 1.0
    private var idle by mutableStateOf(false)

    var repeatRevision by mutableIntStateOf(0)
        private set

    var planRevision by mutableIntStateOf(0)
        private set

    val nowPlaying: Track? get() = if (idle) gameSong ?: current else current ?: gameSong

    val isPlaying: Boolean get() = if (current != null && !(idle && gameSong != null)) playing else gameSong != null

    internal val audibleSound: TrackSound?
        get() = when {
            !isPlaying -> null
            current != null && !(idle && gameSong != null) -> sound
            else -> (mc.musicManager as Accessor_MusicManager).currentMusic as? TrackSound
        }

    val manual: Boolean get() = current != null && playing

    val suppressesAmbience: Boolean get() = overrideAmbience && manual

    val currentList: List<Track> get() = list

    val position: Double
        get() {
            val track = nowPlaying ?: return 0.0
            val raw = when {
                current == null || (idle && gameSong != null) -> (System.nanoTime() - gameSongSince) / NANOS
                sound != null && heard -> offset + glided((System.nanoTime() - startedAt) / NANOS * TrackSettings.speed(current))
                sound != null -> offset
                else -> pausedAt
            }
            return if (track.seconds.isNaN()) raw else raw.coerceIn(0.0, track.seconds)
        }

    private fun glided(u: Double): Double = glide?.advance(u) ?: u

    val holdsMusic: Boolean get() = (current != null && !idle) || gameHeld != null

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
            key.startsWith(POOL_PREFIX) -> Identifier.tryParse(key.removePrefix(POOL_PREFIX))?.takeIf { it == situation() }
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

    /** Pauses what is playing, game songs included, when the window goes to the background. */
    fun pauseForFocus(): Boolean {
        if (!isPlaying) return false
        if ((current == null || (idle && gameSong != null)) && !adoptGameSong()) return false
        pause()
        return true
    }

    fun resumeAfterFocus() {
        if (current != null && !playing) toggle()
    }

    fun next() {
        if (current == null || (idle && gameSong != null)) {
            if (gameSong != null) return skipGame()
            return startGameMusic()
        }
        explicit()
        advance(false)
    }

    fun clearQueue() {
        queue.clear()
    }

    fun playQueued(item: QueueItem) {
        if (!queue.remove(item)) return
        explicit()
        start(item.track, 0.0)
    }

    fun playListIndex(at: Int) {
        if (at !in list.indices) return
        index = at
        explicit()
        start(list[at], 0.0)
    }

    fun moveListItem(from: Int, to: Int) {
        if (from !in list.indices || to !in list.indices || from == to) return
        val playing = list.getOrNull(index)
        val next = list.toMutableList()
        next.add(to, next.removeAt(from))
        list = next
        if (playing != null) index = next.indexOf(playing).coerceAtLeast(0)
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

    fun removeQueued(item: QueueItem) {
        queue.remove(item)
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
        listKey = null
        list = emptyList()
        index = -1
        overrideAmbience = false
    }

    /** The song that plays after `current`, as the list and the queue will hand over to it. */
    fun upNext(): Track? {
        preview?.let { if (listKey == PREVIEW && current == it.from) return it.to }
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

    fun preview(context: String, from: Track, to: Track, transition: Transition, at: Double) {
        preview = Preview(context, from, to, transition)
        play(PREVIEW, listOf(from, to), 0, at)
    }

    fun updatePreview(transition: Transition) {
        preview = preview?.let { Preview(it.context, it.from, it.to, transition) }
    }

    fun stopPreview() {
        if (listKey == PREVIEW) stop()
        preview = null
    }

    val previewing: Boolean get() = preview != null && listKey == PREVIEW

    /** Called when a blend starts being heard: the incoming song is now the one playing. */
    fun blendedInto(track: Track, at: Double, ratio: Double, overlap: Double) {
        if (sound == null) return
        if (queue.firstOrNull()?.track == track) queue.removeAt(0)
        else if (list.getOrNull(index + 1) == track) index++
        else if (track != current) index = list.indexOf(track)
        current = track
        offset = at
        startedAt = System.nanoTime()
        heard = true
        glide = if (ratio == 1.0) null else Glide(ratio, overlap, Transitions.GLIDE)
    }

    fun nudgeVolume(by: Float) {
        val option = mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC)
        option.set((option.get() + by).coerceIn(0.0, 1.0))
        mc.options.save()
    }

    fun toggleMute() {
        val option = mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC)
        if (option.get() > 0.0) {
            savedMuteVolume = option.get()
            option.set(0.0)
        } else {
            option.set(savedMuteVolume.takeIf { it > 0.0 } ?: 1.0)
        }
        mc.options.save()
    }

    val muted: Boolean get() = mc.options.getSoundSourceVolume(SoundSource.MUSIC) <= 0f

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
            if (MusicLibrary.get(track.location) == null) advance(true)
            else if (playing && sound == null) start(track, pausedAt)
        }
        releaseGame()
    }

    private fun holdGame() {
        if (gameHeld != null || current != null) return
        val manager = mc.musicManager as Accessor_MusicManager
        val music = manager.currentMusic as? TrackSound ?: return
        if (!mc.soundManager.isActive(music)) return
        gameHeld = Remembered(music.track, music.identifier, position)
        mc.soundManager.stop(music)
        manager.currentMusic = null
        gameSong = null
    }

    private fun releaseGame() {
        val saved = gameHeld ?: return
        gameHeld = null
        if (current != null || saved.event != situation() || !Pools.playableIn(saved.event, saved.track)) return
        resumeGame(saved)
    }

    private fun resumeGame(saved: Remembered) {
        val manager = mc.musicManager as Accessor_MusicManager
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
        if (ended && CueConfig.repeat == REPEAT_ONE) return current?.let { start(it, 0.0) } ?: Unit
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
        val planned = if (vanilla.identifier == planEvent) takePlanned(vanilla.identifier) else null
        val track = planned ?: pickGame(vanilla.identifier) ?: return vanilla
        return TrackSound(track, 0.0, vanilla.identifier)
    }

    private fun takePlanned(event: Identifier): Track? {
        while (plan.isNotEmpty()) {
            val head = plan.removeAt(0)
            planRevision++
            if (MusicLibrary.get(head.location) != null && Pools.playableIn(event, head)) return head
        }
        return null
    }

    private fun situation(): Identifier? = runCatching { mc.situationalMusic?.sound()?.value()?.location() }.getOrNull()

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
        val event = situation() ?: (mc.musicManager as Accessor_MusicManager).currentMusic?.identifier ?: return
        val track = (if (event == planEvent) takePlanned(event) else null) ?: pickGame(event)
        if (track == null) {
            if (current != null && listKey == GAME) stop()
            mc.musicManager.stopPlaying()
            return
        }
        current?.let { stop() }
        resumeGame(Remembered(track, event, 0.0))
    }

    private fun handToGame() {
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
            Pools.Pick.Vanilla -> mc.soundManager.getSoundEvent(event)?.getSound(random)?.location
            Pools.Pick.Silent -> null
            is Pools.Pick.Chosen -> pick.location
        } ?: return null
        return MusicLibrary.get(location)
    }

    private fun adoptGameSong(): Boolean {
        val song = gameSong ?: return false
        val at = position
        val manager = mc.musicManager as Accessor_MusicManager
        val live = manager.currentMusic as? TrackSound
        gameSong = null
        list = listOf(song)
        listKey = GAME
        index = 0
        bound = live?.identifier ?: situation()
        if (live == null || live.track != song || !mc.soundManager.isActive(live)) {
            start(song, at)
            return true
        }
        manager.currentMusic = null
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
        glide = null
        stopSound()
        idle = false
        mc.musicManager.stopPlaying()
        gameHeld = null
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
        trackHistory()
        Integrations.tick()
        if (Integrations.ambiencePlaying()) hold(Hold.AMBIENCE) else release(Hold.AMBIENCE)
        rememberPools()
        val active = sound
        if (active != null && held.isEmpty()) {
            if (mc.soundManager.isActive(active)) {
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
        followContext()
        if (current == null && Integrations.silenceGameMusic()) silenceGame()
        if (current == null || idle) followGame()
        if (++ticks % SAVE_EVERY_TICKS == 0) saveSession()
    }

    private fun silenceGame() {
        val manager = mc.musicManager as Accessor_MusicManager
        val music = manager.currentMusic ?: return
        if (mc.soundManager.isActive(music)) mc.musicManager.stopPlaying()
    }

    private fun followContext() {
        val context = bound ?: return
        val track = current
        if (track == null) {
            bound = null
            return
        }
        if (queue.isNotEmpty()) return
        val now = situation() ?: return
        if (now == context) return
        val replaces = runCatching { mc.situationalMusic?.replaceCurrentMusic() }.getOrNull() == true
        if (!replaces && !crossesTitleScreen(now, context)) return
        if (Pools.resumes(context)) saved[context] = Remembered(track, context, position)
        stop()
    }

    private fun world(): String? {
        mc.level ?: return null
        return mc.singleplayerServer?.worldData?.levelName ?: mc.currentServer?.ip ?: "world"
    }

    private fun crossesTitleScreen(from: Identifier, to: Identifier): Boolean =
        (from == MENU_EVENT) != (to == MENU_EVENT)

    private fun rememberPools() {
        val event = situation() ?: return
        val world = world()
        if (world != null) {
            if (savedWorld != null && savedWorld != world) saved.clear()
            savedWorld = world
        }
        val manager = mc.musicManager as Accessor_MusicManager
        val activeSound = manager.currentMusic
        if (activeSound != null && crossesTitleScreen(activeSound.identifier, event)) {
            mc.musicManager.stopPlaying()
        }
        val music = manager.currentMusic as? TrackSound
        val active = music != null && mc.soundManager.isActive(music)
        val before = lastEvent
        if (event == before) {
            if (music != null && active) lastGame = Remembered(music.track, music.identifier, position)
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
        val replaces = runCatching { mc.situationalMusic?.replaceCurrentMusic() }.getOrNull() == true
        if (music != null && active && !replaces && !crossesTitleScreen(before, event)) return
        val left = lastGame
        lastGame = null
        if (left != null && Pools.resumes(left.event)) saved[left.event] = left
        if (!Pools.resumes(event)) return
        val back = saved.remove(event) ?: return
        if (MusicLibrary.get(back.track.location) == null || !Pools.playableIn(event, back.track)) return
        if (music != null) mc.musicManager.stopPlaying()
        resumeGame(back)
    }

    private fun followGame() {
        val music = (mc.musicManager as Accessor_MusicManager).currentMusic
        val playingNow = music != null && mc.soundManager.isActive(music)
        val track = when {
            !playingNow -> null
            music is TrackSound -> music.track
            else -> music?.sound?.location?.let(MusicLibrary::get)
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

    fun saveSession() {
        if (!restored) return
        val track = current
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
            val track = Identifier.tryParse(o["track"].asString)?.let(MusicLibrary::get) ?: return@forEach
            queue.add(QueueItem(track, o["source"]?.asString))
        }
        val track = root["track"]?.asString?.let(Identifier::tryParse)?.let(MusicLibrary::get) ?: return
        list = root.getAsJsonArray("tracks")?.mapNotNull { Identifier.tryParse(it.asString)?.let(MusicLibrary::get) }.orEmpty()
        listKey = root["list"]?.asString
        index = list.indexOf(track).takeIf { it >= 0 } ?: root["index"]?.asInt ?: -1
        current = track
        pausedAt = root["at"]?.asDouble ?: 0.0
        playing = false
        idle = true
    }
}
