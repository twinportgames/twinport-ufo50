package io.github.twinportgames.ufo50

import io.github.twinportgames.ufo50.data.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream

/** In-memory source: path to bytes. [corruptOnCopy] simulates a link that silently drops the end of a file while copying. */
private class MapSource(private val data: Map<String, ByteArray>, private val declaredSizes: Map<String, Long> = emptyMap()) : ImportSource {
    override val label = "test"
    override fun list() = data.map { (p, b) -> SourceFile(p, declaredSizes[p] ?: b.size.toLong()) }
    override fun open(file: SourceFile): InputStream = ByteArrayInputStream(data.getValue(file.path))
}

class GameFilesTest {
    private fun listed(vararg names: String) = names.map { SourceFile(it, 10) }

    @Test fun completeInstallIsPlannedAndWindowsBinariesAreSkipped() {
        val plan = GameFiles.plan(listed("data.win", "bgm_menu.ogg", "bgm_boss.ogg", "options.ini", "UFO50.exe", "steam_api.dll", "D3DX9_43.dll", "readme.txt"))
        assertTrue(plan.ok)
        val names = plan.files.map { it.name }
        assertFalse("UFO50.exe" in names)
        assertFalse("steam_api.dll" in names)
        assertFalse("D3DX9_43.dll" in names)
        assertTrue("bgm_menu.ogg" in names) // the music streams from beside data.win
        assertTrue("readme.txt" in names) // other runtime-side files come along
    }

    @Test fun findsTheFolderHoldingDataWinInsideAZipAndIgnoresDeeperCopies() {
        val plan = GameFiles.plan(listed(
            "UFO50/data.win", "UFO50/bgm_menu.ogg", "UFO50/bgm_boss.ogg", "UFO50/options.ini",
            "UFO50/steamapps/common/data.win", "UFO50/steamapps/common/other.dat", "elsewhere/notes.txt",
        ))
        assertTrue(plan.ok)
        assertEquals(4, plan.files.size)
        assertTrue(plan.files.all { it.parent == "UFO50" })
    }

    @Test fun assetFoldersComeAlongAtAnyDepthButSteamappsAndSaveDataDoNot() {
        val plan = GameFiles.plan(listed(
            "ufo50/data.win", "ufo50/options.ini", "ufo50/audiogroup_sfx.dat", "ufo50/ufo50.exe",
            "ufo50/textures/spr_0.png", "ufo50/Textures/spr_1.png", "ufo50/ext/ENGLISH/text.json", "ufo50/fonts/pixel.ttf",
            "ufo50/steamapps/downloading/x.bin", "ufo50/SAVEDATA/save.dat", "ufo50/notes/readme.txt",
        ))
        assertTrue(plan.ok)
        assertEquals(
            listOf("audiogroup_sfx.dat", "data.win", "ext/ENGLISH/text.json", "fonts/pixel.ttf", "options.ini", "textures/spr_0.png", "Textures/spr_1.png").sorted(),
            plan.files.map { GameFiles.storedName(it) }.sorted(),
        )
    }

    @Test fun anAssetFolderNextToADeeperCopyOfDataWinIsNotMixedIn() {
        val plan = GameFiles.plan(listed("ufo50/data.win", "ufo50/options.ini", "other/textures/a.png"))
        assertEquals(listOf("data.win", "options.ini"), plan.files.map { GameFiles.storedName(it) }.sorted())
    }

    @Test fun reportsEveryMissingRequiredFile() {
        val plan = GameFiles.plan(listed("data.win"))
        assertFalse(plan.ok)
        assertEquals(listOf("options.ini"), plan.missing)
    }

    @Test fun noDataWinMeansEverythingIsMissing() {
        assertEquals(GameFiles.REQUIRED, GameFiles.plan(listed("notes.txt")).missing)
    }

    @Test fun requiredNamesMatchCaseInsensitivelyAndAreStoredCanonically() {
        val plan = GameFiles.plan(listed("DATA.WIN", "Options.ini"))
        assertTrue(plan.ok)
        assertEquals(GameFiles.REQUIRED.sorted(), plan.files.map { GameFiles.storedName(it) }.sorted())
    }
}

class ImporterTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun install(): Map<String, ByteArray> = mapOf(
        "data.win" to ByteArray(300_000) { (it * 7).toByte() },
        "bgm_menu.ogg" to ByteArray(700_000) { (it * 13).toByte() },
        "bgm_boss.ogg" to ByteArray(500_000) { (it * 31).toByte() },
                "options.ini" to "[x]\n".toByteArray(),
    )

    private val plenty: (File) -> Long = { Long.MAX_VALUE / 2 }

    @Test fun copiesEveryFileAndRecordsSizeAndMd5() {
        val data = install()
        val src = MapSource(data)
        val dest = tmp.newFolder("game")
        val manifest = Importer(dest, plenty).import(src, GameFiles.plan(src.list()), onSd = false)
        assertEquals(4, manifest.files.size)
        for ((name, bytes) in data) {
            assertArrayEquals(bytes, File(dest, name).readBytes())
            val m = manifest.files.single { it.name == name }
            assertEquals(bytes.size.toLong(), m.size)
            val md = java.security.MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }
            assertEquals(md, m.md5)
        }
        assertTrue(dest.listFiles()!!.none { it.name.endsWith(".part") })
        assertTrue(InstallVerifier.quickCheck(manifest).isEmpty())
        assertTrue(InstallVerifier.fullCheck(manifest).isEmpty())
    }

    @Test fun aSourceThatEndsEarlyIsRejectedAndNothingIsKept() {
        // The V1 incident: the listing says 700000 bytes, the stream stops at 21348 and says nothing.
        val data = install()
        val src = object : ImportSource {
            override val label = "truncating"
            override fun list() = data.map { (p, b) -> SourceFile(p, b.size.toLong()) }
            override fun open(file: SourceFile): InputStream =
                if (file.name == "bgm_menu.ogg") ByteArrayInputStream(data.getValue(file.path), 0, 21_348) else ByteArrayInputStream(data.getValue(file.path))
        }
        val dest = tmp.newFolder("game2")
        val e = assertThrows(TruncatedSourceException::class.java) { Importer(dest, plenty).import(src, GameFiles.plan(src.list()), false) }
        assertTrue(e.message!!.contains("bgm_menu.ogg"))
        assertTrue(e.message!!.contains("21348"))
        assertTrue("no partial files left", dest.listFiles()!!.none { it.name == "bgm_menu.ogg" || it.name.endsWith(".part") })
    }

    @Test fun aCopyThatIsTruncatedOnDiskFailsVerification() {
        // A destination that loses data after the write is caught by reading the file back, not by trusting the write.
        val data = install()
        val src = MapSource(data)
        val dest = tmp.newFolder("game3")
        val flaky = object : ImportSource by src {
            override fun open(file: SourceFile): InputStream = object : FilterInputStream(src.open(file)) {
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    val n = super.read(b, off, len)
                    if (n < 0 && file.name == "data.win") {
                        // End of stream reached: now damage what was already written, as a failing card would.
                        File(dest, "data.win.part").takeIf { it.exists() }?.let { java.io.RandomAccessFile(it, "rw").use { r -> r.setLength(r.length() / 2) } }
                    }
                    return n
                }
            }
        }
        val e = assertThrows(VerificationException::class.java) { Importer(dest, plenty).import(flaky, GameFiles.plan(src.list()), false) }
        assertTrue(e.message!!.contains("COPY CORRUPT"))
        assertTrue(e.message!!.contains("data.win"))
        assertFalse(File(dest, "data.win").exists())
    }

    @Test fun missingFilesAreRefusedBeforeAnythingIsCopied() {
        val src = MapSource(mapOf("data.win" to ByteArray(10)))
        val dest = tmp.newFolder("game4")
        assertThrows(MissingFilesException::class.java) { Importer(dest, plenty).import(src, GameFiles.plan(src.list()), false) }
        assertEquals(0, dest.listFiles()!!.size)
    }

    @Test fun notEnoughFreeSpaceIsRefused() {
        val src = MapSource(install())
        val dest = tmp.newFolder("game5")
        val e = assertThrows(NotEnoughSpaceException::class.java) { Importer(dest) { 1_000_000L }.import(src, GameFiles.plan(src.list()), false) }
        assertTrue(e.message!!.contains("Not enough free space"))
    }

    @Test fun quickCheckCatchesATruncatedOrMissingFileAndFullCheckCatchesFlippedBytes() {
        val src = MapSource(install())
        val dest = tmp.newFolder("game6")
        val manifest = Importer(dest, plenty).import(src, GameFiles.plan(src.list()), false)
        // flip a byte, same size: only the md5 pass sees it
        val f = File(dest, "bgm_boss.ogg")
        val bytes = f.readBytes(); bytes[100] = (bytes[100] + 1).toByte(); f.writeBytes(bytes)
        assertTrue(InstallVerifier.quickCheck(manifest).isEmpty())
        assertTrue(InstallVerifier.fullCheck(manifest).single().contains("bgm_boss.ogg md5"))
        java.io.RandomAccessFile(f, "rw").use { it.setLength(1000) }
        assertTrue(InstallVerifier.quickCheck(manifest).single().contains("truncated"))
        File(dest, "options.ini").delete()
        assertEquals(2, InstallVerifier.quickCheck(manifest).size)
    }

    @Test fun subfolderFilesAreCopiedVerifiedAndRecordedWithTheirRelativePath() {
        val src = MapSource(mapOf("data.win" to ByteArray(40) { 1 }, "options.ini" to ByteArray(4) { 2 }, "ext/ENGLISH/a.json" to ByteArray(9) { 3 }, "textures/t.png" to ByteArray(7) { 4 }))
        val plan = GameFiles.plan(src.list())
        val dest = tmp.newFolder("sub")
        val manifest = Importer(dest, plenty).import(src, plan, false)
        assertEquals(listOf("data.win", "ext/ENGLISH/a.json", "options.ini", "textures/t.png"), manifest.files.map { it.name }.sorted())
        assertEquals(9L, File(dest, "ext/ENGLISH/a.json").length())
        assertTrue(InstallVerifier.fullCheck(manifest).isEmpty())
        File(dest, "textures/t.png").delete()
        assertTrue(InstallVerifier.quickCheck(manifest).any { "textures/t.png" in it })
    }

    @Test fun manifestRoundTripsThroughJson() {
        val m = InstallManifest("/x/y", true, listOf(ManifestFile("data.win", 5, "ab"), ManifestFile("options.ini", 1, "cd")), 42L)
        assertEquals(m, InstallManifest.fromJson(m.toJson()))
        assertNull(InstallManifest.fromJson("not json"))
    }

    @Test fun folderSourceIgnoresSubfoldersLikeSteamapps() {
        val root = tmp.newFolder("install")
        install().forEach { (n, b) -> File(root, n).writeBytes(b) }
        File(root, "steamapps/common").mkdirs(); File(root, "steamapps/common/data.win").writeBytes(ByteArray(3))
        File(root, "SAVEDATA").mkdirs(); File(root, "SAVEDATA/SETUP2-2.zr").writeText("p1_up=\"undefined\"")
        File(root, "UFO50.exe").writeBytes(ByteArray(3))
        val src = DirSource(root)
        val plan = GameFiles.plan(src.list())
        assertTrue(plan.ok)
        assertFalse(plan.files.any { it.name == "UFO50.exe" })
        assertFalse("the user's Windows save and settings never come along", plan.files.any { it.path.contains("SAVEDATA") || it.name.endsWith(".zr") })
        val dest = tmp.newFolder("game7")
        val manifest = Importer(dest, plenty).import(src, plan, false)
        assertEquals(listOf("bgm_boss.ogg", "bgm_menu.ogg", "data.win", "options.ini"), manifest.files.map { it.name }.sorted())
        assertFalse(manifest.files.any { "steamapps" in it.name })
    }
}

