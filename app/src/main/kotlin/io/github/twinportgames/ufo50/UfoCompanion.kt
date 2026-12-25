package io.github.twinportgames.ufo50

import android.content.Context
import android.view.MotionEvent
import android.view.View
import io.github.twinportgames.ufo50.engine.GameText
import io.github.twinportgames.ufo50.engine.RunnerSnapshot

/** The look of the single-screen drawer's tab (the only app chrome left; the companion itself is native-style). Colours are our own. */
object UfoStyle {
    fun create(density: Float) = io.github.twinportgames.core.PixelStyle(0xFF281860.toInt(), 0xFFFFFFFF.toInt(), Math.round(density * 1.5f).coerceAtLeast(2), 0xFFFFEC50.toInt())
}

/** What the companion screen may ask of the game activity. */
interface CompanionHost {
    /** True on the roomy companion screen, false in the narrow single-screen drawer. */
    val wide: Boolean
    fun fpsEnabled(): Boolean
    fun dataWinPath(): String
    /** Moves the hub cursor (global selGame) to the game whose iconID is [iconId]; only called while the hub is up. */
    fun moveHubCursor(iconId: Int)
    /** The game's own text for hub game [iconId], or null until it has been read. */
    fun gameText(iconId: Int): GameText?
    /** The game's own words for the WINS tab of hub game [iconId], or null until read. */
    fun winsText(iconId: Int): io.github.twinportgames.ufo50.engine.WinsText?
    /** The folder the game writes its profile saves into. */
    fun savesDir(): java.io.File
}

/**
 * The companion screen (touch-only, ADR 0015): one native 320x240 canvas at a whole-number scale (ADR 0012) with three tabs in the
 * game's own art read at run time: INFO, CONTROLS and SHELF with the hub, and PLAYING, INFO and WINS while a game runs. There is no
 * PAUSE button and no FPS button: the FPS counter is shown as part of the layout when the launcher's FPS option is on. The controller
 * always drives the game.
 */
class UfoCompanion(context: Context, private val host: CompanionHost) {
    private val shelf = ShelfModel()
    private val tabs = TabChoice() // the hub opens on the cartridges (user, 2026-12-22), a game on PLAYING
    private val session = SessionClock()
    private val toy = SpinToy(IdleToyLayout.X, IdleToyLayout.Y)
    private val idle get() = CompanionTabs.screen(hub.library, hub.up) == CompanionScreen.IDLE_TOY
    private val inGame get() = CompanionTabs.inGame(hub.library, card.known)
    private val tab get() = tabs.shown(inGame)
    private var hub = HubProbe.State(false, null, null, 0)
    private val card = CompanionCard() // the game the card shows once the hub is gone (in the game and its menus)
    private var fps = 0
    private var shownGame = 0
    private val orderDebounce = OrderDebounce(3)
    private var mono: IntArray? = null   // the hub's own label per game, kept once read
    private var played: BooleanArray? = null
    private var joyType: Int? = null     // the game's own pad icon set, once read
    private var profile: Int? = null     // global.currFile: which save file is the player's
    private val save = SaveFile()

    private val v = CompanionView(context)
    val view: View get() = v

    init { UfoArtStore.ensure(host.dataWinPath()) { v.post { v.invalidate() } } }

    /** Called about every 200 ms with the latest values the render thread published. */
    fun onSnapshot(s: RunnerSnapshot) {
        fps = card.fps(s.fps)
        hub = HubProbe.parse(s.globals, s.presence, s.icons)
        card.offer(hub)
        if (session.offer(inGame, android.os.SystemClock.elapsedRealtime())) tabs.gameStarted()
        hub.mono?.let { mono = it }
        hub.played?.let { played = it }
        HubProbe.profile(s.globals)?.let { profile = it } // the last one read stays
        // The game's own panel reads the save each time it opens; in a game the card reads it on every reading (a stat, a parse on change).
        if (inGame) refreshSave()
        s.arrays.getOrNull(0)?.takeIf { !it.isNaN() }?.let { joyType = it.toInt() }
        orderDebounce.offer(hub.order?.ids)?.let { ids ->
            // A new sort or filter: the visible set, centred on the hub's own selection in one step (no slide from the old place).
            if (ids != shelf.order.ids) { android.util.Log.i("UfoShelf", "shelf order -> ${ids.take(12)}"); shelf.setOrder(HubOrder(ids), hub.cursor) }
        }
        val c = hub.cursor
        if (hub.up && c != null) { shelf.followCursor(c); shelf.shown(c)?.let { show(it) } }
        if (hub.up) { preloadTexts(); host.winsText(card.iconId(shownGame)) } // the goals' words are asked for before the game starts
        v.invalidate(); v.kick()
    }

