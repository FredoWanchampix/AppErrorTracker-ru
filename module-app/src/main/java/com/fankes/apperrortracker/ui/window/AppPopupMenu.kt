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
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.PopupWindow
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.databinding.AdapterPopupMenuBinding
import com.fankes.apperrortracker.databinding.PopupMenuBinding
import com.fankes.apperrortracker.utils.factory.preserveItemOffsets
import com.highcapable.betterandroid.ui.component.adapter.RecyclerAdapterBuilder
import com.highcapable.betterandroid.ui.component.adapter.factory.bindAdapter
import com.highcapable.betterandroid.ui.component.adapter.recycler.cosmetic.RecyclerCosmetic
import com.highcapable.betterandroid.ui.extension.component.base.getColorCompat
import com.highcapable.betterandroid.ui.extension.component.base.getDrawableCompat
import com.highcapable.betterandroid.ui.extension.component.base.toPx
import com.highcapable.betterandroid.ui.extension.component.requireLifecycleOwner
import com.highcapable.betterandroid.ui.extension.component.runDelayed
import com.highcapable.betterandroid.ui.extension.view.layoutInflater
import kotlinx.coroutines.Job
import kotlin.math.roundToInt
import androidx.appcompat.R as AppCompat_R

/**
 * 应用弹出菜单
 * @param context 当前实例
 * @param items 菜单项，文本资源 ID 与对应值
 * @param widthMatchedToAnchor 是否将锚点宽度作为菜单的最小宽度
 * @param selectedItem 初始选中项，未启用多选且为空时仅执行菜单操作
 * @param minWidthDp 菜单内容的最小宽度，单位 dp
 * @param isMultiSelectEnabled 是否允许多选，启用后点击条目会切换选中状态
 * @param initialSelectedItems 多选模式下的其他初始选中项
 * @param itemText 按菜单项提供文本，为空时使用文本资源
 * @param dismissOnItemSelected 是否按回调结果关闭菜单，关闭此项后立即更新选中状态并回调，菜单保持打开
 * @param secondSection 可选的第二组菜单，两组之间显示分隔线，选中状态各自独立
 * @param onItemSelected 菜单项被点击的回调，返回 true 关闭菜单，返回 false 保持打开，多选时取消选中也会触发
 */
