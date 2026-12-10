package mix.cuemymusic.client.config

/**
 * The portal warp as eight amounts. Picking a style copies its amounts into the settings, which can then be changed
 * one by one; a saved style of your own is updated as you change them.
 */
object PortalStyles {
    class Style(
        val name: String,
        val drop: Int,
        val wobble: Int,
        val wobbleHz: Float,
        val stutter: Int,
        val static: Int,
        val fade: Int,
        val muffle: Int,
        val volume: Int = 100,
    )

    val ALL = listOf(
        Style("Warp", 45, 7, 1.3f, 35, 100, 100, 100),
        Style("Tape Stop", 90, 0, 1f, 0, 0, 60, 0),
        Style("Glitch", 10, 3, 3f, 90, 60, 40, 30),
        Style("Dream", 25, 12, 0.6f, 0, 0, 70, 100),
        Style("Radio", 0, 0, 1f, 60, 100, 30, 40),
        Style("Underwater", 70, 20, 0.4f, 0, 0, 40, 100),
        Style("Haunted", 60, 25, 0.3f, 20, 30, 80, 60),
        Style("Dial-up", 0, 0, 1f, 100, 100, 0, 0, 80),
        Style("Void", 15, 0, 1f, 0, 0, 100, 100, 100),
    )

    const val CUSTOM = "Custom"

    private const val NEW = "My Style"
    private const val ITEM = "|"
    private const val FIELD = ";"

    fun mine(): List<Style> = CueConfig.portalSaved.split(ITEM).mapNotNull { text ->
        val p = text.split(FIELD)
        runCatching { Style(p[0], p[1].toInt(), p[2].toInt(), p[3].toFloat(), p[4].toInt(), p[5].toInt(), p[6].toInt(), p[7].toInt(), p[8].toInt()) }.getOrNull()
    }

    val names: List<String> get() = ALL.map { it.name } + mine().map { it.name } + CUSTOM

    fun isMine(name: String): Boolean = mine().any { it.name == name }

    private fun matches(it: Style) = it.drop == CueConfig.portalDrop && it.wobble == CueConfig.portalWobble && it.wobbleHz == CueConfig.portalWobbleHz &&
        it.stutter == CueConfig.portalStutter && it.static == CueConfig.portalStatic && it.fade == CueConfig.portalFade &&
        it.muffle == CueConfig.portalMuffle && it.volume == CueConfig.portalVolume

    fun current(): String = (mine() + ALL).firstOrNull(::matches)?.name ?: CUSTOM

    fun apply(name: String) {
        val style = (ALL + mine()).firstOrNull { it.name == name } ?: return
        CueConfig.portalDrop = style.drop
        CueConfig.portalWobble = style.wobble
        CueConfig.portalWobbleHz = style.wobbleHz
        CueConfig.portalStutter = style.stutter
        CueConfig.portalStatic = style.static
        CueConfig.portalFade = style.fade
        CueConfig.portalMuffle = style.muffle
        CueConfig.portalVolume = style.volume
        CueConfig.portalSelected = if (isMine(name)) name else ""
    }

    private fun write(styles: List<Style>) {
        CueConfig.portalSaved = styles.joinToString(ITEM) {
            listOf(it.name, it.drop, it.wobble, it.wobbleHz, it.stutter, it.static, it.fade, it.muffle, it.volume).joinToString(FIELD)
        }
    }

    private fun now(name: String) = Style(
        name, CueConfig.portalDrop, CueConfig.portalWobble, CueConfig.portalWobbleHz, CueConfig.portalStutter,
        CueConfig.portalStatic, CueConfig.portalFade, CueConfig.portalMuffle, CueConfig.portalVolume,
    )

    /** Keeps the picked style of your own in step with the amounts as they change. */
    fun sync() {
        val name = CueConfig.portalSelected
        if (name.isEmpty()) return
        write(mine().map { if (it.name == name) now(name) else it })
    }

    /** Saves the amounts as a new style of your own and picks it. */
    fun add(): String {
        val taken = names.toSet()
        val name = generateSequence(1) { it + 1 }.map { "$NEW $it" }.first { it !in taken }
        write(mine() + now(name))
        CueConfig.portalSelected = name
        return name
    }

    fun remove(name: String) {
        write(mine().filter { it.name != name })
        if (CueConfig.portalSelected == name) CueConfig.portalSelected = ""
    }
}
