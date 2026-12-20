package io.github.twinportgames.ufo50.data

import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.zip.ZipFile

/** A plain folder, read down to three levels (the asset folders are `ext/ENGLISH/...`); steamapps is never entered. */
class DirSource(private val root: File) : ImportSource {
    override val label = root.name
    override fun list(): List<SourceFile> {
        val out = ArrayList<SourceFile>()
        fun walk(dir: File, prefix: String, depth: Int) {
            dir.listFiles()?.sortedBy { it.name }?.forEach { f ->
                if (f.isFile) out += SourceFile("$prefix${f.name}", f.length(), f)
                else if (depth < 3 && !f.name.equals("steamapps", ignoreCase = true)) walk(f, "$prefix${f.name}/", depth + 1)
            }
        }
        walk(root, "", 0)
        return out
    }
    override fun open(file: SourceFile): InputStream = FileInputStream(file.handle as File)
}

/** A zip file on disk (the app copies a picked zip to a temporary file first, because zip needs random access). */
class ZipFileSource(private val zip: File) : ImportSource {
    override val label = zip.name
    private val file = ZipFile(zip)
    override fun list(): List<SourceFile> = file.entries().asSequence().filter { !it.isDirectory }.map { SourceFile(it.name, it.size, it) }.toList()
    override fun open(file: SourceFile): InputStream = this.file.getInputStream(file.handle as java.util.zip.ZipEntry)
    fun close() = file.close()
}
