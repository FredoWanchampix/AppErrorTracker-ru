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
 * This file is created by fankes on 2026/10/26.
 */

package com.fankes.apperrortracker.ui.window

import android.content.Context
import android.graphics.Rect
import android.view.Gravity
import android.view.Menu
import android.view.MenuInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.PopupWindow
import android.widget.TextView
import androidx.annotation.MenuRes
import androidx.core.view.get
import androidx.core.view.size
import androidx.recyclerview.widget.RecyclerView
import com.fankes.apperrortracker.R
import com.highcapable.betterandroid.ui.component.adapter.RecyclerAdapterBuilder
import com.highcapable.betterandroid.ui.extension.component.base.getColorStateListCompat
import com.highcapable.betterandroid.ui.extension.component.base.getDrawableCompat
import com.highcapable.betterandroid.ui.extension.component.base.toPx

/**
 * 上下文菜单弹窗
 *
 * 用于替代系统的长按上下文菜单，菜单项从 [menuRes] 读取
 * @param context 当前实例
 * @param menuRes 菜单资源 ID
 * @param onPrepare 显示前调整菜单项
 * @param onItemSelected 菜单项被点击的回调，参数为菜单项 ID
 */
class ContextPopupMenu(
    context: Context,
    @MenuRes menuRes: Int,
    onPrepare: (Menu) -> Unit = {},
    onItemSelected: (itemId: Int) -> Unit
) : PopupWindow(context) {

    companion object {

        /** 弹窗距离屏幕边缘的最小间距 */
        private const val SCREEN_MARGIN_DP = 8

        /** 弹窗最小宽度 */
        private const val MIN_WIDTH_DP = 168

        /**
         * 为列表创建长按上下文菜单，弹窗出现在手指按下的位置
         * @param adapter 当前适配器构建器
         * @param recyclerView 当前列表
         * @param menuRes 菜单资源 ID
         * @param onPrepare 显示前调整菜单项，参数为菜单和当前条目
         * @param onItemSelected 菜单项被点击的回调，参数为菜单项 ID 和当前条目
         */
        fun <E> create(
            adapter: RecyclerAdapterBuilder<E>,
            recyclerView: RecyclerView,
            @MenuRes menuRes: Int,
            onPrepare: (menu: Menu, entity: E) -> Unit = { _, _ -> },
            onItemSelected: (itemId: Int, entity: E) -> Unit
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
                ContextPopupMenu(itemView.context, menuRes, onPrepare = { onPrepare(it, entity) }) { onItemSelected(it, entity) }.show(itemView, touchX, touchY)
                true
            }
        }
    }

    init {
        isFocusable = true
        isOutsideTouchable = true
        elevation = 8.toPx(context).toFloat()
        // 不是下拉弹窗时系统默认没有动画，需要手动指定
        animationStyle = R.style.Animation_AppErrorTracker_PopupMenu
        setBackgroundDrawable(context.getDrawableCompat(R.drawable.popup_menu_background))
        val menu = PopupMenu(context, View(context)).menu.also {
            MenuInflater(context).inflate(menuRes, it)
            onPrepare(it)
        }
        contentView = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            minimumWidth = MIN_WIDTH_DP.toPx(context)
            (0 until menu.size).forEach { index ->
                menu[index].takeIf { it.isVisible }?.also { item ->
                    addView(TextView(context).apply {
                        text = item.title
                        textSize = 15f
                        gravity = Gravity.CENTER_VERTICAL or Gravity.START
                        isSingleLine = true
                        setPadding(12.toPx(context), 10.toPx(context), 12.toPx(context), 10.toPx(context))
                        setTextColor(context.getColorStateListCompat(R.color.popup_menu_item_text))
                        background = context.getDrawableCompat(R.drawable.popup_menu_item_background)
                        setOnClickListener {
                            dismiss()
                            onItemSelected(item.itemId)
                        }
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        .apply { if (index > 0) topMargin = 2.toPx(context) })
                }
            }
        }
        width = ViewGroup.LayoutParams.WRAP_CONTENT
        height = ViewGroup.LayoutParams.WRAP_CONTENT
    }

    /**
     * 在屏幕指定位置显示，超出屏幕时会自动调整位置
     * @param anchor 用于获取窗口的任意视图
     * @param x 屏幕 X 坐标
     * @param y 屏幕 Y 坐标
     */
    fun show(anchor: View, x: Int, y: Int) {
        val context = anchor.context
        val display = anchor.resources.displayMetrics
        val margin = SCREEN_MARGIN_DP.toPx(context)
        val padding = Rect().also { background?.getPadding(it) }
        contentView.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val menuWidth = contentView.measuredWidth + padding.left + padding.right
        val menuHeight = contentView.measuredHeight + padding.top + padding.bottom
        val left = x.coerceIn(margin, (display.widthPixels - menuWidth - margin).coerceAtLeast(margin))
        val top = (if (y + menuHeight > display.heightPixels - margin) y - menuHeight else y).coerceAtLeast(margin)
        showAtLocation(anchor, Gravity.NO_GRAVITY, left, top)
    }
}