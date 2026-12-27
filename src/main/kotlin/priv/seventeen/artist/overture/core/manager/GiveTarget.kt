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

import com.google.common.base.Ascii
import com.google.common.collect.HashMultiset
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.EventPriority
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import priv.seventeen.artist.blink.event.AutoListener
import priv.seventeen.artist.blink.lifecycle.Awake
import priv.seventeen.artist.blink.lifecycle.LifeCycle
import java.util.IdentityHashMap

/** 一次发放只认最初选中的在线连接，重连后即使 UUID 相同也不能接手。 */
internal class GiveTarget private constructor(val player: Player) {
    private val uuid = player.uniqueId
    private val name = player.name

    fun isCurrent(): Boolean {
        val server = player.server
        return server.isPrimaryThread && player.isOnline && player.uniqueId == uuid && player.name == name &&
            server.getPlayer(uuid) === player && server.getPlayerExact(name) === player &&
            GiveNameGuard.accepts(player)
    }

    companion object {
        fun named(input: String): GiveTarget? {
            if (!Bukkit.isPrimaryThread()) return null
            return resolve(input) { Bukkit.getPlayerExact(it) }
        }

        internal fun resolve(input: String, findExact: (String) -> Player?): GiveTarget? {
            // 账号由服务端验证。允许短英文名及其他登录模式的前缀，不截断或清洗输入。
            if (input.length !in 1..16 || input.any(::invalidCharacter)) return null
            val player = findExact(input) ?: return null
            // 只折叠英文字母的大小写，避免 Unicode 近似字符命中另一个账号。
            if (!Ascii.equalsIgnoreCase(input, player.name)) return null
            return GiveTarget(player).takeIf { it.isCurrent() }
        }

        private fun invalidCharacter(c: Char): Boolean =
            c == '§' || c.isWhitespace() || c.isISOControl() || c.isSurrogate() || c.category == CharCategory.FORMAT
    }
}

/** 精确名字索引只能返回一个连接。进退服事件只用于否决冲突，不用于选择收件人。 */
internal object GiveNameGuard {
    private val joined = IdentityHashMap<Player, String>()
    private val counts = HashMultiset.create<String>()

    @AutoListener(priority = EventPriority.LOWEST)
    fun onJoin(event: PlayerJoinEvent) {
        val player = event.player
        val name = Ascii.toLowerCase(player.name)
        if (joined.putIfAbsent(player, name) == null) counts.add(name)
    }

    @AutoListener(priority = EventPriority.MONITOR)
    fun onQuit(event: PlayerQuitEvent) {
        val name = joined.remove(event.player) ?: return
        counts.remove(name)
    }

    fun accepts(player: Player): Boolean {
        val name = Ascii.toLowerCase(player.name)
        // 热加载前已在线的玩家可能没有对应的加入事件，仍以 Bukkit 精确索引为准。
        return when (counts.count(name)) {
            0 -> true
            1 -> joined[player] == name
            else -> false
        }
    }

    @Awake(LifeCycle.DISABLE)
    fun clear() {
        joined.clear()
        counts.clear()
    }
}
