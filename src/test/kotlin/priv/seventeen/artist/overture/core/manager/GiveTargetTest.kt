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

package priv.seventeen.artist.overture.core.manager

import org.bukkit.Server
import org.bukkit.entity.Player
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import java.lang.reflect.Proxy
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class GiveTargetTest {
    private val names = mutableMapOf<String, Player>()
    private var primary = true
    private val sessions = mutableMapOf<UUID, Player>()
    private val server: Server = stub { method, args ->
        when (method) {
            "isPrimaryThread" -> primary
            "getPlayerExact" -> names[(args!!.single() as String).lowercase()]
            "getPlayer" -> sessions[args!!.single() as UUID]
            else -> error(method)
        }
    }

    private inner class Session(var name: String, var uuid: UUID = UUID.randomUUID()) {
        var online = true
        val player: Player = stub { method, _ ->
            when (method) {
                "getName" -> name
                "getUniqueId" -> uuid
                "getServer" -> server
                "isOnline" -> online
                else -> error(method)
            }
        }

        init {
            names[name.lowercase()] = player
            sessions[uuid] = player
        }
    }

    private fun named(input: String) = GiveTarget.resolve(input, server::getPlayerExact)

    @Test
    fun `matches only complete names and preserves the online UUID and spelling`() {
        val names = (1..16).map { "山".repeat(it) } + (1..16).map { "\u3400".repeat(it) } +
            listOf("女", "青松", "天地玄黄宇宙", "\u3400\u4dbf\u4e00\u9fff", "青松A_8", "Alice_01",
                "Abc", "1234567890ABC_12", "x", "ab", ".Bedrock")
        val players = names.reversed().map { Session(it) }
        for (expected in players) {
            val target = assertNotNull(named(expected.name.lowercase()))
            assertSame(expected.player, target.player)
            assertEquals(expected.uuid, target.player.uniqueId)
            assertEquals(expected.name, target.player.name)
            assertTrue(target.isCurrent())
        }
    }

    @Test
    fun `a missing short name never selects another account or a nickname`() {
        for (short in listOf("青", "青松", "㐀䶿", "青松A_8", "Alice")) {
            Session(short + "林")
            assertNull(named(short))
            val exact = Session(short)
            assertSame(exact.player, named(short)?.player)
            exact.online = false
            assertNull(named(short))
        }
    }

    @Test
    fun `invalid input never normalizes to a valid online account`() {
        listOf("青松", "Alice", "Kit", "山".repeat(16)).forEach { Session(it) }
        for (invalid in listOf("", " 青松", "青松 ", "青 松", "青松\t", "青\u0000松", "青\u200b松",
            "青松!", "青松§a", "青松/林", "青松𠀀", "𠀀", "山".repeat(17), "a".repeat(17), "Kit", "Alıce",
            "Ａlice", "@a", UUID.randomUUID().toString())) {
            assertNull(named(invalid), invalid)
        }
        for (invalid in listOf("a b", "青\n松", "青\u200b松", "青松§a", "𠀀", "山".repeat(17))) {
            Session(invalid)
            assertNull(named(invalid))
        }
    }

    @Test
    fun `a partial or inconsistent index hit cannot select another player`() {
        val first = Session("青松A")
        val target = assertNotNull(named("青松a"))
        for (input in listOf("青", "青松", "青松Ａ")) {
            assertNull(GiveTarget.resolve(input) { first.player })
        }
        Session("青松a")
        assertFalse(target.isCurrent())
        assertNull(GiveTarget.resolve("青松a") { first.player })
        names.clear()
        assertNull(named("青松A"))
    }

    @Test
    fun `two connections with the same name cannot be disambiguated by the last index write`() {
        try {
            for (name in listOf("青松", "青松A_8", "Alice")) {
                val first = Session(name)
                GiveNameGuard.onJoin(PlayerJoinEvent(first.player, null))
                GiveNameGuard.onJoin(PlayerJoinEvent(first.player, null))
                val original = assertNotNull(named(name))
                val second = Session(name.lowercase())
                GiveNameGuard.onJoin(PlayerJoinEvent(second.player, null))
                assertNull(named(name))
                assertNull(named(second.name))
                names[second.name] = first.player
                assertFalse(original.isCurrent())
                GiveNameGuard.onQuit(PlayerQuitEvent(second.player, null))
                assertSame(first.player, named(name)?.player)
                GiveNameGuard.onQuit(PlayerQuitEvent(first.player, null))
            }
        } finally {
            GiveNameGuard.clear()
        }
    }

    @Test
    fun `a named delivery must stay on the primary thread`() {
        val session = Session("青松")
        val target = assertNotNull(named(session.name))
        primary = false
        assertNull(named(session.name))
        assertFalse(target.isCurrent())
    }

    @Test
    fun `stale index and reconnected players cannot inherit a delivery`() {
        val session = Session("青松")
        val target = assertNotNull(named(session.name))
        sessions.clear()
        assertNull(named(session.name))
        assertFalse(target.isCurrent())
        val replacement = Session(session.name, session.uuid)
        assertSame(replacement.player, named(session.name)?.player)
        assertFalse(target.isCurrent())
    }

    @Test
    fun `changed identity or loss of local membership invalidates a named target`() {
        val session = Session("青松A")
        val target = assertNotNull(named("青松a"))
        session.name = "青松a"
        assertFalse(target.isCurrent())
        session.name = "青松A"
        val original = session.uuid
        session.uuid = UUID.randomUUID()
        assertFalse(target.isCurrent())
        session.uuid = original
        session.online = false
        assertFalse(target.isCurrent())
        session.online = true
        names.clear()
        assertFalse(target.isCurrent())
        Session(session.name)
        assertFalse(target.isCurrent())
    }

    private inline fun <reified T> stub(crossinline answer: (String, Array<out Any?>?) -> Any?): T =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, args ->
            answer(method.name, args)
        } as T
}
