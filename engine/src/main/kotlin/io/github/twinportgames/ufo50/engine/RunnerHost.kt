package io.github.twinportgames.ufo50.engine

import android.util.Log
import android.view.Surface
import net.perfectdreams.butterscotch.android.ButterscotchNative
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** One numeric element of a global 1D array. */
data class ArrayProbe(val variableName: String, val index: Int)

/** One numeric element of a 1D array in a self variable of an object's first live instance. */
data class ObjectArrayProbe(val objectName: String, val variableName: String, val index: Int)

/** A numeric self variable of an object's first live instance, read from the running game. */
data class ObjectVarProbe(val objectName: String, val variableName: String)

/**
 * What the render thread publishes for the UI. [globals] and [objectVars] line up with the probes the host was built with
 * (NaN when unavailable); [presence] holds the live instance counts of the presence objects, in order.
 */
data class RunnerSnapshot(
    val fps: Int = 0,
    val roomIndex: Int = -1,
    val globals: DoubleArray = DoubleArray(0),
    val arrays: DoubleArray = DoubleArray(0),
    val objectVars: DoubleArray = DoubleArray(0),
    val objectArrays: DoubleArray = DoubleArray(0),
    val presence: IntArray = IntArray(0),
    /** The hub's icons (object oIcon), when the hub is up: iconID, x and y of each, three values per icon. */
    val icons: DoubleArray = DoubleArray(0),
)

/** The game's own text for one hub game, read from its text table. A null field is something the game did not give. */
data class GameText(val name: String?, val year: Int?, val description: String?, val history: String?,
                    /** The game's own CONTROLS lines (`info_controls_N_1..12`), blank where the table has a gap; empty until found. */
                    val controls: List<String> = emptyList())

/**
 * The game's own words for the hub info panel's WINS, GARDEN, TIME SPENT and STATISTICS pages of one game: [gameId] is its `mGameID`
 * (the key of its save values and of its text), [game] the wanted fields of `global.TEXT_GAME[gameId]`, [hub] those of
 * `global.TEXT_LIBRARY`, [giftName] the garden gift's name (`oPet_Buddy.itemName[gameId]`), null when the pet object is not there.
 */
data class WinsText(val gameId: Int, val game: Map<String, String>, val hub: Map<String, String>, val giftName: String?)

/**
 * Owns the EGL context and the single render thread, runs the Butterscotch loop and applies the queued gamepad events.
 * Everything that touches libbutterscotch happens on that thread (the native runner is not thread-safe).
 *
 * Lifecycle: [startRenderLoop] on surfaceCreated, [stopRenderLoop] on surfaceDestroyed (runner and GL context survive),
 * [shutdown] when the activity is destroyed (tears the runner down so a later start works).
 */
