package mix.cuemymusic.client.library

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PackNamesTest {
    @Test
    fun derivesServerPackTitleFromDescription() {
        assertEquals("Hypixel SkyBlock", PackNames.serverTitle("Hypixel SkyBlock"))
        assertEquals("Hypixel SkyBlock", PackNames.serverTitle("§eHypixel SkyBlock\n§7by Hypixel"))
        assertNull(PackNames.serverTitle("   "))
    }
}
