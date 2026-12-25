package io.github.twinportgames.ufo50

import io.github.twinportgames.ufo50.UfoColors.DIM
import io.github.twinportgames.ufo50.UfoColors.K
import io.github.twinportgames.ufo50.UfoColors.LAVENDER
import io.github.twinportgames.ufo50.UfoColors.WHITE
import io.github.twinportgames.ufo50.UfoColors.YELLOW
import io.github.twinportgames.ufo50.engine.GameText
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

/** What the in-game companion shows. Nothing here is more than the game itself shows at that moment (ADR 0012). */
class CompanionModel(
    val tab: Tab = Tab.INFO,
    val fps: Int? = null,               // null: the FPS counter is off (layout without the counter)
    val hubUp: Boolean = false,         // the 50-cartridge hub is on the top screen
    val shelf: ShelfModel? = null,
    val selectedGame: Int = 0,          // 0-based game id shown on the INFO tab
    val mono: IntArray? = null,         // game id to the label the hub itself draws (myMonoIcon - 1)
    val played: BooleanArray? = null,   // game id to the hub's played flag (dustedOff): lit label and no cobweb
    val text: GameText? = null,         // the game's own text for it, once read
    val base: Int = 1,                  // the hub's smallest iconID (game id + base = iconID), for the per-cartridge cobweb
    val randomPressed: Boolean = false, // RANDOM just tapped: yellow label
    val die: Int = 3,                   // the face (1..6) RANDOM's die shows
    val joyType: Int? = null,           // the game's own pad icon set (global.joyType[0]), null when not read
    val cardKnown: Boolean = hubUp,     // the card has a game: the hub's, or the one being played (its menus included) once the hub is gone
    val wins: WinsContent? = null,      // the WINS tab's lines for the selected game, null until read
    val playing: PlayingContent? = null, // the PLAYING card of the game being played
    val inGame: Boolean = !hubUp && cardKnown, // a game is running (its own pause menu included): the strip is PLAYING / INFO / WINS
    val idle: Boolean = false,          // before any game exists (menu, credits, Play Forever): the cartridge toy, no tabs, no card
    val spin: CartridgeSpin? = null,    // the idle toy's cartridge
)

/** Touch target ids of the launcher screens, shared by drawing and the activities. */
object UfoLayout {
    const val ID_ITEM = 10
    const val ID_TAB = 40
    const val ID_SHELF = 50
    const val ID_RANDOM = 60
}

/** Drawing of every UFO 50 screen, from the mockups in work/un1 and work/nm1/mockups (uf_mock.py, un1_mock.py). Pure drawing: state comes in, pixels and touch targets go out. */
object UfoScreens {
    class Menu(val items: List<String>, val selected: Int)

    // ---- pieces of the game's look ----

    fun libraryBg(p: Pen, a: UfoArt, w: Int, h: Int) {
        for (y in 0 until h step 64) for (x in 0 until w step 64) p.bitmap(a.libraryBg, x, y)
    }
    private fun pauseBg(p: Pen, a: UfoArt, w: Int, h: Int) {
        for (y in 0 until h step 216) for (x in 0 until w step 64) p.bitmap(a.pauseBg, x, y)
    }

    fun panel(p: Pen, a: UfoArt, x0: Int, y0: Int, x1: Int, y1: Int) = p.bitmap(a.panel(x1 - x0, y1 - y0), x0, y0)

    fun text(p: Pen, f: UfoFont, x: Int, y: Int, s: String, color: Int? = null): Int {
        var cx = x
        for (c in s) { f.glyph(c, color)?.let { p.bitmap(it, cx, y) }; cx += f.advance }
        return cx
    }
    private fun textCenter(p: Pen, f: UfoFont, cx: Int, y: Int, s: String, color: Int? = null) = text(p, f, cx - f.width(s) / 2, y, s, color)

    /** One segment of the library's info bar with text in the game's plain font (the FPS counter and the title bar use it). */
    fun infoSegment(p: Pen, a: UfoArt, x: Int, y: Int, w: Int, s: String, color: Int? = null) {
        p.bitmap(a.infoSegment(w), x, y); text(p, a.plain, x + HeaderLayout.PAD, y + 5, s, color)
    }

    fun wrap(text: String, maxChars: Int): List<String> {
        val out = ArrayList<String>()
        for (para in text.split('\n')) {
            var line = ""
            for (word in para.split(' ').filter { it.isNotEmpty() }) {
                val t = if (line.isEmpty()) word else "$line $word"
                if (line.isNotEmpty() && t.length > maxChars) { out += line; line = word } else line = t
            }
            out += line
        }
        return out
    }

