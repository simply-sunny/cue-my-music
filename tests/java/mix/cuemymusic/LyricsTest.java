package mix.cuemymusic;

import java.util.List;
import java.util.Objects;

public final class LyricsTest {
    private static int failures;
    private static int checks;

    public static void main(String[] args) {
        run("reads timed lines in order, each ending where the next starts", () -> {
            Lyrics l = Lyrics.parse("[00:12.50] second\n[00:01.00] first\n[01:02.345]third", null, "test");
            same(l.timed(), true);
            same(l.lines().stream().map(Lyrics.Line::text).toList(), List.of("first", "second", "third"));
            same(l.lines().get(0).endMs(), 12500L);
            same(l.lines().get(2).ms(), 62345L);
        });
        run("a line with several times is sung at each", () -> {
            Lyrics l = Lyrics.parse("[00:05.00][00:30.00]chorus", null, "test");
            same(l.lines().size(), 2);
            same(l.lines().get(1).ms(), 30000L);
        });
        run("tags like [ar:] are left out", () -> same(Lyrics.parse("[ar:Someone]\n[00:01.00]hi", null, "test").lines().size(), 1));
        run("an empty timed line is a break, and breaks in a row are one", () -> {
            Lyrics l = Lyrics.parse("[00:01.00]\n[00:02.00]\n[00:03.00]words", null, "test");
            same(l.lines().stream().map(Lyrics.Line::text).toList(), List.of(Lyrics.BREAK, "words"));
        });
        run("plain lyrics when nothing is timed", () -> {
            Lyrics l = Lyrics.parse("", "one\ntwo\n", "test");
            same(l.timed(), false);
            same(l.rank(), 0);
            same(l.lines().size(), 2);
            same(l.lineAt(5000), -1);
        });
        run("no lyrics at all is null", () -> same(Lyrics.parse(null, "  ", "test"), null));
        run("the line being sung is the last to have started", () -> {
            Lyrics l = Lyrics.parse("[00:01.00]a\n[00:05.00]b\n[00:09.00]c", null, "test");
            same(l.lineAt(0), -1);
            same(l.lineAt(1000), 0);
            same(l.lineAt(8999), 1);
            same(l.lineAt(60000), 2);
        });
        run("word times in LRC", () -> {
            Lyrics l = Lyrics.parse("[00:01.00]<00:01.00>Hello <00:01.50>there <00:02.20>friend\n[00:04.00]next", null, "test");
            same(l.wordTimed(), true);
            same(l.rank(), 2);
            List<Lyrics.Word> w = l.lines().get(0).words();
            same(l.lines().get(0).text(), "Hello there friend");
            same(w.size(), 3);
            same(w.get(1).ms(), 1500L);
            same(w.get(1).endMs(), 2200L);
            same(w.get(2).endMs(), 4000L);
        });
        run("KuGou's KRC, without its heading and credits", () -> {
            String krc = "[ti:Song]\n[0,1756]<0,439,0>Song <439,439,0>- <878,439,0>Band\n[1757,400]<0,200,0>Lyrics <200,200,0>by：<400,0,0>X\n"
                    + "[27672,2784]<0,200,0>I've <200,144,0>been <344,176,0>tryna <520,632,0>call";
            Lyrics l = Lyrics.parseKrc(krc, "Song", "Band");
            same(l.lines().size(), 1);
            same(l.lines().get(0).text(), "I've been tryna call");
            same(l.lines().get(0).words().get(3), new Lyrics.Word(28192, 28824, "call"));
            same(l.source(), "KuGou");
        });
        run("lrc.red's lyrics file", () -> {
            String yaml = "version: '1.0'\nmetadata:\n  title: \"Song\"\nlines:\n  - text: \"I been \\\"tryna\\\" call\"\n    start_ms: 27395\n"
                    + "    end_ms: 28960\n    words:\n      - text: \"I \"\n        start_ms: 27395\n        end_ms: 27549\n"
                    + "      - text: \"been \"\n        start_ms: 27549\n        end_ms: 27740\n  - text: 'It''s me'\n    start_ms: 30000\n"
                    + "    end_ms: 31000\nplain: |\n  I been tryna call\n";
            Lyrics l = Lyrics.parseLyricsFile(yaml);
            same(l.lines().size(), 2);
            same(l.lines().get(0).text(), "I been \"tryna\" call");
            same(l.lines().get(0).words().get(1), new Lyrics.Word(27549, 27740, "been "));
            same(l.lines().get(1).text(), "It's me");
            same(l.wordTimed(), true);
        });
        run("lines with no word times get them spread by syllable, in order, filling the line", () -> {
            Lyrics l = Lyrics.parse("[00:10.00]Remember, the sun\n[00:13.00]x", null, "test");
            List<Lyrics.Word> w = l.lines().get(0).words();
            same(l.wordTimed(), false);
            same(w.size(), 3);
            same(w.get(0).ms(), 10000L);
            same(w.get(0).endMs() - w.get(0).ms() > w.get(2).ms() - w.get(1).ms(), true);
            same(w.get(2).endMs(), 13000L);
        });
        run("how much of a word is sung", () -> {
            Lyrics.Word w = new Lyrics.Word(1000, 2000, "a");
            same(Lyrics.sung(w, 500), 0.0);
            same(Lyrics.sung(w, 1500), 0.5);
            same(Lyrics.sung(w, 9000), 1.0);
        });
        run("a first line that only names the song is dropped, however it's written", () -> {
            Lyrics l = Lyrics.parse("[00:01.00]Luv(Sic) - Nujabes\n[00:05.00]I told you that story", null, "test");
            List<Lyrics.Line> lines = l.withoutTitle("Luv (sic)", "Nujabes").lines();
            same(lines.size(), 1);
            same(lines.getFirst().text(), "I told you that story");
            same(Lyrics.parse("[00:01.00]Luv is here\n[00:05.00]Next", null, "test").withoutTitle("Luv (sic)", "Nujabes").lines().size(), 2);
            // The artist line can name guests too, with their names in another script.
            same(Lyrics.parse("[00:01.00]Luv (sic) pt5 - Nujabes (せば じゅん)/Shing02 (安念真吾)\n[00:05.00]Everything is quiet", null, "test")
                    .withoutTitle("Luv (sic) pt5 (feat. Shing02)", "Nujabes").lines().size(), 1);
        });
        run("a video's notes come off the title", () -> {
            same(Lyrics.cleanTitle("Song (Official Music Video)"), "Song");
            same(Lyrics.cleanTitle("Song [Lyrics]"), "Song");
            same(Lyrics.cleanTitle("Song - Remastered 2011"), "Song");
            same(Lyrics.cleanTitle("Song (feat. Someone)"), "Song");
            same(Lyrics.cleanArtist("Band - Topic"), "Band");
            same(Lyrics.cleanArtist("BandVEVO"), "Band");
        });
        run("\"Artist - Song\" is split when the artist is unknown or matches", () -> {
            same(List.of(Lyrics.wanted("Band - Song (Official Video)", "")), List.of("Song", "Band"));
            same(List.of(Lyrics.wanted("Band - Song", "Band")), List.of("Song", "Band"));
            same(List.of(Lyrics.wanted("Up - Down", "Other")), List.of("Up - Down", "Other"));
        });
        run("the same song is the same name with an artist in common", () -> {
            same(Lyrics.sameSong("Song (Remastered)", "A & B", "Song", "B"), true);
            same(Lyrics.sameSong("Song", "A feat. C", "Song", "A"), true);
            same(Lyrics.sameSong("孕育着新一天", "某人", "Sweden", "C418"), false);
            same(Lyrics.sameSong("Song", "Someone Else", "Song", "A"), false);
            same(Lyrics.sameSong("Song", "Anyone", "Song", ""), true);
        });
        run("picks the song of the same length, preferring timed lyrics", () -> {
            Lyrics.Candidate far = new Lyrics.Candidate("Song", "A", 300, false, "[00:01.00]x", null);
            Lyrics.Candidate plain = new Lyrics.Candidate("Song", "A", 181, false, null, "x");
            Lyrics.Candidate timed = new Lyrics.Candidate("Song", "A", 182, false, "[00:01.00]x", null);
            same(Lyrics.pick(List.of(far, plain, timed), "Song", 180), timed);
            same(Lyrics.pick(List.of(far), "Song", 180), null);
        });
        run("an instrumental counts as found; a song with no lyrics doesn't", () -> {
            Lyrics.Candidate none = new Lyrics.Candidate("Song", "A", 180, false, null, null);
            Lyrics.Candidate inst = new Lyrics.Candidate("Song", "A", 180, true, null, null);
            same(Lyrics.pick(List.of(none), "Song", 180), null);
            same(Lyrics.pick(List.of(none, inst), "Song", 180), inst);
        });
        run("a swear is its first letter and stars, keeping its length", () -> {
            same(Lyrics.censor("What the fuck, man"), "What the f***, man");
            same(Lyrics.censor("Motherfuckin' SHIT"), "M***********' S***");
            same(Lyrics.censor("bullshit"), "b*******");
        });
        run("words a site starred are starred the same way", () -> {
            same(Lyrics.censor("f**k it"), "f*** it");
            same(Lyrics.censor("sh*t"), "s***");
            same(Lyrics.censor("n****s"), "n*****");
        });
        run("ordinary words with a swear inside stay", () -> {
            same(Lyrics.censor("first class glass"), "first class glass");
            same(Lyrics.censor("Dickens drank a cocktail"), "Dickens drank a cocktail");
            same(Lyrics.censor("you're an ass"), "you're an a**");
            same(Lyrics.censor("* * *"), "* * *");
        });
        run("censored lyrics keep each word's timing", () -> {
            Lyrics l = Lyrics.parse("[00:01.00]<00:01.00>Oh <00:01.50>shit <00:02.20>no", null, "test").censored();
            Lyrics.Line line = l.lines().get(0);
            same(line.text(), "Oh s*** no");
            same(line.words().get(1).text().strip(), "s***");
            same(line.words().get(1).ms(), 1500L);
            same(l.censored(), l);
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
