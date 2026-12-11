package com.podhaven.app.util

/** In-app release notes, shown once after updating ("What's new"). Newest first. */
object Changelog {
    val notes: Map<String, String> = linkedMapOf(
        "1.8.3" to """
            • Library checks for new episodes every time you open or return to the app (at most every 5 minutes, never when offline). The refresh spinner shows at the top while it runs
        """.trimIndent(),
        "1.8.2" to """
            • Swipes are easier again: drag just over halfway across (quick flicks still do nothing)
            • After a swipe, the row itself shows what happened, with Undo, instead of a message at the bottom
        """.trimIndent(),
        "1.8.1" to """
            • Swipe actions now need a deliberate swipe most of the way across: quick flicks and part-swipes do nothing
            • The row tells you when to let go ("Release to queue"), with a small buzz
            • Update button removed from Library: use the ☰ menu (it shows a dot when an update is ready)
        """.trimIndent(),
        "1.8.0" to """
            • One volume: the slider is now your phone's media volume, in fine 1% steps. The phone's volume buttons move it too, so the same number always sounds the same
            • The mini player and nav pill now float over the page
            • New menu (top right): Settings, Check for updates, Report a bug
            • Night mode removed
        """.trimIndent(),
        "1.7.3" to """
            • New floating pill-style navigation bar at the bottom
        """.trimIndent(),
        "1.7.2" to """
            • Fixed: night mode could turn the screen up to full brightness. It now only ever darkens the app.
        """.trimIndent(),
        "1.7.1" to """
            • Offline never hangs: if the connection is dead (even when the phone says it's connected), Podhaven switches to your downloads within seconds
            • Shows with nothing downloaded are greyed out in Library while offline
            • Streams that lose connection pause with a message instead of spinning
            • Offline, the queue skips to the next downloaded episode
            • Shorter network timeouts everywhere, and faster refresh (4 shows at a time)
        """.trimIndent(),
        "1.7.0" to """
            • Night mode: comes on automatically from 22:00 to 07:00 (change the times in Settings > Night mode)
            • At night Podhaven drops to a set volume, then puts your daytime volume back in the morning
            • A dimmer, warmer look at night, with optional screen dimming while the app is open
            • Night chip in the player to turn it on or off by hand
        """.trimIndent(),
        "1.6.2" to """
            • Show pages open instantly: episodes load 20 at a time as you scroll
            • Play responds straight away: the button shows pause with a spinner while the episode buffers
            • Episodes start sooner and resume at the right spot in more shows
            • Refreshing a big show no longer bogs the app down
            • Lists across the app do far less work in the background
        """.trimIndent(),
        "1.6.1" to """
            • Much faster Discover and artwork loading
            • Smoother app while an episode is playing
            • Slow artwork loads are now recorded in the app log
        """.trimIndent(),
        "1.6.0" to """
            • Chapters: tap the chapter chip in the player to jump around (Podcasting 2.0 and ID3 chapters)
            • Timestamps in show notes are tappable and jump straight to that moment
            • Swipe an episode right to queue it, left to mark it played
            • Per-show settings: skip silence, skip intro and skip outro (Show settings on a show page)
            • Faster refresh: unchanged feeds aren't downloaded again
            • Smaller, cached artwork and automatic storage clean-up
            • Tablets and wide screens get a side rail and a permanent player pane
            • If the app ever crashes, it offers to share the log next time
            • Carbon texture now covers the whole footer
            • Fit to time uses hour and minute wheels
            • Tapping a tab always returns to its main page
            • OPML import/export removed (Discover is quicker)
        """.trimIndent(),
    )
}