    // ---- launcher, after import (384x216 main screen) ----

    /** The library stripes, the logo, the file status and the seven actions as profile-select bars with the hand at the chosen one. */
    fun launcher(p: Pen, a: UfoArt, menu: Menu, lines: List<String>?, okLabel: String?, version: String, fileLine: List<String>) {
        libraryBg(p, a, NativeFit.MAIN_W, NativeFit.MAIN_H)
        p.bitmap(a.logo, 12, 20)
        for (l in LauncherLayout.leftColumn(version, fileLine)) text(p, a.normal, l.x, l.y, l.text) // ends before the hand, whichever row is selected
        if (lines != null) { message(p, a, lines, okLabel); return }
        menu.items.forEachIndexed { i, t ->
            val y = LauncherLayout.rowY(i)
            panel(p, a, 172, y, 372, y + 24)
            text(p, a.tall, 186, y + 4, t)
            p.hit(172, y, 372, y + 24, UfoLayout.ID_ITEM + i)
            if (i == menu.selected) p.bitmap(a.hand, 142, y)
        }
    }

    /** Characters per line in the message boxes: the same 10 px margin on the right as on the left (8 px game font, 6 px own font). */
    const val MSG_CHARS = (372 - 10 - 182) / 8
    const val OWN_MSG_CHARS = (372 - 10 - 182) / io.github.twinportgames.core.PixelFont.ADVANCE

    private fun message(p: Pen, a: UfoArt, lines: List<String>, okLabel: String?) {
        panel(p, a, 172, 10, 372, 190)
        TextFit.lines(lines, MSG_CHARS, 14).forEachIndexed { i, l -> text(p, a.normal, 182, 20 + i * 11, l) }
        if (okLabel != null) {
            panel(p, a, 172, 194, 372, 216 - 1)
            text(p, a.tall, 186, 198, okLabel)
            p.bitmap(a.hand, 142, 194)
            p.hit(0, 0, NativeFit.MAIN_W - 1, NativeFit.MAIN_H - 1, UfoLayout.ID_ITEM)
        }
    }

    /** Launcher companion, idle: the logo, the cartridge the player can spin (ADR 0017), the file status in the info bar. */
    fun launcherCompanion(p: Pen, a: UfoArt, spin: CartridgeSpin, status: String?) {
        libraryBg(p, a, NativeFit.LAUNCH_W, NativeFit.LAUNCH_H)
        cartridgeSpinning(p, a, spin)
        if (status != null) infoSegment(p, a, 4, 100, 152, status.take(17))
    }

    /**
     * The cartridge turned [spin].angle about its vertical axis as a solid (user-approved mock, 2026-12-22): front with the label, a plain
     * back, and 6 px side faces with the grip ridges. The face turned to the left light is lit; front and back go one purple darker when
     * turned well away. Columns sampled nearest, only the game's own purples: no blending.
     */
    fun cartridgeSpinning(p: Pen, a: UfoArt, spin: CartridgeSpin, cx: Int = NativeFit.LAUNCH_W / 2, y: Int = 34, scale: Int = 1) {
        val front = a.cartridge(spin.label, lit = true, web = -1)
        val fw = front.width; val fh = front.height
        val src = IntArray(fw * fh); front.getPixels(src, 0, fw, 0, 0, fw, fh)
        fun dot(x: Int, yy: Int, px: Int) = p.rect(cx + x * scale, y + yy * scale, cx + x * scale + scale - 1, y + yy * scale + scale - 1, px)
        for (c in CartridgeDepth.columns(spin.angle, fw)) {
            when (c.kind) {
                CartridgeDepth.Kind.FRONT, CartridgeDepth.Kind.BACK -> {
                    val back = c.kind == CartridgeDepth.Kind.BACK
                    for (yy in 0 until fh) {
                        var px = src[yy * fw + c.u]
                        if (back && c.u in 3..26 && yy in 3..26) px = K // the back shows the body only
                        if (!c.lit) px = darker(px)
                        if (px ushr 24 != 0) dot(c.dx, yy, px)
                    }
                }
                else -> for (yy in 0 until fh) dot(c.dx, yy, sidePixel(c.u, yy, c.lit))
            }
        }
    }

