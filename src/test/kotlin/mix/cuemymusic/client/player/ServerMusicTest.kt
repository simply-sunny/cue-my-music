package mix.cuemymusic.client.player

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ServerMusicTest {
    @Test
    fun `SkyBlock music participates in playback even outside the music category`() {
        assertTrue(isServerMusic("hypixel_skyblock", "music.hub", musicCategory = false, looping = false))
    }

    @Test
    fun `jukebox sounds and looping ambience remain separate`() {
        assertFalse(isServerMusic("other_pack", "music.hub", musicCategory = false, looping = false))
        assertFalse(isServerMusic("minecraft", "music_disc.cat", musicCategory = true, looping = false))
        assertFalse(isServerMusic("hypixel_skyblock", "music.hub", musicCategory = true, looping = true))
    }
}
