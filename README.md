<p align="center"><img src="src/main/resources/assets/cuemymusic/icon.png" width="128" alt="Cue My Music icon"></p>

<h1 align="center">Cue My Music</h1>

<p align="center">A music player for Minecraft's own soundtrack.<br>Fabric &amp; Quilt: 26.3 &nbsp;|&nbsp; Ornithe: 1.8.9</p>

<p align="center">
<a href="https://modrinth.com/mod/cue-my-music"><img src="https://img.shields.io/modrinth/dt/cue-my-music?logo=modrinth&label=Modrinth&color=1bd96a" alt="Modrinth downloads"></a>
<a href="https://www.curseforge.com/minecraft/mc-mods/cue-my-music"><img src="https://img.shields.io/curseforge/dt/1766472?logo=curseforge&label=CurseForge&color=f16436" alt="CurseForge downloads"></a>
<a href="https://github.com/simply-sunny/cue-my-music/releases"><img src="https://img.shields.io/github/v/release/simply-sunny/cue-my-music?label=release&color=2ea44f" alt="Latest release"></a>
<a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue.svg" alt="MIT license"></a>
</p>

---

Browse every song in the game by artist or resource pack. Play one and the rest of its page follows, queue up what's next, or like it for later. When you're done, the game takes over exactly as it would without the mod, and the queue shows which song it picked and when it plays. Pitch, speed, and a 6-band equalizer apply to every song. Pitch and speed are separate: drop the music 2 semitones without slowing it down, or play it at 1.2× without raising it.

Search finds songs on YouTube Music too: download them, or paste a YouTube, Spotify or SoundCloud link, and they join your library.

Only background music is affected. Jukeboxes and sound effects play as normal.

## Install

Client-side only. Servers don't need it. For **1.8.9**, install Ornithe Loader and OSL, use Java 25 or newer, and put the 1.8.9 jar in `mods`. The Fabric API and Mod Menu instructions below apply to 26.3.