    /** The idle companion (menu, credits, Play Forever): the launcher's cartridge, large on a plank, and the FPS badge when it is on. No tabs. */
    private fun idleToy(p: Pen, a: UfoArt, m: CompanionModel, w: Int, h: Int) {
        libraryBg(p, a, w, h)
        val y = IdleToyLayout.PLANK_Y
        p.rect(0, y, w - 1, y, WHITE); p.rect(0, y + 1, w - 1, y + 5, 0xFF7840C8.toInt()); p.rect(0, y + 6, w - 1, y + 8, K)
        m.spin?.let { cartridgeSpinning(p, a, it, IdleToyLayout.CX, IdleToyLayout.CART_Y, IdleToyLayout.SCALE) }
        if (m.fps != null) { val on = HeaderLayout.xs(true); infoSegment(p, a, on[2], 4, HeaderLayout.widths(true)[2], fpsLabel(m.fps), YELLOW) }
    }

    internal fun screenOf(m: CompanionModel) = if (m.idle) CompanionScreen.IDLE_TOY else CompanionScreen.CARDS
    internal fun tabsShown(m: CompanionModel) = screenOf(m) == CompanionScreen.CARDS

    private const val PURPLE = 0xFF4430BA.toInt(); private const val PURPLE_DARK = 0xFF340058.toInt(); private const val PURPLE_HI = 0xFF7060E4.toInt()
    internal fun darker(px: Int) = when (px) { PURPLE -> PURPLE_DARK; PURPLE_HI -> PURPLE; else -> px }
    /** The side face, [CartridgeDepth.THICK] x 34: black outline, a bevel row on top, grip ridges on the front's grip rows. */
    internal fun sidePixel(t: Int, yy: Int, lit: Boolean): Int = when {
        t == 0 || t == CartridgeDepth.THICK - 1 || yy == 0 || yy >= 33 -> K
        yy == 1 -> if (lit) PURPLE_HI else PURPLE
        yy == 26 || yy == 28 || yy == 30 -> K
        else -> if (lit) PURPLE else PURPLE_DARK
    }

    // ---- companion in the game ----

    /** The header bars of the INFO and SHELF tabs: title, year (when known), and the FPS segment when the counter is on. */
    private fun header(p: Pen, a: UfoArt, title: String, year: String?, fps: Int?) {
        val on = fps != null
        val ws = HeaderLayout.widths(on); val xs = HeaderLayout.xs(on)
        infoSegment(p, a, xs[0], 4, ws[0], title)
        infoSegment(p, a, xs[1], 4, ws[1], year ?: "")
        if (fps != null) infoSegment(p, a, xs[2], 4, ws[2], fpsLabel(fps), YELLOW)
    }

    /** The strip's three tabs; a touch target's id is its slot (which tab that is depends on the strip, see [CompanionTabs]). */
    private fun tabs(p: Pen, a: UfoArt, strip: List<Tab>, sel: Tab) {
        strip.forEachIndexed { i, t ->
            val x0 = TabStrip.x0(i)
            panel(p, a, x0, TabStrip.Y0, x0 + TabStrip.W, TabStrip.Y1 + 1)
            textCenter(p, a.normal, x0 + TabStrip.W / 2, TabStrip.Y0 + 6, t.label, if (t == sel) YELLOW else DIM)
            p.hit(x0, TabStrip.Y0, TabStrip.x1(i), TabStrip.Y1, UfoLayout.ID_TAB + i)
        }
    }

    fun companion(p: Pen, a: UfoArt, m: CompanionModel) {
        val w = NativeFit.COMP_W; val h = NativeFit.COMP_H
        if (!tabsShown(m)) { idleToy(p, a, m, w, h); return }
        when (m.tab) {
            Tab.INFO -> info(p, a, m, w, h)
            Tab.WINS -> wins(p, a, m, w, h)
            Tab.CONTROLS -> controls(p, a, m, w, h)
            Tab.SHELF -> shelf(p, a, m, w, h)
            Tab.PLAYING -> playing(p, a, m, w, h)
        }
        tabs(p, a, CompanionTabs.strip(m.inGame), m.tab)
    }

    private fun played(m: CompanionModel, id: Int) = m.played?.getOrNull(id) ?: false
    private fun art(m: CompanionModel, id: Int) = m.mono?.getOrNull(id) ?: id
    private fun web(m: CompanionModel, id: Int) = if (played(m, id)) -1 else Cobweb.frame(id, m.base)

