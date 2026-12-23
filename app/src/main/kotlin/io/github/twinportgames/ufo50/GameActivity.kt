package io.github.twinportgames.ufo50

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.hardware.input.InputManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.drawerlayout.widget.DrawerLayout
import io.github.twinportgames.buttons.ButtonLayout
import io.github.twinportgames.buttons.DeviceLayouts
import io.github.twinportgames.buttons.LayoutPreference
import io.github.twinportgames.companionfocus.CompanionHost as CompanionCover
import io.github.twinportgames.core.MenuModel
import io.github.twinportgames.ufo50.data.InstallVerifier
import io.github.twinportgames.ufo50.engine.GamepadRouter
import io.github.twinportgames.ufo50.engine.RunnerHost
import java.io.File

/**
 * Runs UFO 50 through the Butterscotch runner. The controller reaches the game as a real gamepad (gamepad_*, ADR 0014)
 * so the game shows its own controller prompts. The companion screen is a Presentation on a second display (ADR 0003) or a
 * drawer in single-screen mode. Back (the Android button, not a controller button) opens an in-app menu; only "Quit to launcher" leaves.
 */
class GameActivity : Activity(), RunnerHost.Listener {
    private lateinit var paths: AppPaths
    private lateinit var settings: Settings
    private var runner: RunnerHost? = null
    private var router: GamepadRouter? = null
    private var companion: UfoCompanion? = null
    /** The companion window on the second display and the focus guard (twinport-companion-focus). */
    private var cover: CompanionCover? = null
    private lateinit var inputLog: InputLog
    private var started = false
    private var keysLogged = 0
    private val layoutPref by lazy { LayoutPreference(this) }
    private val layouts = DeviceLayouts { layoutPref.setting }
    private var lastPadId = -1
    private var drawer: DrawerLayout? = null
    private var drawerHost: FrameLayout? = null
    private var surfaceHolder: FrameLayout? = null
    private var gameSurface: SurfaceView? = null
    private val handler = Handler(Looper.getMainLooper())

    private val menuModel = MenuModel(4)
    private lateinit var menu: UfoPauseMenuView
    /** Keys pressed while the menu was open: their releases never reach the game, even after the menu closes. */
    private val menuHeld = HashSet<Int>()
    private var menuOpen = false
    private var menuPage = Page.MAIN
    private var lastBackAt = 0L
    private var navHatY = 0
    private val backCallback = OnBackInvokedCallback { handleBack() }

    private enum class Page { MAIN, SETTINGS }

    private val poller = object : Runnable {
        override fun run() {
            runner?.let { r ->
                val snap = r.snapshot
                companion?.onSnapshot(snap)
            }
            handler.postDelayed(this, 200)
        }
    }

