<!-- SPDX-License-Identifier: GPL-3.0-only -->
# Manual device checklist

Run this on a real device with a debug build (see [Debug APK](#debug-apk)) before the PoToken gate in [release-gates.md](release-gates.md) is closed. CI cannot cover these: the PoToken WebView and real YouTube playback do not run in unit tests or on the emulator, and the nightly smoke test runs without a PoToken.

Start each item from a signed-out app with a search result queued (search, then "Add" or tap a result so that something plays). Tick an item only when the expected result is seen.

## Playback

- [ ] **Play with the screen off for five minutes.** Start a track, turn the screen off, wait five minutes. Expected: audio keeps playing without gaps, and playback moves to the next queue item when a track ends.
- [ ] **Unplug headphones.** Play through wired headphones, unplug them. Expected: playback pauses and does not resume on its own.
- [ ] **Bluetooth disconnect and reconnect.** Play through a Bluetooth speaker or headset, switch it off, then switch it on again. Expected: playback pauses on disconnect (no audio from the phone speaker) and stays paused after reconnect until you press play.
- [ ] **Receive a call.** Play a track, receive a phone call, then end it. Expected: playback pauses during the call and returns afterwards if the call was short, or stays paused if the system did not hand focus back; no crash either way.
- [ ] **Audio focus loss and return from another app.** Play a track, then start audio in another app (for example a video). Expected: Aria pauses or lowers its volume. Stop the other app. Expected: Aria resumes if it was ducked, or stays paused if it was paused by a longer loss; pressing play works.
- [ ] **Airplane mode, then restore.** Play a track, turn on airplane mode. Expected: playback continues on already buffered audio, then stops with an error or a wait for the network, with no crash and no skipping through the whole queue. Turn airplane mode off. Expected: playback picks up again, or pressing play resumes it.

## Process and service

- [ ] **Force-stop and relaunch to resume.** Play a track for a short while, force-stop the app from system settings, open it again. Expected: the queue is back with the same current track and the position within about 15 seconds of where it stopped; playback does not start by itself.
- [ ] **Process recreation with the queue restored.** Queue three or more tracks, move to the second, put the app in the background, and end the process (for example `adb shell am kill <application id>`, or "Don't keep activities" plus a memory-heavy app). Open Aria again. Expected: same queue, same current item, shuffle and repeat settings kept.
- [ ] **Kill the service from the task manager and press play.** Play a track, swipe Aria away from the recents list or stop it from the running-apps list, then press play on the notification or in the app. Expected: the service starts again and the track plays; no crash.

## Notification and lock screen

- [ ] **Notification controls (play/pause/next/previous).** Play a track, pull down the notification shade. Expected: a media notification with the track title and artist; play/pause, next and previous each act on the queue.
- [ ] **Lock-screen controls.** Lock the device during playback. Expected: the lock screen shows the same controls and they work.

## Queue behaviour

- [ ] **Sleep timer.** Set "Sleep 15 min" (or "End of track") and let it run. Expected: playback fades and pauses when the timer ends; "Sleep off" cancels it.
- [ ] **Shuffle and repeat.** Queue five tracks. Turn shuffle on, then off. Expected: the order changes with shuffle on and the original order returns with shuffle off, with the current track unchanged. Cycle repeat through off, all and one. Expected: "all" wraps from the last track to the first, "one" repeats the current track.
- [ ] **Endless radio.** Queue one track with "Endless radio" on and repeat off, then play to the end. Expected: related tracks are appended and playback continues.

## Browse parsers (live)

- [ ] **Home.** Home shows YouTube Music shelves and at least one tile of each kind (song, album, artist, playlist) opens.
- [ ] **Detail pages.** An Album, an Artist and a Playlist page open from search and play.
- [ ] **Search suggestions.** Suggestions appear while typing.
- [ ] **Offline.** Airplane mode shows the offline state and the cached Home still shows.

## UI shell

Run on a debug build, ideally on one device with Android 13 or newer and one on Android 8 to 12. Source: the UI shell plan, Task 24 and the controller notes of Tasks 15 to 23.

- [ ] **TalkBack walkthrough: mini player, Now Playing, queue.** With TalkBack on, move through the mini player (title, play/pause, next, open), Now Playing (back, like, seek bar, play/pause, repeat, shuffle, sleep timer, queue) and the queue (rows, current row, move, remove). Expected: every control has a spoken name and role, nothing is read twice in a row, the playing state and the seek position are announced, and the seek bar can be changed with the volume keys or by swiping up and down.
- [ ] **TalkBack: refresh without a pull gesture.** On Home, with TalkBack on, find a way to refresh without pulling down (the custom action on the list, and the focusable refresh item in the header). Expected: it is reachable and refreshes. Repeat on any other list that supports pull to refresh.
- [ ] **Font scale 2.0 and display size large.** In system settings set the largest font size and the largest display size, then open every screen (Home, Search, Library, Album, Artist, Playlist, a local playlist, Now Playing in both looks, Queue, Settings, onboarding). Expected: nothing is cut off or overlapped, every button is reachable by scrolling, the bottom bar shows all labels or scrolls, and the Library tabs can all be reached.
- [ ] **Rotate during playback.** Play a track, rotate to landscape and back on Home, Now Playing, Queue and Library. Expected: playback does not restart, the screen keeps its place and the mini player stays.
- [ ] **First-run onboarding and the notification prompt (Android 13 and newer).** Clear app data, open the app. Expected: the three onboarding pages appear once, "Allow" shows the system notification prompt, "Skip" and "Back" work, and the app does not show onboarding again afterwards. After a permanent denial, check what "Allow" does (known issue: it gives no feedback, see [known-issues.md](known-issues.md)).
- [ ] **Library with 1 500 songs.** Like or add 1 500 songs (or restore a test database). Expected: the Songs tab scrolls smoothly, sort and filter respond quickly, play from song 900 starts that song and a message says "Queued 500 of N songs, starting from the one you tapped"; Shuffle on the whole list says "Queued a random 500 of N songs".
- [ ] **Offline Home and the outdated banner.** Open Home online so it is cached, switch to airplane mode, reopen: the cached shelves show. Set the device clock forward more than 7 days and reopen offline: the "may be outdated" banner shows.
- [ ] **Airplane-mode search.** In airplane mode, search. Expected: the offline state with a retry, no crash, history still listed.
- [ ] **Settings take effect without restarting.** Change the history threshold, endless radio, skip silence, loudness and the sleep defaults and use them straight away (for example, with endless radio off, the queue ends instead of growing). Expected: each change applies at once and is still set after a force-stop and relaunch.
- [ ] **Now Playing look toggle.** In Settings switch the Now Playing look between the two choices ("Material" and "Rounded"). Expected: Now Playing changes accordingly and opens directly in the chosen look at the next launch, without showing the other one first.
- [ ] **Glass panel screenshot review.** Take screenshots of the Now Playing "Rounded" look in light and in dark theme, on Android 12 or newer (blur available) and on Android 11 or older (fallback without blur). Expected: text and icons stay readable against every artwork (try a very bright and a very dark cover), the panel edge is visible, and the fallback is a solid or translucent panel without artifacts. Attach the four screenshots to the review.
- [ ] **Edge-to-edge and insets (open question, no policy chosen yet).** On a gesture-navigation phone and on a three-button phone, check the top and bottom of every screen: Home, Search, Library, Album, Artist, Playlist, Now Playing, Queue, Settings, onboarding. Look for: a doubled gap under the status bar (Queue adds `statusBarsPadding()` inside a Scaffold that already pads; Now Playing does not), content hidden behind the status bar or navigation bar, the last list row hidden behind the navigation bar when the bottom bar is hidden, and the mini player overlapping the navigation bar on detail screens. Record what you see per screen. The one app-wide inset policy (and whether to call `enableEdgeToEdge`) is a decision for the maintainer after this check; do not change screens one by one before it.
- [ ] **Library search with accented titles.** Add a song whose title has an accented capital (for example "Édith") and filter for "édith" and "ÉDITH". Expected (known limitation): matching is case-insensitive for English letters only, so one of them may not match; see [known-issues.md](known-issues.md).

## Debug APK

The `debug-apk` workflow builds `foss` and `gms` debug APKs and is run by hand (Actions tab, "Run workflow"). The artifact is `aria-debug-<commit sha>`, kept for one day.

While the repository is public, anyone signed in to GitHub can download that artifact, so treat the APK as public (it contains no secrets). Download it straight away, then delete the run: `gh run delete <run id>` or the Actions UI. Install the `foss` APK unless you need the `gms` flavor; install only on your own devices. A debug build is not a release and must not be shared (see [release-gates.md](release-gates.md)).
