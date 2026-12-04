package mix.cuemymusic;

import mix.cuemymusic.flow.Flows;
import mix.cuemymusic.flow.Flows.HoldEvent;
import mix.cuemymusic.flow.Flows.HoldState;
import mix.cuemymusic.flow.Flows.OverlayEvent;
import mix.cuemymusic.flow.Flows.OverlayState;
import mix.cuemymusic.flow.Flows.PointerEvent;
import mix.cuemymusic.flow.Flows.PointerState;
import mix.cuemymusic.flow.Flows.SongEvent;
import mix.cuemymusic.flow.Flows.SongState;
import mix.cuemymusic.flow.Machine;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * The player's flows: each machine is sound, design/STATE_MACHINES.md draws what the code runs, and each
 * is walked the way a player would, one event per step, with the state expected after it.
 */
public final class FlowTest {
    private static int checks;
    private static int failures;

    private FlowTest() {
    }

    public static void main(String[] args) {
        run("machines are sound", FlowTest::sound);
        run("design notes match the code", FlowTest::drawn);
        run("machine core", FlowTest::core);
        run("one drag at a time", FlowTest::pointer);
        run("a row press is a click until it moves", FlowTest::rowPress);
        run("one thing over the player at a time", FlowTest::overlay);
        run("a tap skips, a hold seeks", FlowTest::hold);
        run("a song's download", FlowTest::song);
        run("a cancelled song stays cancelled", FlowTest::cancelled);
        if (failures > 0) throw new AssertionError(failures + " of " + checks + " flow checks failed");
        System.out.println(checks + " flow checks passed");
    }

    private interface Check {
        void run() throws Exception;
    }

    private static void run(String name, Check c) {
        try {
            c.run();
            System.out.println("PASS: " + name);
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: " + name + ": " + t.getMessage());
        }
    }

    private static void check(boolean pass, String message) {
        checks++;
        if (!pass) throw new AssertionError(message);
    }

    private static <S extends Enum<S>, E extends Enum<E>> void step(Machine.Run<S, E> r, E event, S expected) {
        r.fire(event);
        check(r.state() == expected, r.machine().name() + ": after " + event + " expected " + expected + ", got " + r.state());
    }

    private static void sound() {
        for (Machine<?, ?> m : Flows.ALL) {
            Machine.Report r = m.check();
            check(r.ok(), r.toString());
        }
    }

    private static void drawn() throws Exception {
        Path notes = null;
        for (Path d = Path.of("").toAbsolutePath(); d != null && notes == null; d = d.getParent()) {
            if (Files.exists(d.resolve("design/STATE_MACHINES.md"))) notes = d.resolve("design/STATE_MACHINES.md");
        }
        check(notes != null, "design/STATE_MACHINES.md is missing");
        String text = Files.readString(notes);
        for (Machine<?, ?> m : Flows.ALL) {
            check(text.contains(m.mermaid()), "design/STATE_MACHINES.md is out of date for " + m.name() + ":\n" + m.mermaid());
        }
    }

    private enum S { A, B, C }

    private enum E { GO, BACK, NEVER }

    private static void core() {
        boolean[] open = {false};
        Machine<S, E> m = Machine.builder("test", S.class, E.class, S.A)
                .on(S.A, E.GO, S.B, "open")
                .on(S.B, E.GO, S.C)
                .on(S.B, E.BACK, S.A)
                .build();
        Machine.Run<S, E> r = m.start(Map.of("open", () -> open[0]));
        check(!r.fire(E.GO) && r.is(S.A), "a guard that doesn't hold blocks the change");
        open[0] = true;
        check(r.fire(E.GO) && r.is(S.B), "it does once it holds");
        check(!r.fire(E.NEVER) && r.is(S.B), "an unanswered event does nothing");
        Machine.Report rep = m.check();
        check(rep.deadEnds().contains("C") && rep.unused().contains("NEVER") && rep.noWayBack().contains("C"), "check finds the faults: " + rep);
    }

    private static void pointer() {
        Machine.Run<PointerState, PointerEvent> r = Flows.POINTER.start();
        step(r, PointerEvent.GRAB_SLIDER, PointerState.SLIDER);
        // A second press, of any button, while the slider is held
        check(!r.fire(PointerEvent.GRAB_DIVIDER), "a second drag doesn't start");
        check(!r.fire(PointerEvent.PRESS_ROW), "nor a row press");
        step(r, PointerEvent.RELEASE, PointerState.IDLE);
        check(!r.fire(PointerEvent.RELEASE), "a release with nothing held is the screen's");
        step(r, PointerEvent.GRAB_QUEUE, PointerState.QUEUE_MOVE);
        // The page changes under it, or Esc
        step(r, PointerEvent.CANCEL, PointerState.IDLE);
        step(r, PointerEvent.GRAB_MIX_LANE, PointerState.MIX_LANE);
        step(r, PointerEvent.RELEASE, PointerState.IDLE);
        step(r, PointerEvent.SELECT, PointerState.SELECTING);
        step(r, PointerEvent.RELEASE, PointerState.IDLE);
        step(r, PointerEvent.GRAB_UP_NEXT, PointerState.UP_NEXT_MOVE);
        step(r, PointerEvent.RELEASE, PointerState.IDLE);
        step(r, PointerEvent.GRAB_DIVIDER, PointerState.DIVIDER);
        step(r, PointerEvent.CANCEL, PointerState.IDLE);
    }

