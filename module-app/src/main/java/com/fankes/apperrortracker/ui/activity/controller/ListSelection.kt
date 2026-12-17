/*
 * AppErrorTracker - Track app errors in the system.
 * Copyright (C) 2017 Fankes Studio(qzmmcn@163.com)
 * https://github.com/KitsunePie/AppErrorTracker
 *
 * This software is non-free but opensource software: you can redistribute it
 * and/or modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either
 * version 3 of the License, or any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * and eula along with this software.  If not, see
 * <https://www.gnu.org/licenses/>
 *
 * This file is created by fankes on 2026/11/22.
 */
package com.fankes.apperrortracker.ui.activity.controller

import android.view.View
import android.widget.CompoundButton
import androidx.core.view.isVisible
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.ui.window.AppPopupMenu

/**
 * 按条目标识记录列表多选状态，保留选中时的条目数据
 * @param keyOf 获取条目标识
 */
class ListSelection<K : Any, E : Any>(private val keyOf: (E) -> K) {

    private var selected = mutableMapOf<K, E>()

    /** 当前是否处于多选模式，退出时清空选择 */
    var isActive = false
        set(value) {
            field = value
            if (!value) clear()
        }

    /** 当前选中的条目数量 */
    val count get() = selected.size

    /** 当前选中的条目 */
    val items get() = selected.values.toList()

    /** 选择或取消选择单个条目 */
    fun toggle(item: E) {
        val key = keyOf(item)
        if (selected.remove(key) == null) selected[key] = item
    }

    /** 查询指定条目是否已选中 */
    fun contains(item: E) = keyOf(item) in selected

    /** 选中条目或更新其快照，不影响其他选择 */
    fun select(item: E) {
        selected[keyOf(item)] = item
    }

    /** 更新选择框及条目的选中状态，可指定临时勾选状态 */
    fun bind(row: View, button: CompoundButton, item: E, isChecked: Boolean = contains(item)) {
        val isSelected = isActive && isChecked
        button.isVisible = isActive
        button.isChecked = isSelected
        row.isSelected = isSelected
    }

    /** 交换已选择的条目，不改变双方的多选模式 */
    fun swapWith(other: ListSelection<K, E>) {
        val previous = selected
        selected = other.selected
        other.selected = previous
    }

    /** 清空已选择的条目 */
    fun clear() = selected.clear()

    /** 保留当前数据中仍然存在的条目 */
    fun retainKeys(keys: Set<K>) {
        selected.keys.retainAll(keys)
    }

    /** 显示多选菜单，全选和反选作用于当前列表 */
    fun showMenu(anchor: View, listItems: () -> List<E>, onChanged: () -> Unit) = showMenu(anchor) { action ->
        when (action) {
            R.string.select_all -> selected.putAll(listItems().associateBy(keyOf))
            R.string.deselect_all -> clear()
            R.string.invert_selection -> listItems().forEach(::toggle)
        }
        onChanged()
    }

    /** 显示同一组多选菜单，由调用方处理操作范围 */
    fun showMenu(anchor: View, onAction: (Int) -> Unit) {
        val items = listOf(R.string.select_all, R.string.deselect_all, R.string.invert_selection).map { it to it }
        AppPopupMenu(anchor.context, items, minWidthDp = 0) {
            onAction(it)
            true
        }.show(anchor, verticalOffsetDp = 16)
    }
}