package lab;

import java.util.List;

import mix.cuemymusic.Automix;

/** Prints what Auto picks for every pair of a playlist, with the tempos and keys it picked from. */
final class Survey {
    static double gap(double a, double b) {
        if (a <= 0 || b <= 0) return -1;
        double r = a / b, best = Double.MAX_VALUE;
        for (double m : new double[] {0.5, 1, 2}) best = Math.min(best, Math.abs(r / m - 1));
        return best;
    }

    public static void main(String[] args) throws Exception {
        List<TransitionLab.Playlist> lists = TransitionLab.playlists();
        TransitionLab.Playlist list = lists.stream().filter(p -> p.name().startsWith(args[0])).findFirst().orElseThrow();
        Automix.Profile last = null;
        TransitionLab.Song lastSong = null;
        int i = 0;
        for (TransitionLab.Song s : list.songs()) {
            i++;
            if (s.file() == null) {
                last = null;
                continue;
            }
            Automix.Profile p = TransitionLab.profile(s, TransitionLab.decode(s.file()));
            if (last != null) {
                System.out.printf("%2d %-7s %5.1f %-3s -> %5.1f %-3s gap %.2f x%.3f  %s -> %s%n", i - 1,
                        Automix.autoPreset(last, p), last.bpm(), last.key(), p.bpm(), p.key(),
                        gap(last.bpm(), p.bpm()), Automix.stretch(last, p), lastSong.title(), s.title());
            }
            last = p;
            lastSong = s;
        }
    }
}
