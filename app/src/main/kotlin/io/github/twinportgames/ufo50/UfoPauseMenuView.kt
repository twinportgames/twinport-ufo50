package io.github.twinportgames.ufo50

import android.content.Context
import io.github.twinportgames.core.MenuModel

/**
 * The in-app pause menu, drawn natively on the main screen's canvas (UfoScreens.pauseMenu): no system font, no Material widgets. It only
 * draws and answers touches; the pad drives [model] through GameActivity, which also keeps every key away from the game while it is open.
 */
class UfoPauseMenuView(context: Context, private val model: MenuModel, private val onChoose: (Int) -> Unit) :
    NativeView(context, NativeFit.MAIN_W, NativeFit.MAIN_H) {
    private var title = ""
    private var entries: List<() -> String> = emptyList()

    fun show(heading: String, items: List<() -> String>) { title = heading; entries = items; model.count = items.size; invalidate() }
    fun refresh() = invalidate()

    override fun paint(p: Pen, w: Int, h: Int) {
        val labels = entries.map { it() }
        val a = UfoArtStore.art
        if (a != null) UfoScreens.pauseMenu(p, a, title, labels, model.selected) else UfoScreens.ownPauseMenu(p, title, labels, model.selected)
    }

    override fun onHit(id: Int) { val i = id - UfoLayout.ID_ITEM; if (i in entries.indices) { model.select(i); invalidate(); onChoose(i) } }
}
