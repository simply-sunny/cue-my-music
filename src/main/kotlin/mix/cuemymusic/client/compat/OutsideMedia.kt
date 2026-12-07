package mix.cuemymusic.client.compat

internal const val IN_GAME_PLAYER = "Minecraft"

/** Another app, not the game's own player, is playing. */
internal fun outsidePlays(playing: Boolean, player: String): Boolean = playing && player != IN_GAME_PLAYER
