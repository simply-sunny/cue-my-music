package mix.cuemymusic.flow;

import java.util.List;

/**
 * The player's flows, as state machines: what it can be doing, and what moves it on. {@code CueScreen}
 * and the downloader run these, so their behaviour is what's written here, and {@code FlowTest} checks
 * each one and walks it as a player would. {@code design/STATE_MACHINES.md} draws each one; the test
 * fails when a drawing no longer matches.
 */
public final class Flows {
    private Flows() {
    }

    // The mouse

    /**
     * What a held left button is doing. A press on a playlist row waits to see whether it's a click or a
     * drag to move the song; the rest are drags from the start.
     */
    public enum PointerState { IDLE, DIVIDER, ROW_PRESSED, REORDERING, SELECTING, QUEUE_MOVE, UP_NEXT_MOVE, SLIDER, MIX_LANE }

    /**
     * RELEASE is the left button let go, which drops or clicks. CANCEL ends a drag without either: a page
     * changing under it, Escape, the screen laid out again or left.
     */
    public enum PointerEvent {
        GRAB_DIVIDER, PRESS_ROW, MOVE_ROW, SELECT, GRAB_QUEUE, GRAB_UP_NEXT, GRAB_SLIDER, GRAB_MIX_LANE, RELEASE, CANCEL
    }

    /** One drag at a time: a press of any button while one is under way does nothing. */
    public static final Machine<PointerState, PointerEvent> POINTER = Machine.builder("Pointer", PointerState.class, PointerEvent.class, PointerState.IDLE)
            .on(PointerState.IDLE, PointerEvent.GRAB_DIVIDER, PointerState.DIVIDER)
            .on(PointerState.IDLE, PointerEvent.PRESS_ROW, PointerState.ROW_PRESSED)
            .on(PointerState.IDLE, PointerEvent.SELECT, PointerState.SELECTING)
            .on(PointerState.IDLE, PointerEvent.GRAB_QUEUE, PointerState.QUEUE_MOVE)
            .on(PointerState.IDLE, PointerEvent.GRAB_UP_NEXT, PointerState.UP_NEXT_MOVE)
            .on(PointerState.IDLE, PointerEvent.GRAB_SLIDER, PointerState.SLIDER)
            .on(PointerState.IDLE, PointerEvent.GRAB_MIX_LANE, PointerState.MIX_LANE)
            .on(PointerState.ROW_PRESSED, PointerEvent.MOVE_ROW, PointerState.REORDERING)
            .on(PointerState.DIVIDER, PointerEvent.RELEASE, PointerState.IDLE)
            .on(PointerState.ROW_PRESSED, PointerEvent.RELEASE, PointerState.IDLE)
            .on(PointerState.REORDERING, PointerEvent.RELEASE, PointerState.IDLE)
            .on(PointerState.SELECTING, PointerEvent.RELEASE, PointerState.IDLE)
            .on(PointerState.QUEUE_MOVE, PointerEvent.RELEASE, PointerState.IDLE)
            .on(PointerState.UP_NEXT_MOVE, PointerEvent.RELEASE, PointerState.IDLE)
            .on(PointerState.SLIDER, PointerEvent.RELEASE, PointerState.IDLE)
            .on(PointerState.MIX_LANE, PointerEvent.RELEASE, PointerState.IDLE)
            .fromAny(PointerEvent.CANCEL, PointerState.IDLE)
            .build();

    // What's open over the player

    public enum OverlayState { NONE, MENU, DEVICES, SHORTCUTS, TOUR }

    /** CLOSE is Escape, a click outside, or the overlay's own close; END_TOUR also marks the tour seen. */
    public enum OverlayEvent { OPEN_MENU, OPEN_DEVICES, OPEN_SHORTCUTS, START_TOUR, CLOSE, END_TOUR }

    /**
     * One thing over the player at a time. The devices list and the shortcuts sheet replace each other;
     * a right-click menu replaces a menu. The tour takes everything until it ends.
     */
    public static final Machine<OverlayState, OverlayEvent> OVERLAY = Machine.builder("Overlay", OverlayState.class, OverlayEvent.class, OverlayState.NONE)
            .on(OverlayState.NONE, OverlayEvent.OPEN_MENU, OverlayState.MENU)
            .on(OverlayState.NONE, OverlayEvent.OPEN_DEVICES, OverlayState.DEVICES)
            .on(OverlayState.NONE, OverlayEvent.OPEN_SHORTCUTS, OverlayState.SHORTCUTS)
            .on(OverlayState.MENU, OverlayEvent.OPEN_MENU, OverlayState.MENU)
            .on(OverlayState.MENU, OverlayEvent.CLOSE, OverlayState.NONE)
            .on(OverlayState.DEVICES, OverlayEvent.OPEN_SHORTCUTS, OverlayState.SHORTCUTS)
            .on(OverlayState.DEVICES, OverlayEvent.CLOSE, OverlayState.NONE)
            .on(OverlayState.SHORTCUTS, OverlayEvent.OPEN_DEVICES, OverlayState.DEVICES)
            .on(OverlayState.SHORTCUTS, OverlayEvent.CLOSE, OverlayState.NONE)
            .on(OverlayState.TOUR, OverlayEvent.END_TOUR, OverlayState.NONE)
            .fromAny(OverlayEvent.START_TOUR, OverlayState.TOUR)
            .build();

