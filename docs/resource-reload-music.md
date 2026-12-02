# Music during a resource reload

What happens to playing music when resource packs reload (pack list changed, F3+T, Reload in the pack screen), and what Cue My Music does about it.

Status of each claim: **Code** means read from this repo or from the 26.3 game bytecode. **Measured** means observed in a running game. **Open** means not yet measured.

## Vanilla 26.3

| Fact | Status |
|---|---|
| A reload reaches the sound system through `SoundManager.apply`, which ends with `SoundEngine.reload()`. | Code |
| `SoundEngine.reload()` rebuilds its list of sound events that have no registered sound. It does not call `stopAll()` or `destroy()`. Those run only from `SoundManager.stop()` and `SoundManager.destroy()`. | Code |
| `MusicManager` has no reload hook. Each tick it reads the situational music (title screen, dimension, biome, creative, underwater, boss, credits), drops `currentMusic` once the sound is no longer active, and starts the next song when `nextSongDelay` runs out. | Code |
| A song already playing keeps playing through a reload, because its stream is already open. | **Open** |
| If a reload does stop the song, vanilla restarts music from the situation's delay and does not resume the old position. | **Open** |

To settle both: in a world with Music Frequency set to Constant, wait for a game song, run a reload, and log `soundManager.isActive(currentMusic)` and the song's position every 250 ms for 20 s. The test client in `~/projects/cmm-native-test` can do this.

## Cue My Music

Everything here is **Code**, from `Mixin_SoundEngine_Reload`, `CuePlayer.hold/release` and `MusicLibrary.refresh`.

### Sequence

1. `SoundEngine.reload` starts. The mixin calls `hold(RELOAD)`.
2. `hold`:
   - If a Cue My Music song is playing, it saves the position and stops the sound.
   - If a game song (vanilla music routed through Cue My Music) is playing and nothing was started by hand, it saves the track, its sound event and the position, stops the sound, and clears `gameSong`.
3. While held, `MusicManager.tick` and `startPlaying` are cancelled, so vanilla does not start a song mid-reload. The player bar shows "Reloading resources…".
4. `SoundEngine.reload` returns. The mixin calls `release(RELOAD)`. `MusicLibrary.refresh` calls it too, after the library and pools are rebuilt. The first call that empties the hold set does the work; the second finds nothing held and returns.
5. `release`:
   - **Song started by hand, still in the library:** it resumes at the saved position, if it was playing.
   - **Song started by hand, gone from the library** (the pack that held it was removed): it moves to the next song.
   - **Game song saved in step 2, still in the library:** it resumes at the saved position on its saved sound event.
   - **Game song gone:** nothing is resumed and vanilla picks the next song by its normal delay.

### What survives a reload

| State | After a reload |
|---|---|
| Queue you built | Kept, in memory. Songs whose files vanished are skipped when reached. |
| Game-music list ("Next from game music") | Rebuilt on demand. Entries missing from the library or blocked by the preset or a dislike are dropped. |
| Track pool edits, Resume switches, dislikes, preset | Kept. Pools are rebuilt from the new sound events; edits are re-applied by pool key. |
| Library | Rebuilt: new packs add songs, removed packs drop theirs. |
| Pitch, speed, equalizer | Kept; they are plain settings. |

### Differences from vanilla that are deliberate

- A song that was playing is held and resumed at its position. Whether vanilla does the same is **Open** above; if vanilla simply keeps playing, the hold is only needed because Cue My Music's own stream is stopped by the hold.
- Nothing starts during the hold. Vanilla can start a song on any tick.

### Known edge cases

- **Hold never released:** this happened when a sound engine reload ran without a library rebuild. The mixin now also releases at the end of `SoundEngine.reload`.
- **Pack removed while its song plays:** the song stops and the next one starts instead of resuming a missing file.
- **Reload during the title screen with the PolyPlus lobby open:** lobby ambience is a separate hold (`AMBIENCE`) and is unaffected.

## To finish this document

Run the measurement above and replace the two **Open** rows with what the game does. If vanilla keeps the song playing through a reload, decide whether Cue My Music should stop interrupting game songs and only hold its own.
