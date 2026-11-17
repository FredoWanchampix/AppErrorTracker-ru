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
import android.view.MotionEvent
import android.view.View
import android.widget.PopupWindow
import androidx.recyclerview.widget.RecyclerView
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.databinding.AdapterPopupMenuBinding
import com.fankes.apperrortracker.databinding.PopupMenuBinding
import com.highcapable.betterandroid.ui.component.adapter.RecyclerAdapterBuilder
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
    minWidthDp: Int = 168,
    onItemSelected: (T) -> Unit
) : PopupWindow(context, null, AppCompat_R.attr.popupMenuStyle) {

    companion object {

        private const val SCREEN_MARGIN_DP = 8

        /**
         * 为列表创建长按菜单，在手指按下的位置显示
         * @param adapter 当前适配器构建器
         * @param recyclerView 当前列表
         * @param menu 根据当前条目及其视图创建菜单
         */
        fun <E> create(
            adapter: RecyclerAdapterBuilder<E>,
            recyclerView: RecyclerView,
            menu: (E, View) -> AppPopupMenu<*>
        ) {
            var touchX = 0
            var touchY = 0
            recyclerView.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
                override fun onInterceptTouchEvent(rv: RecyclerView, event: MotionEvent): Boolean {
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        touchX = event.rawX.toInt()
                        touchY = event.rawY.toInt()
                    }
                    return false
                }
            })
            adapter.onItemViewLongClick { itemView, entity, _ ->
                menu(entity, itemView).showAt(itemView, touchX, touchY)
                true
            }
        }
    }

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

    /**
     * 在屏幕指定位置显示，超出屏幕时调整位置
     * @param anchor 用于获取窗口的视图
     * @param x 屏幕 X 坐标
     * @param y 屏幕 Y 坐标
     */
    fun showAt(anchor: View, x: Int, y: Int) {
        val display = anchor.resources.displayMetrics
        val margin = SCREEN_MARGIN_DP.toPx(anchor.context)
        val padding = Rect().also { background?.getPadding(it) }
        contentView.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        width = contentView.measuredWidth + padding.left + padding.right
        height = contentView.measuredHeight + padding.top + padding.bottom
        val left = x.coerceIn(margin, (display.widthPixels - width - margin).coerceAtLeast(margin))
        val top = (if (y + height > display.heightPixels - margin) y - height else y).coerceAtLeast(margin)
        // popupMenuStyle 自带独立的 transition，触点菜单只使用窗口动画
        enterTransition = null
        exitTransition = null
        animationStyle = R.style.Animation_AppErrorTracker_PopupMenu
        showAtLocation(anchor, Gravity.NO_GRAVITY, left, top)
    }
}