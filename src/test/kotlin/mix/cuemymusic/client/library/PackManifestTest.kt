package mix.cuemymusic.client.library

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PackManifestTest {
    @Test
    fun readsSongsPlaylistsAndAlbums() {
        val manifest = PackManifest.parse(
            """{"tracks":{"a:music/x":{"title":"X","artist":"A, B","primary_artist":"A","album":"Al","cover":"","duration":3.5}},
            "collections":[{"key":"playlist:1","name":"P","author":"me","tracks":["a:music/x"]}],
            "albums":[{"name":"Al","artist":"A","tracks":["a:music/x"]}]}""".reader(),
        )
        val song = manifest.tracks.getValue("a:music/x")
        assertEquals("A, B", song.artist)
        assertEquals("A", song.primaryArtist)
        assertNull(song.cover)
        assertEquals(3.5, song.seconds)
        assertEquals("playlist:1", manifest.playlists.single().key)
        assertEquals("album:A/Al", manifest.albums.single().key)
    }
}
