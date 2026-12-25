package io.github.twinportgames.ufo50

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The companion tabs. The strip always holds three: INFO, CONTROLS and SHELF with the hub (user, 2026-12-20), and PLAYING, INFO and
 * WINS while a game runs (user-approved mock, 2026-12-24: PLAYING takes SHELF's slot; SHELF returns with the hub).
 */
enum class Tab(val label: String) { INFO("INFO"), CONTROLS("CONTROLS"), SHELF("SHELF"), PLAYING("PLAYING"), WINS("WINS") }

/**
 * The companion's tab strip on its 320x240 canvas, shared by drawing and touch tests: three 101x18 buttons along the bottom edge.
 * Every other screen element lives above [TOP_OF_STRIP].
 */
object TabStrip {
    const val Y0 = 222; const val Y1 = 239; const val W = 101; const val STEP = 104; const val X0 = 4
    const val TOP_OF_STRIP = Y0 - 2
    const val SLOTS = 3

    fun x0(i: Int) = X0 + i * STEP
    fun x1(i: Int) = x0(i) + W - 1

    /** The slot (0..2) under a canvas point, or null for the gaps and everything above the strip. Which tab a slot holds: [CompanionTabs]. */
    fun slot(x: Int, y: Int): Int? {
        if (y < Y0 || y > Y1) return null
        return (0 until SLOTS).firstOrNull { x in x0(it)..x1(it) }
    }
}

/**
 * Which tabs the strip holds. A game is running once the hub's object (oLibrary) is gone and the card knows its game; the game's own
 * pause menu counts as the game. The game's title and profile screens run inside oLibrary with the icons gone: they are not a game.
 */
object CompanionTabs {
    private val HUB = listOf(Tab.INFO, Tab.CONTROLS, Tab.SHELF)
    private val GAME = listOf(Tab.PLAYING, Tab.INFO, Tab.WINS)
    fun strip(inGame: Boolean): List<Tab> = if (inGame) GAME else HUB
    fun inGame(library: Boolean, cardKnown: Boolean) = !library && cardKnown
    /**
     * Before any game exists the game's boot (main menu, opening credits, Play Forever) runs inside the hub object with the 50 cartridges
     * not yet made: the library is there and the hub is not up. Those screens show the launcher's cartridge toy and no tab strip.
     */
    fun screen(library: Boolean, hubUp: Boolean) = if (library && !hubUp) CompanionScreen.IDLE_TOY else CompanionScreen.CARDS
}

/** What the companion screen is: the idle cartridge toy, or the tabbed cards (hub shelf, game). */
enum class CompanionScreen { IDLE_TOY, CARDS }

/** The tab chosen on each strip. The hub opens on the cartridges (user, 2026-12-22); every game opens on PLAYING. */
class TabChoice {
    private var hub = Tab.SHELF
    private var game = Tab.PLAYING
    fun shown(inGame: Boolean) = if (inGame) game else hub
    fun tap(slot: Int, inGame: Boolean) {
        val t = CompanionTabs.strip(inGame).getOrNull(slot) ?: return
        if (inGame) game = t else hub = t
    }
    fun gameStarted() { game = Tab.PLAYING }
}

/**
 * SESSION on the PLAYING card: our own clock for the game being played, host-side only. It starts at zero when the hub closes into a
 * game and adds the time between readings while the game runs. A paused runner publishes no readings, so a long gap adds [CAP_MS]
 * at most and paused time is not counted. Back in the hub the value stays until the next game starts.
 */
class SessionClock {
    var ms = 0L; private set
    private var running = false
    private var last = 0L

    /** One reading at [nowMs] (a monotonic clock). True when this reading starts a new session. */
    fun offer(inGame: Boolean, nowMs: Long): Boolean {
        if (!inGame) { running = false; return false }
        if (!running) { running = true; ms = 0; last = nowMs; return true }
        ms += (nowMs - last).coerceIn(0, CAP_MS); last = nowMs
        return false
    }

    companion object {
        /** Readings come about every 200 ms; anything longer than this is a pause. */
        const val CAP_MS = 1000L
        /** h:mm:ss, hours unpadded, as the game writes its own play time. */
        fun format(ms: Long): String { val s = ms / 1000; return "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) }
    }
}

/** Keeps the last value read for a key, so a reading that brings nothing (the runner paused, a read still queued) never empties the card. */
class LastGood<T : Any> {
    private var key: Any? = null
    private var value: T? = null
    fun offer(key: Any, fresh: T?): T? {
        if (key != this.key) { this.key = key; value = null }
        if (fresh != null) value = fresh
        return value
    }
}

/**
 * Fits status text into a message box (user bug 2026-12-22: file-check lines ran past the box on the top screen). Each line is word-wrapped
 * at [maxChars]; a word longer than that (a path, a file name) breaks after its last '/', '_', '.' or '-' that fits, else hard.
 * More than [maxLines] lines: the last kept one ends in "...".
 */
object TextFit {
    fun lines(text: List<String>, maxChars: Int, maxLines: Int): List<String> {
        val out = ArrayList<String>()
        for (para in text) out += wrap(para, maxChars)
        if (out.size <= maxLines) return out
        val kept = out.take(maxLines).toMutableList()
        val last = kept.last()
        kept[kept.lastIndex] = (if (last.length > maxChars - 3) last.take(maxChars - 3) else last) + "..."
        return kept
    }

    fun wrap(para: String, maxChars: Int): List<String> {
        val out = ArrayList<String>(); var line = ""
        fun flush() { out += line; line = "" }
        for (w0 in para.split(' ').filter { it.isNotEmpty() }) {
            var w = w0
            val t = if (line.isEmpty()) w else "$line $w"
            if (t.length <= maxChars) { line = t; continue }
            if (line.isNotEmpty() && w.length <= maxChars) { flush(); line = w; continue }
            // A word too long for any line: fill the current line, then break it at a separator where possible.
            if (line.isNotEmpty()) {
                val room = maxChars - line.length - 1
                val cut = breakAt(w, room)
                if (cut > 0) { line = "$line ${w.take(cut)}"; w = w.drop(cut) }
                flush()
            }
            while (w.length > maxChars) { val cut = breakAt(w, maxChars).takeIf { it > 0 } ?: maxChars; out += w.take(cut); w = w.drop(cut) }
            line = w
        }
        if (line.isNotEmpty() || out.isEmpty()) flush()
        return out
    }

    /** The length of the longest prefix of [w] no longer than [room] that ends just after a separator; 0 if none. */
    private fun breakAt(w: String, room: Int): Int {
        if (room <= 0) return 0
        for (i in minOf(room, w.length) downTo 1) if (w[i - 1] in "/_.-") return i
        return 0
    }
}

/** The shelf's RANDOM button on the 320x240 companion canvas: right of the name, above the tabs (user-approved mock, 2026-12-22). */
object RandomButton {
    const val X = 238; const val Y = 180; const val W = 78; const val H = 17
    fun contains(x: Int, y: Int) = x in X until X + W && y in Y until Y + H
}

/** RANDOM (user-approved mock, 2026-12-22): another of [ids], never [current]; null when there is no other. */
object RandomPick {
    fun other(ids: List<Int>, current: Int, rnd: Random = Random.Default): Int? {
        val pool = ids.filter { it != current }
        return if (pool.isEmpty()) null else pool[rnd.nextInt(pool.size)]
    }
}

/**
 * The launcher cartridge as a solid (user-approved mock, 2026-12-22): a 30 px wide box, [THICK] px deep, turned [angle] about its vertical
 * axis and seen straight on. [faces] gives the visible faces as screen columns relative to the centre, back to front order not needed
 * (visible faces never overlap). Light comes from the left: a side facing left is lit; front and back darken when turned well away.
 */
object CartridgeDepth {
    const val HALF_W = 15f
    const val THICK = 6
    enum class Kind { FRONT, BACK, LEFT, RIGHT }
    class Face(val kind: Kind, val x0: Int, val x1: Int, val lit: Boolean) // columns x0 until x1

    fun faces(angle: Float): List<Face> {
        val c = cos(angle); val s = sin(angle); val hd = THICK / 2f
        fun x(u: Float, d: Float) = u * c + d * s
        val out = ArrayList<Face>(2)
        fun add(k: Kind, a: Float, b: Float, lit: Boolean) {
            val x0 = Math.round(minOf(a, b)); val x1 = Math.round(maxOf(a, b))
            if (x1 > x0) out += Face(k, x0, x1, lit)
        }
        if (c > 0) add(Kind.FRONT, x(-HALF_W, hd), x(HALF_W, hd), s <= 0.75f)
        if (c < 0) add(Kind.BACK, x(HALF_W, -hd), x(-HALF_W, -hd), s >= -0.75f)
        if (s > 0) add(Kind.LEFT, x(-HALF_W, -hd), x(-HALF_W, hd), c > 0)
        if (s < 0) add(Kind.RIGHT, x(HALF_W, hd), x(HALF_W, -hd), c < 0)
        return out
    }

    /** One drawn column of the turned cartridge: [dx] pixels from its centre line; [u] is the source column of the front (mirrored on the back) or the side face's column. */
    class Column(val dx: Int, val kind: Kind, val lit: Boolean, val u: Int)

    /** Every column of the cartridge turned [angle], a front or back face [fw] columns wide sampled nearest. */
    fun columns(angle: Float, fw: Int): List<Column> = faces(angle).flatMap { f ->
        val w = f.x1 - f.x0
        (0 until w).map { i ->
            when (f.kind) {
                Kind.FRONT -> Column(f.x0 + i, f.kind, f.lit, (((i + 0.5f) * fw) / w).toInt().coerceIn(0, fw - 1))
                Kind.BACK -> Column(f.x0 + i, f.kind, f.lit, fw - 1 - (((i + 0.5f) * fw) / w).toInt().coerceIn(0, fw - 1))
                else -> Column(f.x0 + i, f.kind, f.lit, ((i + 0.5f) * THICK / w).toInt())
            }
        }
    }
}

/** Where the idle toy stands on the companion canvas (mock um1 option A: the launcher's cartridge at 4x on a plank). */
object IdleToyLayout {
    const val SCALE = 4
    const val CART_H = 34
    const val CX = NativeFit.COMP_W / 2
    const val PLANK_Y = 196
    const val CART_Y = PLANK_Y - CART_H * SCALE
    /** Touches that start here belong to the toy (the cartridge and a margin for the side faces and a flick). */
    val X = 60..260
    val Y = 30..PLANK_Y
}

/** Which of the hub's six cobwebs (sIconCobwebFull) an unplayed cartridge wears: oIcon's Draw uses frame `iconID mod 6`. */
object Cobweb {
    const val FRAMES = 6
    /** Frame for game [gameId] (0-based) when the hub's iconIDs start at [base]. */
    fun frame(gameId: Int, base: Int): Int = Math.floorMod(gameId + base, FRAMES)
}

/** Where the header bars sit with the FPS counter off and on (ADR 0012: two layouts). Widths in canvas pixels, left to right. */
object HeaderLayout {
    /** Title, year, then the FPS segment when [fps] is on. */
    fun widths(fps: Boolean): List<Int> = if (fps) listOf(312 - 68 - FPS_W, 68, FPS_W) else listOf(236, 76)
    /** Text in a segment starts [PAD] pixels in; the FPS segment leaves the same [PAD] after "60 FPS" (8-pixel glyphs). */
    const val PAD = 10
    const val FPS_W = PAD + 6 * 8 + PAD
    fun xs(fps: Boolean): List<Int> { var x = 4; return widths(fps).map { w -> x.also { x += w } } }
}

/**
 * The hub's order of the 50 games under the sort mode the game's own selection menu is using: slot i holds game id [ids][i]
 * (0-based game ids, one per cartridge). The shelf maps by game id, never by slot, so it stays right when the player changes
 * the sort on the top screen.
 */
class HubOrder(val ids: List<Int>) {
    init { require(ids.toSet().size == ids.size) { "a game appears twice" } }
    private val slotOf: Map<Int, Int> = ids.withIndex().associate { (slot, id) -> id to slot }
    val size get() = ids.size
    fun idAt(slot: Int): Int = ids[slot]
    /** The hub cursor slot that holds [gameId], or -1 when this order does not contain it. */
    fun cursorFor(gameId: Int): Int = slotOf[gameId] ?: -1

    companion object {
        const val GAMES = 50
        /** The game's number order, used until the sort can be read from the game (flagged for veto). */
        val DEFAULT = HubOrder((0 until GAMES).toList())
    }
}

/**
 * The shelf's touch handling and motion. The shelf shows one row of cartridges, [PITCH] canvas pixels apart, centred on [pos] (in
 * cartridges, fractional while moving). A swipe flings it with momentum and a gentle snap; a tap selects the cartridge under the
 * finger; a tap on either edge strip steps one. A swipe never counts as a tap: once the finger has moved more than [SLOP] canvas pixels
 * from where it went down the tap is cancelled for good, even if it comes back or ends over another cartridge.
 */
class ShelfModel(order: HubOrder = HubOrder.DEFAULT) {
    var order: HubOrder = order
        private set
    /** Game id of the selected cartridge, or -1 while the shelf is empty (a hub filter that shows nothing). */
    var selectedId: Int = order.ids.firstOrNull() ?: -1
        private set
    /** Scroll position: the slot at the centre of the shelf, fractional while moving. */
    var pos: Float = 0f
        private set
    private var velocity = 0f // slots per second
    private var snapTo: Int? = null
    private var pending: Int? = null // a choice made here that the hub has not reported back yet
    private var pendingReads = 0
    private var stale = -1 // what was selected before that choice: the value a late reading still shows
    private enum class Touch { NONE, DOWN, DRAG }
    private var touch = Touch.NONE
    private var downX = 0; private var downPos = 0f
    private var lastX = 0; private var lastT = 0L
    private var vSmooth = 0f

    val selectedSlot get() = order.cursorFor(selectedId)
    val count get() = order.size

    /** What a finished touch asks of the game: move the hub cursor to [gameId]'s slot under the current sort. */
    sealed class Result { object None : Result(); class Select(val gameId: Int) : Result() }

    /**
     * The sort or filter changed on the top screen: show the new order (only the cartridges the hub shows), centred in one step, with no
     * slide, on [prefer] (the hub's own selection) when it is in the order, else on the game already selected, else on the first.
     */
    fun setOrder(o: HubOrder, prefer: Int? = null) {
        order = o; velocity = 0f; snapTo = null
        selectedId = when {
            prefer != null && o.cursorFor(prefer) >= 0 -> prefer
            o.cursorFor(selectedId) >= 0 -> selectedId
            else -> o.ids.firstOrNull() ?: -1
        }
        pos = o.cursorFor(selectedId).coerceAtLeast(0).toFloat()
    }

    val empty get() = order.size == 0

    /**
     * The game the companion's header, name and INFO show: the hub's [cursor] when the shelf shows it, else the shelf's own selection
     * (a filter can hide the game the hub's cursor still points at), or null on an empty shelf.
     */
    fun shown(cursor: Int?): Int? = if (cursor != null && order.cursorFor(cursor) >= 0) cursor else selectedId.takeIf { it >= 0 }

    /**
     * The game's own cursor moved (controller on the top screen): follow it. After a choice made here (a tap, RANDOM) the hub's cursor
     * is read a moment late: until it reports that choice, readings that still name the cartridge chosen before (at most [PENDING_READS]
     * of them) are ignored, so the shelf does not start back towards the old cartridge and then turn round (the RANDOM roll's jitter, user 2026-12-22).
     */
    fun followCursor(gameId: Int) {
        val p = pending
        if (p != null) {
            if (gameId == stale && gameId != p && --pendingReads > 0) return
            pending = null
        }
        if (order.cursorFor(gameId) < 0 || gameId == selectedId) return
        selectedId = gameId
        if (touch == Touch.NONE) { snapTo = selectedSlot; velocity = 0f }
    }

    fun down(x: Int, tMs: Long) {
        touch = Touch.DOWN; downX = x; downPos = pos; lastX = x; lastT = tMs; vSmooth = 0f; velocity = 0f; snapTo = null
    }

    fun move(x: Int, tMs: Long) {
        if (touch == Touch.NONE) return
        if (touch == Touch.DOWN && abs(x - downX) > SLOP) touch = Touch.DRAG
        if (touch == Touch.DRAG) {
            pos = (downPos - (x - downX) / PITCH.toFloat()).coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())
            val dt = (tMs - lastT).coerceAtLeast(1L)
            val v = -(x - lastX) / PITCH.toFloat() / (dt / 1000f)
            vSmooth = if (vSmooth == 0f) v else vSmooth * 0.6f + v * 0.4f
        }
        lastX = x; lastT = tMs
    }

    fun up(x: Int, tMs: Long): Result {
        val was = touch; touch = Touch.NONE
        return when (was) {
            Touch.NONE -> Result.None
            Touch.DRAG -> {
                // A finger that rested before lifting does not fling.
                val v = if (tMs - lastT > 80) 0f else vSmooth
                if (abs(v) >= FLING_MIN) velocity = v else snapTo = pos.roundToInt().coerceIn(0, (count - 1).coerceAtLeast(0))
                Result.None
            }
            Touch.DOWN -> tap(downX)
        }
    }

    fun cancel() { if (touch != Touch.NONE) { touch = Touch.NONE; snapTo = pos.roundToInt().coerceIn(0, (count - 1).coerceAtLeast(0)) } }

    /** A tap at canvas x: an edge strip steps one cartridge, anything else selects the cartridge there (null result in a gap). */
    private fun tap(x: Int): Result {
        if (empty) return Result.None
        if (x < EDGE) return step(-1)
        if (x >= WIDTH - EDGE) return step(1)
        val slot = slotAt(x, pos, count) ?: return Result.None
        return select(slot)
    }

    /** Select [gameId] as a tap on it would (slide to it); None when the shelf does not show it. */
    fun selectGame(gameId: Int): Result { val slot = order.cursorFor(gameId); return if (slot < 0) Result.None else select(slot) }

    private fun step(d: Int): Result = select((selectedSlot + d).coerceIn(0, count - 1))

    private fun select(slot: Int): Result {
        stale = selectedId
        selectedId = order.idAt(slot); snapTo = slot; velocity = 0f
        pending = selectedId; pendingReads = PENDING_READS
        return Result.Select(selectedId)
    }

    /** Advance the motion by [dtSec]: momentum with friction, then a critically damped snap onto the nearest cartridge. */
    fun update(dtSec: Float) {
        if (touch == Touch.DRAG) return
        if (empty) { velocity = 0f; snapTo = null; return }
        if (velocity != 0f) {
            pos = (pos + velocity * dtSec).coerceIn(0f, (count - 1).toFloat())
            velocity *= exp(-FRICTION * dtSec)
            if (pos <= 0f || pos >= count - 1) velocity = 0f
            if (abs(velocity) < SNAP_BELOW) { velocity = 0f; snapTo = pos.roundToInt().coerceIn(0, count - 1) }
            return
        }
        val target = snapTo ?: return
        val k = 1f - exp(-SNAP_RATE * dtSec)
        pos += (target - pos) * k
        if (abs(target - pos) < 0.01f) { pos = target.toFloat(); snapTo = null }
    }

    val moving get() = touch == Touch.DRAG || velocity != 0f || snapTo != null

    companion object {
        const val WIDTH = 320
        const val PITCH = 96
        const val SLOP = 8
        const val EDGE = 18
        const val FLING_MIN = 1.5f
        const val SNAP_BELOW = 1.2f
        const val FRICTION = 3.2f
        /** Hub cursor readings (one about every 200 ms) that may still be stale after a choice made on the shelf. */
        const val PENDING_READS = 5
        const val SNAP_RATE = 14f
        const val CART_W = 90

        /** The slot whose cartridge covers canvas x when the shelf is at [pos], or null between cartridges and off the ends. */
        fun slotAt(x: Int, pos: Float, count: Int = HubOrder.GAMES): Int? {
            val rel = (x - (WIDTH / 2 - CART_W / 2)) / PITCH.toFloat() + pos
            val slot = floor(rel).toInt()
            val left = WIDTH / 2 - CART_W / 2 + (slot - pos) * PITCH
            if (slot !in 0 until count || x < left || x >= left + CART_W) return null
            return slot
        }

        fun cartX(slot: Int, pos: Float): Int = (WIDTH / 2 - CART_W / 2 + (slot - pos) * PITCH).roundToInt()
    }
}

/**
 * The launcher cartridge's spin about its vertical axis: drag turns it, a flick gives it momentum, friction slows it, and it settles
 * face front. Touch only; it reflects no game state (ADR 0017).
 */
class CartridgeSpin {
    var angle = 0f; private set // radians; 0 is face front
    private var omega = 0f
    private var dragging = false
    private var lastX = 0; private var lastT = 0L; private var vSmooth = 0f

    /** The label the launcher cartridge wears (0-based); a tap rolls another (RANDOM, user-approved 2026-12-22). */
    var label = 0
    private var downX = 0; private var downT = 0L; private var moved = 0

    fun down(x: Int, tMs: Long) { dragging = true; omega = 0f; lastX = x; lastT = tMs; vSmooth = 0f; downX = x; downT = tMs; moved = 0 }
    fun move(x: Int, tMs: Long) {
        if (!dragging) return
        val dx = x - lastX; angle += dx * RAD_PER_PX; moved = maxOf(moved, abs(x - downX))
        val dt = (tMs - lastT).coerceAtLeast(1L) / 1000f
        val v = dx * RAD_PER_PX / dt
        vSmooth = if (vSmooth == 0f) v else vSmooth * 0.6f + v * 0.4f
        lastX = x; lastT = tMs
    }
    /** Returns true for a tap (no drag, short): the caller rolls a new label. */
    fun up(tMs: Long, rnd: Random = Random.Default): Boolean {
        dragging = false
        if (moved <= TAP_SLOP && tMs - downT <= TAP_MS) {
            omega = 0f
            label = RandomPick.other((0 until HubOrder.GAMES).toList(), label, rnd) ?: label
            return true
        }
        omega = if (tMs - lastT > 80) 0f else vSmooth.coerceIn(-MAX_OMEGA, MAX_OMEGA)
        return false
    }

    fun update(dtSec: Float) {
        if (dragging) return
        if (abs(omega) > REST_OMEGA) { angle += omega * dtSec; omega *= exp(-DRAG * dtSec); return }
        omega = 0f
        // Settle onto the nearest face-front angle.
        val target = (angle / TWO_PI).roundToInt() * TWO_PI
        angle += (target - angle) * (1f - exp(-6f * dtSec))
        if (abs(target - angle) < 0.002f) angle = target
    }

    val active get() = dragging || abs(omega) > REST_OMEGA || abs(angle - (angle / TWO_PI).roundToInt() * TWO_PI) > 0.002f

    companion object {
        const val TWO_PI = (2 * PI).toFloat()
        const val RAD_PER_PX = 0.06f
        const val MAX_OMEGA = 30f
        const val REST_OMEGA = 1.5f
        const val DRAG = 1.6f
        const val TAP_SLOP = 2   // canvas px (160 wide) a tap may wander
        const val TAP_MS = 350L
    }
}

/**
 * What the companion reads of the hub, from the render thread's snapshot: the presence of the hub object, the cursor global `selGame`
 * (a game's `iconID`, see docs/hub-state.md) and the hub's icons (object `oIcon`: iconID, x, y). The order the grid shows, under whatever
 * sort the player picked, is the icons' positions read row by row, so the shelf mirrors it live without a shelf-only sort.
 */
object HubProbe {
    const val HUB_OBJECT = "oLibrary"
    const val ICON_OBJECT = "oIcon"
    const val CURSOR = "selGame"
    /** global.currFile: the profile in use (1-based), which names the save file the WINS tab reads. */
    const val PROFILE = "currFile"
    val GLOBALS = listOf(CURSOR, PROFILE)
    fun profile(globals: DoubleArray): Int? = globals.getOrNull(1)?.takeIf { !it.isNaN() && !it.isInfinite() }?.toInt()?.takeIf { it >= 1 }
    /** global.joyType[0]: the pad icon set the game draws for player 1 (see PadGlyphs.gameSet). */
    val ARRAYS = listOf(io.github.twinportgames.ufo50.engine.ArrayProbe("joyType", 0))
    /** Values per icon in the host's snapshot: iconID, x, y, myMonoIcon, dustedOff, excluded. */
    const val STRIDE = 6
    val OBJECTS = listOf(HUB_OBJECT)

    /**
     * [cursor] and the ids in [order] are game ids 0..49; [base] is what the game adds to them (the smallest iconID it uses, 0 or 1), so
     * a write to the game is `gameId + base`. [order] is null until all 50 icons have been read.
     */
    class State(val up: Boolean, val cursor: Int?, val order: HubOrder?, val base: Int, val mono: IntArray? = null, val played: BooleanArray? = null,
                /** An oLibrary instance exists: the hub, or the title and profile screens that run inside it. False in a game. */
                val library: Boolean = up) {
        val orderKnown get() = up && order != null
        fun toGameValue(gameId: Int) = gameId + base
    }

    /** Icons whose y differs by less than this belong to one row (the selected icon is lifted, others may bob); the grid's rows are further apart. */
    private const val ROW_GAP = 20.0

    /** The grid's order from the icons' (iconID, x, y) triples, or null unless there are exactly 50 distinct ids forming one run of 50. */
    fun orderFromIcons(icons: DoubleArray): Pair<Int, HubOrder>? {
        if (icons.size != HubOrder.GAMES * STRIDE || icons.indices.any { it % STRIDE < 3 && !icons[it].isFinite() }) return null
        val items = (0 until HubOrder.GAMES).map { Triple(icons[it * STRIDE].toInt(), icons[it * STRIDE + 1], icons[it * STRIDE + 2]) }
        val base = items.minOf { it.first }
        if (items.map { it.first }.toSet() != (base until base + HubOrder.GAMES).toSet()) return null
        // Rows by gaps in y (robust to a few pixels of animation), then left to right inside each row.
        val byY = items.sortedBy { it.third }
        val rows = ArrayList<MutableList<Triple<Int, Double, Double>>>()
        for (it in byY) {
            if (rows.isEmpty() || it.third - rows.last().last().third > ROW_GAP) rows.add(mutableListOf(it)) else rows.last().add(it)
        }
        val sorted = rows.flatMap { r -> r.sortedBy { it.second } }
        return base to HubOrder(sorted.map { it.first - base })
    }

    /**
     * The label each game's cartridge uses, 0-based (the hub's 1-based myMonoIcon minus one; label n is frame 2n lit, 2n+1 dark), indexed by game id,
     * and whether the hub shows the game as played (dustedOff: lit label, no cobweb). Null when not readable.
     */
    fun labelsFromIcons(icons: DoubleArray): Pair<IntArray, BooleanArray>? {
        val o = orderFromIcons(icons) ?: return null
        val mono = IntArray(HubOrder.GAMES) { -1 }; val played = BooleanArray(HubOrder.GAMES)
        for (k in 0 until HubOrder.GAMES) {
            val id = icons[k * STRIDE].toInt() - o.first; val m = icons[k * STRIDE + 3].toInt() - 1
            if (id in mono.indices && m in 0 until HubOrder.GAMES) { mono[id] = m; played[id] = icons[k * STRIDE + 4] > 0.5 }
        }
        return if (mono.any { it < 0 }) null else mono to played
    }

    /**
     * The order the hub shows under its current filter: the grid order without the games the filter excludes (oIcon.excluded; the game
     * moves them to the end of the grid and draws empty tiles there). An unreadable flag counts as not excluded. May be empty.
     */
    fun visibleOrder(icons: DoubleArray, full: Pair<Int, HubOrder>): HubOrder {
        val excluded = (0 until HubOrder.GAMES).filter { icons[it * STRIDE + 5] > 0.5 }.map { icons[it * STRIDE].toInt() - full.first }.toSet()
        return HubOrder(full.second.ids.filter { it !in excluded })
    }

    fun parse(globals: DoubleArray, presence: IntArray, icons: DoubleArray = DoubleArray(0)): State {
        val o = orderFromIcons(icons)
        // The game's title and profile screens run inside oLibrary too, with the icons gone: the hub is up only with its 50 icons readable.
        val library = presence.firstOrNull()?.let { it > 0 } ?: false
        val up = library && o != null
        val base = o?.first ?: 0
        val cursor = globals.getOrNull(0)?.takeIf { !it.isNaN() && !it.isInfinite() }?.toInt()?.minus(base)?.takeIf { it in 0 until HubOrder.GAMES }
        val l = if (o != null) labelsFromIcons(icons) else null
        return State(up, cursor, o?.let { visibleOrder(icons, it) }, base, l?.first, l?.second, library)
    }
}

/**
 * Splits a line of the game's text ("HOLD [1: SACRIFICE", "[U/[D/[L/[R: TURN / BRAKE") into text runs and pad icons, the way the
 * game's own scrDrawTextInput reads it with a pad in use.
 */
object ControlText {
    /**
     * [icon] is the frame of the game's pad icon sprites (sJoyIcons*) that the game itself draws for the token: 0-3 the D-pad up, down,
     * left, right, 4-7 the face buttons gp_face1-4, 13 start. [PadGlyphs] turns it into the frame for the pad in use.
     */
    data class Token(val text: String, val icon: Int?)
    /** One drawn piece of a line: [x] is its left edge; an icon when [icon] is set, else [text]. */
    data class Piece(val x: Int, val text: String, val icon: Int?)
    /**
     * A letter takes 8 pixels. An icon in front of its label takes 18 (the companion's spacing since rc1). An icon with something
     * else right behind it ("[U/[D", "[1+[2", "[D[R") takes the width the game gives it (JOY_ICON_WIDTH: 8 for the D-pad and face
     * buttons, 16 for the rest), so a chain is as tight as on the top screen.
     */
    const val ICON_ADVANCE = 18
    const val CHAR_ADVANCE = 8
    private fun gameWidth(frame: Int) = if (frame in 0..7) 8 else 16
    /**
     * The game's own reading of a token (scrDrawTextInput): entry 0-3 of its pad map for a D-pad direction, entry 4 for "1", entry 5
     * for "2", entry 6 for start (S and E). With the game's default pad map entry 4 is gp_face3 and entry 5 is gp_face1, so "[1" is
     * the X of an Xbox pad and "[2" its A. A pad map the player changed in the game is not followed.
     */
    private fun frame(c: Char): Int? = when (c) { 'U' -> 0; 'D' -> 1; 'L' -> 2; 'R' -> 3; 'S', 'E' -> 13; '1' -> PadGlyphs.FACE3; '2' -> PadGlyphs.FACE1; else -> null }
    /**
     * A token is "[" and the one character after it; nothing has to follow (user bug 2026-12-24: "[U/[D/[L/[R:" drew three of its four
     * tokens as letters, because a colon was required). As in the game, a "]" right after it belongs to the token, and "[" with a
     * character that names no pad button draws nothing ("[e]" and "[F]" are keyboard keys). "{U}", "{D}", "{L}" and "{R}" are the
     * same D-pad icons: with a pad in use the game rewrites them to "[U]" and so on (only the first of each in a string, which is all
     * its text has). Any other "{" is plain text ("{0}" is a number placeholder). The companion leaves out a colon that follows a token.
     */
    fun split(line: String): List<Token> {
        val out = ArrayList<Token>(); val run = StringBuilder(); var i = 0
        fun flush() { if (run.isNotEmpty()) { out.add(Token(run.toString(), null)); run.setLength(0) } }
        while (i < line.length) {
            val c = line[i]
            val braced = c == '{' && i + 2 < line.length && line[i + 2] == '}' && line[i + 1] in "UDLR"
            if (braced || (c == '[' && i + 1 < line.length)) {
                val icon = frame(line[i + 1])
                i += 2
                if (i < line.length && line[i] == (if (braced) '}' else ']')) i++
                if (icon != null) {
                    flush(); out.add(Token("", icon))
                    if (i < line.length && line[i] == ':') i++
                }
            } else { run.append(c); i++ }
        }
        flush()
        return out
    }
    /** Where each piece of [line] is drawn when the line starts at [x0]. */
    fun layout(line: String, x0: Int): List<Piece> {
        val tokens = split(line); var x = x0
        return tokens.mapIndexed { i, t ->
            Piece(x, t.text, t.icon).also {
                val next = tokens.getOrNull(i + 1)
                x += when {
                    t.icon == null -> CHAR_ADVANCE * t.text.length
                    next == null || (next.icon == null && next.text.startsWith(' ')) -> ICON_ADVANCE
                    else -> gameWidth(t.icon)
                }
            }
        }
    }
    /** The width of [line] as drawn: up to the end of its last piece. */
    fun width(line: String): Int {
        val last = layout(line, 0).lastOrNull() ?: return 0
        return last.x + if (last.icon != null) ICON_ADVANCE else CHAR_ADVANCE * last.text.length
    }
}

/** Accepts a new shelf order only after it has been read [needed] times in a row, so a hub caught mid-animation never rebuilds the shelf. */
class OrderDebounce(private val needed: Int = 3) {
    private var candidate: List<Int>? = null
    private var seen = 0
    /** Feed each reading; returns the order to adopt when the reading has been stable, else null. */
    fun offer(ids: List<Int>?): List<Int>? {
        if (ids == null) { candidate = null; seen = 0; return null }
        if (ids == candidate) seen++ else { candidate = ids; seen = 1 }
        return if (seen == needed) ids else null
    }
}

/**
 * Which of the game's pad icon sprites the companion draws, and which frame of it (ADR 0014). One fixed set, the Switch icons,
 * with no pad detection (ADR 0022, 2026-12-24 amendment): a face prompt names the letter of the keycode the game receives.
 * The game has four sets with the same frame order: 0-3 D-pad, 4-7 gp_face1-4, 8-11 shoulders and triggers, 12 select, 13 start. Its own choice (global.joyType, an index into JOY_TYPE_SPRITE) only knows
 * Xbox, PlayStation and Generic, and takes any pad it does not recognise for an Xbox pad.
 */
object PadGlyphs {
    /** [sprite] is the SPRT index in the pinned build; [faces] the letters its frames 4-7 show, empty when they are not letters. */
    enum class IconSet(val sprite: Int, val frames: Int, val faces: String) {
        XBOX(6102, 15, "ABXY"), PLAYSTATION(6100, 14, ""), GENERIC(6099, 14, ""), SWITCH(6101, 15, "BAYX")
    }
    const val FACE1 = 4
    const val FACE3 = 6
    /** The letters of the keycodes the app's pad router feeds to gp_face1-4 (GamepadRouter passes BUTTON_A, B, X, Y unchanged). */
    private const val FACE_LETTERS = "ABXY"
    /** The set the companion always draws. */
    val COMPANION_SET = IconSet.SWITCH

    /** The set the game itself draws on the top screen: global.joyType[0] in the order of the game's scrDefineIconStyles. */
    fun gameSet(joyType: Int?): IconSet = when (joyType) { 0 -> IconSet.XBOX; 1 -> IconSet.PLAYSTATION; else -> IconSet.GENERIC }

    /**
     * The frame of [set] to draw where the game draws [gameFrame]. A face button becomes the frame showing the letter of the keycode
     * that reaches that gp_face input (gp_face1 is BUTTON_A, so the Switch set's A is drawn). Everything else keeps its frame.
     */
    fun frame(set: IconSet, gameFrame: Int): Int {
        if (set.faces.isEmpty() || gameFrame !in 4..7) return gameFrame
        val at = set.faces.indexOf(FACE_LETTERS[gameFrame - 4])
        return if (at >= 0) 4 + at else gameFrame
    }
}