    /**
     * The card (INFO, CONTROLS, header) changes to [game] only once the game's text for it has been read: the read takes a frame or
     * more, and drawing the new cartridge with an empty card first made the screen flash on every D-pad step (user, 2026-12-22).
     */
    private fun show(game: Int, tries: Int = 0) {
        if (game == shownGame) { wanted = game; return }
        wanted = game
        if (!hub.up || host.gameText(card.iconId(game)) != null || tries >= 30) { shownGame = game; v.invalidate(); return }
        v.postDelayed({ if (wanted == game) show(game, tries + 1) }, 16)
    }
    private var wanted = 0

    /** Asks for a few more games' text on every reading, so soon no step has to wait at all. Each read is queued for the render thread. */
    private fun preloadTexts() {
        var asked = 0
        while (preloadNext < HubOrder.GAMES && asked < 2) { if (host.gameText(card.iconId(preloadNext)) == null) asked++; preloadNext++ }
    }
    private var preloadNext = 0

    /** global.currFile reads NaN in some rooms: the last profile read stays. */
    private fun refreshSave() { profile?.let { save.refresh(java.io.File(host.savesDir(), UfoSave.fileName(it))) } }

    /**
     * The hub info panel's lines for [game], from the game's own words and the profile's save as it is on disk now, built by [build]
     * (the WINS tab's width or the PLAYING card's). Until the words are read, and whenever a read brings nothing, the last ones built
     * for this game stay (never a blank panel once a game is known).
     */
    private fun winsContent(game: Int, cache: WinsCache, kept: LastGood<WinsContent>, build: (WinsSource) -> WinsContent): WinsContent? {
        val t = host.winsText(card.iconId(game))
        return kept.offer(game, t?.let { cache.get(it, save.values, save.version) { build(WinsSource(it.gameId, save.values, it.game, it.hub, it.giftName)) } })
    }
    private val winsCache = WinsCache(); private val winsKept = LastGood<WinsContent>()
    private val playingCache = WinsCache(); private val playingKept = LastGood<WinsContent>()

