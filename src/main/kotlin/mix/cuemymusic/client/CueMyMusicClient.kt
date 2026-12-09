@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client

import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.DeviceProfiles
import mix.cuemymusic.client.config.Dislikes
import mix.cuemymusic.client.config.Likes
import mix.cuemymusic.client.config.Playlists
import mix.cuemymusic.client.config.TrackSettings
import mix.cuemymusic.client.library.Pools
import mix.cuemymusic.client.library.SongStore
import mix.cuemymusic.client.gui.MusicPage
import mix.cuemymusic.client.library.MusicLibrary
import mix.cuemymusic.client.player.CuePlayer
import mix.cuemymusic.client.player.Transitions
import net.fabricmc.api.ClientModInitializer
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.page.OneConfigPages

object CueMyMusicClient : ClientModInitializer {
    override fun onInitializeClient() {
        CueConfig.preload()
        Likes.load()
        Dislikes.load()
        Playlists.load()
        Pools.load()
        SongStore.load()
        DeviceProfiles.load()
        TrackSettings.load()
        Transitions.load()
        MusicLibrary.initialize()
        CuePlayer.initialize()
        OneConfigPages.registerIfAbsent(MusicPage)
        CueCommands.register()
    }
}
