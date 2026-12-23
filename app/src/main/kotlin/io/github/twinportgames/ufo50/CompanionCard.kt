package io.github.twinportgames.ufo50

/**
 * What the companion keeps of the hub once it is gone. While a game runs, and while its pause or settings menu is open, oLibrary and
 * its icons do not exist, so each reading parses as "no hub" with base 0. The card (header, INFO, CONTROLS, shelf) keeps the game the
 * hub showed last, which is the game being played, and its text id keeps the base the hub used (user, 2026-12-24: never a blank tab).
 */
class CompanionCard {
    /** True once the hub has been up: from then on the card always has a game. */
    var known = false; private set
    var base = 0; private set
    private var lastFps = 0

    fun offer(hub: HubProbe.State) { if (hub.up) { known = true; base = hub.base } }

    /** The game's iconID for game id [game], with the base of the last hub reading (a reading without the hub says 0). */
    fun iconId(game: Int) = game + base

    /** The FPS to show: the last measured value. The runner says 0 before its first 500 ms window and for windows without a swapped frame. */
    fun fps(measured: Int): Int { if (measured > 0) lastFps = measured; return lastFps }
}