    private inner class CompanionView(context: Context) : NativeView(context, NativeFit.COMP_W, NativeFit.COMP_H) {
        private var last = 0L
        private var running = false
        private val frame = Runnable { running = false; step() }

        fun kick() { if (!running && (shelf.moving || toy.spin.active)) { running = true; last = 0; postOnAnimation(frame) } }
        private fun step() {
            val now = System.nanoTime()
            val dt = if (last == 0L) 1 / 60f else ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now
            shelf.update(dt); toy.spin.update(dt); invalidate()
            if (shelf.moving || toy.spin.active) { running = true; postOnAnimation(frame) }
        }

        override fun paint(p: Pen, w: Int, h: Int) {
            val a = UfoArtStore.art
            if (a == null) { if (UfoArtStore.settled) UfoScreens.ownCompanionStatus(p, "UFO 50", null); return }
            val shown = fps.takeIf { host.fpsEnabled() }
            val tab = this@UfoCompanion.tab
            UfoScreens.companion(p, a, CompanionModel(tab, shown, hub.up, shelf, shownGame, mono, played, host.gameText(card.iconId(shownGame)), base = card.base, randomPressed = randomPressed, die = die, joyType = joyType, cardKnown = card.known,
                wins = if (tab == Tab.WINS) winsContent(shownGame, winsCache, winsKept) { WinsPage.build(it) } else null,
                playing = if (tab == Tab.PLAYING) PlayingCard.build(host.gameText(card.iconId(shownGame)), winsContent(shownGame, playingCache, playingKept) { PlayingCard.wins(it) }, session.ms) else null,
                inGame = inGame, idle = idle, spin = toy.spin))
        }

        override fun onHit(id: Int) {
            if (id in UfoLayout.ID_TAB until UfoLayout.ID_TAB + TabStrip.SLOTS) {
                tabs.tap(id - UfoLayout.ID_TAB, inGame)
                if (inGame) refreshSave() // the save as it is now, before the tab's first frame
                invalidate(); kick()
            }
            if (id == UfoLayout.ID_RANDOM && tab == Tab.SHELF && hub.up) rollRandom()
        }

        /** RANDOM: another cartridge the filter shows, never the current one, sent to the hub exactly like a shelf tap. */
        private fun rollRandom() {
            val pick = RandomPick.other(shelf.order.ids, shelf.selectedId) ?: return
            if (shelf.selectGame(pick) !is ShelfModel.Result.Select) return
            show(pick); die = die % 6 + 1; randomPressed = true
            host.moveHubCursor(hub.toGameValue(pick))
            postDelayed({ randomPressed = false; invalidate() }, 180)
            invalidate(); kick()
        }
        private var randomPressed = false
        private var die = 3

        /** The shelf's gestures: a swipe flings, a tap selects, an edge tap steps one (never a tap after a swipe, see [ShelfModel]). */
        private var shelfTouch = false

        override fun onCanvasTouch(action: Int, x: Int, y: Int, tMs: Long): Boolean {
            if (idle) { shelfTouch = false; if (!toy.touch(action, x, y, tMs)) return false; invalidate(); kick(); return true }
            if (action == MotionEvent.ACTION_DOWN) {
                // Only a touch that starts on the shelf (not on a tab, not on the header) belongs to it.
                // Outside the hub the shelf stays on the game being played: a tap there would swap INFO to a game that is not running.
                shelfTouch = hub.up && tab == Tab.SHELF && TabStrip.slot(x, y) == null && y in SHELF_TOP until TabStrip.TOP_OF_STRIP && !RandomButton.contains(x, y)
                if (!shelfTouch) return false
                shelf.down(x, tMs)
            } else {
                if (!shelfTouch) return false
                when (action) {
                    MotionEvent.ACTION_MOVE -> shelf.move(x, tMs)
                    MotionEvent.ACTION_UP -> {
                        shelfTouch = false
                        val r = shelf.up(x, tMs)
                        if (r is ShelfModel.Result.Select) {
                            show(r.gameId)
                            if (hub.up) host.moveHubCursor(hub.toGameValue(r.gameId))
                        }
                    }
                    MotionEvent.ACTION_CANCEL -> { shelfTouch = false; shelf.cancel() }
                    else -> return false
                }
            }
            invalidate(); kick()
            return true
        }
    }

    private companion object { const val SHELF_TOP = 26 }
}

/**
 * The profile's save file as last read. The game's own info panel reads the file again each time it opens, so the companion does the
 * same: [refresh] is called on every reading while a game runs and parses only when the file's time or size changed.
 */
class SaveFile {
    var values: Map<String, String> = emptyMap(); private set
    /** Goes up each time [values] changes, so what was built from them can be kept until then. */
    var version = 0; private set
    private var stamp = ""

    private var path = ""

    /**
     * A file that cannot be read as a save right now (the game is writing it) keeps the last good values and is tried again on the next
     * call. Another file (another profile) starts empty.
     */
    fun refresh(file: java.io.File) {
        val now = if (file.isFile) "${file.path}:${file.lastModified()}:${file.length()}" else "${file.path}:none"
        if (now == stamp) return
        if (file.path != path) { path = file.path; values = emptyMap(); version++ }
        if (!file.isFile) { stamp = now; return } // no save yet (a new profile), or it is being replaced: what was read stays
        val read = try { UfoSave.parse(file.readText()) } catch (e: java.io.IOException) { null } ?: return
        stamp = now; values = read; version++
    }
}

/** Keeps the last built WINS page until the game, its words or the save change (the page is drawn on every frame the shelf animates). */
class WinsCache {
    private var key: Any? = null
    private var value: WinsContent? = null
    fun get(text: Any, save: Map<String, String>, version: Int, build: () -> WinsContent): WinsContent {
        val k = Triple(text, System.identityHashCode(save), version)
        if (k != key) { key = k; value = build() }
        return value!!
    }
}
