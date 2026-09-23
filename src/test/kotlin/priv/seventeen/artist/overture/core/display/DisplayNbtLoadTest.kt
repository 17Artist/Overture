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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DisplayNbtLoadTest {
    @Test
    fun `renders isolated nbt for one hundred concurrent contexts`() {
        val yaml = YamlConfiguration()
        yaml.loadFromString(
            """
            load:
              name: "<item_name>"
              lore:
                - "<item_desc...>"
              nbt:
                title: "<item_name>"
                description:
                  - "<item_desc...>"
                  - "player=<player_id>"
            """.trimIndent()
        )
        val display = Display("load", requireNotNull(yaml.getConfigurationSection("load")))
        val users = 100
        val rendersPerUser = 1_000
        val executor = Executors.newFixedThreadPool(users)
        val ready = CountDownLatch(users)
        val start = CountDownLatch(1)
        val startedAt = System.nanoTime()

        val futures = (0 until users).map { user ->
            executor.submit {
                ready.countDown()
                start.await()
                repeat(rendersPerUser) { iteration ->
                    val playerId = "$user-$iteration"
                    val product = display.build(
                        nameVars = mapOf("item_name" to "物品-$playerId"),
                        loreVars = mapOf(
                            "item_desc" to listOf("说明-$playerId", "固定行"),
                            "player_id" to listOf(playerId)
                        )
                    )
                    val root = ItemTag()
                    DisplayNbtWriter.write(root, product.nbt)
                    val render = root.getCompound(DisplayNbtWriter.ROOT_KEY)
                    assertEquals("物品-$playerId", render.getString("title"))
                    assertEquals(
                        listOf("说明-$playerId", "固定行", "player=$playerId"),
                        render.getTagList("description").map { it.asString() }
                    )
                }
            }
        }

        assertTrue(ready.await(10, TimeUnit.SECONDS), "100 个模拟上下文未能按时就绪")
        start.countDown()
        futures.forEach { it.get(30, TimeUnit.SECONDS) }
        executor.shutdown()
        assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS))

        val elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)
        println("Display NBT load: ${users * rendersPerUser} renders, 100 contexts, ${elapsedMillis}ms")
    }
}
