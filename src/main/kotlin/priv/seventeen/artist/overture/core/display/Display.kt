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

import org.bukkit.configuration.ConfigurationSection
import priv.seventeen.artist.overture.util.ColorUtil

/**
 * 展示方案
 * 定义物品名称、描述和客户端渲染 NBT 的模板结构
 */
class Display(
    /** 展示方案 ID */
    val id: String,
    /** 原始配置 */
    val config: ConfigurationSection
) {

    /** 名称模板 */
    val structureName: StructureSingle = StructureSingle(config.getString("name")?.let { ColorUtil.colored(it) })

    /** 描述模板 */
    val structureLore: StructureList = StructureList(
        config.getStringList("lore").map { ColorUtil.colored(it) }
    )

    private val nbtTemplates: Map<String, NbtTemplate> = loadNbtTemplates()

    /** `nbt` 单值模板中使用的变量。 */
    val nbtSingleVariableNames: Set<String> = nbtTemplates.values
        .filterIsInstance<NbtTemplate.Text>()
        .flatMapTo(linkedSetOf()) { it.structure.variableNames }

    /** `nbt` 列表模板中使用的变量。 */
    val nbtListVariableNames: Set<String> = nbtTemplates.values
        .filterIsInstance<NbtTemplate.TextList>()
        .flatMapTo(linkedSetOf()) { it.structure.variableNames }

    /**
     * 构建展示产物
     * @param nameVars 单值变量
     * @param loreVars 列表变量
     */
    fun build(nameVars: Map<String, String>, loreVars: Map<String, List<String>>): DisplayProduct {
        val name = structureName.build(nameVars)
        // 创建可变副本用于展开消费
        val mutableLoreVars = loreVars.mapValues { it.value.toMutableList() }.toMutableMap()
        val lore = structureLore.build(mutableLoreVars)
        val nbt = nbtTemplates.mapValues { (_, template) ->
            when (template) {
                is NbtTemplate.Text -> DisplayNbtValue.Text(template.structure.build(nameVars) ?: "")
                is NbtTemplate.TextList -> DisplayNbtValue.TextList(
                    template.structure.build(
                        loreVars.mapValues { it.value.toMutableList() }.toMutableMap()
                    )
                )
            }
        }
        return DisplayProduct(name, lore, nbt)
    }

    private fun loadNbtTemplates(): Map<String, NbtTemplate> {
        val section = config.getConfigurationSection("nbt")
        if (section == null) {
            require(!config.contains("nbt")) { "$id.nbt 必须是配置节点" }
            return emptyMap()
        }
        return buildMap {
            section.getKeys(false).forEach { key ->
                val path = "$id.nbt.$key"
                val template = when (val raw = section.get(key)) {
                    is String -> NbtTemplate.Text(StructureSingle(ColorUtil.colored(raw)))
                    is List<*> -> {
                        val lines = raw.mapIndexed { index, value ->
                            require(value is String) {
                                "$path[$index] 必须是字符串"
                            }
                            ColorUtil.colored(value)
                        }
                        NbtTemplate.TextList(StructureList(lines))
                    }
                    else -> throw IllegalArgumentException("$path 必须是字符串或字符串列表")
                }
                put(key, template)
            }
        }
    }

    private sealed interface NbtTemplate {
        data class Text(val structure: StructureSingle) : NbtTemplate
        data class TextList(val structure: StructureList) : NbtTemplate
    }

    override fun toString(): String = "Display(id=$id)"
}