    private fun number(n: Int) = "%02d".format(n + 1)

    internal fun title(m: CompanionModel, id: Int) = if (!m.cardKnown) "" else number(id) + (m.text?.name?.let { " ${it.uppercase()}" } ?: "")

    /** The FPS badge; 0 means nothing measured yet (see CompanionCard.fps). */
    internal fun fpsLabel(fps: Int) = if (fps > 0) "$fps FPS" else "-- FPS"
    /** The text INFO shows: the card's game, in the hub, in that game and in its menus (null before any game). */
    internal fun infoText(m: CompanionModel) = if (m.cardKnown) m.text else null
    /** The lines CONTROLS shows, the same way. */
    internal fun controlLines(m: CompanionModel) = if (m.cardKnown) m.text?.controls.orEmpty() else emptyList()
    /** The shelf has cartridges to show: a game is known and the hub's filter showed at least one. */
    internal fun shelfShowing(m: CompanionModel) = m.shelf != null && m.cardKnown && !m.shelf.empty
    /** RANDOM writes to the hub, so it is there only while the hub is. */
    internal fun randomShown(m: CompanionModel) = m.hubUp && (m.shelf?.count ?: 0) > 1

    /** The lines WINS shows: the card's game, in that game and in its menus (null before any game, or until read). */
    internal fun winsShown(m: CompanionModel) = if (m.cardKnown) m.wins else null

    private fun heading(p: Pen, a: UfoArt, x: Int, y: Int, icon: Int, label: String) { p.bitmap(a.infoIcons[icon], x, y); text(p, a.normal, x + 22, y + 1, label, YELLOW) }

    /** Text with the game's inline icons: '*' and '@' become sWinIcons frames [star] and [at] when those are not 0 (draw_text_with_sprites). */
    private fun iconText(p: Pen, a: UfoArt, x0: Int, y: Int, s: String, color: Int?, star: Int, at: Int) {
        var x = x0
        for (ch in s) {
            val icon = when { ch == '*' && star != 0 -> star; ch == '@' && at != 0 -> at; else -> 0 }
            if (icon != 0) a.winIcons.getOrNull(icon)?.let { p.bitmap(it, x, y) } else a.normal.glyph(ch, color)?.let { p.bitmap(it, x, y) }
            x += a.normal.advance
        }
    }

    /**
     * PLAYING: the one page of the game being played, laid out by [PlayingLayout] from the approved mock, on the game's pause-menu stars.
     * Nothing to tap (ADR 0015) and nothing the game's own info panel would not show (ADR 0012).
     */
    private fun playing(p: Pen, a: UfoArt, m: CompanionModel, w: Int, h: Int) {
        pauseBg(p, a, w, h)
        val t = infoText(m)
        header(p, a, title(m, m.selectedGame), t?.year?.toString(), m.fps)
        panel(p, a, 4, 26, 316, 218)
        val c = (if (m.cardKnown) m.playing else null) ?: return
        for (op in PlayingLayout.ops(c)) when (op) {
            is PlayingOp.Cart -> p.bitmap(scaled(a.cartridge(art(m, m.selectedGame), lit = true, web = -1, win = op.win), op.scale), op.x, op.y)
            is PlayingOp.Heading -> heading(p, a, op.x, op.y, op.icon, op.label)
            is PlayingOp.Text -> iconText(p, a, op.x, op.y, op.text, op.color, op.star, op.at)
            is PlayingOp.Control -> controlPieces(p, a, m, PlayingLayout.controlPieces(op.line, op.x), op.y)
        }
    }

    private fun info(p: Pen, a: UfoArt, m: CompanionModel, w: Int, h: Int) {
        libraryBg(p, a, w, h)
        val t = infoText(m)
        header(p, a, title(m, m.selectedGame), t?.year?.toString(), m.fps)
        panel(p, a, 4, 26, 316, 218)
        if (m.cardKnown) p.bitmap(a.cartridge(art(m, m.selectedGame), lit = played(m, m.selectedGame), web = web(m, m.selectedGame)), 14, 34)
        var y = 36
        fun heading(icon: Int, label: String, x: Int, yy: Int) { p.bitmap(a.infoIcons[icon], x, yy); text(p, a.normal, x + 22, yy + 1, label, YELLOW) }
        val desc = t?.description; val hist = t?.history
        if (desc != null) {
            heading(0, "DESCRIPTION", 56, y)
            wrap(desc.uppercase(), 30).take(3).forEachIndexed { i, l -> text(p, a.normal, 56, y + 14 + i * 10, l) }
        }
        if (hist != null) {
            heading(6, "HISTORY", 14, 80)
            wrap(hist.uppercase(), 36).take(11).forEachIndexed { i, l -> text(p, a.normal, 14, 94 + i * 10, l) }
        }
    }