class StorageChooserTest {
    private val internal = File("/data/internal")
    private val primary = File("/storage/emulated/0/Android/data/app/files")
    private val sd = File("/storage/ABCD-1234/Android/data/app/files")
    private val gb = 1024L * 1024 * 1024

    private fun choose(ext: List<File?>, needed: Long = gb, free: (File) -> Long = { 6 * gb }, removable: (File) -> Boolean = { it == sd }) =
        StorageChooser.choose(ext, internal, needed, free, removable)

    @Test fun usesTheSecondEntryWhenItIsARemovableCardWithRoom() {
        val c = choose(listOf(primary, sd))
        assertEquals(sd, c.dir); assertTrue(c.onSd)
    }

    @Test fun fallsBackToInternalWhenThereIsNoCard() {
        assertFalse(choose(listOf(primary)).onSd)
        assertFalse(choose(listOf(primary, null)).onSd)
        assertEquals(internal, choose(emptyList()).dir)
    }

    @Test fun neverPicksTheFirstEntryEvenIfItLooksRemovable() {
        assertFalse(choose(listOf(sd), removable = { true }).onSd)
    }

    @Test fun skipsACardThatIsNotRemovableOrTooFull() {
        assertFalse(choose(listOf(primary, sd), removable = { false }).onSd)
        assertFalse(choose(listOf(primary, sd), needed = 5 * gb, free = { 5 * gb }).onSd) // margin makes 5 GB of 5 GB not enough
        assertTrue(choose(listOf(primary, sd), needed = 5 * gb, free = { 6 * gb }).onSd)
    }

