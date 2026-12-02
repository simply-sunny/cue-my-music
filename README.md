<p align="center"><img src="src/main/resources/assets/cuemymusic/icon.png" width="128" alt="Cue My Music icon"></p>

<h1 align="center">Cue My Music</h1>

<p align="center">A music player for Minecraft's own soundtrack.<br>Fabric &nbsp;|&nbsp; 26.3</p>

<p align="center">
<a href="https://modrinth.com/mod/cue-my-music"><img src="https://img.shields.io/modrinth/dt/cue-my-music?logo=modrinth&label=Modrinth&color=1bd96a" alt="Modrinth downloads"></a>
<a href="https://www.curseforge.com/minecraft/mc-mods/cue-my-music"><img src="https://img.shields.io/curseforge/dt/1766472?logo=curseforge&label=CurseForge&color=f16436" alt="CurseForge downloads"></a>
<a href="https://github.com/simply-sunny/cue-my-music/releases"><img src="https://img.shields.io/github/v/release/simply-sunny/cue-my-music?label=release&color=2ea44f" alt="Latest release"></a>
<a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue.svg" alt="MIT license"></a>
</p>

---

Browse the game's songs by playlist, track pool or artist, play one, and queue up what's next. Out of the box the game's music plays exactly as it does without the mod. Pitch, speed and a 6-band equalizer apply to every song, and each song can have its own.

Only background music changes. Jukeboxes and sound effects don't.

## Install

For Minecraft 26.3. Java 25. Client-side only. Servers don't need it.

