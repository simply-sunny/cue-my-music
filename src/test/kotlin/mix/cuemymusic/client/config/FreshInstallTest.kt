package mix.cuemymusic.client.config

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/** A fresh install changes nothing about how Minecraft sounds. */
class FreshInstallTest {
    @Test
    fun everyEffectIsOff() {
        assertFalse(CueConfig.automix)
        assertFalse(CueConfig.eqEnabled)
        assertFalse(CueConfig.orbit)
        assertFalse(CueConfig.muffleSubmerged)
        assertFalse(CueConfig.muffleHit)
        assertFalse(CueConfig.warpInPortals)
        assertFalse(CueConfig.ringOnExplosion)
    }

    @Test
    fun soundIsUntouched() {
        assertEquals(0f, CueConfig.pitch)
        assertEquals(1f, CueConfig.speed)
        assertEquals(UNFOCUSED_PLAY, CueConfig.unfocused)
    }
}