1. Install [Fabric Loader](https://fabricmc.net/use/) (or Quilt Loader), [Fabric API](https://github.com/FabricMC/fabric-api), and [Mod Menu](https://github.com/TerraformersMC/ModMenu) for your Minecraft version. Mod Menu is required.
2. Put the jar in `mods`.

| Minecraft | Jar | Java | Mod Menu |
| --- | --- | --- | --- |
| 26.3 | `26.3` | 25+ | 21.0.0+ |
| 1.8.9 (Ornithe) | `1.8.9` | 25+ | Not needed: needs [OSL](https://modrinth.com/mod/osl) instead of Fabric API |

Jars are named `cue-my-music-<jar>-<version>.jar`.

Downloading needs nothing else: the first download fetches what it runs ([yt-dlp](https://github.com/yt-dlp/yt-dlp) and [ffmpeg](https://ffmpeg.org/)) into the mod's own folder and keeps it up to date, or uses copies already on your computer.

If you had **Cue My Music: Downloads** installed, remove its jar: it's part of Cue My Music now, and the game won't start with both.

## Use

| Action | Default key |
| --- | --- |
| Open player | Unbound. Bind it in Controls. |
| Play/pause music | Unbound |
| Next song | Unbound |
| Previous song | Unbound |
| Turn effects on/off | Unbound |

All keys are rebindable under **Options → Controls → Key Binds → Cue My Music**. They work in game and on any screen without a text box in focus. On a Mac, F1 to F12 are media keys: hold **fn**, or turn on **System Settings → Keyboard → Keyboard Shortcuts → Function Keys → Use F1, F2, etc. keys as standard function keys**.

- The first time it opens, a short tour lights up each part of the player and says what it does. **Take the tour** at the top of Settings shows it again.
- When a newer version is out on Modrinth, a toast says so once a session, and Settings shows it with **Update**, which opens its page; × hides that version. Turn off **Check for updates** in Settings to never ask.
- Open the player from the music button on the title screen or pause menu, from **Mod Menu → Cue My Music**, or with **Open player**. The same key closes it.
- The library on the left is laid out as Spotify's Your Library: **All game music**, **Liked Songs** and **Disliked Songs** (once you have any), **Radio** and add-on pages pinned on top, then an **Artists** folder (closed until you click it), then packs, playlists and track pools in one list, each saying what it is (Playlist · 9 songs, Artist), artists with round pictures. **Playlists** and **Artists** narrow it; the order beside them is Recents, Alphabetical or the default. **+** makes a playlist. Right-click a list to play it, queue it, start a radio from it, or rename or delete one of your playlists. **Stats** and **Settings** stay at the bottom. The player opens on the page you left it on.
- **All game music** has the music discs too. They're in no track pool, so the game doesn't pick them on its own; right-click one and **Add to track pool** to change that.
- **Search**: click the magnifying glass next to **Library**, or press Cmd+Shift+L (Ctrl+Shift+L on Windows and Linux) anywhere in the player. Type part of a song's title, artist or album, in any order and without accents. Matching artists show as chips that open their page; matching songs list below, titles that start with what you typed first. Enter plays the results from the top. Below your own music, **From YouTube Music** shows the same search online once you stop typing (see [Downloading songs](#downloading-songs)).
- Click a song to select it, and double-click it (or press Enter) to play it. The rest of the page plays after it, in the order shown. The big green button plays the page from the top, or pauses it while it's playing.
- Hover a song and click the heart to like it, or **+** to add it to the queue. **Add all to queue** adds the whole page.
- **Radio** plays without end: songs picked from what you like and play through, leaning away from ones you skip, and never a disliked song. It's in Add-ons mode only and plays add-on songs, so it's there only with an add-on installed. **Go to song radio** on a song's right-click menu starts one from that song.
- Right-click a song to add it to a playlist, Liked Songs or the queue, dislike it, start its radio, or go to its artist. Songs from an add-on page keep that add-on's actions, such as delete, wherever they show, search included. **Add to playlist** opens a list of your playlists beside the menu. Start typing to find one, or pick **New playlist**.
- **Dislike** (the thumbs down left of the heart on a hovered row, next to the heart under the song that's playing, or right-click) keeps the game from ever picking a song for its own music. Songs an add-on keeps on its own page never play by themselves, so they don't have it. If the game is playing it, it skips to another. You can still play it yourself, and it still plays through a page you started. Disliked songs are greyed with a red thumbs down, and listed on **Disliked Songs**. Click it again to bring one back. Liking a song takes its dislike away, and the other way round.
- The repeat button next to play cycles through off, repeat all (the page starts over at its end), and repeat one (the song plays again). Next and previous still move on.
- Click **Title**, **Album**, or the clock to sort. Each click goes up, down, then back to the original order.
- Music pauses while Minecraft is in the background and resumes when you return. Turn **Pause in background** off in Settings to keep it playing.
- The magnifier at the right of a page's toolbar, or Cmd+F (Ctrl+F), opens **Search in this list**, which narrows the songs shown as you type. Esc or clicking away with it empty closes it.
- Space plays and pauses while the player is open. Click or drag the progress bar to seek. Hold previous or next, on the bar or with its key, to seek back or forward: 5 s a step, set with **Hold previous or next to seek**.
- Spotify's keys work in the player, with Option (Alt on Windows and Linux): ←/→ previous and next, ↑/↓ music volume, S shuffle, R repeat. With Option+Shift: B likes the song playing, S opens Liked Songs, P makes a playlist, Q the queue, J now playing, D devices, L shrinks or grows Your Library, R shows or hides the right panel. Cmd/Ctrl+←/→ go back and forward a page, and Cmd/Ctrl+Shift+←/→ seek. Cmd/Ctrl+/ or ? lists them all.
- Select several songs: shift-click or shift-drag for a run of songs, Cmd-click (Ctrl-click on Windows and Linux) to add or take out one, shift+↑/↓ to grow or shrink the selection, and Cmd/Ctrl+A for the whole page. Right-click a selected song for one menu for all of them: queue, like, dislike, or add to a playlist. Delete or Backspace takes them off the page you're on: out of a playlist, off Liked Songs, or off Disliked Songs. Esc clears the selection.

### Commands

Client-side, so they work on any server. Songs are named by title, and chat suggests them as you type.

| Command | Does |
| --- | --- |
| `/cmm play <song>` | Plays the song now, then the queue, then the game's music. |
| `/cmm play` | Resumes. |
| `/cmm queue <song>` | Adds the song to the queue. |
| `/cmm next` | Next song. |
| `/cmm prev` | Previous song, or the start of this one. |
| `/cmm pause` | Pauses. |
| `/cmm repeat [off\|all\|one]` | Sets repeat, or cycles it with no argument. |
| `/cmm dislike [song]` | Dislikes the song, or the one playing. Again to take the dislike away. |

A partial title works if only one song matches, such as `/cmm play subwoofer`.

### Playlists

Click **New playlist** in the library, then right-click songs anywhere and pick **Add to playlist**, then the playlist, or **New playlist** to make one with that song. On a playlist's page, click its name or **Rename** to rename it, and click **Delete** twice to delete it. Right-click a song there to remove it. Drag a song up or down to move it; a green line shows where it will go. Drag a selected song to move the whole selection. Moving needs the playlist in its own order, so turn off sorting by title, album or time first. Playlists are saved with your settings, and in the Cue My Music Downloads pack once you have one, with their sync links and the transitions you set: copy or share the pack and they come with it.

### Your stats

**Your Stats**, above Settings in the library, shows what you've listened to:

- Time listened, plays, songs heard, and your streak of days in a row.
- Top songs (click one to play from there) and top artists.
- A listening clock: a petal for each hour of the day, longer the more you listen then.
- A calendar of the last few months, greener on days you listened more. Hover a day for its time.
- Where you listen, as a bar of Overworld, Nether and End blocks, and how much you picked versus the game.
- The song you skip most, with a button to dislike it.

A song is only counted once you've heard 3 seconds of it, so clicking through songs leaves no trace. It's a play after 30 seconds, or when it ends by itself after you heard at least half of it. Moving on before that is a skip. Seeking or pausing doesn't start a new play, and nothing is counted while music volume is at 0. Stats are kept in `config/cuemymusic/stats.json`, only on your computer. **Reset stats** at the bottom of the page (click twice) clears them.

### Mixing

With an add-on that adds songs, a **Mix** chip appears above a list once two of its songs next to each other can blend. Click it and the list shows as a mix, with the page's header and buttons still in place: each song with its tempo, key (in Camelot notation, coloured so keys that mix well look alike) and length, and between two songs that blend, a chip with their transition. The game's own songs are dimmed: they play as they are, without a transition. Click **Mix** again for the plain list. Each page remembers whether it's shown as a mix, also after a restart.

Click a transition to edit it (**All transitions** goes back):

- Both songs' waveforms, bass in blue, mids in orange and highs in white, lined up where they overlap. The light blue line is each song's volume, and the yellow line is its bass during a bass swap. Between the songs, each song's beats show as ticks, the first song's pointing up and the next song's pointing down, with each bar's first beat in green; when the green ticks meet, the bars line up. Scroll sideways over a song (a trackpad swipe, or Shift and the mouse wheel) to move it a beat at a time, onto its beats: over the first song, that moves where the transition starts; over the next song, where it comes in.
- The button between them plays from a few seconds before the transition.
- **Presets**: Auto, which picks as a DJ would: a 16-bar Blend when the tempos are within 6% (or double or half) and the keys go together, a Rise when the tempos match but the keys clash, a Fade for a small tempo gap, and a short Echo for a big one. It ends the transition where the first song's music fades rather than in its quiet tail, and starts it on a bar so both songs' bars line up, following each song's own beats. Then Fade, Rise, Blend, Drop, Echo, Cut and Scratch. Scratch scratches the first song's beat back and forth for a bar, in time, then drops the next song in; Scratch out does the same in a custom transition. Drop brings the next song in at full volume as the first loses its bass, then fades the first out over the second half, across 16 bars. Where both songs are loud together, the mix is gently limited so it doesn't clip.
- **Volume**, **EQ**, **Filter** and **Effects** set the parts one by one: the crossfade curve, where the bass swaps, a filter sweep in or out, and an echo or scratch out. Changing one makes the transition Custom.
- **Length**: Auto, or 2, 4, 8 or 16 bars (4, 8, 15 or 30 seconds when the tempo isn't known). **Starts** (seconds before the first song's end) and **Next song comes in at**.

**Beatmatching** is on by default, with a switch on each transition: the next song is sped up or slowed down by up to 8%, without changing its pitch, so its beats land on the first song's, then glides back to its own speed over 8 seconds. Tempo and key are worked out from the audio in the background and can be off, such as half or double the tempo.

### The queue

The right panel shows the song playing, with cards for its lyrics, artist, credits and the next song, as Spotify's Now playing view. The queue button beside the microphone, or **Open queue**, swaps it for the whole queue. Collapsed to a strip, click anywhere on the strip to open it.

Queued songs play next, before the rest of the page. The page then picks up after the song the queue interrupted. A song queued while nothing is playing starts at once. Drag to reorder, click × to remove, or double-click to play now. A long queue scrolls.

**Next** plays the queue, then the page, then the game's next song. Where the game has no music, it carries on through **All game music**, skipping disliked songs. **Previous** goes back through the page, or restarts the song after its first 3 seconds.

After that, the game's own music returns. The game still decides when music plays: a random break of up to 20 minutes between songs on the default **Music Frequency**, and different music on the title screen, underwater, in the Nether, and so on. The queue shows the game's next song with **In 0:42** while waiting, or **After a 12:30 break** while a song plays. Click it to play it now.

Songs the game starts play exactly as in vanilla, apart from disliked songs: the same weighted pick from `sounds.json` (a disliked song is drawn again, so the rest keep their odds; if every song for the situation is disliked, the game stays quiet until its next break), the same break, each file's own volume and pitch, and the same "Now playing" toast. They still stop when you change dimension or when music that replaces them starts, such as the dragon fight. Songs you pick or queue yourself aren't cut off: they carry on through dimension changes and menus, and while a song is paused the game's music stays quiet.

### Lyrics

Click the microphone left of the volume to see the playing song's lyrics, or the **Lyrics preview** card in the right panel. The line being sung stays a third of the way down, and clicking a line jumps there. The game's own music has none. Lyrics are looked up by title, artist and length on LRCLIB, lrc.red and KuGou at once, and the best timed ones win: words, then lines, then untimed. A failed lookup tries again after 30 seconds, or with **Try again**. Lyrics found are saved in `config/cuemymusic/lyrics/`, so a song is looked up once; a song with none is asked about again after a week. At another speed, the lyrics keep time with what you hear.

### Downloading songs

Search shows YouTube Music's songs under your own, official releases first: the top result as a card, then rows with title, artist, album and length. Slowed, sped-up, lyric and cover uploads go to the bottom unless you search for them. Every result ends in the same **↓**: a song, an album, a playlist or an artist. Songs you have are green; an album or playlist says how many of its songs you have, and downloads only the rest. **Sort** reorders by relevance, plays, length or title.

Paste a link into Search, or into the Downloads page's filter, to download it: a video, a playlist (up to 200 songs, made into a playlist of yours), an artist's channel (up to 1000 songs), or a Spotify song, album, playlist or artist. Spotify songs are read from Spotify's own page and matched to YouTube Music.

Downloads start at once and line up: the button at the top right of the page counts them, and opens the list of everything coming, each song with its progress and **×**. Cancel one song of an album and the rest carry on. A song that failed says why, in words, with **Try again**. A Spotify match that isn't clear waits in the list with **Keep**, **Skip** and **Search** (your own words, YouTube Music's results, **Use** on the right one) while the rest keep going. A song you already have from another link asks **Keep yours** or **Replace**, so there's one copy. With the player closed, a toast says when a download is done or didn't work. Nothing goes to chat.

Songs show in your library on the **Downloads** page as they arrive, and play from there in any mode. Filter them, sort by **Size** to pick and delete many at once, right-click to delete one, or open their folder from **⋯**. Each gets its album's cover from iTunes, or its YouTube thumbnail, uncropped.

Playlists downloaded from a link stay synced: on joining your first world each session, or with **Sync** in Settings under Downloads. **Synced playlists**, under **⋯** on the Downloads page, lists each one with where it's from, when it synced and what changed, with **Sync now**, **Copy link** and **Stop syncing**. Only new songs download; the playlist follows the source's order and drops songs the source dropped. Songs you add yourself stay.

The first download fetches what it runs, yt-dlp and ffmpeg, into the mod's folder, saying **Getting ready** while it does; no install, no restart. Copies already on your computer are used instead where they're found. yt-dlp keeps itself up to date, and a download that fails because YouTube changed is tried again with a fresh one. Songs are saved as Ogg Vorbis at the highest quality (about 400 kbps).

Only download what you have the right to. Many sites don't allow it in their terms.

### Resource packs

A pack that adds or replaces music gets its own page. The album is the pack's name, the art is its icon (or its initials on a gradient if it has none), and the artist is the "By ..." line of its description, or **Unknown artist**.

A pack can name its songs itself with `assets/<namespace>/cuemymusic.json`. Keys are sound files as in `sounds.json`, and any field left out falls back to the above:

```json
{
  "tracks": {
    "mypack:music/rain": { "title": "Rain", "artist": "Someone", "album": "Weather" }
  }
}
```

The player lists every sound event whose name starts with `music.`. Songs that resource packs add or replace are the game's music, like any sound pack: **Vanilla + FX** plays them. Only an add-on's songs (such as Cue My Music Downloads) are add-on songs, which **Add-ons** mode plays in place of the game's music. The Add-ons mode is only offered while an add-on is installed.

## Configure

Open the player and click **Settings**. Click a slider's value to type one. Changes apply to the song that's playing within a few seconds, which is how much audio the game has already queued. Until then a small ring shows next to the value.

| Setting | Default | Notes |
| --- | --- | --- |
| Resource pack music plays in | Vanilla + FX | Where songs from sound packs play. **Vanilla + FX**: with the game's music, as the game plays them without the mod. **Add-ons**: with your downloads, and their packs' pages move to the Add-ons library, so Vanilla + FX plays only the game's own music. |
| Vanilla music | Off | On: Cue My Music and any add-ons step aside. The game plays its own music as if they weren't installed, keys and `/cmm` do nothing, and the player screen shows only a button to turn them back on. |
| Effects | On | Turns pitch, speed, and EQ off together. |
| Pitch | 0 | −12 to +12 semitones. 12 is one octave. |
| Speed | ×1.00 | 0.5 to 2.0, in steps of 0.05. |
| Pause during travel | Off | On: your song fades out as a portal takes you (or over half a second without one), waits while the new dimension loads, then fades back in from the same spot once the loading screen has gone. Off: it keeps playing straight through, without a break. Joining or leaving a world never stops it. |
| Pause in background | On | Your song pauses while Minecraft isn't the window in front, and carries on when you come back. Off: it keeps playing. |
| Stop SkyBlock's music | On | On Hypixel SkyBlock, its music never plays. Off: it only stops while your song plays. A single note, such as a ding, still plays. Vanilla music on lets it play. Not on 1.8.9. |
| Crossfade | 4 s | Off, or 1 to 12 seconds. Each song fades into the next one when it follows in a page or the queue, game songs too, like the crossfade in streaming apps. Songs automix blends use their own transition instead. Songs only crossfade into songs at the same sounds.json volume and sample rate, that play in the same place (in the game, or outside it for add-on songs kept out of recordings); otherwise they play one after the other. |
| Use equalizer | Off | Moving a band or picking a preset turns it on. |
| EQ bands | 0 dB | 60, 150, 400, 1k, 2.4k, and 15k Hz, ±12 dB each. |
| Automix add-on songs | On | Shown with an add-on page. Songs on add-on pages play at the same loudness, without silence at their ends, and blend into the next song when one follows another in a page or the queue (see [Mixing](#mixing)). Songs need the same sample rate to blend; otherwise they play one after the other. |
| Keep add-on songs out of recordings | On | Shown with an add-on page. Songs on add-on pages play from a small separate Java process, and the game plays silence in their place. Recorders that take only the game's own audio, such as rec-util or OBS's application audio capture, leave them out; recorders of all system audio still pick them up. Applies from the next song. Game music and music discs are unaffected. |
| Sync playlists | | Under Downloads. Brings every playlist downloaded from a link up to date now; it also happens on joining your first world each session. |
| Censor lyrics | On | Swears show as their first letter and stars, such as f***, the same way on every song. Words a lyrics site starred itself are starred the same way. |
| Lyrics in subtitles | Off | The line being sung joins the game's subtitles as the bottom row, each word filling in as it's sung. Needs **Show Subtitles** on; a button turns it on. |
| EvergreenHUD lyrics | On | The song's lyrics show in EvergreenHUD's lyrics HUD. Shown only with EvergreenHUD installed. |
| GUI scale | Game | Draws the player at its own GUI scale, 1 up to the biggest the window takes. **Game** uses Minecraft's. Changes when you let go of the slider. |
| Lyrics page | Line by line | **Line by line** lights a line at a time, as on Spotify. **Word by word** fills in each word as it's sung, as on Apple Music, when the lyrics time their words. |

Presets: Flat, Bass Booster, Bass Reducer, Treble Booster, Treble Reducer, Vocal Booster, and Small Speakers.

**Prism Launcher:** instances under the same Prism folder share settings, playlists, likes, stats, lyrics and downloaded songs in `<Prism folder>/cuemymusic/`. Existing files are imported on first launch; shared settings win where both exist. Downloaded songs from each instance join the shared library. Each instance keeps its own resource pack metadata for its Minecraft version. Changes are picked up when another instance launches; this is shared storage, not live coordination between running games, so close one instance before editing the library in another. Outside Prism, files stay per instance.

Settings, liked and disliked songs, and playlists are saved to `config/cuemymusic/config.json` in your Minecraft folder:

- **Windows:** `%appdata%\.minecraft\config\cuemymusic\config.json`
- **macOS:** `~/Library/Application Support/minecraft/config/cuemymusic/config.json`
- **Linux:** `~/.minecraft/config/cuemymusic/config.json`

Tempo, key, loudness and waveforms of add-on songs are worked out once per song and saved in `config/cuemymusic/analysis/`, so they're ready straight away next time. A song is worked out again if its file changes. Deleting the folder is safe.

Delete the file to reset to defaults.

## Develop

Requires JDK 25.

```bash
./gradlew clean buildAll
```

This runs the headless checks (pitch and length on test tones, EQ response on sine waves, pack names, initials, and credits, and the play order rules) and builds the jar into `build/libs/`.

Pitch and speed use a WSOLA time-stretch followed by resampling, and the equalizer is six biquad filters, all in plain Java.

### Add-ons

An add-on can give itself a page in the player's library. Implement `mix.cuemymusic.api.CuePanel` and call `CuePanels.register(panel)` from your client initializer. The page draws through a `PanelCanvas`, which has the player's header, headings, text, text fields, buttons, progress bar, and song list, so it matches the rest of the player. A panel can also take over a resource pack's entry (`packId`; that pack's songs then stay out of **All game music** too), add items to the right-click menu of its songs (`songActions`), and decide what Delete does to the songs selected on its page (`deleteAction`). The API is new in 1.1.0 and may still change.

## Troubleshooting

| Problem | Fix |
| --- | --- |
| `requires modmenu` | Install Mod Menu for your Minecraft version. |
| Open player key does nothing | Bind **Open player** under Controls. |
| A function key changes brightness or volume | On a Mac, hold **fn**, or turn on standard function keys in macOS settings. |
| A change doesn't apply | Wait for the ring next to it to go. Already-queued audio plays out first. |
| Seek is slow on a long song | Seeking decodes up to that point. Far into a 6-minute song can take a moment. |
| A pack's songs are missing | The pack points at files that don't exist in this version. Vanilla can't play them either. |
| Music sounds hollow with AirPods or other spatial audio | Fixed: stereo songs go straight to the speakers. If music still sounds off, turn off **Directional Audio** in **Options → Music & Sounds**. |
| Add-on songs are silent, or come out of a different device | With **Keep add-on songs out of recordings** on they play through the system's default output, not the game's. See `logs/cuemymusic-outside.log`, or turn the setting off. |
| Jukebox isn't affected | Expected. Only background music is. |
| `Couldn't get ready` on a download | The mod couldn't fetch yt-dlp or ffmpeg. Check your connection, then **Try again**. If your computer blocks them, install them yourself and they're used instead. |
| A song didn't download | The reason is on the song, in the downloads list, with **Try again**. Sites change often; the mod updates its yt-dlp by itself. |
| `Cue My Music: Downloads` breaks the game | Remove its jar. Downloads are built in now. |
| Broken config | Delete `config/cuemymusic/config.json` and relaunch. |

Logs are in `.minecraft/logs/latest.log`. Include the log and your Minecraft, mods, and loader versions when you report an issue.

## Limits

- **Sound effects and jukeboxes:** not affected, only background music.
- **Other music mods:** mods that replace the music stream, such as custom players or radios, may bypass it.
- **Lyrics:** need an internet connection. The song's title, artist and length are sent to LRCLIB, lrc.red and KuGou.
- **Search and downloads:** what you type is sent to YouTube Music; covers come from YouTube and iTunes. Live streams and anything over an hour are skipped.
- **Extreme settings:** pitch and speed sound best within about ±5 semitones and 0.75–1.5×. Beyond that you'll hear some smearing or echo.

## Credits

- Lyrics come from [LRCLIB](https://lrclib.net), [lrc.red](https://lrc.red) and KuGou.
- Downloads run [yt-dlp](https://github.com/yt-dlp/yt-dlp) and [ffmpeg](https://ffmpeg.org/) (the [ffmpeg-static](https://github.com/eugeneware/ffmpeg-static) builds), fetched from their releases on first use, not included in the jar.
- Asking those three sites, and retrying failed lookups, follows [EvergreenHUD](https://github.com/Polyfrost/EvergreenHUD) by Polyfrost. None of its code is used.

## License

MIT, see [LICENSE](LICENSE). Copyright © 2026 Saunak Karnati (simply-sunny).

The icon and the pause menu button are made from Minecraft's note block, note particle, and "Now playing" textures. Minecraft is a trademark of Mojang Studios.