    @Test fun picksTheFirstSuitableCardAmongSeveral() {
        val sd2 = File("/storage/WXYZ/files")
        val c = choose(listOf(primary, null, sd2, sd), removable = { true }, free = { if (it == sd2) 0 else 6 * gb })
        assertEquals(sd, c.dir)
    }
}

class SaveArchiveTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun exportThenImportRestoresTheTree() {
        val saves = tmp.newFolder("saves")
        File(saves, "slot1").mkdirs()
        File(saves, "slot1/save.vs").writeText("[Save1]\nroom=\"-1\"\n")
        File(saves, "slot1/save_backup_1.vs").writeText("backup")
        val zip = java.io.ByteArrayOutputStream()
        assertEquals(2, SaveArchive.export(saves, zip))
        saves.deleteRecursively(); File(tmp.root, "saves").mkdirs(); File(tmp.root, "saves/stale.vs").writeText("old")
        assertEquals(2, SaveArchive.import(ByteArrayInputStream(zip.toByteArray()), File(tmp.root, "saves")))
        assertEquals("backup", File(tmp.root, "saves/slot1/save_backup_1.vs").readText())
        assertFalse(File(tmp.root, "saves/stale.vs").exists())
        assertEquals("old", File(tmp.root, "saves.previous/stale.vs").readText())
    }

    @Test fun rejectsFilesThatAreNotOurExportAndUnsafePaths() {
        val saves = File(tmp.root, "saves2").also { it.mkdirs(); File(it, "keep.vs").writeText("keep") }
        val plain = java.io.ByteArrayOutputStream().also { o -> java.util.zip.ZipOutputStream(o).use { z -> z.putNextEntry(java.util.zip.ZipEntry("a.vs")); z.write(1); z.closeEntry() } }
        assertThrows(SaveArchive.BadArchiveException::class.java) { SaveArchive.import(ByteArrayInputStream(plain.toByteArray()), saves) }
        val evil = java.io.ByteArrayOutputStream().also { o -> java.util.zip.ZipOutputStream(o).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry(SaveArchive.MARKER)); z.closeEntry()
            z.putNextEntry(java.util.zip.ZipEntry("../escape.vs")); z.write(1); z.closeEntry() } }
        assertThrows(SaveArchive.BadArchiveException::class.java) { SaveArchive.import(ByteArrayInputStream(evil.toByteArray()), saves) }
        assertEquals("keep", File(saves, "keep.vs").readText()) // a rejected import leaves the saves alone
        assertFalse(File(tmp.root, "escape.vs").exists())
    }
}

class SettingsTest {
    private class MapStore : KeyValueStore {
        val m = HashMap<String, Any>()
        override fun getString(key: String) = m[key] as String?
        override fun putString(key: String, value: String) { m[key] = value }
        override fun getBoolean(key: String, default: Boolean) = m[key] as Boolean? ?: default
        override fun putBoolean(key: String, value: Boolean) { m[key] = value }
    }

    @Test fun defaultsAreAutoAndFpsOff() {
        val s = Settings(MapStore())
        assertEquals(io.github.twinportgames.core.TouchControlsMode.AUTO, s.touchControls)
        assertFalse(s.fpsCounter)
    }

    @Test fun valuesPersistInTheStoreAndJunkFallsBackToAuto() {
        val store = MapStore()
        Settings(store).apply { touchControls = io.github.twinportgames.core.TouchControlsMode.OFF; fpsCounter = true }
        val again = Settings(store)
        assertEquals(io.github.twinportgames.core.TouchControlsMode.OFF, again.touchControls)
        assertTrue(again.fpsCounter)
        store.putString("touch_controls", "junk")
        assertEquals(io.github.twinportgames.core.TouchControlsMode.AUTO, Settings(store).touchControls)
    }
}