class RunnerHost(
    private val dataWinPath: String,
    private val savesPath: String,
    private val logPath: String,
    private val globalNames: List<String> = emptyList(),
    private val arrayProbes: List<ArrayProbe> = emptyList(),
    private val objectProbes: List<ObjectVarProbe> = emptyList(),
    private val objectArrayProbes: List<ObjectArrayProbe> = emptyList(),
    private val presenceObjects: List<String> = emptyList(),
    private val iconObject: String? = null,
    private val listener: Listener,
) : GamepadSink {
    interface Listener {
        /** The game asked to exit (game_end). Called on the render thread. */
        fun onGameExited()
        /** The runner could not start. Called on the render thread. */
        fun onStartFailed()
    }

    private val exec: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "ButterscotchGL") }
    private val egl = EglHost()
    private val queue = ConcurrentLinkedQueue<Runnable>()
    @Volatile private var looping = false
    @Volatile var paused = false
    @Volatile var snapshot = RunnerSnapshot()
        private set
    private var loop: Future<*>? = null
    private var runnerStarted = false
    private var holdsGate = false
    @Volatile private var closed = false

    // ---- thread-safe input; applied between beginFrame and stepAndDraw ----
    override fun gamepadConnected(slot: Int, name: String?) { queue.add(Runnable { ButterscotchNative.gamepadConnected(slot, name) }) }
    override fun gamepadDisconnected(slot: Int) { queue.add(Runnable { ButterscotchNative.gamepadDisconnected(slot) }) }
    override fun gamepadButton(slot: Int, button: Int, isDown: Boolean) { queue.add(Runnable { ButterscotchNative.gamepadButton(slot, button, isDown) }) }
    override fun gamepadAxis(slot: Int, axis: Int, value: Float) { queue.add(Runnable { ButterscotchNative.gamepadAxis(slot, axis, value) }) }

    // ---- sprite frames, decoded from the user's own data.win on the render thread; nothing is stored on disk ----
    private val spriteCache = java.util.concurrent.ConcurrentHashMap<Long, ByteArray>()
    private val spriteRequested = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()

    /**
     * The RGBA pixels of one sprite frame as `8 header bytes (width, height, little-endian int32) + width*height*4`, or null
     * while not loaded yet (the first call queues the load on the render thread) or when the game has no such frame.
     */
    fun spriteFrameRgba(sprite: Int, frame: Int): ByteArray? {
        val key = sprite.toLong() shl 20 or frame.toLong()
        spriteCache[key]?.let { return it.takeIf { b -> b.isNotEmpty() } }
        if (!closed && spriteRequested.add(key)) queue.add(Runnable { spriteCache[key] = ButterscotchNative.copySpriteFrameRgba(sprite, frame) ?: ByteArray(0) })
        return null
    }

    /**
     * Runs a GML script of the game by name on the render thread, between frames, and waits up to [timeoutMs] for it. Used to run
     * the game's own save script when the app is stopped (the game otherwise saves only when it ends). False when it did not run.
     */
    fun runScript(name: String, timeoutMs: Long = 2000): Boolean {
        if (closed || !runnerStarted) return false
        val done = java.util.concurrent.CountDownLatch(1)
        var ran = false
        val job = Runnable { try { ran = ButterscotchNative.callScript(name) } finally { done.countDown() } }
        if (loop?.isDone == false) queue.add(job) else exec.submit(job)
        return done.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS) && ran
    }

    /** Sets a numeric global of the game on the render thread, between frames (patch 0026). Used to move the hub cursor from the companion; queued, so it is fire and forget. */
    fun setGlobalReal(name: String, value: Double) { if (!closed && runnerStarted) queue.add(Runnable { ButterscotchNative.pokeGlobalReal(name, value) }) }

    /** The hub icons as (iconID, x, y, myMonoIcon, dustedOff, excluded) groups of six (myMonoIcon is the 1-based label the hub draws; dustedOff is its played flag; excluded is set by the hub's filter), or empty when the hub is not up. */
    private fun readIcons(): DoubleArray {
        if (iconObject == null) return DoubleArray(0)
        val ids = ButterscotchNative.peekAllInstancesReal(iconObject, "iconID") ?: return DoubleArray(0)
        if (ids.isEmpty()) return ids
        val xs = ButterscotchNative.peekAllInstancesReal(iconObject, "x") ?: return DoubleArray(0)
        val ys = ButterscotchNative.peekAllInstancesReal(iconObject, "y") ?: return DoubleArray(0)
        val ms = ButterscotchNative.peekAllInstancesReal(iconObject, "myMonoIcon") ?: return DoubleArray(0)
        val ds = ButterscotchNative.peekAllInstancesReal(iconObject, "dustedOff") ?: return DoubleArray(0)
        val es = ButterscotchNative.peekAllInstancesReal(iconObject, "excluded") ?: return DoubleArray(0)
        if (xs.size != ids.size || ys.size != ids.size || ms.size != ids.size || ds.size != ids.size || es.size != ids.size) return DoubleArray(0)
        val cols = arrayOf(ids, xs, ys, ms, ds, es)
        return DoubleArray(ids.size * 6) { i -> cols[i % 6][i / 6] }
    }

    private val texts = java.util.concurrent.ConcurrentHashMap<Int, GameText>()
    private val textsRequested = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()

    /**
     * The game's name, year, description and history for hub game [iconId] (the game's own `global.mGameTitle`, `global.mGameYear` and
     * its text table `global.TEXT_META`), or null until loaded (the first call queues the read on the render thread). The table's key
     * suffix is found by matching the name against `game_name_N`, so it works whether the table counts from 0 or from 1.
     */
    fun gameText(iconId: Int): GameText? {
        texts[iconId]?.let { return it }
        if (!closed && textsRequested.add(iconId)) queue.add(Runnable { val t = readGameText(iconId); if (t.name != null) texts[iconId] = t else textsRequested.remove(iconId) }) // not ready yet: asked again later
        return null
    }

    private fun readGameText(id: Int): GameText {
        val name = ButterscotchNative.peekGlobalArrayString("mGameTitle", id)
        val year = ButterscotchNative.peekGlobalArrayReal("mGameYear", id).takeIf { !it.isNaN() }?.toInt()
        var desc: String? = null; var hist: String? = null; var ctl: List<String> = emptyList()
        // global.TEXT_META is a struct with game_name_N, game_description_N and game_history_N; the controls lines info_controls_N_n are in
        // global.TEXT_LIBRARY (the game's scrStringManual sends game_ and hint_ keys to TEXT_META, the rest to TEXT_LIBRARY). N is the game's
        // mGameID, not the hub's id, so it is found by matching the name; N runs 1..51 in the pinned build.
        if (name != null) {
            for (n in 1..60) {
                if (ButterscotchNative.peekGlobalStructString("TEXT_META", "game_name_$n") == name) {
                    desc = ButterscotchNative.peekGlobalStructString("TEXT_META", "game_description_$n"); hist = ButterscotchNative.peekGlobalStructString("TEXT_META", "game_history_$n")
                    val lines = (1..12).map { ButterscotchNative.peekGlobalStructString("TEXT_LIBRARY", "info_controls_${n}_$it") ?: "" }
                    ctl = lines.dropLastWhile { it.isEmpty() }
                    Log.i(TAG, "hub text key N=$n for id=$id")
                    break
                }
            }
        }
        Log.i(TAG, "hub text id=$id name=$name year=$year desc=${desc?.take(24)} hist=${hist?.take(24)} controls=${ctl.firstOrNull()}")
        return GameText(name, year, desc, hist, ctl)
    }

    private val winsTexts = java.util.concurrent.ConcurrentHashMap<Int, WinsText>()
    private val winsRequested = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()

    /**
     * The text of the info panel's WINS pages for hub game [iconId] (see [WinsText]), or null until read (the first call queues the read on
     * the render thread). [gameKeys] and [hubKeys] name the fields wanted. Kept once the panel's headings were readable; the text only
     * changes with the game's language.
     */
    fun winsText(iconId: Int, gameKeys: List<String>, hubKeys: List<String>): WinsText? {
        winsTexts[iconId]?.let { return it }
        if (!closed && winsRequested.add(iconId)) queue.add(Runnable {
            val gameId = ButterscotchNative.peekGlobalArrayReal("mGameID", iconId).takeIf { !it.isNaN() }?.toInt()
            val hub = HashMap<String, String>()
            for (k in hubKeys) ButterscotchNative.peekGlobalStructString("TEXT_LIBRARY", k)?.let { hub[k] = it }
            if (gameId == null || hub.isEmpty()) { winsRequested.remove(iconId); return@Runnable } // not ready yet: asked again later
            val game = HashMap<String, String>()
            for (k in gameKeys) ButterscotchNative.peekGlobalArrayStructString("TEXT_GAME", gameId, k)?.let { game[k] = it }
            winsTexts[iconId] = WinsText(gameId, game, hub, ButterscotchNative.peekObjectArrayString("oPet_Buddy", "itemName", gameId))
            Log.i(TAG, "wins text id=$iconId gameId=$gameId game=${game.size} hub=${hub.size}")
        })
        return null
    }

    fun onSurfaceResized(width: Int, height: Int) { if (!closed) exec.submit { egl.updateSize(width, height) } }

    fun startRenderLoop(surface: Surface) {
        if (closed) return
        check(loop == null) { "render loop already running" }
        looping = true
        loop = exec.submit { runLoop(surface) }
    }

    /** Blocks until the loop has left the surface (the surface must not be used after surfaceDestroyed returns). */
    fun stopRenderLoop() {
        looping = false
        loop?.get()
        loop = null
    }

    /**
     * Stops the loop and tears the runner and the GL context down. Safe to call from any thread and more than once; a game
     * save is synchronous inside a frame, so stopping between frames never leaves a save half written. A later [RunnerHost]
     * waits for this to finish before it starts its own runner (the native runner is a singleton).
     */
    fun shutdown() {
        if (closed) return
        closed = true
        Log.w(TAG, "shutdown begin")
        stopRenderLoop()
        exec.submit {
            if (runnerStarted) {
                ButterscotchNative.stopRunner()
                runnerStarted = false
            }
            egl.teardown()
            if (holdsGate) { ButterscotchNative.setActiveLogFile(null); releaseGate() }
        }.get()
        exec.shutdown()
        Log.w(TAG, "shutdown done")
    }

    private fun runLoop(surface: Surface) {
        try {
            if (!egl.bindWindow(surface)) { Log.e(TAG, "EGL bind failed"); return }
            if (!runnerStarted) {
                // The native runner and its log file are process-wide singletons: wait for a previous host (an activity that
                // is still finishing) to tear its runner down before starting ours.
                if (!gate.tryAcquire(15, java.util.concurrent.TimeUnit.SECONDS)) { Log.e(TAG, "previous runner never shut down"); listener.onStartFailed(); return }
                holdsGate = true
                ButterscotchNative.setActiveLogFile(logPath)
                // osType 0 = Windows: the value the stock app reports, and what V3/V4 ran with.
                if (!ButterscotchNative.startRunner(dataWinPath, savesPath, 0, 0)) {
                    Log.e(TAG, "startRunner failed for $dataWinPath")
                    ButterscotchNative.setActiveLogFile(null)
                    releaseGate()
                    listener.onStartFailed()
                    return
                }
                runnerStarted = true
            }
            var last = System.nanoTime()
            var audioOn = false
            var frames = 0
            var fpsFrames = 0
            var fpsSince = last
            var fps = 0
            while (looping && egl.hasSurface) {
                if (paused) {
                    ButterscotchNative.suspendAudio(); audioOn = false
                    drainInput() // keep connect/disconnect order while the game is parked
                    while (paused && looping) { drainInput(); Thread.sleep(30) } // queued host calls (saveNow) still run while parked
                    last = System.nanoTime() // no giant delta_time spike after resuming
                    if (!looping) break
                }
                if (!audioOn) { ButterscotchNative.resumeAudio(); audioOn = true }
                val start = System.nanoTime()
                val dt = ((start - last) / 1_000_000_000.0).toFloat()
                last = start
                ButterscotchNative.beginFrame()
                drainInput()
                val status = ButterscotchNative.stepAndDraw(egl.width, egl.height, dt)
                when (status) {
                    ButterscotchNative.CONTINUE, ButterscotchNative.CONTINUE_NO_SWAP -> {
                        if (status == ButterscotchNative.CONTINUE) { egl.swapBuffers(); fpsFrames++ }
                        frames++
                        if (frames % 10 == 0) {
                            val now = System.nanoTime()
                            if (now - fpsSince >= 500_000_000L) {
                                fps = (fpsFrames * 1_000_000_000L / (now - fpsSince)).toInt()
                                fpsFrames = 0; fpsSince = now
                            }
                            snapshot = RunnerSnapshot(
                                fps, ButterscotchNative.getCurrentRoomIndex(),
                                DoubleArray(globalNames.size) { ButterscotchNative.peekGlobalReal(globalNames[it]) },
                                DoubleArray(arrayProbes.size) { i -> arrayProbes[i].let { ButterscotchNative.peekGlobalArrayReal(it.variableName, it.index) } },
                                DoubleArray(objectProbes.size) { i -> objectProbes[i].let { ButterscotchNative.peekObjectReal(it.objectName, it.variableName) } },
                                DoubleArray(objectArrayProbes.size) { i -> objectArrayProbes[i].let { ButterscotchNative.peekObjectArrayReal(it.objectName, it.variableName, it.index) } },
                                IntArray(presenceObjects.size) { ButterscotchNative.countObjectInstances(presenceObjects[it]) },
                                readIcons(),
                            )
                        }
                        val hz = ButterscotchNative.getTargetFrameHz().toLong()
                        if (hz > 0) pace(start + 1_000_000_000L / hz)
                    }
                    else -> { listener.onGameExited(); break }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "render loop crashed", t)
        } finally {
            egl.unbindWindow()
            if (runnerStarted) ButterscotchNative.suspendAudio()
        }
    }

    private fun drainInput() {
        while (true) (queue.poll() ?: break).run()
    }

    private fun pace(deadline: Long) {
        val remaining = deadline - System.nanoTime()
        if (remaining > 2_000_000L) Thread.sleep((remaining - 1_000_000L) / 1_000_000L)
        while (System.nanoTime() < deadline) { /* spin the last millisecond */ }
    }

    companion object {
        private const val TAG = "RunnerHost"
        /** One runner at a time per process. */
        private val gate = java.util.concurrent.Semaphore(1)
    }

    /** [shutdown] on a background thread, so closing the activity never blocks the UI thread. */
    fun shutdownAsync() { Thread({ shutdown() }, "RunnerShutdown").start() }

    private fun releaseGate() { if (holdsGate) { holdsGate = false; gate.release() } }
}
