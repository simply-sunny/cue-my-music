package mix.cuemymusic.client.library

object Catalog {
    data class Album(val name: String, val texture: String)

    data class Entry(val title: String, val artist: String, val album: Album, val seconds: Double, val texture: String? = null)

    val VOLUME_ALPHA = Album("Minecraft - Volume Alpha", "block/grass_block_side")
    val VOLUME_BETA = Album("Minecraft - Volume Beta", "block/mossy_cobblestone")
    val UPDATE_AQUATIC = Album("Update Aquatic", "block/dark_prismarine")
    val UNRELEASED = Album("Unreleased", "block/dragon_egg")
    val NETHER_UPDATE = Album("Nether Update", "block/crimson_nylium")
    val CAVES_AND_CLIFFS = Album("Caves & Cliffs", "block/amethyst_block")
    val WILD_UPDATE = Album("The Wild Update", "block/mud")
    val TRAILS_AND_TALES = Album("Trails & Tales", "block/cherry_leaves")
    val TRICKY_TRIALS = Album("Tricky Trials", "block/chiseled_copper")
    val CHASE_THE_SKIES = Album("Chase the Skies", "block/blue_ice")
    val CHAOS_CUBED = Album("Chaos Cubed", "block/chiseled_sulfur")
    val UNKNOWN_ALBUM = Album("Minecraft", "block/note_block")
    val DISCS = Album("Music Discs", "item/music_disc_13")

    const val C418 = "C418"
    const val LENA_RAINE = "Lena Raine"
    const val AARON_CHEROF = "Aaron Cherof"
    const val KUMI_TANIOKA = "Kumi Tanioka"
    const val AMOS_RODDY = "Amos Roddy"
    const val FINGERSPIT = "fingerspit"
    const val SAMUEL_ABERG = "Samuel Åberg"
    const val HYPER_POTIONS = "Hyper Potions"
    const val UNKNOWN_ARTIST = "Unknown artist"