    // Previous and next, held

    public enum HoldState { IDLE, HELD, SEEKING }

    /** SEEK comes after the button or key has been held a moment; RELEASE skips only from HELD. */
    public enum HoldEvent { PRESS, SEEK, RELEASE, CANCEL }

    /** A tap skips when let go; a hold seeks a step at a time instead, and doesn't skip. */
    public static final Machine<HoldState, HoldEvent> HOLD = Machine.builder("Previous and next", HoldState.class, HoldEvent.class, HoldState.IDLE)
            .on(HoldState.IDLE, HoldEvent.PRESS, HoldState.HELD)
            .on(HoldState.HELD, HoldEvent.PRESS, HoldState.HELD)
            .on(HoldState.SEEKING, HoldEvent.PRESS, HoldState.HELD)
            .on(HoldState.HELD, HoldEvent.SEEK, HoldState.SEEKING)
            .on(HoldState.SEEKING, HoldEvent.SEEK, HoldState.SEEKING)
            .on(HoldState.HELD, HoldEvent.RELEASE, HoldState.IDLE)
            .on(HoldState.SEEKING, HoldEvent.RELEASE, HoldState.IDLE)
            .fromAny(HoldEvent.CANCEL, HoldState.IDLE)
            .build();

    // One song's download

    /** The same names as {@code Downloader.State}, which mirrors this machine's state. */
    public enum SongState { QUEUED, RUNNING, CHECK, SAME, DONE, FAILED, CANCELLED }

    /**
     * UNSURE is a match that needs the player's word; KEEP and USE give it. YOURS is a download of a song
     * the player already has, waiting on REPLACE or KEEP_YOURS. NO_MATCH fails a song before it starts.
     */
    public enum SongEvent { START, UNSURE, NO_MATCH, KEEP, USE, SKIP, YOURS, REPLACE, KEEP_YOURS, LANDED, FAIL, CANCEL, RETRY }

    /**
     * Each song in a download. A cancelled song stays cancelled: a download thread finishing late can't
     * start, land or fail it, and only Retry brings it back.
     */
    public static final Machine<SongState, SongEvent> SONG = Machine.builder("Song download", SongState.class, SongEvent.class, SongState.QUEUED)
            .on(SongState.QUEUED, SongEvent.START, SongState.RUNNING)
            .on(SongState.QUEUED, SongEvent.UNSURE, SongState.CHECK)
            .on(SongState.QUEUED, SongEvent.NO_MATCH, SongState.FAILED)
            .on(SongState.QUEUED, SongEvent.CANCEL, SongState.CANCELLED)
            .on(SongState.CHECK, SongEvent.KEEP, SongState.QUEUED)
            .on(SongState.CHECK, SongEvent.USE, SongState.QUEUED)
            .on(SongState.CHECK, SongEvent.SKIP, SongState.CANCELLED)
            .on(SongState.CHECK, SongEvent.CANCEL, SongState.CANCELLED)
            .on(SongState.RUNNING, SongEvent.YOURS, SongState.SAME)
            .on(SongState.RUNNING, SongEvent.LANDED, SongState.DONE)
            .on(SongState.RUNNING, SongEvent.FAIL, SongState.FAILED)
            .on(SongState.RUNNING, SongEvent.CANCEL, SongState.CANCELLED)
            .on(SongState.SAME, SongEvent.REPLACE, SongState.QUEUED)
            .on(SongState.SAME, SongEvent.KEEP_YOURS, SongState.DONE)
            .on(SongState.SAME, SongEvent.CANCEL, SongState.CANCELLED)
            .on(SongState.FAILED, SongEvent.RETRY, SongState.QUEUED)
            .on(SongState.CANCELLED, SongEvent.RETRY, SongState.QUEUED)
            .terminal(SongState.DONE)
            .build();

    /** All of them, for the checks and the design notes. */
    public static final List<Machine<?, ?>> ALL = List.of(POINTER, OVERLAY, HOLD, SONG);
}
