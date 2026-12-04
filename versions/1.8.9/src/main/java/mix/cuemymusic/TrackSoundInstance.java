package mix.cuemymusic;

import mix.cuemymusic.compat.Identifier;
import mix.cuemymusic.library.MusicLibrary;

/**
 * Plays one specific music file from a start offset, as the game's own music would: at its
 * sounds.json volume, straight to the speakers. The event is the music it plays for ("music.game",
 * "music.menu"). 1.8.9's sound system can't run the player's effects, so {@link MusicOut} plays it.
 *
 * <p>Its fade is read for every block of audio, which lets the player fade it out through a
 * portal and back in, without restarting it.
 */
public final class TrackSoundInstance {
    static final Identifier GAME = Identifier.withDefaultNamespace("music.game");

    private final Identifier track;
    private final double startSeconds;
    private final Identifier event;
    private final float volume;
    /** How far it's faded, from 1 (full) to 0 (silent). */
    private volatile float fade = 1;

    public TrackSoundInstance(Identifier track, double startSeconds, Identifier event) {
        this.track = track;
        this.startSeconds = startSeconds;
        this.event = event;
        this.volume = MusicLibrary.volume(track);
    }

    public static TrackSoundInstance of(Identifier track, double startSeconds, Identifier event) {
        return new TrackSoundInstance(track, startSeconds, event);
    }

    public Identifier track() {
        return track;
    }

    public Identifier getIdentifier() {
        return event;
    }

    public double startSeconds() {
        return startSeconds;
    }

    public void setFade(float fade) {
        this.fade = fade;
    }

    /** Its own volume, faded: the music and master sliders are on top. */
    public float getVolume() {
        return volume * fade;
    }
}
