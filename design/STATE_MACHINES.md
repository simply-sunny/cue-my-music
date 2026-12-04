# State machines

The player's flows are state machines in
[`flow/Flows.java`](../src/common/java/mix/cuemymusic/flow/Flows.java), built with
[`Machine`](../src/common/java/mix/cuemymusic/flow/Machine.java). `CueScreen`, in 26.3 and 1.8.9, and
the downloader make every change of mode through `fire`. A change the machine doesn't declare does
nothing, so the player can't land anywhere its flow doesn't allow. `./gradlew test` runs `FlowTest`,
headless:

- **Sound:** `Machine.check()` runs on every machine in `Flows.ALL`. It flags states nothing reaches,
  states nothing leaves, events nothing answers, and states with no way home.
- **User flows:** scripted runs walk each machine the way a player would, with the expected state
  after each step.
- **These notes:** the test fails if a diagram below no longer matches the code. Print
  `machine.mermaid()` to redraw one.

Fields beside a machine say what its state is about: which divider, which row, which slider, which
card of the tour. They change only as the machine enters or leaves the state.

## What the evaluation found

The pointer was eight fields (a divider, a pressed row, reordering, select-dragging, a queue row, an
Up Next row, a slider, a mix lane), the overlays four, and a download's song a field any thread could
set.

| Where | What went wrong | Now |
| --- | --- | --- |
| Pointer | A right-click while dragging a slider, a row or a divider opened a menu under the drag, and letting go of the right button ended the left button's drag. | A press of any button while one is under way does nothing, and only the left button's release ends it. |
| Pointer | A key that changed the page mid-drag (Cmd/Ctrl+←, Option/Alt+Shift+S) left the drag running. A pressed playlist row then clicked whatever was in its place on the new page when let go. | Opening a page fires CANCEL: nothing is dropped or clicked. |
| Pointer | Keys acted in the middle of a drag: Delete removed the songs being dragged, Shift+↑/↓ changed the selection being dragged out, Enter played. | While a drag is under way, keys do nothing, and Esc ends the drag where it is. |
| Pointer | Back from the game's Key Binds, or laid out again after a resize, a drag let go elsewhere carried on. | `init` fires CANCEL. A slider keeps where it was, and a divider saves its width. |
| Overlay | Over the devices list or the shortcuts, a click on a slider, a row, a divider or a queue row acted on it, though the list says a click outside only closes it. A right-click opened a song's menu over the list. | A click outside closes them and does nothing more; a menu can't open over them. |
| Overlay | Esc with the devices list open closed the whole player. | Esc closes the list. |
| Overlay | The devices list and the shortcuts sheet could be open together. | Each replaces the other. |
| Previous and next | Back from Key Binds, or with the player closed, a hold that was never let go still counted, and skipped on the next release. | `init` and closing fire CANCEL. |
| Song download | Cancel between the download thread taking a song and starting it was overwritten: the cancelled song downloaded anyway. | START is answered only from QUEUED. |
| Song download | A song cancelled mid-download could still turn Failed, or Done, when its thread finished; one retried meanwhile could be failed by the old try. | Only RUNNING answers FAIL and LANDED, and each song's changes are synchronized. |

## The machines

### Pointer

Runs in `CueScreen`. RELEASE is the left button let go: it drops a moved row, or clicks a row that
didn't move. CANCEL ends a drag without either.

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> DIVIDER : GRAB_DIVIDER
    IDLE --> ROW_PRESSED : PRESS_ROW
    IDLE --> SELECTING : SELECT
    IDLE --> QUEUE_MOVE : GRAB_QUEUE
    IDLE --> UP_NEXT_MOVE : GRAB_UP_NEXT
    IDLE --> SLIDER : GRAB_SLIDER
    IDLE --> MIX_LANE : GRAB_MIX_LANE
    ROW_PRESSED --> REORDERING : MOVE_ROW
    DIVIDER --> IDLE : RELEASE
    ROW_PRESSED --> IDLE : RELEASE
    REORDERING --> IDLE : RELEASE
    SELECTING --> IDLE : RELEASE
    QUEUE_MOVE --> IDLE : RELEASE
    UP_NEXT_MOVE --> IDLE : RELEASE
    SLIDER --> IDLE : RELEASE
    MIX_LANE --> IDLE : RELEASE
    IDLE --> IDLE : CANCEL
    DIVIDER --> IDLE : CANCEL
    ROW_PRESSED --> IDLE : CANCEL
    REORDERING --> IDLE : CANCEL
    SELECTING --> IDLE : CANCEL
    QUEUE_MOVE --> IDLE : CANCEL
    UP_NEXT_MOVE --> IDLE : CANCEL
    SLIDER --> IDLE : CANCEL
    MIX_LANE --> IDLE : CANCEL
```

### Overlay

What's open over the player. A right-click menu, the devices list (Option/Alt+Shift+D) and the
shortcuts (Cmd/Ctrl+/), and the tour on a first open. The tour's card number is kept beside it.

```mermaid
stateDiagram-v2
    [*] --> NONE
    NONE --> MENU : OPEN_MENU
    NONE --> DEVICES : OPEN_DEVICES
    NONE --> SHORTCUTS : OPEN_SHORTCUTS
    MENU --> MENU : OPEN_MENU
    MENU --> NONE : CLOSE
    DEVICES --> SHORTCUTS : OPEN_SHORTCUTS
    DEVICES --> NONE : CLOSE
    SHORTCUTS --> DEVICES : OPEN_DEVICES
    SHORTCUTS --> NONE : CLOSE
    TOUR --> NONE : END_TOUR
    NONE --> TOUR : START_TOUR
    MENU --> TOUR : START_TOUR
    DEVICES --> TOUR : START_TOUR
    SHORTCUTS --> TOUR : START_TOUR
    TOUR --> TOUR : START_TOUR
```

### Previous and next

The bar's previous and next buttons, and Option/Alt+← and →. A tap skips when let go; held, it seeks
a step every quarter second after the first 0.4 s, and doesn't skip.

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> HELD : PRESS
    HELD --> HELD : PRESS
    SEEKING --> HELD : PRESS
    HELD --> SEEKING : SEEK
    SEEKING --> SEEKING : SEEK
    HELD --> IDLE : RELEASE
    SEEKING --> IDLE : RELEASE
    IDLE --> IDLE : CANCEL
    HELD --> IDLE : CANCEL
    SEEKING --> IDLE : CANCEL
```

### Song download

Each song in a download, in `Downloader.Item`. `Downloader.State` mirrors the machine's state, with
the same names, for the list and the panel to read; it checks they match when it loads.

```mermaid
stateDiagram-v2
    [*] --> QUEUED
    QUEUED --> RUNNING : START
    QUEUED --> CHECK : UNSURE
    QUEUED --> FAILED : NO_MATCH
    QUEUED --> CANCELLED : CANCEL
    CHECK --> QUEUED : KEEP
    CHECK --> QUEUED : USE
    CHECK --> CANCELLED : SKIP
    CHECK --> CANCELLED : CANCEL
    RUNNING --> SAME : YOURS
    RUNNING --> DONE : LANDED
    RUNNING --> FAILED : FAIL
    RUNNING --> CANCELLED : CANCEL
    SAME --> QUEUED : REPLACE
    SAME --> DONE : KEEP_YOURS
    SAME --> CANCELLED : CANCEL
    FAILED --> QUEUED : RETRY
    CANCELLED --> QUEUED : RETRY
    DONE --> [*]
```
