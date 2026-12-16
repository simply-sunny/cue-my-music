package mix.cuemymusic.client.compat

internal const val IN_GAME_PLAYER = "Minecraft"

internal fun outsidePlays(playing: Boolean, player: String): Boolean = playing && player != IN_GAME_PLAYER
