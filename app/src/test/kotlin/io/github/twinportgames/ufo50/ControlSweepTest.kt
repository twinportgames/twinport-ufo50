package io.github.twinportgames.ufo50

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Sweep of the CONTROLS panel for every game, with the app's own line reading and layout (ControlText, PadGlyphs). It runs only when
 * UFO50_SWEEP_IN names a folder made from the user's own install, outside this repo, holding games.json ([{n, name, lines}]). It
 * writes to UFO50_SWEEP_OUT: ops.json, the draw list of every page (text runs and icon frames with their positions, as
 * UfoScreens.controls places them) for a tool outside the repo to paint with the game's pixels, and report.txt.
 */
class ControlSweepTest {
    private val retroid = io.github.twinportgames.buttons.LayoutDetector.buttonLayout(
        io.github.twinportgames.buttons.LayoutSetting.AUTO, io.github.twinportgames.buttons.PadInfo(0x2022, 0x3001, "Retroid Pocket Controller"))

    @Test fun everyGamesControlsPage() {
        val dir = System.getenv("UFO50_SWEEP_IN"); val outDir = System.getenv("UFO50_SWEEP_OUT")
        assumeTrue(dir != null && outDir != null)
        val out = File(outDir!!).apply { mkdirs() }
        val set = PadGlyphs.setFor(retroid, 0)
        val games = JSONArray(File(dir, "games.json").readText())
        val report = StringBuilder(); var bad = 0; val pages = JSONArray()
        for (g in 0 until games.length()) {
            val game = games.getJSONObject(g); val n = game.getInt("n")
            val lines = game.getJSONArray("lines").let { a -> (0 until a.length()).map { a.getString(it) } }
            val ops = JSONArray()
            var y = 50 // as UfoScreens.controls: lines from x 20, y 50, 14 apart, inside the panel 8..312 x 40..218
            for (line in lines) {
                for (p in ControlText.layout(line, 20)) {
                    if (p.icon != null) ops.put(JSONObject().put("x", p.x).put("y", y - 2).put("icon", PadGlyphs.frame(set, retroid, p.icon)))
                    else {
                        ops.put(JSONObject().put("x", p.x).put("y", y).put("text", p.text.uppercase()))
                        if (p.text.any { it in "[]{}" }) { bad++; report.append("RAW n=$n '$line'\n") }
                    }
                }
                val right = 20 + ControlText.width(line)
                if (right > 304) report.append("WIDE n=$n right=$right '$line'\n")
                y += 14
            }
            if (y - 14 > 204) report.append("TALL n=$n lines=${lines.size}\n")
            pages.put(JSONObject().put("n", n).put("name", game.getString("name")).put("set", set.name).put("ops", ops))
        }
        File(out, "ops.json").writeText(pages.toString())
        File(out, "report.txt").writeText("games=${games.length()} raw=$bad\n$report")
        assertTrue(report.toString(), bad == 0)
    }
}