    val TRACKS: Map<String, Entry> = LinkedHashMap<String, Entry>().apply {
        fun add(path: String, title: String, artist: String, album: Album, seconds: Double) {
            put(path, Entry(title, artist, album, seconds))
        }

        add("music/game/key", "Key", C418, VOLUME_ALPHA, 61.09)
        add("music/game/subwoofer_lullaby", "Subwoofer Lullaby", C418, VOLUME_ALPHA, 209.19)
        add("music/game/living_mice", "Living Mice", C418, VOLUME_ALPHA, 188.00)
        add("music/game/haggstrom", "Haggstrom", C418, VOLUME_ALPHA, 191.05)
        add("music/game/minecraft", "Minecraft", C418, VOLUME_ALPHA, 260.54)
        add("music/game/oxygene", "Oxygène", C418, VOLUME_ALPHA, 69.82)
        add("music/game/mice_on_venus", "Mice on Venus", C418, VOLUME_ALPHA, 280.89)
        add("music/game/dry_hands", "Dry Hands", C418, VOLUME_ALPHA, 68.12)
        add("music/game/wet_hands", "Wet Hands", C418, VOLUME_ALPHA, 89.71)
        add("music/game/clark", "Clark", C418, VOLUME_ALPHA, 201.59)
        add("music/game/sweden", "Sweden", C418, VOLUME_ALPHA, 229.77)
        add("music/game/danny", "Danny", C418, VOLUME_ALPHA, 255.26)
        add("music/game/end/alpha", "Alpha", C418, VOLUME_BETA, 603.00)
        add("music/game/nether/dead_voxel", "Dead Voxel", C418, VOLUME_BETA, 303.80)
        add("music/game/creative/blind_spots", "Blind Spots", C418, VOLUME_BETA, 332.05)
        add("music/menu/moog_city_2", "Moog City 2", C418, VOLUME_BETA, 183.65)
        add("music/game/nether/concrete_halls", "Concrete Halls", C418, VOLUME_BETA, 259.46)
        add("music/game/creative/biome_fest", "Biome Fest", C418, VOLUME_BETA, 382.94)
        add("music/menu/mutation", "Mutation", C418, VOLUME_BETA, 194.59)
        add("music/game/creative/haunt_muskie", "Haunt Muskie", C418, VOLUME_BETA, 361.68)
        add("music/game/nether/warmth", "Warmth", C418, VOLUME_BETA, 239.47)
        add("music/menu/floating_trees", "Floating Trees", C418, VOLUME_BETA, 244.75)
        add("music/game/creative/aria_math", "Aria Math", C418, VOLUME_BETA, 309.50)
        add("music/game/nether/ballad_of_the_cats", "Ballad of the Cats", C418, VOLUME_BETA, 280.00)
        add("music/game/creative/taswell", "Taswell", C418, VOLUME_BETA, 515.00)
        add("music/menu/beginning_2", "Beginning 2", C418, VOLUME_BETA, 182.60)
        add("music/game/creative/dreiton", "Dreiton", C418, VOLUME_BETA, 497.00)
        add("music/game/end/the_end", "The End", C418, VOLUME_BETA, 904.53)
        add("music/game/water/axolotl", "Axolotl", C418, UPDATE_AQUATIC, 303.14)
        add("music/game/water/dragon_fish", "Dragon Fish", C418, UPDATE_AQUATIC, 372.25)
        add("music/game/water/shuniji", "Shuniji", C418, UPDATE_AQUATIC, 244.20)
        add("music/game/end/boss", "Boss", C418, UNRELEASED, 344.15)
        add("music/game/nether/crimson_forest/chrysopoeia", "Chrysopoeia", LENA_RAINE, NETHER_UPDATE, 303.42)
        add("music/game/nether/nether_wastes/rubedo", "Rubedo", LENA_RAINE, NETHER_UPDATE, 312.02)
        add("music/game/nether/soulsand_valley/so_below", "So Below", LENA_RAINE, NETHER_UPDATE, 318.83)
        add("music/game/stand_tall", "Stand Tall", LENA_RAINE, CAVES_AND_CLIFFS, 308.40)
        add("music/game/left_to_bloom", "Left to Bloom", LENA_RAINE, CAVES_AND_CLIFFS, 342.96)
        add("music/game/ancestry", "Ancestry", LENA_RAINE, CAVES_AND_CLIFFS, 343.51)
        add("music/game/wending", "Wending", LENA_RAINE, CAVES_AND_CLIFFS, 314.74)
        add("music/game/infinite_amethyst", "Infinite Amethyst", LENA_RAINE, CAVES_AND_CLIFFS, 271.79)
        add("music/game/one_more_day", "One More Day", LENA_RAINE, CAVES_AND_CLIFFS, 278.55)
        add("music/game/floating_dream", "Floating Dream", KUMI_TANIOKA, CAVES_AND_CLIFFS, 205.20)
        add("music/game/comforting_memories", "Comforting Memories", KUMI_TANIOKA, CAVES_AND_CLIFFS, 275.20)
        add("music/game/an_ordinary_day", "An Ordinary Day", KUMI_TANIOKA, CAVES_AND_CLIFFS, 331.36)
        add("music/game/swamp/firebugs", "Firebugs", LENA_RAINE, WILD_UPDATE, 312.72)
        add("music/game/swamp/aerie", "Aerie", LENA_RAINE, WILD_UPDATE, 296.79)
        add("music/game/swamp/labyrinthine", "Labyrinthine", LENA_RAINE, WILD_UPDATE, 324.60)
        add("music/game/echo_in_the_wind", "Echo in the Wind", AARON_CHEROF, TRAILS_AND_TALES, 296.18)
        add("music/game/a_familiar_room", "A Familiar Room", AARON_CHEROF, TRAILS_AND_TALES, 241.20)
        add("music/game/bromeliad", "Bromeliad", AARON_CHEROF, TRAILS_AND_TALES, 312.28)
        add("music/game/crescent_dunes", "Crescent Dunes", AARON_CHEROF, TRAILS_AND_TALES, 248.35)
        add("music/game/featherfall", "Featherfall", AARON_CHEROF, TRICKY_TRIALS, 344.08)
        add("music/game/watcher", "Watcher", AARON_CHEROF, TRICKY_TRIALS, 332.15)
        add("music/game/puzzlebox", "Puzzlebox", AARON_CHEROF, TRICKY_TRIALS, 299.63)
        add("music/game/komorebi", "komorebi", KUMI_TANIOKA, TRICKY_TRIALS, 287.65)
        add("music/game/pokopoko", "pokopoko", KUMI_TANIOKA, TRICKY_TRIALS, 304.55)
        add("music/game/yakusoku", "yakusoku", KUMI_TANIOKA, TRICKY_TRIALS, 271.01)
        add("music/game/deeper", "Deeper", LENA_RAINE, TRICKY_TRIALS, 303.44)
        add("music/game/eld_unknown", "Eld Unknown", LENA_RAINE, TRICKY_TRIALS, 296.55)
        add("music/game/endless", "Endless", LENA_RAINE, TRICKY_TRIALS, 402.15)
        add("music/game/lilypad", "Lilypad", AMOS_RODDY, CHASE_THE_SKIES, 235.88)
        add("music/game/below_and_above", "Below and Above", AMOS_RODDY, CHASE_THE_SKIES, 212.38)
        add("music/game/os_piano", "O's Piano", AMOS_RODDY, CHASE_THE_SKIES, 275.13)
        add("music/game/broken_clocks", "Broken Clocks", AMOS_RODDY, CHASE_THE_SKIES, 213.75)
        add("music/game/fireflies", "Fireflies", AMOS_RODDY, CHASE_THE_SKIES, 155.54)
        add("music/game/memories", "Memories", FINGERSPIT, CHAOS_CUBED, 245.29)
        add("music/game/ebb", "Ebb", FINGERSPIT, CHAOS_CUBED, 306.49)
        add("music/game/home", "Home", FINGERSPIT, CHAOS_CUBED, 380.21)
        add("music/game/shores", "Shores", FINGERSPIT, CHAOS_CUBED, 320.00)
        add("music/game/nightly", "Nightly", FINGERSPIT, CHAOS_CUBED, 302.14)
    }

