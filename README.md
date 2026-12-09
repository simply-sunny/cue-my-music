<p align="center"><img src="src/main/resources/assets/cuemymusic/icon.png" width="96" alt="Cue My Music icon"></p>

<h1 align="center">Cue My Music</h1>

<p align="center">A music player for Minecraft's own soundtrack.<br>Fabric &nbsp;|&nbsp; Minecraft 1.8.9 and 1.21.1 to 26.4 &nbsp;|&nbsp; client-side</p>

---

Browse the game's songs by playlist, track pool or artist, play one, queue what's next. Out of the box the game's music plays exactly as it does without the mod. Pitch, speed and a 6-band equalizer apply to every song, and each song can have its own. Jukeboxes and sound effects are never touched.

## Install

| Minecraft | Java | Also needs |
| --- | --- | --- |
| 1.8.9 (Ornithe) | 25 | no Fabric API |
| 1.21.1, 1.21.4, 1.21.5, 1.21.8, 1.21.10, 1.21.11 | 21 | [Fabric API](https://modrinth.com/mod/fabric-api) |
| 26.1, 26.2, 26.3, 26.4 | 25 | [Fabric API](https://modrinth.com/mod/fabric-api) |

Every version needs [Fabric Loader](https://fabricmc.net/use/), [Fabric Language Kotlin](https://modrinth.com/mod/fabric-language-kotlin) and [OneConfig](https://modrinth.com/mod/oneconfig). The current version, 2.0.0, isn't released yet, so build it with JDK 25:

```bash
./gradlew :26.3:build   # any version above; jar: versions/<version>/build/libs/
```

Put the jar in `mods`. Open **Music** in OneConfig, run `/cmm`, or bind the Open Player key.

## Use

- **Library:** Playlists, Albums, Resource packs, Track pools, Artists. Click a song to play, right-click for its menu, `Shift`-click to select.
- **Queue:** drag a row to move it, double-click to play it, **Clear** empties it. It also shows what the game will play next.
- **Panels:** drag the edge of the library or the queue to resize it. Dragged narrow, the library folds to icons and the queue closes.
- **Dislike** a song and it is skipped everywhere, the game's music too. **Disliked Songs** lists them.
- **Track pools:** every place's music is a list you can edit. **Track Pool Preset** swaps them all for an older version's music, or C418 only.
- **Resume:** music the game stopped, such as on a dimension change, picks up where it left off. A song still playing is never rewound.
- **Packs:** a resource pack's songs are listed under its name in **Resource packs**, including the active server pack. A pack with `assets/<namespace>/cmm.json` supplies its own titles, artists, covers, playlists and albums.
- **Lobby:** the OneClient lobby keeps its own loop. A song you pick plays over it.

## Automix

Settings → **Automix** blends each song into the next from your queue and lists. Songs are analysed once for tempo, beats and key. A **Mix** row with **Edit** between two songs opens the editor: both waveforms on one timeline, presets (Auto, Fade, Rise, Blend, Echo, Cut), and lanes for Volume, EQ, Filter, Effects, Looping, Beatmatching and length in bars. Only songs from lists and the queue are mixed, not the game's own music. `tools/automix-test-pack.py` makes a resource pack of synthesized songs to try it.

## Settings

Music → **Settings**. Every slider has a number field beside it. Music, Sound and Reactions each reset on their own.

| Tab | Setting | Default | What it does |
| --- | --- | --- | --- |
| Music | Music Frequency | Default | Wait between songs: the game's choices, or Custom (fixed, or random between two times). |
| Music | Track Pool Preset | Current | Plays an older version's music, or C418 only. |
| Music | Music Discs | Off | Adds a Music Discs pool. |
| Music | Resume Music / per Track Pool | Off / Off | Pick up where music left off. The second adds a switch to each pool. |
| Sound | Pitch, Speed | 0, 1× | −12 to +12 semitones, 0.5× to 2×, each without changing the other. |
| Sound | 8D Audio | Off | Moves stereo music around your head. Pick the pattern, speed, direction and reverb. Also per song. |
| Per song | Loop | Off | Repeats part of a song. Type the start and end, drag the handles on the seek bar. |
| Sound | Normalize Loudness | Off | Brings every song to one level without clipping. |
| Sound | Equalizer | Off | 6 bands, 24 presets. |
| Reactions | When Away | Play | Play, Pause, Muffle or Mute while you're away. |
| Reactions | Away Means | Tabbed Out or Menu | What counts as away. With F3+P pause on, tabbing out also opens the game menu. |
| Reactions | Muffle Style | Pillow | Pillow, Next Room, Underwater or Thick Wall. |
| Reactions | Only in Survival | On | Turns the in-world effects off in Creative and Spectator. |
| Reactions | Muffle When Submerged, Ears Ringing, Warp in Portals | Off | The music reacts to water, explosions and portals. |
| Reactions | Muffle on Heavy Hit | Off | Muffles after a falling anvil or block hits you. |
| Controls | Pause While Media Plays | Off | Pauses the music while YouTube, Spotify or another app is playing audio. Sound effects keep playing. Needs EvergreenHUD. |
| Controls | Media Controls, keys | Auto, unbound | Media Controls needs EvergreenHUD. |
| Devices | Output device, pause on disconnect | System | Also the **Connect** panel beside the queue. Each device keeps its own equalizer and music volume. |

Likes, dislikes, playlists, pool edits and per-song settings are in `config/cuemymusic/`.

## Commands and keys

| Command | Does |
| --- | --- |
| `/cmm`, `/cmm settings` | Open Music, or its settings |
| `/cmm play [song]`, `queue <song>`, `pause`, `next`, `prev`, `seek <seconds>` | Playback |
| `/cmm mute`, `volume <0-100\|+10\|-10>`, `repeat [off\|all\|one]` | Volume and repeat |
| `/cmm pitch <value>`, `speed <value>`, `equalizer <true\|false>` | Sound |
| `/cmm frequency <choice>`, `frequency fixed <seconds>`, `frequency random <min> <max>` | Wait between songs |
| `/cmm survival-only`, `muffle-submerged`, `muffle-on-hit` (not 1.8.9), `warp-in-portals`, `ears-ringing` `<true\|false>`, `submerged-amount <0-100>` | Reactions |
| `/cmm device`, `device list`, `use <name>`, `system`, `forget`, `panel`, `pause-on-disconnect <true\|false>` | Output device |

They work on any server. Keys (Open Player, Play / Pause, Next, Previous, Repeat, Volume Up and Down, Mute) are unbound until you set them in Music → Settings → Controls.

## Troubleshooting

| Problem | Fix |
| --- | --- |
| Won't start, mentions `oneconfigv1`, `polycompose` or `fabric-language-kotlin` | Install OneConfig and Fabric Language Kotlin for your Minecraft version. |
| A pitch or speed change is slow to apply | Wait for the bar under the slider. Queued audio plays out first. |
| Music Frequency in Minecraft's options says **CMM** | On purpose. It opens this mod's setting. |
| Songs from a pack have no artist | The pack needs an `assets/<namespace>/cmm.json`. |
| Music sounds hollow with spatial audio | Turn off **Directional Audio** in Music & Sounds. |

[Report issues](https://github.com/simply-sunny/cue-my-music/issues) with `logs/latest.log`. Limits: mods that replace the music stream may bypass it.

## License

MIT, see [LICENSE](LICENSE). Copyright © 2026 simply-sunny. The icon is made from Minecraft's note block and note particle textures. Not affiliated with or endorsed by Mojang or Microsoft.
