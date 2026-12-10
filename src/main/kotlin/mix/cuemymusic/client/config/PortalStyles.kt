package mix.cuemymusic.client.config

/**
 * The portal warp as eight amounts. Picking a style copies its amounts into the settings, which can then be changed
 * one by one.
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

    val names: List<String> get() = ALL.map { it.name } + CUSTOM

    fun current(): String = ALL.firstOrNull {
        it.drop == CueConfig.portalDrop && it.wobble == CueConfig.portalWobble && it.wobbleHz == CueConfig.portalWobbleHz &&
            it.stutter == CueConfig.portalStutter && it.static == CueConfig.portalStatic && it.fade == CueConfig.portalFade &&
            it.muffle == CueConfig.portalMuffle && it.volume == CueConfig.portalVolume
    }?.name ?: CUSTOM

    fun apply(name: String) {
        val style = ALL.firstOrNull { it.name == name } ?: return
        CueConfig.portalDrop = style.drop
        CueConfig.portalWobble = style.wobble
        CueConfig.portalWobbleHz = style.wobbleHz
        CueConfig.portalStutter = style.stutter
        CueConfig.portalStatic = style.static
        CueConfig.portalFade = style.fade
        CueConfig.portalMuffle = style.muffle
        CueConfig.portalVolume = style.volume
    }
}
