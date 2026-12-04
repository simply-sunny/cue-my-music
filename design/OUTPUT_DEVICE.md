# Output device: stories and roadmap

Choosing where music plays, from the player. Flows 56 to 59 on the board draw it. Phases 1 and 2 are built (`Devices`, the bar's device button in `CueScreen`, `SoundEngineMixin`); phase 3 isn't.

## Today

- The device button in the bar, left of the volume, as on Spotify. It's green while music isn't on the system's default device. Its list shows where music plays now and the other devices; picking one sets the game's own **Device** option (Options > Music & Sounds), so it works as the game's does and moves every sound. The song carries on from the same place through the engine's restart (`SoundEngineMixin`), and a toast names the new device.
- **Follow the system's device** sets Device back to System Default.
- **Pause when headphones go**, on by default, in the list and in Settings under Playback: when the device playing disconnects or disappears from the system's list, the player pauses before the engine moves everything to the next device (`SoundEngineMixin.cuemymusic$deviceLost`, from the engine's own device check). A toast says so; with the player closed, a game toast.
- Each device keeps its own EQ, by name (`CueConfig.deviceEq`). A device without one takes the EQ as it is when music first plays on it. Changing the EQ changes the device's; moving to another device brings its EQ with it.

## Stories

1. **See where it plays.** As a player, I want to see which device my music plays on, so that I know why I can't hear it. *(Flow 56, built)*
2. **Switch device.** As a player, I want to move my music to another device from the player, so that I don't dig through the game's sound options. *(Flow 57, built)*
3. **Pause when headphones go.** As a player, I want the music to pause when my headphones disconnect, so that it doesn't suddenly play out loud. *(Flow 58, built)*
4. **EQ follows the device.** As a player, I want each device to keep its own EQ, so that headphones get bass and speakers stay flat. *(Flow 57, under each device, built)*
5. **Music on its own device.** As a player, I want music on one device and the game's sounds on another, so that I can stream or share a room. *(Flow 59, ideal: not built)*

## Roadmap

### 3. Music on its own device (large: spike first)

- Music opens a second audio device, so game sounds stay on the game's.
- Today the player's songs play through the game's sound engine (`TrackSoundInstance`, `ChannelMixin`). A second device means its own playback path for the stream, effects, EQ and automix. `OutsideAudio` already plays add-on songs from a separate process, on the system's default output; that path could take a device name.
- Spike questions: can a second OpenAL device and context live beside the game's (thread-local contexts)? What does it cost in latency and CPU? Do automix transitions stay in time across both?
- Ship only if the spike says it's sound.

## Decisions

- The button shows whenever the bar has room for it, with one device too: it still says where music plays.
- Pausing on disconnect covers any device that disappears, not only headphones: the engine can't tell them apart, and a vanished device means the music is about to come out of somewhere else.
- Devices are drawn for the board with the computer's own names (`DeviceStage`), as the board's player has no sound engine.
