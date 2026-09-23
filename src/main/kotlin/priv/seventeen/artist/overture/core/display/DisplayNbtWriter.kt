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

import priv.seventeen.artist.asteroid.item.ItemTag
import priv.seventeen.artist.asteroid.item.ItemTagData
import priv.seventeen.artist.asteroid.item.ItemTagList

/** 把展示方案的 NBT 产物同步到物品根节点。 */
internal object DisplayNbtWriter {
    const val ROOT_KEY = "render"

    fun write(target: ItemTag, values: Map<String, DisplayNbtValue>) {
        if (values.isEmpty()) {
            target.remove(ROOT_KEY)
            return
        }

        val render = ItemTag()
        values.forEach { (key, value) ->
            when (value) {
                is DisplayNbtValue.Text -> render.putString(key, value.value)
                is DisplayNbtValue.TextList -> {
                    val list = ItemTagList()
                    value.values.forEach { list.add(ItemTagData.of(it)) }
                    render.putList(key, list)
                }
            }
        }
        target.putCompound(ROOT_KEY, render)
    }
}
