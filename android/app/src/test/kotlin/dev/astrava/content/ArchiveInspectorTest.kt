package dev.astrava.content

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveInspectorTest {
    private val directory: File = Files.createTempDirectory("astra-test").toFile()

    @After
    fun clean() {
        directory.deleteRecursively()
    }

    private fun zipBytes(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((name, data) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun archive(vararg entries: Pair<String, ByteArray>): File =
        File(directory, "source.zip").apply { writeBytes(zipBytes(*entries)) }

    private fun inspect(file: File) = ArchiveInspector(File(directory, "work")).inspect(file)

    private fun names(file: File) =
        ZipFile(file).use { zip -> zip.entries().toList().map { it.name }.sorted() }

    private val manifest = "{\"header\":{}}".toByteArray()

    @Test
    fun keepsARootPackAsItIsAndReadsItsName() {
        val lang = "\uFEFF## c\npack.name=Stone Tools\t#note\npack.description=Sharp"
        val source = archive(
            "manifest.json" to manifest,
            "texts/en_US.lang" to lang.toByteArray()
        )
        val pack = inspect(source).packs.single()
        assertEquals(source, pack.archive)
        assertEquals("Stone Tools", pack.langName)
        assertEquals("Sharp", pack.langDescription)
    }

    @Test
    fun liftsPacksOutOfFolders() {
        val packs = inspect(
            archive(
                "Addon/BP/manifest.json" to manifest,
                "Addon/BP/items/a.json" to manifest,
                "Addon/RP/manifest.json" to manifest,
                "__MACOSX/Addon/manifest.json" to manifest
            )
        ).packs
        assertEquals(2, packs.size)
        assertEquals(listOf("items/a.json", "manifest.json"), names(packs[0].archive))
        assertEquals(listOf("manifest.json"), names(packs[1].archive))
    }

    @Test
    fun readsPacksZippedInsideAnAddon() {
        val inner = zipBytes("manifest.json" to manifest)
        val packs = inspect(archive("one.mcpack" to inner, "two.mcpack" to inner)).packs
        assertEquals(2, packs.size)
        assertEquals(listOf("manifest.json"), names(packs[0].archive))
    }

    @Test
    fun readsAWorldFromAFolder() {
        val world = inspect(
            archive(
                "My World/level.dat" to levelDat(),
                "My World/db/CURRENT" to manifest,
                "My World/behavior_packs/a/manifest.json" to manifest,
                "My World/resource_packs/b/manifest.json" to manifest,
                "My World/resource_packs/c/manifest.json" to manifest
            )
        ).world!!
        assertEquals("Skyblock", world.level.levelName)
        assertEquals("Creative", world.level.gameMode)
        assertEquals("1.21.93", world.level.gameVersion)
        assertEquals(1_700_000_000L, world.level.lastPlayedUnix)
        assertEquals(1, world.behaviorPacks)
        assertEquals(2, world.resourcePacks)
        assertTrue("level.dat" in names(world.archive))
    }

    @Test
    fun keepsAWorldTemplateAsAPack() {
        val result = inspect(archive("manifest.json" to manifest, "level.dat" to levelDat()))
        assertNull(result.world)
        assertTrue(result.packs.single().isWorldTemplate)
    }

    @Test
    fun refusesUnsafePathsEmptyContentAndOversizedData() {
        assertThrows(ContentException::class.java) {
            inspect(archive("manifest.json" to manifest, "../escape" to manifest))
        }
        assertThrows(ContentException::class.java) { inspect(archive("readme.txt" to manifest)) }
        assertThrows(ContentException::class.java) {
            ArchiveInspector(File(directory, "work"), maxUnpackedBytes = 10)
                .inspect(archive("a/manifest.json" to ByteArray(100)))
        }
        val broken = File(directory, "broken").apply { writeText("not a zip") }
        assertThrows(ContentException::class.java) { inspect(broken) }
    }

    @Test
    fun aDamagedLevelDatGivesNoFacts() {
        assertEquals(LevelInfo(), LevelDat.parse(ByteArray(3)))
        assertEquals(LevelInfo(), LevelDat.parse(levelDat().copyOf(12)))
    }

    /** A tiny level.dat: header, then a root compound in little-endian NBT. */
    private fun levelDat(): ByteArray {
        val body = ByteArrayOutputStream()
        fun le(value: Long, size: Int) =
            repeat(size) { body.write((value shr (8 * it)).toInt() and 0xff) }
        fun text(value: String) {
            val bytes = value.toByteArray()
            le(bytes.size.toLong(), 2)
            body.write(bytes)
        }
        fun tag(type: Int, name: String) {
            body.write(type)
            text(name)
        }
        le(10, 4)
        le(0, 4)
        tag(10, "")
        tag(10, "abilities")
        tag(1, "flying")
        body.write(1)
        body.write(0)
        tag(8, "LevelName")
        text("Skyblock")
        tag(3, "GameType")
        le(1, 4)
        tag(4, "LastPlayed")
        le(1_700_000_000L, 8)
        tag(9, "lastOpenedWithVersion")
        body.write(3)
        le(5, 4)
        listOf(1, 21, 93, 1, 0).forEach { le(it.toLong(), 4) }
        body.write(0)
        return body.toByteArray()
    }
}
