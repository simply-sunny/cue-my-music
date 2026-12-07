package mix.cuemymusic.client.player

internal fun isServerMusic(namespace: String, path: String, musicCategory: Boolean, looping: Boolean): Boolean =
    !looping && path.startsWith("music.") && (musicCategory || namespace == "hypixel_skyblock")
