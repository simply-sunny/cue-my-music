package mix.cuemymusic.client.config

import com.google.gson.JsonParser
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StoreSaneTest {
    private fun ok(json: String) = Store.sane(JsonParser.parseString(json).asJsonObject)

    @Test
    fun ordinaryFilesPass() {
        assertTrue(ok("""{"version":1,"pitch":-3.5,"list":[1,2,{"x":0.25}],"name":"a"}"""))
    }

    @Test
    fun hugeOrFractionalValuesFail() {
        assertFalse(ok("""{"pitch":1e99}"""))
        assertFalse(ok("""{"a":{"b":[0,-1e12]}}"""))
        assertFalse(ok("""{"version":1.5}"""))
        assertFalse(ok("""{"version":"one"}"""))
    }
}