    /**
     * WINS: the hub info panel's WINS, GARDEN, TIME SPENT and STATISTICS pages for the selected game, laid out by [WinsLayout] from the
     * approved mock. The cartridge takes the hub's gold or cherry body once the game is won. Touch-only, nothing to press (ADR 0015).
     */
    private fun wins(p: Pen, a: UfoArt, m: CompanionModel, w: Int, h: Int) {
        libraryBg(p, a, w, h)
        val t = infoText(m)
        header(p, a, title(m, m.selectedGame), t?.year?.toString(), m.fps)
        panel(p, a, 4, 26, 316, 218)
        val c = winsShown(m) ?: return // the game's values not read yet: the panel stays empty
        p.bitmap(a.cartridge(art(m, m.selectedGame), lit = played(m, m.selectedGame), web = web(m, m.selectedGame), win = c.win), 14, 34)
        for (op in WinsLayout.ops(c)) when (op) {
            is WinsOp.Heading -> heading(p, a, op.x, op.y, op.icon, op.label)
            is WinsOp.Text -> iconText(p, a, op.x, op.y, op.text, op.color, op.star, op.at)
        }
    }

    private fun controls(p: Pen, a: UfoArt, m: CompanionModel, w: Int, h: Int) {
        pauseBg(p, a, w, h)
        if (m.fps != null) { panel(p, a, 8, 8, 236, 32); textCenter(p, a.normal, 122, 16, "GAME CONTROLS"); infoSegment(p, a, 312 - HeaderLayout.FPS_W, 12, HeaderLayout.FPS_W, fpsLabel(m.fps), YELLOW) }
        else { panel(p, a, 56, 8, 264, 32); textCenter(p, a.normal, 160, 16, "GAME CONTROLS") }
        panel(p, a, 8, 40, 312, 218)
        val lines = controlLines(m)
        if (lines.isEmpty()) return // the game's text not read yet: the panel stays empty
        var y = 50
        for (line in lines) {
            if (line.isNotEmpty()) controlLine(p, a, m, 20, y, line)
            y += 14
        }
    }

    /**
     * One CONTROLS line: the game writes a button as "[n" in its text; n picks the pad icon (ControlText). The icon comes from the
     * companion's fixed set (PadGlyphs), showing the letter of the keycode the game receives.
     */
    private fun controlLine(p: Pen, a: UfoArt, m: CompanionModel, x0: Int, y: Int, line: String) = controlPieces(p, a, m, ControlText.layout(line, x0), y)

    private fun controlPieces(p: Pen, a: UfoArt, m: CompanionModel, pieces: List<ControlText.Piece>, y: Int) {
        val wanted = PadGlyphs.COMPANION_SET
        // A set the data.win lacks: the Generic set with the game's own frame, never another set's frame number.
        val set = if (a.hasJoySet(wanted)) wanted else PadGlyphs.IconSet.GENERIC
        for (piece in pieces) {
            if (piece.icon != null) a.joyIcon(set, PadGlyphs.frame(set, piece.icon))?.let { p.bitmap(it, piece.x, y - 2) }
            else text(p, a.normal, piece.x, y, piece.text.uppercase(), null)
        }
    }

    /** The shelf draws cartridges at this whole-number scale of their own 30x34 pixels (ADR 0012): the largest that leaves room for the name below. */
    private const val SHELF_SCALE = 3

