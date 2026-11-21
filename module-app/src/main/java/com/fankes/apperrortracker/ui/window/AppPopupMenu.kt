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
 * This file is created by fankes on 2026/11/16.
 */
package com.fankes.apperrortracker.ui.window

import android.content.Context
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.widget.PopupWindow
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.databinding.AdapterPopupMenuBinding
import com.fankes.apperrortracker.databinding.PopupMenuBinding
import com.highcapable.betterandroid.ui.component.adapter.factory.bindAdapter
import com.highcapable.betterandroid.ui.component.adapter.recycler.cosmetic.RecyclerCosmetic
import com.highcapable.betterandroid.ui.extension.component.base.toPx
import com.highcapable.betterandroid.ui.extension.view.layoutInflater
import androidx.appcompat.R as AppCompat_R

/**
 * 应用弹出菜单
 * @param context 当前实例
 * @param items 菜单项，文本资源 ID 与对应值
 * @param selectedItem 当前选中项，空时不显示选中状态
 * @param widthMatchedToAnchor 是否与锚点等宽
 * @param minWidthDp 菜单内容的最小宽度，单位 dp
 * @param onItemSelected 菜单项被点击的回调
 */
class AppPopupMenu<T>(
    context: Context,
    items: List<Pair<Int, T>>,
    selectedItem: T? = null,
    private val widthMatchedToAnchor: Boolean = false,
    minWidthDp: Int = 144,
    onItemSelected: (T) -> Unit
) : PopupWindow(context, null, AppCompat_R.attr.popupMenuStyle) {

    init {
        isFocusable = true
        isOutsideTouchable = true
        val menuBinding = PopupMenuBinding.inflate(context.layoutInflater)
        contentView = menuBinding.root
        menuBinding.menuList.apply {
            minimumWidth = minWidthDp.toPx(context)
            itemAnimator = null
            overScrollMode = View.OVER_SCROLL_NEVER
            bindAdapter<Pair<Int, T>>(RecyclerCosmetic.fromLinearVertical(context, rowSpacing = 4.toPx(context))) {
                onBindData { items }
                onBindItemView<AdapterPopupMenuBinding> { binding, (title, item), _ ->
                    binding.root.apply {
                        isSelected = item == selectedItem
                        setText(title)
                    }
                }
                onItemViewClick { _, (_, item), _ ->
                    onItemSelected(item)
                    dismiss()
                }
            }
        }
    }

    /**
     * 在锚点下方显示
     * @param anchor 锚点视图
     * @param gravity 水平对齐方式，默认与锚点末端对齐
     * @param verticalOffsetDp 与锚点的垂直间距，单位 dp
     */
    fun show(anchor: View, gravity: Int = Gravity.END, verticalOffsetDp: Int = 4) {
        contentView.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val backgroundPadding = Rect().also { background?.getPadding(it) }
        width = if (widthMatchedToAnchor) anchor.width
        else contentView.measuredWidth + backgroundPadding.left + backgroundPadding.right
        val horizontalGravity = Gravity.getAbsoluteGravity(gravity, anchor.layoutDirection) and Gravity.HORIZONTAL_GRAVITY_MASK
        @Suppress("RtlHardcoded")
        animationStyle = if (horizontalGravity == Gravity.RIGHT) R.style.Animation_AppErrorTracker_PopupMenu_Right
        else R.style.Animation_AppErrorTracker_PopupMenu_Left
        showAsDropDown(anchor, 0, verticalOffsetDp.toPx(anchor.context), gravity)
    }
}