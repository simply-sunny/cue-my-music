package mix.cuemymusic.downloads;

import screencapture.Capture;

/** Puts the real downloads back as a new player has them, between flows. */
public final class Reset {
    private Reset() {
    }

    public static void downloads() throws Exception {
        Downloader.cancelAll();
        Downloader.clearFinished();
        DownloadsList.open = false;
        Capture.set(Downloader.class, "result", null);
        Capture.set(Synced.class, "links", null);
        Capture.renew(DownloadsPanel.INSTANCE);
    }
}