class AppPopupMenu<T>(
    context: Context,
    items: List<Pair<Int, T>>,
    private val widthMatchedToAnchor: Boolean = false,
    selectedItem: T? = null,
    minWidthDp: Int = 144,
    isMultiSelectEnabled: Boolean = false,
    initialSelectedItems: Set<T> = emptySet(),
    itemText: ((T) -> CharSequence)? = null,
    dismissOnItemSelected: Boolean = true,
    secondSection: Section<T>? = null,
    onItemSelected: (T) -> Boolean
) : PopupWindow(context, null, AppCompat_R.attr.popupMenuStyle) {

    companion object {

        private const val ITEM_CLICK_DISMISS_DELAY = 150L
        private const val SCREEN_MARGIN_DP = 8

        /**
         * 为列表创建长按菜单，在手指按下的位置显示，无触点时使用条目锚点
         * @param adapter 当前适配器构建器
         * @param recyclerView 当前列表
         * @param menu 根据当前条目创建菜单
         */
        fun <E> create(adapter: RecyclerAdapterBuilder<E>, recyclerView: RecyclerView, menu: (E) -> AppPopupMenu<*>) {
            var touchPoint: Point? = null
            recyclerView.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
                override fun onInterceptTouchEvent(rv: RecyclerView, event: MotionEvent): Boolean {
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> touchPoint = Point(event.rawX.toInt(), event.rawY.toInt())
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touchPoint = null
                    }
                    return false
                }
            })
            adapter.onItemViewLongClick { itemView, entity, _ ->
                val popup = menu(entity)
                val point = touchPoint
                if (point != null) popup.showAt(itemView, point.x, point.y) else popup.show(itemView)
                true
            }
        }
    }

    /**
     * 独立选择的菜单组，未启用多选且没有初始选中项时仅执行菜单操作
     * @param items 菜单项，文本资源 ID 与对应值
     * @param selectedItem 初始选中项
     * @param isMultiSelectEnabled 是否允许多选，启用后点击条目会切换选中状态
     * @param initialSelectedItems 多选模式下的其他初始选中项
     */
    data class Section<T>(
        val items: List<Pair<Int, T>>,
        val selectedItem: T? = null,
        val isMultiSelectEnabled: Boolean = false,
        val initialSelectedItems: Set<T> = emptySet()
    )

    init {
        val sections = listOfNotNull(Section(items, selectedItem, isMultiSelectEnabled, initialSelectedItems), secondSection)
        val menuItems = sections.flatMap { it.items }
        val selectedPositions = sections.mapIndexed { index, section ->
            val offset = if (index == 0) 0 else items.size
            mutableSetOf<Int>().apply {
                val initialPosition = section.items.indexOfFirst { section.selectedItem != null && it.second == section.selectedItem }
                if (initialPosition >= 0) add(offset + initialPosition)
                if (section.isMultiSelectEnabled) section.items.forEachIndexed { position, [_, item] ->
                    if (item in section.initialSelectedItems) add(offset + position)
                }
            }
        }

        fun sectionIndex(position: Int) = if (position < items.size) 0 else 1

        fun Section<T>.showsCheckmarks() = this.isMultiSelectEnabled || this.selectedItem != null

        isFocusable = true
        isOutsideTouchable = true
        val menuBinding = PopupMenuBinding.inflate(context.layoutInflater)
        val menuView = menuBinding.root
        val menuList = menuBinding.menuList
        contentView = menuView
        val showsCheckmarks = sections.any { it.showsCheckmarks() }
        var pendingPosition: Int? = null
        var pendingSelectionJob: Job? = null

        fun isPositionChecked(position: Int): Boolean {
            if (position !in menuItems.indices) return false
            val index = sectionIndex(position)
            val section = sections[index]
            val pending = pendingPosition
            return if (!section.isMultiSelectEnabled && pending != null && sectionIndex(pending) == index) position == pending
            else position in selectedPositions[index]
        }

        fun updateCheckmark(position: Int) {
            menuList.findViewHolderForAdapterPosition(position)?.itemView?.isActivated = isPositionChecked(position)
        }

        fun setCheckIcon(view: TextView, enabled: Boolean) {
            val checkIcon = if (enabled) context.getDrawableCompat(R.drawable.popup_menu_item_check).apply {
                val size = 20.toPx(context)
                setBounds(0, 0, size, size)
            } else null
            view.setCompoundDrawablesRelative(null, null, checkIcon, null)
        }

        menuView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit

            override fun onViewDetachedFromWindow(view: View) {
                val position = pendingPosition ?: return
                pendingSelectionJob?.cancel()
                pendingSelectionJob = null
                pendingPosition = null
                val index = sectionIndex(position)
                if (!sections[index].isMultiSelectEnabled && position !in selectedPositions[index]) {
                    updateCheckmark(position)
                    selectedPositions[index].firstOrNull()?.let(::updateCheckmark)
                }
            }
        })

        val selectionAccessibility = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.isSelected = host.isActivated
            }
        }
        // 用外层容器提供布局参数，并明确布局方向，让未挂接条目也能测出对钩占用的宽度
        val itemWidth = AdapterPopupMenuBinding.inflate(context.layoutInflater, menuView, false).root.run {
            layoutDirection = context.resources.configuration.layoutDirection
            // 先按条目的自然宽度测量文字、内边距和对钩，再确定列表的最小宽度
            sections.maxOf { section ->
                setCheckIcon(this, section.showsCheckmarks())
                section.items.maxOfOrNull { [title, item] ->
                    text = itemText?.invoke(item) ?: context.getText(title)
                    measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
                    measuredWidth
                } ?: 0
            }
        }
        menuList.apply {
            minimumWidth = maxOf(minWidthDp.toPx(context), itemWidth)
            itemAnimator = null
            if (showsCheckmarks) addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
                override fun onChildViewAttachedToWindow(view: View) {
                    view.isActivated = isPositionChecked(menuList.getChildAdapterPosition(view))
                }

                override fun onChildViewDetachedFromWindow(view: View) = Unit
            })
            val cosmetic = RecyclerCosmetic.fromLinearVertical(context, rowSpacing = 4.toPx(context))
            val hasDivider = items.isNotEmpty() && secondSection?.items?.isNotEmpty() == true
            val decoration = object : RecyclerView.ItemDecoration() {

                private val spacing = 8.toPx(context)
                private val inset = 15.toPx(context)
                private val thickness = 0.5f.toPx(context).roundToInt()
                private val paint = Paint().apply {
                    color = context.getColorCompat(R.color.colorTextGray)
                    alpha = (255 * 0.15f).roundToInt()
                }

                override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
                    cosmetic.itemDecoration.getItemOffsets(outRect, view, parent, state)
                    if (hasDivider && parent.getChildAdapterPosition(view) == items.lastIndex)
                        outRect.bottom = spacing * 2 + thickness
                }

                override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
                    if (!hasDivider) return
                    val view = parent.findViewHolderForAdapterPosition(items.lastIndex)?.itemView ?: return
                    val top = view.bottom + view.translationY + spacing
                    canvas.drawRect(
                        (parent.paddingLeft + inset).toFloat(), top,
                        (parent.width - parent.paddingRight - inset).toFloat(), top + thickness, paint
                    )
                }
            }
            bindAdapter<Pair<Int, T>>(RecyclerCosmetic.from(cosmetic.layoutManager, decoration).preserveItemOffsets()) {
                onBindData { menuItems }
                onBindItemView<AdapterPopupMenuBinding> { binding, [title, item], position ->
                    binding.root.apply {
                        val section = sections[sectionIndex(position.value)]
                        text = itemText?.invoke(item) ?: context.getText(title)
                        isActivated = isPositionChecked(position.value)
                        accessibilityDelegate = if (section.showsCheckmarks()) selectionAccessibility else null
                        setCheckIcon(this, section.showsCheckmarks())
                    }
                }
                onItemViewClick { view, [_, item], position ->
                    if (pendingPosition != null || !isShowing) return@onItemViewClick
                    val section = sections[sectionIndex(position)]
                    val selection = selectedPositions[sectionIndex(position)]
                    val isSingleSelection = !section.isMultiSelectEnabled && section.selectedItem != null
                    if (!section.showsCheckmarks()) {
                        if (onItemSelected(item) && dismissOnItemSelected) dismiss()
                        return@onItemViewClick
                    }
                    if (section.isMultiSelectEnabled) {
                        val isChecked = selection.add(position)
                        if (!isChecked) selection.remove(position)
                        view.isActivated = isChecked
                        if (!onItemSelected(item) || !dismissOnItemSelected || !isShowing) return@onItemViewClick
                    }

                    val previousPosition = if (isSingleSelection) selection.firstOrNull() else null
                    if (isSingleSelection && !dismissOnItemSelected) {
                        selection.clear()
                        selection.add(position)
                        view.isActivated = true
                        if (previousPosition != position) previousPosition?.let(::updateCheckmark)
                        onItemSelected(item)
                        return@onItemViewClick
                    }
                    pendingPosition = position
                    if (isSingleSelection) {
                        view.isActivated = true
                        if (previousPosition != position) previousPosition?.let(::updateCheckmark)
                    }
                    // 给水波纹留出扩散时间，多选回调已在切换对钩时执行
                    pendingSelectionJob = menuView.requireLifecycleOwner().runDelayed(ITEM_CLICK_DISMISS_DELAY) {
                        if (!isShowing) return@runDelayed
                        if (isSingleSelection) {
                            selection.clear()
                            selection.add(position)
                        }
                        val shouldDismiss = section.isMultiSelectEnabled || onItemSelected(item)
                        pendingSelectionJob = null
                        pendingPosition = null
                        if (shouldDismiss) dismiss()
                    }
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
        val minWidth = if (widthMatchedToAnchor) maxOf(width, anchor.width) else width
        width = maxOf(minWidth, contentView.measuredWidth + backgroundPadding.left + backgroundPadding.right)
        val horizontalGravity = Gravity.getAbsoluteGravity(gravity, anchor.layoutDirection) and Gravity.HORIZONTAL_GRAVITY_MASK
        @Suppress("RtlHardcoded")
        animationStyle = if (horizontalGravity == Gravity.RIGHT) R.style.Animation_AppErrorTracker_PopupMenu_Right
        else R.style.Animation_AppErrorTracker_PopupMenu_Left
        showAsDropDown(anchor, 0, verticalOffsetDp.toPx(anchor.context), gravity)
    }

    /**
     * 在屏幕指定位置显示，超出当前窗口可见区域时调整位置
     * @param anchor 用于获取窗口的视图
     * @param x 屏幕 X 坐标，单位 px
     * @param y 屏幕 Y 坐标，单位 px
     */
    fun showAt(anchor: View, x: Int, y: Int) {
        val frame = Rect().also { anchor.getWindowVisibleDisplayFrame(it) }
        val root = anchor.rootView
        val screenLocation = IntArray(2).also { root.getLocationOnScreen(it) }
        val windowLocation = IntArray(2).also { root.getLocationInWindow(it) }
        if (!frame.intersect(screenLocation[0], screenLocation[1], screenLocation[0] + root.width, screenLocation[1] + root.height)) return
        val margin = SCREEN_MARGIN_DP.toPx(anchor.context)
        frame.inset(minOf(margin, frame.width() / 2), minOf(margin, frame.height() / 2))
        val padding = Rect().also { background?.getPadding(it) }
        contentView.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        width = (contentView.measuredWidth + padding.left + padding.right).coerceAtMost(frame.width())
        height = (contentView.measuredHeight + padding.top + padding.bottom).coerceAtMost(frame.height())
        val left = x.coerceIn(frame.left, frame.right - width)
        val top = (if (y + height > frame.bottom) y - height else y).coerceIn(frame.top, frame.bottom - height)
        // popupMenuStyle 自带独立的 transition，触点菜单只使用窗口动画
        enterTransition = null
        exitTransition = null
        animationStyle = R.style.Animation_AppErrorTracker_PopupMenu
        showAtLocation(anchor, Gravity.NO_GRAVITY, left - screenLocation[0] + windowLocation[0], top - screenLocation[1] + windowLocation[1])
    }
}