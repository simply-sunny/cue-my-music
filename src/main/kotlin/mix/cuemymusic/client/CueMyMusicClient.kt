@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client

import mix.cuemymusic.client.compat.rave.RaveBridgeLoader
import mix.cuemymusic.client.config.*
import mix.cuemymusic.client.library.*
import mix.cuemymusic.client.gui.MusicPage
import mix.cuemymusic.client.player.*
import mix.cuemymusic.client.rave.RaveManager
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
        TrackSettings.load()
        MusicLibrary.initialize()
        CuePlayer.initialize()
        RaveManager.initialize(RaveBridgeLoader.load())
        OneConfigPages.registerIfAbsent(MusicPage)
        CueCommands.register()
    }
}