    private val host = { wide: Boolean ->
        object : CompanionHost {
            override val wide = wide
            override fun fpsEnabled() = settings.fpsCounter
            override fun dataWinPath() = File(paths.readManifest()?.dir ?: "", "data.win").path
            override fun moveHubCursor(iconId: Int) { runner?.setGlobalReal(HubProbe.CURSOR, iconId.toDouble()) }
            override fun gameText(iconId: Int) = runner?.gameText(iconId)
            override fun winsText(iconId: Int) = runner?.winsText(iconId, WinsPage.GAME_KEYS, WinsPage.HUB_KEYS)
            override fun savesDir() = paths.activeSlotDir
            override fun padLayout() = padInUse()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        paths = AppPaths(this)
        inputLog = InputLog(this)
        settings = Settings(SharedPrefsStore(this))
        val manifest = paths.readManifest()
        val problems = manifest?.let { InstallVerifier.quickCheck(it) } ?: listOf("no game data imported")
        if (manifest == null || problems.isNotEmpty()) {
            Toast.makeText(this, "Game data problem: ${problems.joinToString("; ")}. Import again from the launcher.", Toast.LENGTH_LONG).show()
            finish(); return
        }
        paths.activeSlotDir.mkdirs(); paths.logFile.parentFile?.mkdirs()
        val r = RunnerHost(
            File(manifest.dir, "data.win").path, paths.activeSlotDir.path, paths.logFile.path,
            globalNames = HubProbe.GLOBALS, arrayProbes = HubProbe.ARRAYS, presenceObjects = HubProbe.OBJECTS, iconObject = HubProbe.ICON_OBJECT,
            listener = this,
        )
        runner = r
        router = GamepadRouter(r, inputLog::line)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val surface = SurfaceView(this)
        gameSurface = surface
        surface.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) { r.startRenderLoop(holder.surface) }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) { r.onSurfaceResized(width, height) }
            override fun surfaceDestroyed(holder: SurfaceHolder) { r.stopRenderLoop() }
        })
        val frame = FrameLayout(this)
        frame.setBackgroundColor(0xFF000000.toInt())
        frame.addView(surface, FrameLayout.LayoutParams(-1, -1))
        surfaceHolder = frame

        menu = UfoPauseMenuView(this, menuModel, ::chooseMenu).also { it.visibility = View.GONE }
        frame.addView(menu, FrameLayout.LayoutParams(-1, -1))

        val dl = DrawerLayout(this)
        dl.addView(frame, DrawerLayout.LayoutParams(-1, -1))
        val panel = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        dl.addView(panel, DrawerLayout.LayoutParams((380 * resources.displayMetrics.density).toInt(), -1, Gravity.END))
        drawer = dl; drawerHost = panel
        setContentView(dl)

        window.setDecorFitsSystemWindows(false)
        window.insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        (getSystemService(Context.INPUT_SERVICE) as InputManager).registerInputDeviceListener(router!!.listener, handler)
        cover = CompanionCover(
            this,
            content = { p -> UfoCompanion(p.context, host(true)).also { companion = it }.view },
            onChanged = ::onCompanionChanged,
            log = inputLog::line,
        )
        router!!.refresh()
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback)
    }

    // ---- RunnerHost.Listener (render thread) ----
    override fun onGameExited() { runOnUiThread { finish() } }
    override fun onStartFailed() { runOnUiThread { Toast.makeText(this, "The game could not start. See logs/latest.log in the app folder.", Toast.LENGTH_LONG).show(); finish() } }

    // ---- companion screen ----

    /**
     * The companion window came up on the second display (dual-screen mode: the drawer is locked away) or is not up (single-screen
     * mode: the companion lives in the drawer). Called by the cover whenever that changes, also when the activity stops.
     */
    private fun onCompanionChanged(dual: Boolean) {
        drawerHost?.removeAllViews()
        surfaceHolder?.let { f -> f.findViewWithTag<View>("tab")?.let { f.removeView(it) } }
        if (dual) { drawer?.closeDrawers(); drawer?.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED); return }
        if (!started) return // stopped: nothing is shown anywhere until the next start
        drawer?.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
        val c = UfoCompanion(this, host(false)); companion = c
        drawerHost?.addView(c.view, ViewGroup.LayoutParams(-1, -1))
        addDrawerTab()
    }

    /** A small tab on the game view opens the drawer in single-screen mode. */
    private fun addDrawerTab() {
        val frame = surfaceHolder ?: return
        frame.findViewWithTag<View>("tab")?.let { frame.removeView(it) }
        val tab = io.github.twinportgames.core.PixelButton(this, { "COMPANION" }) { drawer?.openDrawer(Gravity.END) }
        tab.tag = "tab"; tab.textScale = 1; tab.filled = true
        tab.applyStyle(UfoStyle.create(resources.displayMetrics.density))
        frame.addView(tab, FrameLayout.LayoutParams((120 * resources.displayMetrics.density).toInt(), (36 * resources.displayMetrics.density).toInt(), Gravity.TOP or Gravity.END))
        frame.removeView(menu); frame.addView(menu, FrameLayout.LayoutParams(-1, -1)) // keep the menu above the tab
    }

    /** Any focus change releases every held button so none stays stuck in the game (ADR 0015). */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        inputLog.line("game window focus=$hasFocus")
        cover?.onWindowFocusChanged(hasFocus) // sends key-ups for held keys, and checks whether the controller went to the other display
        router?.releaseAll()
        if (hasFocus && !menuOpen) router?.refresh()
    }

    /** No longer the top resumed activity while resumed: another display has the controller. The cover takes it back. */
    override fun onTopResumedActivityChanged(isTop: Boolean) {
        super.onTopResumedActivityChanged(isTop)
        inputLog.line("game top resumed=$isTop")
        cover?.onTopResumedActivityChanged(isTop)
        if (!isTop) router?.releaseAll()
    }

    // ---- input ----

    private fun isPhysicalPad(e: KeyEvent) = e.deviceId >= 0 && e.source and (InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK) != 0

    private fun isPad(d: InputDevice) = !d.isVirtual && d.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD

    /**
     * The layout of the pad in use, for the companion's button icons (ADR 0022): the pad that last sent input, else the first one
     * connected; null without a pad. Resolved per device, so an external Xbox pad and the built-in pad each get their own icons.
     */
    private fun padInUse(): ButtonLayout? {
        val d = InputDevice.getDevice(lastPadId)?.takeIf { isPad(it) }
            ?: InputDevice.getDeviceIds().asSequence().mapNotNull { InputDevice.getDevice(it) }.firstOrNull { isPad(it) }
            ?: return null
        return layouts.layoutFor(d.id, d.vendorId, d.productId, d.name)
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        cover?.trackKey(e)
        if (isPhysicalPad(e)) lastPadId = e.deviceId
        if (keysLogged < 6 && e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) { keysLogged++; inputLog.line("game key ${e.keyCode} device ${e.deviceId} source ${e.source.toString(16)} menu=$menuOpen") }
        if (e.keyCode == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e)
        if (menuOpen) return menuKey(e)
        if (e.action == KeyEvent.ACTION_UP && menuHeld.remove(e.keyCode)) return true
        // ADR 0015: every controller button goes to the game, Select included. Only the Android Back button opens our menu.
        if (router?.handleKeyEvent(e) == true) return true
        return super.dispatchKeyEvent(e)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        cover?.trackMotion(ev)
        if (ev.deviceId >= 0 && ev.source and InputDevice.SOURCE_JOYSTICK != 0 && ev.actionMasked == MotionEvent.ACTION_MOVE) lastPadId = ev.deviceId
        if (ev.source and InputDevice.SOURCE_JOYSTICK != 0 && ev.actionMasked == MotionEvent.ACTION_MOVE) {
            if (menuOpen) {
                val y = ev.getAxisValue(MotionEvent.AXIS_HAT_Y).let { if (it == 0f) ev.getAxisValue(MotionEvent.AXIS_Y) else it }
                val dir = if (y > 0.6f) 1 else if (y < -0.6f) -1 else 0
                if (dir != navHatY) { navHatY = dir; if (dir != 0) moveMenu(dir) }
                return true
            }
            if (router?.handleMotionEvent(ev) == true) return true
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    // ---- in-app menu ----

    private fun showPage(page: Page) {
        menuPage = page
        when (page) {
            Page.MAIN -> menu.show("PAUSED", listOf({ "RESUME" }, { "SETTINGS" }, { "SAVE EXPORT" }, { "QUIT TO LAUNCHER" }))
            Page.SETTINGS -> menu.show("SETTINGS", listOf(
                { "FPS COUNTER: ${if (settings.fpsCounter) "ON" else "OFF"}" },
                { "BACK" },
            ))
        }
        menuModel.reset(); menu.refresh()
    }

    private fun openMenu() {
        if (menuOpen) return
        menuOpen = true
        router?.releaseAll() // nothing stays held in the game while the menu is up
        runner?.paused = true
        drawer?.closeDrawers()
        showPage(Page.MAIN)
        menu.visibility = View.VISIBLE
    }

    private fun closeMenu() {
        if (!menuOpen) return
        menuOpen = false
        menu.visibility = View.GONE
        router?.refresh()
        runner?.paused = false
    }

    private fun moveMenu(delta: Int) { menuModel.move(delta); menu.refresh() }

    private fun chooseMenu(index: Int) {
        when (menuPage) {
            Page.MAIN -> when (index) {
                0 -> closeMenu()
                1 -> showPage(Page.SETTINGS)
                2 -> startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip").putExtra(Intent.EXTRA_TITLE, SaveTransfer.suggestedName()), REQ_EXPORT)
                3 -> finish()
            }
            Page.SETTINGS -> when (index) {
                0 -> { settings.fpsCounter = !settings.fpsCounter; menu.refresh() }
                1 -> showPage(Page.MAIN)
            }
        }
    }

    /** A and Enter choose, B closes (or goes back a page), D-pad moves. */
    private fun menuKey(e: KeyEvent): Boolean {
        if (e.action != KeyEvent.ACTION_DOWN) { menuHeld.remove(e.keyCode); return true }
        menuHeld.add(e.keyCode)
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> moveMenu(-1)
            KeyEvent.KEYCODE_DPAD_DOWN -> moveMenu(1)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> if (e.repeatCount == 0) chooseMenu(menuModel.selected)
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT ->
                if (e.repeatCount == 0) { if (menuPage == Page.SETTINGS) showPage(Page.MAIN) else closeMenu() }
        }
        return true
    }

    /** Back opens the menu, and closes it again. */
    private fun handleBack() {
        val now = SystemClock.uptimeMillis()
        if (now - lastBackAt < 250) return // one press can arrive through both back paths
        lastBackAt = now
        if (menuOpen) { if (menuPage == Page.SETTINGS) showPage(Page.MAIN) else closeMenu() } else openMenu()
    }

    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun onBackPressed() = handleBack()

    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_EXPORT && resultCode == RESULT_OK && data?.data != null) {
            val msg = try { "Exported ${SaveTransfer.export(this, paths, data.data!!)} save files." } catch (e: Exception) { "Export failed: ${e.message}" }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        }
    }

    // ---- lifecycle ----

    override fun onStart() { super.onStart(); started = true; inputLog.line("game start"); cover?.onStart() }

    override fun onPause() {
        super.onPause()
        cover?.onPause()
        runner?.paused = true
        router?.releaseAll()
    }

    override fun onResume() {
        super.onResume()
        keysLogged = 0
        cover?.onResume()
        router?.refresh()
        runner?.paused = menuOpen
        handler.removeCallbacks(poller); handler.post(poller)
    }

    /** Stopped (Home, Recents, another app): the companion window leaves the second display, so nothing of ours covers it. */
    override fun onStop() { super.onStop(); started = false; cover?.onStop(); handler.removeCallbacks(poller) }

    override fun onDestroy() {
        handler.removeCallbacks(poller)
        router?.let { (getSystemService(Context.INPUT_SERVICE) as InputManager).unregisterInputDeviceListener(it.listener) }
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback)
        cover?.onFinish()
        runner?.shutdownAsync() // stops the runner off the UI thread; a later Play waits for it
        super.onDestroy()
    }

    private companion object { const val REQ_EXPORT = 1 }
}
