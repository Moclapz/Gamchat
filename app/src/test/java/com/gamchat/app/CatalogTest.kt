package com.gamchat.app

import com.gamchat.app.data.Languages
import com.gamchat.app.models.CatalogFile
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CatalogTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun catalog(): CatalogFile {
        val file = listOf(
            File("src/main/assets/model_catalog.json"),
            File("app/src/main/assets/model_catalog.json"),
        ).firstOrNull { it.exists() } ?: error("model_catalog.json not found")
        return json.decodeFromString(CatalogFile.serializer(), file.readText())
    }

    @Test
    fun catalogParsesAndIdsAreUnique() {
        val packs = catalog().packs
        assertTrue(packs.isNotEmpty())
        assertEquals(packs.size, packs.map { it.id }.toSet().size)
    }

    @Test
    fun publishedFilesDeclarePathUrlAndChecksum() {
        catalog().packs.filter { it.available }.forEach { pack ->
            assertTrue("${pack.id} has no files", pack.files.isNotEmpty())
            pack.files.forEach { file ->
                assertTrue("${pack.id}: empty path", file.path.isNotBlank())
                assertTrue("${pack.id}: empty url", file.url.isNotBlank())
                assertTrue("${pack.id}: empty sha256", file.sha256.isNotBlank())
            }
        }
    }

    @Test
    fun everyPackLanguageExists() {
        catalog().packs.forEach { pack ->
            assertTrue(
                "unknown language ${pack.language} in ${pack.id}",
                Languages.all.any { it.code == pack.language },
            )
        }
    }
}