    val ALBUMS: List<Album> = TRACKS.values.map { it.album }.distinct()

    private val LEGACY_TRACK_PATHS: Map<String, String> = mapOf(
        "music/game/calm1" to "music/game/minecraft",
        "music/game/calm2" to "music/game/clark",
        "music/game/calm3" to "music/game/sweden",
        "music/game/hal1" to "music/game/subwoofer_lullaby",
        "music/game/hal2" to "music/game/living_mice",
        "music/game/hal3" to "music/game/haggstrom",
        "music/game/hal4" to "music/game/danny",
        "music/game/nuance1" to "music/game/key",
        "music/game/nuance2" to "music/game/oxygene",
        "music/game/piano1" to "music/game/dry_hands",
        "music/game/piano2" to "music/game/wet_hands",
        "music/game/piano3" to "music/game/mice_on_venus",
        "music/menu/menu1" to "music/menu/mutation",
        "music/menu/menu2" to "music/menu/moog_city_2",
        "music/menu/menu3" to "music/menu/beginning_2",
        "music/menu/menu4" to "music/menu/floating_trees",
        "music/game/creative/creative1" to "music/game/creative/biome_fest",
        "music/game/creative/creative2" to "music/game/creative/blind_spots",
        "music/game/creative/creative3" to "music/game/creative/haunt_muskie",
        "music/game/creative/creative4" to "music/game/creative/aria_math",
        "music/game/creative/creative5" to "music/game/creative/dreiton",
        "music/game/creative/creative6" to "music/game/creative/taswell",
        "music/game/nether/nether1" to "music/game/nether/concrete_halls",
        "music/game/nether/nether2" to "music/game/nether/dead_voxel",
        "music/game/nether/nether3" to "music/game/nether/warmth",
        "music/game/nether/nether4" to "music/game/nether/ballad_of_the_cats",
        "music/game/end/credits" to "music/game/end/alpha",
        "music/game/end/end" to "music/game/end/the_end",
    )

    private val TRACK_PATHS_BY_CANONICAL: Map<String, String> = LEGACY_TRACK_PATHS.entries.associate { it.value to it.key }

    fun canonicalPath(path: String): String = LEGACY_TRACK_PATHS[path] ?: path

    fun trackEntry(path: String): Entry? = TRACKS[canonicalPath(path)]

    fun resolveTrackPath(canonical: String): String = TRACK_PATHS_BY_CANONICAL[canonical] ?: canonical

    val DISC_TRACKS: Map<String, Entry> = LinkedHashMap<String, Entry>().apply {
        fun add(name: String, title: String, artist: String, seconds: Double) {
            put("records/$name", Entry(title, artist, DISCS, seconds, "item/music_disc_$name"))
        }

        add("13", "13", C418, 178.0)
        add("cat", "cat", C418, 185.0)
        add("blocks", "blocks", C418, 345.0)
        add("chirp", "chirp", C418, 185.0)
        add("far", "far", C418, 174.0)
        add("mall", "mall", C418, 197.0)
        add("mellohi", "mellohi", C418, 96.0)
        add("stal", "stal", C418, 150.0)
        add("strad", "strad", C418, 188.0)
        add("ward", "ward", C418, 251.0)
        add("11", "11", C418, 71.0)
        add("wait", "wait", C418, 238.0)
        add("pigstep", "Pigstep", LENA_RAINE, 149.0)
        add("otherside", "otherside", LENA_RAINE, 195.0)
        add("5", "5", SAMUEL_ABERG, 178.0)
        add("relic", "Relic", AARON_CHEROF, 218.0)
        add("creator", "Creator", LENA_RAINE, 176.0)
        add("creator_music_box", "Creator (Music Box)", LENA_RAINE, 73.0)
        add("precipice", "Precipice", AARON_CHEROF, 299.0)
        add("tears", "Tears", AMOS_RODDY, 175.0)
        add("lava_chicken", "Lava Chicken", HYPER_POTIONS, 134.0)
        add("bounce", "Bounce", FINGERSPIT, 234.0)
        add("flurry", "Flurry", HYPER_POTIONS, 154.0)
    }

    fun titleFromPath(path: String): String {
        val name = path.substringAfterLast('/')
        val words = name.split('_', '-').filter { it.isNotEmpty() }
        return if (words.isEmpty()) path else words.joinToString(" ") { it.replaceFirstChar(Char::uppercaseChar) }
    }

    fun discCredit(name: String): Pair<String, String> {
        val dash = name.indexOf(" - ")
        return if (dash < 0) UNKNOWN_ARTIST to name else name.substring(0, dash) to name.substring(dash + 3)
    }
}
