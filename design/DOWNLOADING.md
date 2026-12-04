# Downloading: user stories

Stories for the download UI, in the board's form, and how each is met. Flows 46 to 55 on the board draw them in the real player. The code is 26.3's `downloads/`.

## What was wrong

- **Too many ways to say "download".** An arrow on a row, Download in ⋯, Pick then Download picked, Pick all then Download N, Download all on an artist, Enter on a pasted link, `/cmm download <link>`, and Sync in three places. Each gave different feedback.
- **One download at a time, without saying so.** While one ran, every other arrow and Download quietly stopped working.
- **Progress was in three places.** The hotbar, the row's arrow, and the Downloads page.
- **Errors went to chat and the log.** "%s songs failed. See latest.log."
- **The workings showed.** Players read about resource packs, Ogg, ffmpeg's libvorbis and spotdl, installed tools by hand from a setup card, and were told to "Switch to Add-ons mode to play downloads".
- **A Spotify match waited out of sight.**

## Stories

### Getting a song

1. **One verb.** As a player, I want one Download button that looks the same on a song, an album, a playlist and an artist, so that I never wonder which one to use.
   - Built: every result ends in the same ↓ (`DownloadsList.icon`); a page has one Download. Flow 46.
2. **Download while one runs.** As a player, I want to click Download on anything at any time, so that I don't wait for the last one before picking the next.
   - Built: downloads queue; nothing is refused. Flow 46.
3. **See it's coming.** As a player, I want a song I picked to show in my library at once, greyed, filling as it downloads, so that I know it worked and can queue it already.
   - Built: Coming, above the Downloads page's songs, and the list at the top right.
4. **Play it when it lands.** As a player, I want to play a song as soon as it finishes, in any mode, so that I don't need to change modes.
   - Built: a landed song in the list plays on a click; the mode follows. Flow 46.
5. **Paste anywhere.** As a player, I want to paste a link wherever I can type, so that I needn't remember which box takes links.
   - Built: Search and the Downloads filter take links. Flow 49.
6. **Nothing to set up.** As a player, I want downloads to just work, so that I never install anything or read about tools.
   - Built: the first download fetches yt-dlp and ffmpeg into the mod's folder (`Tools.ensure`), saying "Getting ready · 43%" in the list; copies on the computer are used where found. yt-dlp updates itself every few days, and a download that failed because YouTube changed is tried again with a fresh one. Spotify needs no spotdl: songs, albums and playlists come from Spotify's embed page, an artist from their name and their page on YouTube Music. No tool is named anywhere in the player. Flow 47.

### Watching downloads

7. **One place for progress.** As a player, I want a downloads list I can open from anywhere in the player, with each item, its progress and cancel, so that I see what's going on without chat.
   - Built: the button at the top right of Search and Downloads, and its list (`DownloadsList`). Flow 46.
8. **Cancel one.** As a player, I want to cancel one song in an album, so that I keep the rest.
   - Built. Flow 48.
9. **Know when I'm away.** As a player who closes the player mid-download, I want a toast when it finishes or fails, so that I can keep playing.
   - Built: one toast per download, only with the player closed. Flow 50.

### When something goes wrong

10. **Which ones failed.** As a player, I want failed songs listed by name, with Try again and the reason in words, so that I never open latest.log.
    - Built: `Matching.reason` puts yt-dlp's errors in words. Flow 51.
11. **Check a match where I am.** As a player downloading from Spotify, I want an unsure match shown in the downloads list with Keep, Skip and Search, so that the rest doesn't wait for me and a wrong match is easy to fix.
    - Built. Flow 52.

### Keeping a big library

12. **Know what I have.** As a player with hundreds of downloads, I want to see that a search result is already mine, on every result type, so that I don't download it twice.
    - Built: songs are green; albums and playlists say "4 of 12 in your library", and Download gets the rest.
13. **Clean up in bulk.** As a player, I want to sort my downloads by size, plays or date added and delete many at once, so that I can free space.
    - Built. Flow 54.
14. **Synced playlists in one place.** As a player, I want to see every playlist that follows a link, when it last synced and what changed, and stop following one, so that sync isn't a mystery.
    - Built. Flow 55.
15. **Same song, one copy.** As a player, I want a song I download again from another link to replace the one I have, not add a second, so that my library stays clean.
    - Built: matched by title and artist, not only by source id; asks Keep yours or Replace. Flow 53.

## Decisions

- Downloads run one song at a time, with a visible queue: YouTube rate-limits several at once, and one list is easier to follow than parallel progress.
- Setup happens in the player, in the first download's own row, not on a first-run screen: there's nothing to decide, so nothing to show ahead of time.
- `/cmm download` and `/cmm downloads` are gone: Search takes links, and chat was the wrong place for progress.

## Still open

- The Spotify embed page lists at most about 100 songs of a playlist; longer playlists get the first 100. Spotify's web API would need a token.
- A Spotify artist gives their page on YouTube Music, which is their popular songs and releases, not Spotify's own discography.
