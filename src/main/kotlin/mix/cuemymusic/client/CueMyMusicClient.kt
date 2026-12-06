@file:OptIn(ExperimentalOneConfigUiApi::class)

package mix.cuemymusic.client

import mix.cuemymusic.client.compat.rave.RaveBridgeLoader
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.rave.RaveManager
import mix.cuemymusic.client.config.DeviceProfiles
import mix.cuemymusic.client.config.Dislikes
import mix.cuemymusic.client.config.Likes
import mix.cuemymusic.client.config.Playlists
import mix.cuemymusic.client.config.TrackSettings
import mix.cuemymusic.client.library.Pools
import mix.cuemymusic.client.gui.MusicPage
import mix.cuemymusic.client.library.MusicLibrary
import mix.cuemymusic.client.player.CuePlayer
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
        DeviceProfiles.load()
        TrackSettings.load()
        MusicLibrary.initialize()
        CuePlayer.initialize()
        RaveManager.initialize(RaveBridgeLoader.load())
        OneConfigPages.registerIfAbsent(MusicPage)
        CueCommands.register()
    }
}
