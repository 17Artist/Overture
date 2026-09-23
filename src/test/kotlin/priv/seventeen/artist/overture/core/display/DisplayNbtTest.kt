/*
 * Copyright 2026 17Artist
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package priv.seventeen.artist.overture.core.display

import org.bukkit.configuration.file.YamlConfiguration
import priv.seventeen.artist.asteroid.item.ItemTag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DisplayNbtTest {
    @Test
    fun `renders scalar and list values into render nbt`() {
        val display = display(
            """
            name: "<item_name>"
            lore:
              - "<example:item_desc...>"
            nbt:
              title: "&b<item_name>"
              description:
                - "<example:item_desc...>"
                - "&7等级: <level>"
            """.trimIndent()
        )

        assertEquals(setOf("item_name"), display.nbtSingleVariableNames)
        assertEquals(setOf("example:item_desc", "level"), display.nbtListVariableNames)

        val product = display.build(
            nameVars = mapOf("item_name" to "星界长剑"),
            loreVars = mapOf(
                "example:item_desc" to listOf("第一行", "第二行"),
                "level" to listOf("12")
            )
        )

        assertEquals(DisplayNbtValue.Text("§b星界长剑"), product.nbt["title"])
        assertEquals(
            DisplayNbtValue.TextList(listOf("第一行", "第二行", "§7等级: 12")),
            product.nbt["description"]
        )

        val root = ItemTag().apply {
            putCompound("render", ItemTag().apply { putString("stale", "old") })
            putString("kept", "value")
        }
        DisplayNbtWriter.write(root, product.nbt)

        val render = root.getCompound("render")
        assertEquals("§b星界长剑", render.getString("title"))
        assertEquals(
            listOf("第一行", "第二行", "§7等级: 12"),
            render.getTagList("description").map { it.asString() }
        )
        assertFalse("stale" in render)
        assertEquals("value", root.getString("kept"))
    }

    @Test
    fun `removes stale render root when display has no nbt`() {
        val root = ItemTag().apply {
            putCompound("render", ItemTag().apply { putString("stale", "old") })
        }

        DisplayNbtWriter.write(root, emptyMap())

        assertFalse("render" in root)
    }

    @Test
    fun `rejects unsupported nbt value types during display load`() {
        val error = assertFailsWith<IllegalArgumentException> {
            display(
                """
                nbt:
                  amount: 3
                """.trimIndent()
            )
        }

        assertTrue(error.message.orEmpty().contains("test.nbt.amount"))
    }

    @Test
    fun `rejects scalar nbt root during display load`() {
        val error = assertFailsWith<IllegalArgumentException> {
            display("nbt: invalid")
        }

        assertTrue(error.message.orEmpty().contains("test.nbt"))
    }

    private fun display(source: String): Display {
        val yaml = YamlConfiguration()
        yaml.loadFromString("test:\n${source.prependIndent("  ")}")
        return Display("test", requireNotNull(yaml.getConfigurationSection("test")))
    }
}