    private fun shelf(p: Pen, a: UfoArt, m: CompanionModel, w: Int, h: Int) {
        libraryBg(p, a, w, h)
        val s = m.shelf
        val showing = shelfShowing(m) // the hub's last shelf, kept while its game runs
        header(p, a, if (showing) title(m, s!!.selectedId) else "", if (showing) m.text?.year?.toString() else null, m.fps)
        val plankY = 146
        p.rect(0, plankY, w - 1, plankY, WHITE); p.rect(0, plankY + 1, w - 1, plankY + 5, 0xFF7840C8.toInt()); p.rect(0, plankY + 6, w - 1, plankY + 8, K)
        if (!showing) return // no hub yet, or a filter that shows nothing: an empty shelf, no cartridges, no title
        s!!
        for (slot in 0 until s.count) {
            val x = ShelfModel.cartX(slot, s.pos)
            if (x < -ShelfModel.CART_W || x > w) continue
            val id = s.order.idAt(slot)
            val lift = if (id == s.selectedId) 10 else 0
            p.bitmap(scaled(a.cartridge(art(m, id), lit = played(m, id), web = web(m, id)), SHELF_SCALE), x, plankY - 34 * SHELF_SCALE - lift)
        }
        p.bitmap(a.arrow, 2, plankY - 70)
        p.bitmap(flipped(a.arrow), 302, plankY - 70)
        // Under the plank: the selected game's name in the tall font, then its number and year.
        m.text?.name?.let { textCenter(p, a.tall, w / 2, plankY + 18, it.uppercase()) }
        textCenter(p, a.normal, w / 2, plankY + 44, "NO. ${number(s.selectedId)}" + (m.text?.year?.let { "  $it" } ?: ""), LAVENDER)
        p.hit(0, plankY - 34 * SHELF_SCALE - 12, w - 1, plankY + 8, UfoLayout.ID_SHELF) // the gestures go through onCanvasTouch
        if (randomShown(m)) randomButton(p, a, m.randomPressed, m.die)
    }

    /** RANDOM: an info-bar segment with a pixel die and the label; pressed, it sits 1 px lower with a yellow label. */
    private fun randomButton(p: Pen, a: UfoArt, pressed: Boolean, face: Int) {
        val x = RandomButton.X; val y = RandomButton.Y + if (pressed) 1 else 0
        p.bitmap(a.infoSegment(RandomButton.W), x, y)
        val dx = x + 8; val dy = y + 4
        p.rect(dx + 1, dy, dx + 7, dy + 8, WHITE); p.rect(dx, dy + 1, dx + 8, dy + 7, WHITE) // a 9x9 die with its corners cut
        for ((px, py) in DIE_PIPS[(face - 1).coerceIn(0, 5)]) p.rect(dx + px, dy + py, dx + px, dy + py, K)
        text(p, a.normal, x + 22, y + 5, "RANDOM", if (pressed) YELLOW else WHITE)
        p.hit(RandomButton.X, RandomButton.Y, RandomButton.X + RandomButton.W - 1, RandomButton.Y + RandomButton.H - 1, UfoLayout.ID_RANDOM)
    }
    private val DIE_PIPS = listOf(
        listOf(4 to 4), listOf(2 to 2, 6 to 6), listOf(2 to 2, 4 to 4, 6 to 6), listOf(2 to 2, 6 to 2, 2 to 6, 6 to 6),
        listOf(2 to 2, 6 to 2, 4 to 4, 2 to 6, 6 to 6), listOf(2 to 2, 6 to 2, 2 to 4, 6 to 4, 2 to 6, 6 to 6),
    )

    private val scaledCache = HashMap<Long, android.graphics.Bitmap>()
    private fun scaled(b: android.graphics.Bitmap, k: Int) = scaledCache.getOrPut(System.identityHashCode(b).toLong() shl 8 or k.toLong()) {
        android.graphics.Bitmap.createScaledBitmap(b, b.width * k, b.height * k, false) // no filtering: nearest pixels
    }

    /** Geometry of the in-app pause menu on the main screen's 384x216 canvas: a centred panel, one row per item. Shared by drawing and tests. */
    object PauseLayout {
        const val X0 = 72; const val X1 = 311; const val TITLE_Y = 34; const val ROW0 = 66; const val ROW_H = 24
        fun rowY(i: Int) = ROW0 + i * ROW_H
        fun panelBottom(n: Int) = rowY(n) + 8
    }

    /**
     * The in-app pause menu in the game's own pause look (ADR 0012, user 2026-12-22 "pixel style first"): the star background, the game's
     * panel, the title in the tall font, items in the default font, the selected row on a grey bar in yellow with an arrow.
     */
    fun pauseMenu(p: Pen, a: UfoArt, title: String, items: List<String>, selected: Int) {
        pauseBg(p, a, NativeFit.MAIN_W, NativeFit.MAIN_H)
        val L = PauseLayout
        panel(p, a, L.X0, 16, L.X1, L.panelBottom(items.size))
        textCenter(p, a.tall, (L.X0 + L.X1) / 2, L.TITLE_Y - 8, title)
        items.forEachIndexed { i, t ->
            val y = L.rowY(i)
            if (i == selected) { p.rect(L.X0 + 8, y - 6, L.X1 - 8, y + 13, 0xFF6E6E6E.toInt()); p.bitmap(flipped(a.arrow), L.X0 + 12, y - 4) }
            textCenter(p, a.normal, (L.X0 + L.X1) / 2, y, t, if (i == selected) YELLOW else null)
            p.hit(L.X0, y - 6, L.X1, y + 13, UfoLayout.ID_ITEM + i)
        }
    }