1. Install [Fabric Loader](https://fabricmc.net/use/).
2. Install [Fabric API](https://modrinth.com/mod/fabric-api) and [Fabric Language Kotlin](https://modrinth.com/mod/fabric-language-kotlin).
3. Install [OneConfig](https://modrinth.com/mod/oneconfig), which brings PolyCompose with it. OneClient has both.
4. Put the jar in `mods`.

Open the player from **Music** in OneConfig, with `/cmm`, or with the Open Player key.

## Use

- **Library.** Three sections that fold open: **Playlists** (your playlists and each resource pack's songs), **Track pools** and **Artists**. Click a song to play it and the rest of its list follows. Right-click a song or a list for its menu. Hold `Shift` and click to select, then `Shift ↑` `Shift ↓` extend, `Cmd A` selects all, `Enter` plays, `Delete` removes and `Esc` clears. `Alt ←` and `Alt →` go back and forward.
- **Queue.** The queue button in the player bar opens it. **Next in queue** is what you added. **Next from** is the rest of the list playing, up to 10 songs and then `…`. Drag a row anywhere to move it, double-click to play it now, **Clear** empties the queue. When the game picks the music, the queue shows its upcoming songs.
- **Player bar.** Previous, play or pause, next, repeat (off, all, one), a seek bar and the music volume. Previous restarts a song after its first 3 seconds, then steps back through what played, game songs included. The heart likes a song. The minus button dislikes it.
- **Dislike.** A disliked song is skipped in your lists and in the game's own music. **Disliked Songs** in Playlists lists them.
- **Track pools.** Each place's music is a pool: the title screen, survival, creative, underwater, the End, the credits, the dragon fight and every biome. Take songs out and the game stops playing them there. Put any song in with **Add to track pool** on its menu. **Reset pool** puts it back. A pool plays on until the game would stop it, so a song carries on across biomes.
- **Presets.** **Track Pool Preset** in Settings swaps every pool for the music of an older version, 26.2 back to Alpha, or **C418 only**. The pools and the queue change as soon as you choose.
- **Resume.** Music picks up where it stopped when you come back to a place the game had stopped it in, such as after a dimension change. **Set Resume per Track Pool** adds a **Resume** switch to each pool.
- **Resource packs.** A pack's songs show up as a playlist under the pack's name. A song's title is its file name and its artist is Unknown artist. Where a pack replaces a place's music, that pool plays the pack's songs. Reloading packs pauses the song for the second the sound engine restarts, then it carries on from the same spot.
- **Lobby.** The OneClient lobby has its own background loop, so the game's music doesn't start there. A song you pick plays over it, and the loop steps aside.

### Automix

Turn on **Automix** in Settings and each song blends into the next one in your queue or list. Each song is analysed once, in the background, for its tempo, beats and key. Auto picks the mix: songs with close tempos and keys that fit get a bass swap blend, a near tempo gets a beat-matched fade, anything else a plain fade.

A **Mix** row with an **Edit** button sits between two songs in the queue and in lists. It opens the editor: the song going out above, the song coming in below, the overlap boxed, and a curve for each lane. **▶** plays the mix from a few seconds before it starts, and edits are heard right away. **Save** keeps the mix for those two songs. **Reset to Auto** forgets it.

| Lane | Choices |
| --- | --- |
| Length | 1, 2, 4, 8 or 16 bars of the outgoing song. |
| Volume | Overlap (both songs at full volume), Crossfade, Fade out then in, Cut. |
| EQ | None, Center bass swap, Early bass swap, Cut outgoing bass. |
| Filter | None, Low pass filter in and out, Low pass filter out, Low pass filter in, High pass filter out. |
| Effects | None, Echo out. |
| Looping | None, or loop the outgoing song's last 1 beat, 2 beats or bar. |
| Beatmatching | Speeds the next song up or down, without changing its pitch, to the outgoing song's tempo when they are within 10%. It eases back to its own tempo over 8 seconds. |

The presets are **Auto**, **Fade**, **Rise**, **Blend**, **Echo** and **Cut**. Changing a lane by hand leaves the preset. Automix mixes songs you play from lists and the queue. The game's own music keeps its own timing. A song's tempo is taken as steady, and both songs need the same sample rate.

### Keys

Bind them in **Music → Keybinds**, or Controls. All start unbound.

| Key | Does |
| --- | --- |
| Open Player | Opens or closes Music. |
| Play / Pause | Plays or pauses. |
| Next Song, Previous Song | Skips. |
| Repeat | Cycles off, all, one. |
| Music Volume Up, Music Volume Down | Changes the music volume by 10%. |
| Mute Music | Mutes or unmutes. |

### Commands

They work on any server.

| Command | Does |
| --- | --- |
| `/cmm` | Opens Music. |
| `/cmm play <song>` | Plays the song now. |
| `/cmm play` | Resumes. |
| `/cmm queue <song>` | Adds the song to the queue. |
| `/cmm pause` | Pauses. |
| `/cmm next`, `/cmm prev` | Skips. |
| `/cmm seek <seconds>` | Jumps to a time in the song. |
| `/cmm mute` | Mutes or unmutes. |
| `/cmm volume <0-100\|+10\|-10>` | Sets the music volume, or changes it by 10. |
| `/cmm repeat [off\|all\|one]` | Sets repeat, or cycles it with no argument. |
| `/cmm settings` | Opens Settings. |
| `/cmm settings automix <true\|false>` | Turns Automix on or off. |
| `/cmm settings pitch\|speed\|equalizer\|repeat\|frequency\|volume <value>` | Changes that setting. |

## Configure

Open Music and click **Settings** at the bottom of the library, or run `/cmm settings`. OneConfig saves the settings. Your likes, dislikes, playlists, pool edits and per-song settings are in `config/cuemymusic/`.

| Setting | Default | Notes |
| --- | --- | --- |
| Music Frequency | `Default` | How long the game waits between songs. The game's choices, or **Custom**: a fixed wait, or a random one between two times, up to 30 minutes. The option in Music & Sounds and in PolyPlus opens this one. |
| Track Pool Preset | `Current` | Plays the music of an older version, or C418 only. **26.3** is this version's own music. |
| Resume Music | On | Each place's music picks up where it left off when you come back to it. |
| Set Resume per Track Pool | Off | Shows a **Resume** switch on every track pool. |
| When Unfocused | `Play` | What the music does while Minecraft isn't the active window. **Play** leaves it alone. **Pause** fades it out, pauses it, and picks up where it left off when you come back. **Muffle** and **Mute** keep it playing quieter or silent. |
| Muffle Amount | `55%` | Only with Muffle. How much quieter and duller the music gets. |
| Media Controls | `Auto` | Only with EvergreenHUD. Which player its media buttons control: **In game**, **Outside**, **Both**, or **Auto**. |
| Pitch | `0` | Shifts pitch, −12 to +12 semitones, without changing speed. |
| Speed | `1.00×` | Changes playback speed, 0.5× to 2×, without changing pitch. |
| Normalize Loudness | Off | Brings every song to one level (−28 dB) without boosting into clipping. Each song is measured once, in the background, and kept in `config/cuemymusic/loudness.json`. |
| Automix | Off | Blends each song into the next from your queue and lists. See [Automix](#automix). |
| Equalizer | Off | Six bands: 60 Hz, 230 Hz, 910 Hz, 3.6 kHz, 7 kHz and 14 kHz, ±12 dB. Pick one of 24 presets or drag the bands. |
| Song Settings | | **View** lists the songs with their own pitch, speed or EQ. |

Each slider has a number field beside it: type a value or use its arrows. **Reset** at the bottom puts the playback settings back.

## Troubleshooting

| Problem | Fix |
| --- | --- |
| Game won't start, mentions `oneconfigv1`, `polycompose` or `fabric-language-kotlin` | Install OneConfig and Fabric Language Kotlin for your Minecraft version. |
| Open Player key does nothing | Bind **Open Player** in **Music → Keybinds**. Keys start unbound. |
| A function key changes brightness or volume | On a Mac, hold **fn**, or turn on standard function keys in macOS settings. |
| A change to pitch or speed doesn't apply | Wait for the bar under the slider to finish. Already-queued audio plays out first. |
| Seek is slow on a long song | Seeking decodes up to that point. Far into a 6-minute song can take a moment. |
| Music Frequency in Minecraft's settings says **CMM** | That is on purpose. It opens Cue My Music's Music Frequency. |
| No game music in the OneClient lobby | The lobby plays its own loop. Pick a song or playlist in Music to play your own. |
| A song from a track pool stops when I move | It is bound to that place. Play it from a playlist to keep it across places. |
| A pool says it plays another pool's music, or no music | A **Track Pool Preset** is on. Pick **Current** to go back to this version's music. |
| Automix hands over without blending | The songs aren't analysed yet, they have different sample rates, or the next song is the game's own music. The analysis is kept in `config/cuemymusic/analysis/`. |
| A pack's songs are missing | The pack points at files that don't exist in this version. Vanilla can't play them either. |
| A pack's songs have no artist | Packs don't carry one, so it reads Unknown artist. |
| Music sounds hollow with AirPods or other spatial audio | Turn off **Directional Audio** in **Options → Music & Sounds**. |
| A save file was reset | A file in `config/cuemymusic/` couldn't be read. The old one is next to it as `.broken-` and the time. |

[Report issues](https://github.com/simply-sunny/cue-my-music/issues) with `logs/latest.log` and your Minecraft, mods and loader versions.

### Limits

- Only background music: sound effects and jukeboxes play as normal.
- Mods that replace the music stream, such as radios or other players, may bypass it.
- Pitch and speed sound best within about ±5 semitones and 0.75–1.5×; beyond that, some smearing or echo.
- Minecraft 26.3 only.

## Develop

Requires JDK 25.

```bash
./gradlew :26.3:build
```

The jar is in `versions/26.3/build/libs/`.

`tools/automix-test-pack.py` writes a resource pack of four synthesized songs, 120, 124, 90 and 128 BPM in known keys, to try Automix without any real music. It needs Python 3 and ffmpeg. The songs sit in a sound event vanilla never plays, so they only appear in the library.

```bash
python3 tools/automix-test-pack.py automix-test.zip
```

## License

MIT, see [LICENSE](LICENSE). Copyright © 2026 simply-sunny.

The icon and the pause menu button are made from Minecraft's note block, note particle and "Now playing" textures. Minecraft is a trademark of Mojang Studios. Not affiliated with or endorsed by Mojang or Microsoft.
