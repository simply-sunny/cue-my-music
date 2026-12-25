package mix.cuemymusic.client.config

// code is what gets saved, so it never changes; the first entry stands in for a code nobody knows
interface Choice {
    val label: String
    val code: Int
}

inline fun <reified E> choice(code: Int): E where E : Enum<E>, E : Choice =
    enumValues<E>().let { all -> all.find { it.code == code } ?: all.first() }

enum class Repeat(override val label: String, override val code: Int) : Choice {
    OFF("Off", 0), ALL("All", 1), ONE("One", 2);

    val next: Repeat get() = entries[(ordinal + 1) % entries.size]
}

enum class MediaSource(override val label: String, override val code: Int) : Choice {
    AUTO("Automatic", 0), IN_GAME("In Game", 1), OUTSIDE("Outside", 2), BOTH("Both", 3)
}

enum class WhenAway(override val label: String, override val code: Int) : Choice {
    PLAY("Play", 0), PAUSE("Pause", 3), MUTE("Mute", 2)
}

enum class AwayTrigger(override val label: String, override val code: Int) : Choice {
    EITHER("Tab Out or Menu", 0), TABBED("Tab Out", 1), MENU("Pause Menu", 2)
}
