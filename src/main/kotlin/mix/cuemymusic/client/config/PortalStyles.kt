package mix.cuemymusic.client.config

/**
 * The portal warp as seven amounts. Picking a style copies its amounts into the settings, and the music's volume is set apart from them.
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
    )

    val ALL = listOf(
        Style("Underwater", 70, 20, 0.4f, 0, 0, 40, 100),
        Style("Haunted", 60, 25, 0.3f, 20, 30, 80, 60),
        Style("Dial-up", 0, 0, 1f, 100, 100, 0, 0),
        Style("Void", 15, 0, 1f, 0, 0, 100, 100),
    )

    val names: List<String> get() = ALL.map { it.name }

    fun current(): String = ALL.firstOrNull {
        it.drop == CueConfig.portalDrop && it.wobble == CueConfig.portalWobble && it.wobbleHz == CueConfig.portalWobbleHz &&
            it.stutter == CueConfig.portalStutter && it.static == CueConfig.portalStatic && it.fade == CueConfig.portalFade &&
            it.muffle == CueConfig.portalMuffle
    }?.name ?: ALL.first().name

    fun apply(name: String) {
        val style = ALL.firstOrNull { it.name == name } ?: return
        CueConfig.portalDrop = style.drop
        CueConfig.portalWobble = style.wobble
        CueConfig.portalWobbleHz = style.wobbleHz
        CueConfig.portalStutter = style.stutter
        CueConfig.portalStatic = style.static
        CueConfig.portalFade = style.fade
        CueConfig.portalMuffle = style.muffle
    }
}