    private static void rowPress() {
        Machine.Run<PointerState, PointerEvent> click = Flows.POINTER.start();
        step(click, PointerEvent.PRESS_ROW, PointerState.ROW_PRESSED);
        step(click, PointerEvent.RELEASE, PointerState.IDLE);

        Machine.Run<PointerState, PointerEvent> move = Flows.POINTER.start();
        step(move, PointerEvent.PRESS_ROW, PointerState.ROW_PRESSED);
        step(move, PointerEvent.MOVE_ROW, PointerState.REORDERING);
        step(move, PointerEvent.MOVE_ROW, PointerState.REORDERING);
        step(move, PointerEvent.RELEASE, PointerState.IDLE);

        Machine.Run<PointerState, PointerEvent> away = Flows.POINTER.start();
        step(away, PointerEvent.PRESS_ROW, PointerState.ROW_PRESSED);
        // Cmd/Ctrl+← before letting go: nothing is clicked on the page that opens
        step(away, PointerEvent.CANCEL, PointerState.IDLE);
    }

    private static void overlay() {
        Machine.Run<OverlayState, OverlayEvent> r = Flows.OVERLAY.start();
        step(r, OverlayEvent.OPEN_DEVICES, OverlayState.DEVICES);
        check(!r.fire(OverlayEvent.OPEN_MENU), "a right-click over the devices list doesn't open a menu");
        step(r, OverlayEvent.OPEN_SHORTCUTS, OverlayState.SHORTCUTS);
        step(r, OverlayEvent.OPEN_DEVICES, OverlayState.DEVICES);
        step(r, OverlayEvent.CLOSE, OverlayState.NONE);
        step(r, OverlayEvent.OPEN_MENU, OverlayState.MENU);
        step(r, OverlayEvent.OPEN_MENU, OverlayState.MENU);
        check(!r.fire(OverlayEvent.OPEN_DEVICES), "keys go to the menu's search while it's open");
        step(r, OverlayEvent.CLOSE, OverlayState.NONE);
        step(r, OverlayEvent.START_TOUR, OverlayState.TOUR);
        check(!r.fire(OverlayEvent.OPEN_MENU) && !r.fire(OverlayEvent.CLOSE), "the tour takes everything");
        step(r, OverlayEvent.END_TOUR, OverlayState.NONE);
    }

    private static void hold() {
        Machine.Run<HoldState, HoldEvent> tap = Flows.HOLD.start();
        step(tap, HoldEvent.PRESS, HoldState.HELD);
        check(tap.is(HoldState.HELD), "let go from HELD skips");
        step(tap, HoldEvent.RELEASE, HoldState.IDLE);

        Machine.Run<HoldState, HoldEvent> held = Flows.HOLD.start();
        step(held, HoldEvent.PRESS, HoldState.HELD);
        step(held, HoldEvent.SEEK, HoldState.SEEKING);
        step(held, HoldEvent.SEEK, HoldState.SEEKING);
        step(held, HoldEvent.RELEASE, HoldState.IDLE);
        check(!held.fire(HoldEvent.SEEK), "nothing seeks once let go");

        Machine.Run<HoldState, HoldEvent> left = Flows.HOLD.start();
        step(left, HoldEvent.PRESS, HoldState.HELD);
        // The player closed with the key down: no skip when it comes back
        step(left, HoldEvent.CANCEL, HoldState.IDLE);
    }

    private static void song() {
        Machine.Run<SongState, SongEvent> r = Flows.SONG.start();
        step(r, SongEvent.START, SongState.RUNNING);
        step(r, SongEvent.LANDED, SongState.DONE);
        check(!r.fire(SongEvent.RETRY) && !r.fire(SongEvent.CANCEL), "a landed song is done");

        Machine.Run<SongState, SongEvent> unsure = Flows.SONG.start();
        step(unsure, SongEvent.UNSURE, SongState.CHECK);
        check(!unsure.fire(SongEvent.START), "a match waiting on the player doesn't download");
        step(unsure, SongEvent.USE, SongState.QUEUED);
        step(unsure, SongEvent.START, SongState.RUNNING);
        step(unsure, SongEvent.YOURS, SongState.SAME);
        step(unsure, SongEvent.REPLACE, SongState.QUEUED);
        step(unsure, SongEvent.START, SongState.RUNNING);
        step(unsure, SongEvent.FAIL, SongState.FAILED);
        step(unsure, SongEvent.RETRY, SongState.QUEUED);

        Machine.Run<SongState, SongEvent> none = Flows.SONG.start();
        step(none, SongEvent.NO_MATCH, SongState.FAILED);

        Machine.Run<SongState, SongEvent> skip = Flows.SONG.start();
        step(skip, SongEvent.UNSURE, SongState.CHECK);
        step(skip, SongEvent.SKIP, SongState.CANCELLED);

        Machine.Run<SongState, SongEvent> yours = Flows.SONG.start();
        step(yours, SongEvent.START, SongState.RUNNING);
        step(yours, SongEvent.YOURS, SongState.SAME);
        step(yours, SongEvent.KEEP_YOURS, SongState.DONE);
    }

    private static void cancelled() {
        // Cancelled after the fetch thread picked it, before it began
        Machine.Run<SongState, SongEvent> r = Flows.SONG.start();
        step(r, SongEvent.CANCEL, SongState.CANCELLED);
        check(!r.fire(SongEvent.START), "the fetch thread can't start it");
        // Cancelled mid-download, the thread finishing late
        Machine.Run<SongState, SongEvent> late = Flows.SONG.start();
        step(late, SongEvent.START, SongState.RUNNING);
        step(late, SongEvent.CANCEL, SongState.CANCELLED);
        check(!late.fire(SongEvent.FAIL) && !late.fire(SongEvent.LANDED), "it stays cancelled");
        step(late, SongEvent.RETRY, SongState.QUEUED);
        check(!late.fire(SongEvent.FAIL), "a late failure from the old try doesn't touch the new one");
    }
}
