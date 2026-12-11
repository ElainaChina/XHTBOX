package io.github.sadami3066.sora.data.recipe

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeStoreTest {

    @Test
    fun saveWritesSkillUnderAgentsSkillsDirectory() {
        runBlocking {
            val cwd = File(System.getProperty("java.io.tmpdir"), "recipe-test-${System.nanoTime()}").apply { mkdirs() }
            try {
                val store = RecipeStore()
                val spec = RecipeSpec(
                    id = "Daily-Brief",
                    name = "每日简报",
                    description = "每天早上汇总未读",
                    kind = RecipeKind.Background.wire,
                    status = RecipeStatus.Approved.wire,
                    body = "1. 收集未读\n2. 汇总",
                    keywords = listOf("早报"),
                    cron = "0 8 * * *",
                )
                assertTrue(store.save(cwd.path, spec))

                val skill = File(cwd, ".agents/skills/daily-brief/SKILL.md")
                assertTrue(skill.isFile)
                val text = skill.readText()
                assertTrue(text.startsWith("---"))
                assertTrue(text.contains("name: daily-brief"))
                assertTrue(text.contains("description: 每天早上汇总未读"))

                val loaded = store.list(cwd.path)
                assertEquals(1, loaded.size)
                assertEquals("每日简报", loaded.single().name)
                assertEquals(RecipeKind.Background, loaded.single().recipeKind)
                assertEquals(RecipeStatus.Approved, loaded.single().recipeStatus)
                assertEquals(listOf("早报"), loaded.single().keywords)

                assertTrue(store.delete(cwd.path, "Daily-Brief"))
                assertTrue(store.list(cwd.path).isEmpty())
            } finally {
                cwd.deleteRecursively()
            }
        }
    }
}