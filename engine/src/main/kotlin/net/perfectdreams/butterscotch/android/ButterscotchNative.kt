package net.perfectdreams.butterscotch.android

/**
 * JNI surface of libbutterscotch.so. The package and class name are fixed by the native side (main.c looks this class up by
 * name in JNI_OnLoad and exports Java_net_perfectdreams_butterscotch_android_ButterscotchNative_*), so this file keeps the
 * upstream name. It declares only the entry points the Twinport apps need. Everything render-side (startRunner, beginFrame,
 * the gamepad feed, stepAndDraw, the queries, stopRunner) must run on the one thread that owns the EGL context.
 * See io.github.twinportgames.ufo50.engine.RunnerHost.
 */
object ButterscotchNative {
    const val CONTINUE = 0
    const val SHOULD_EXIT = 1
    const val CONTINUE_NO_SWAP = 2

    init {
        System.loadLibrary("butterscotch")
        init()
    }

    external fun init()
    external fun setActiveLogFile(path: String?)

    /** [osType] is GML os_type (0 = Windows, what the stock app reports by default). [hostFramebuffer] 0 draws straight to the window. */
    external fun startRunner(dataWinPath: String, savesPath: String, osType: Int, hostFramebuffer: Int): Boolean
    external fun beginFrame()
    external fun stepAndDraw(winW: Int, winH: Int, deltaTimeSeconds: Float): Int
    external fun getTargetFrameHz(): Int
    external fun stopRunner()
    external fun suspendAudio()
    external fun resumeAudio()

    // Gamepad feed (ADR 0014). Canonical slot indices: 0 = face1 .. 16 = home. Axes 0..3 = LH, LV, RH, RV.
    external fun gamepadConnected(device: Int, name: String?)
    external fun gamepadDisconnected(device: Int)
    external fun gamepadButton(device: Int, button: Int, isDown: Boolean)
    external fun gamepadAxis(device: Int, axis: Int, value: Float)

    // Twinport host queries (patches 0006, 0007, 0009, 0011). Render thread only.
    external fun getCurrentRoomIndex(): Int

    /** NaN when the global does not exist or is not a number. */
    external fun peekGlobalReal(varName: String): Double

    /** NaN when the global does not exist, is not an array, or the element is not a number. */
    external fun peekGlobalArrayReal(varName: String, index: Int): Double

    /** NaN when the object has no live instance or the variable does not exist or is not a number. */
    external fun peekObjectReal(objectName: String, varName: String): Double

    /** NaN when the object has no live instance or the variable is not a 1D array holding a number at [index]. */
    external fun peekObjectArrayReal(objectName: String, varName: String, index: Int): Double

    /** Header (width, height, little-endian int32) plus RGBA pixels of a sprite frame, decoded from the data.win; null when unavailable. */
    external fun copySpriteFrameRgba(spriteIndex: Int, frame: Int): ByteArray?

    /** Twinport (patch 0025): sprite pixels without a runner. Open a data.win, read frames in the same format as [copySpriteFrameRgba] from any thread, close it. */
    external fun openSpriteSource(dataWinPath: String): Boolean
    external fun copySourceFrameRgba(spriteIndex: Int, frame: Int): ByteArray?
    external fun closeSpriteSource()

    external fun countObjectInstances(objectName: String): Int

    /** Twinport (patch 0026): sets a numeric global scalar that already holds a number. Render thread only, between frames. */
    external fun pokeGlobalReal(varName: String, value: Double): Boolean

    /** Twinport (patch 0027): one string of a ds_map (the game's text table global.TEXT_META; its id is [peekGlobalReal]), or null. */
    external fun peekMapString(mapId: Int, key: String): String?
    external fun peekGlobalStructString(globalName: String, field: String): String?

    /** Twinport (patch 0027): one string element of a global 1D array (global.mGameTitle), or null. */
    external fun peekGlobalArrayString(varName: String, index: Int): String?

    /** Twinport (patch 0036): one string field of a struct held in an element of a global array (global.TEXT_GAME[40].gold_goal), or null. */
    external fun peekGlobalArrayStructString(varName: String, index: Int, field: String): String?

    /** Twinport (patch 0036): one string element of an array variable of an object's first live instance (oPet_Buddy.itemName[40]), or null. */
    external fun peekObjectArrayString(objectName: String, varName: String, index: Int): String?

    /** Twinport (patch 0027): a numeric variable (or the builtin x and y) of every live instance of an object, in creation order; at most 256. */
    external fun peekAllInstancesReal(objectName: String, varName: String): DoubleArray?

    /** Runs a GML script by name with no arguments (render thread, between frames). False when the game has no such script. */
    external fun callScript(name: String): Boolean

    @Volatile var currentTitle: String? = null
        private set
    @Volatile var gameWidth: Int = 0
        private set
    @Volatile var gameHeight: Int = 0
        private set

    @JvmStatic fun onTitleChanged(title: String) { currentTitle = title }
    @JvmStatic fun onGameSizeChanged(width: Int, height: Int) { gameWidth = width; gameHeight = height }
}