    /** The same menu before the game's art is read: our own font and panel, same layout. */
    fun ownPauseMenu(p: Pen, title: String, items: List<String>, selected: Int) {
        ownBg(p, NativeFit.MAIN_W, NativeFit.MAIN_H)
        val L = PauseLayout
        ownPanel(p, L.X0, 16, L.X1, L.panelBottom(items.size))
        p.ownCenter((L.X0 + L.X1) / 2, L.TITLE_Y - 4, title, YELLOW, bold = true)
        items.forEachIndexed { i, t ->
            val y = L.rowY(i)
            if (i == selected) p.rect(L.X0 + 8, y - 6, L.X1 - 8, y + 13, WHITE)
            p.ownCenter((L.X0 + L.X1) / 2, y + 1, t, if (i == selected) K else WHITE, bold = true)
            p.hit(L.X0, y - 6, L.X1, y + 13, UfoLayout.ID_ITEM + i)
        }
    }

    private val flips = HashMap<Int, android.graphics.Bitmap>()
    private fun flipped(b: android.graphics.Bitmap) = flips.getOrPut(System.identityHashCode(b)) {
        android.graphics.Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { setScale(-1f, 1f) }, false)
    }

    // ---- before import: Twinport's own pixels only (no game data exists yet) ----

    private fun ownBg(p: Pen, w: Int, h: Int) {
        for (y in 0 until h) { var x = 0; while (x < w) { val on = ((x + y) / 16) % 2 == 1; var x2 = x; while (x2 < w && (((x2 + y) / 16) % 2 == 1) == on) x2++; p.rect(x, y, x2 - 1, y, if (on) UfoColors.PURPLE else UfoColors.NAVY); x = x2 } }
    }

    /** The bar of the pre-import screens: black with a white two-pixel border, notched corners, white inside when [on]. */
    fun ownPanel(p: Pen, x0: Int, y0: Int, x1: Int, y1: Int, fill: Int = K) {
        p.rect(x0 + 2, y0, x1 - 2, y1, K); p.rect(x0, y0 + 2, x1, y1 - 2, K)
        p.rect(x0 + 2, y0 + 1, x1 - 2, y1 - 1, WHITE); p.rect(x0 + 1, y0 + 2, x1 - 1, y1 - 2, WHITE)
        p.rect(x0 + 3, y0 + 3, x1 - 3, y1 - 3, fill)
    }

    private fun ownDisk(p: Pen, x: Int, y: Int) {
        p.rect(x, y, x + 47, y + 51, K); p.rect(x + 2, y + 2, x + 45, y + 49, UfoColors.PINK)
        p.rect(x + 8, y + 2, x + 39, y + 20, WHITE); p.rect(x + 12, y + 32, x + 35, y + 49, UfoColors.NAVY); p.rect(x + 16, y + 36, x + 21, y + 46, WHITE)
        for (i in 0..2) p.rect(x + 12, y + 7 + i * 4, x + 35, y + 7 + i * 4, UfoColors.PURPLE)
    }

    /** First run, damaged install or a plain message, on the main screen: stripes, disk emblem, the import actions, our own words in our own font. */
    fun ownMenu(p: Pen, sub: String, items: List<String>, selected: Int, body: List<String>, bodyYellowLast: Boolean) {
        val w = NativeFit.MAIN_W; val h = NativeFit.MAIN_H
        ownBg(p, w, h)
        ownDisk(p, 40, 28)
        p.ownShadow(24, 92, "UFO 50", YELLOW, bold = true)
        sub.split('\n').forEachIndexed { i, l -> p.ownShadow(24, 106 + 12 * i, l, WHITE) }
        items.forEachIndexed { i, t ->
            val y = 16 + i * 28
            ownPanel(p, 172, y, 372, y + 23, if (i == selected) WHITE else K)
            p.own(186, y + 8, t, if (i == selected) K else WHITE, bold = true)
            p.hit(172, y, 372, y + 23, UfoLayout.ID_ITEM + i)
        }
        if (body.isNotEmpty()) {
            val top = 16 + items.size * 28 + 4
            ownPanel(p, 172, top, 372, 200)
            body.forEachIndexed { i, l -> p.own(182, top + 8 + i * 10, l, if (bodyYellowLast && i == body.lastIndex) YELLOW else WHITE) }
        }
    }

    fun ownMessage(p: Pen, lines: List<String>, okLabel: String?) {
        val w = NativeFit.MAIN_W; val h = NativeFit.MAIN_H
        ownBg(p, w, h)
        ownDisk(p, 40, 28); p.ownShadow(24, 92, "UFO 50", YELLOW, bold = true)
        ownPanel(p, 172, 16, 372, 190)
        TextFit.lines(lines, OWN_MSG_CHARS, 15).forEachIndexed { i, l -> p.own(182, 26 + i * 10, l, WHITE) }
        if (okLabel != null) {
            ownPanel(p, 172, 194, 372, 213, WHITE); p.ownCenter(272, 200, okLabel, K, bold = true)
            p.hit(0, 0, w - 1, h - 1, UfoLayout.ID_ITEM)
        }
    }

    /** The LICENSES page (assets/licenses.txt) in our own pixels: the pre-import look, [LicenseText.ROWS] lines at a time, and a bar with the controls. */
    const val LICENSE_WIDTH = 346
    const val LICENSE_BAR_Y = 198

    fun ownLicenses(p: Pen, lines: List<String>, scroll: Int) {
        ownBg(p, NativeFit.MAIN_W, NativeFit.MAIN_H)
        ownPanel(p, 8, 8, 375, 194)
        p.own(16, 13, "LICENSES", YELLOW, bold = true)
        for (i in 0 until LicenseText.ROWS) lines.getOrNull(scroll + i)?.let { p.own(16, 26 + i * 10, it, WHITE) }
        val more = LicenseText.maxScroll(lines.size)
        if (more > 0) { // a thin scroll bar inside the panel's right edge
            val track = 26..186; val h = ((track.last - track.first) * LicenseText.ROWS / lines.size).coerceAtLeast(6)
            val y = track.first + (track.last - track.first - h) * scroll / more
            p.rect(369, y, 370, y + h, LAVENDER)
        }
        ownPanel(p, 8, LICENSE_BAR_Y, 375, 213, WHITE)
        p.ownCenter(192, 202, "UP DOWN: SCROLL   B: BACK", K)
    }

    /** Before the first import, on the companion: the steps and the files needed (320x240). */
    fun ownCompanionSteps(p: Pen) {
        val w = NativeFit.COMP_W
        ownBg(p, w, NativeFit.COMP_H)
        ownPanel(p, 8, 8, 311, 30); p.own(20, 16, "BEFORE YOU PLAY", YELLOW, bold = true)
        ownPanel(p, 8, 38, 311, 204)
        val steps = listOf("1  BUY UFO 50 ON STEAM", "2  COPY ITS FOLDER, OR A ZIP OF IT,", "   TO DOWNLOAD OR THE SD CARD", "3  TAP IMPORT FOLDER OR IMPORT ZIP", "4  EVERY FILE IS CHECKED AS IT COPIES",
            "", "NEEDED  DATA.WIN  OPTIONS.INI", "        THE AUDIOGROUP FILES", "        TEXTURES  EXT  FONTS", "", "ABOUT 390 MB IN ALL")
        steps.forEachIndexed { i, t -> p.own(20, 50 + i * 13, t, if (i < 5) WHITE else LAVENDER) }
        ownPanel(p, 8, 212, 311, 232, WHITE); p.ownCenter(160, 219, "NO GAME DATA IS INCLUDED IN THIS APP", K)
    }

    /** The companion while the game's art is unavailable but the install is fine: a status card in our own pixels. */
    fun ownCompanionStatus(p: Pen, line: String?, footer: String?) {
        ownBg(p, NativeFit.COMP_W, NativeFit.COMP_H)
        ownDisk(p, 136, 80); p.ownCenter(160, 144, "UFO 50", YELLOW, bold = true)
        line?.let { p.ownCenter(160, 160, it, WHITE) }
        footer?.let { ownPanel(p, 8, 212, 311, 232); p.ownCenter(160, 219, it, WHITE) }
    }
}
