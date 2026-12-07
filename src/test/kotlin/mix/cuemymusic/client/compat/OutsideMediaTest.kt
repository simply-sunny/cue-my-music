package mix.cuemymusic.client.compat

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class OutsideMediaTest {
    @Test
    fun `a playing app outside the game counts`() {
        assertTrue(outsidePlays(playing = true, player = "Spotify"))
    }

    @Test
    fun `our own player and paused apps do not`() {
        assertFalse(outsidePlays(playing = true, player = IN_GAME_PLAYER))
        assertFalse(outsidePlays(playing = false, player = "Spotify"))
    }
}
