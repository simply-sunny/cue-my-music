package mix.cuemymusic.client.library

import mix.cuemymusic.client.config.CueConfig
//? if >= 1.21.11 {
import net.minecraft.resources.Identifier
//?} else if > 1.8.9 {
/*import net.minecraft.resources.ResourceLocation as Identifier*/
//?}
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PresetsTest {
    @AfterEach
    fun resetPreset() {
        CueConfig.poolPreset = Presets.CURRENT
    }

    @Test
    fun includes263WildernessBound() {
        assertEquals("26.3 Wilderness Bound", Presets.label("26.3"))
        //? if >= 26.3 {
        assertTrue("26.3" in Presets.choices)
        //?} else {
        /*assertTrue("26.3" !in Presets.choices)*/
        //?}
    }

    @Test
    fun musicDiscsRespectSelectedVersionPreset() {
        val discs = Catalog.DISC_TRACKS.entries.map { (path, entry) ->
            Track(mcId(path), entry.title, entry.artist, entry.album.name, Art.NONE, null, entry.seconds)
        }
        fun allowedCount(preset: String): Int {
            CueConfig.poolPreset = preset
            return discs.count { Presets.allows(it) }
        }
        assertEquals(22, allowedCount(Presets.CURRENT))
        assertEquals(22, allowedCount("26.3"))
        assertEquals(22, allowedCount("26.2"))
        assertEquals(21, allowedCount("1.21.6"))
        assertEquals(19, allowedCount("1.21"))
        assertEquals(16, allowedCount("1.20"))
        assertEquals(15, allowedCount("1.19"))
        assertEquals(14, allowedCount("1.18"))
        assertEquals(13, allowedCount("1.16"))
        assertEquals(12, allowedCount("1.7"))
        assertEquals(2, allowedCount("alpha"))
        assertEquals(12, allowedCount(Presets.C418))
    }

    @Test
    fun legacyPathsResolveCatalogAndPresets() {
        val entry = Catalog.trackEntry("music/menu/menu1")
        assertEquals("Mutation", entry?.title)
        assertEquals("C418", entry?.artist)
        assertEquals("Minecraft - Volume Beta", entry?.album?.name)
        val track = Track(mcId("music/menu/menu1"), entry!!.title, entry.artist, entry.album.name, Art.NONE, null, entry.seconds)
        CueConfig.poolPreset = "1.7"
        assertTrue(Presets.allows(track))
        CueConfig.poolPreset = "alpha"
        assertTrue(!Presets.allows(track))
    }
}
