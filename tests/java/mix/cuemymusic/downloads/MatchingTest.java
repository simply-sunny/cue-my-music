package mix.cuemymusic.downloads;

import java.util.Objects;

public final class MatchingTest {
    private static int failures;
    private static int checks;

    public static void main(String[] args) {
        run("a video's title is the song's, without the artist in front or upload noise", () -> {
            same(Matching.cleanTitle("Nujabes - Feather (feat. Cise Starr & Akin from CYNE) [Official Audio]", "Nujabes"),
                    "Feather (feat. Cise Starr & Akin from CYNE)");
            same(Matching.cleanTitle("Kesha - TiK ToK (Official HD Video)", "Kesha"), "TiK ToK");
            same(Matching.cleanTitle("Song (Remix) [Lyric Video]", ""), "Song (Remix)");
            same(Matching.cleanTitle("[Official Audio]", ""), "[Official Audio]");
        });
        run("two copies of a song share a key; a remix doesn't", () -> {
            same(Matching.songKey("Feather (feat. Cise Starr)", "Nujabes"), Matching.songKey("Feather", "Nujabes, Cise Starr"));
            same(Matching.songKey("Song - 2011 Remastered", "A"), Matching.songKey("Song", "A"));
            same(Matching.songKey("Song (Remix)", "A").equals(Matching.songKey("Song", "A")), false);
        });
        run("a match is sure only when the title, artist and length all agree", () -> {
            same(Matching.sure("Snowfall", "øneheart", 120, "snowfall", "øneheart, reidenshi", 121), true);
            same(Matching.sure("Snowfall", "øneheart", 120, "snowfall (slowed)", "øneheart", 192), false);
            same(Matching.sure("Song", "Artist", 200, "Song (Live)", "Artist", 200), true);
            same(Matching.titleMatches("Song (Live)", "Song"), false);
        });
        run("a failure says why in words", () -> {
            same(Matching.reason("[youtube] abc: The uploader has not made this video available in your country"), "Blocked in your country");
            same(Matching.reason("[youtube] abc: Private video. Sign in if you've been granted access"), "It's private");
            same(Matching.reason("[youtube] abc: Video unavailable. This video has been removed by the uploader"), "No longer on YouTube");
            same(Matching.reason("[youtube] abc: Sign in to confirm you're not a bot"), "YouTube asked to sign in. Try again later");
            same(Matching.reason("HTTP Error 429: Too Many Requests"), "Too many downloads. Try again later");
            same(Matching.reason(""), "It didn't download");
        });
        run("a song's site, from its pack id or link", () -> {
            same(Matching.site("youtube_abc"), "YouTube");
            same(Matching.site("soundcloud_123"), "SoundCloud");
            same(Matching.site("https://open.spotify.com/playlist/x"), "Spotify");
            same(Matching.site("generic_1"), "");
        });

        System.out.println(checks - failures + "/" + checks + " checks passed");
        if (failures > 0) System.exit(1);
    }

    private static void same(Object actual, Object expected) {
        if (!Objects.equals(actual, expected)) throw new AssertionError("expected " + expected + ", got " + actual);
    }

    private static void run(String name, Runnable test) {
        checks++;
        try {
            test.run();
            System.out.println("ok   " + name);
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL " + name + ": " + t.getMessage());
        }
    }
}
