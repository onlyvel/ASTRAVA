package dev.astrava.catalog

import dev.astrava.github.Asset
import dev.astrava.github.Release
import dev.astrava.github.Repository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProjectRulesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val repository = Repository(1, "a", "b", false, false, false, "", "main", "MIT", 3)

    private fun release(vararg names: String) = Release(
        1, "v1", "", "", false, 1, names.mapIndexed { index, name -> Asset(index.toLong(), name, 10, 0, "u", null) }
    )

    @Test
    fun aRepositoryNeedsAPublishedContentFile() {
        assertTrue(ProjectRules.repositoryProblems(repository, listOf(release("x.mcaddon"))).isEmpty())
        assertEquals(1, ProjectRules.repositoryProblems(repository, emptyList()).size)
        assertEquals(1, ProjectRules.repositoryProblems(repository, listOf(release("notes.txt"))).size)
        assertEquals(1, ProjectRules.repositoryProblems(repository.copy(private = true), listOf(release("x.zip"))).size)
    }

    @Test
    fun aCompleteFormPassesAndEachGapIsNamed() {
        val form = ProjectForm(
            "github.com/a/b", "Castle", "A castle add-on for survival", "Builds a castle where you stand.",
            Category.ADDONS, listOf("castle"), "1.21.0", "1.21.90",
            screenshots = listOf("https://raw.githubusercontent.com/a/b/main/s.png")
        )
        assertEquals(emptyMap<String, String>(), ProjectRules.formProblems(form, hasIcon = true))
        val bad = form.copy(
            name = "x", category = null, tags = listOf("Bad Tag"), minecraftMin = "new",
            screenshots = listOf("https://example.com/s.png")
        )
        assertEquals(
            setOf("name", "category", "tags", "mc_min", "screenshots", "icon"),
            ProjectRules.formProblems(bad, hasIcon = false).keys
        )
    }

    @Test
    fun comparesGameVersionsIncludingYearNames() {
        assertEquals(GameVersion.Fit.COMPATIBLE, GameVersion.fit("1.21.93.1", "1.21", "1.21"))
        assertEquals(GameVersion.Fit.NEEDS_NEWER, GameVersion.fit("1.21.93", "1.26.0", null))
        assertEquals(GameVersion.Fit.COMPATIBLE, GameVersion.fit("26.10", "1.26.0", null))
        assertEquals(GameVersion.Fit.TOO_NEW, GameVersion.fit("1.26.10", null, "1.21.90"))
        assertEquals(GameVersion.Fit.UNKNOWN, GameVersion.fit(null, "1.21.0", null))
        assertEquals(GameVersion.Fit.UNKNOWN, GameVersion.fit("1.21.0", null, null))
    }

    @Test
    fun theCreatorKeyIsKeptAndOnlyItsHashLeaves() {
        val file = File(folder.newFolder(), "creator.key")
        val key = CreatorKey(file)
        val secret = key.value()
        assertEquals(64, secret.length)
        assertEquals(secret, CreatorKey(file).value())
        val line = key.verificationLine()
        assertTrue(line.matches(Regex("astra-verify=[0-9a-f]{64}")))
        assertTrue(secret !in line)
        val url = key.newFileUrl(repository)
        assertTrue(url, url.startsWith("https://github.com/a/b/new/main?filename=.astra-verify&value=astra-verify%3D"))
    }

    @Test
    fun formsSurviveStorage() {
        val form = ProjectForm("github.com/a/b", "Castle", tags = listOf("a", "b"), category = Category.SKINS)
        assertEquals(form, ProjectForm.fromJson(form.toJson()))
    }
}
