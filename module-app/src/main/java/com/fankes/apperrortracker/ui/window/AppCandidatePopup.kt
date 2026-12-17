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
 * This file is created by fankes on 2026/11/23.
 */
package com.fankes.apperrortracker.ui.window

import android.content.Context
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.widget.PopupWindow
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.RecyclerView
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.databinding.PopupMenuBinding
import com.fankes.apperrortracker.utils.factory.preserveItemOffsets
import com.highcapable.betterandroid.ui.component.adapter.factory.bindAdapter
import com.highcapable.betterandroid.ui.component.adapter.recycler.cosmetic.RecyclerCosmetic
import com.highcapable.betterandroid.ui.component.adapter.recycler.factory.scrollToFirstPosition
import com.highcapable.betterandroid.ui.component.adapter.viewholder.delegate.base.ViewHolderDelegate
import com.highcapable.betterandroid.ui.extension.component.base.toPx
import com.highcapable.betterandroid.ui.extension.component.requireHostActivity
import com.highcapable.betterandroid.ui.extension.component.requireLifecycleOwner
import com.highcapable.betterandroid.ui.extension.component.runDelayed
import com.highcapable.betterandroid.ui.extension.view.LayoutParamsMatchParent
import com.highcapable.betterandroid.ui.extension.view.layoutInflater
import kotlinx.coroutines.Job
import androidx.appcompat.R as AppCompat_R

/**
 * 吸附在输入框下方、不抢占输入焦点的候选列表
 * @param context 当前实例
 * @param anchor 输入框锚点，候选窗口与其同宽
 * @param delegate 调用方提供的条目布局
 * @param maxCandidates 候选数量上限，默认为 5，必须大于 0
 * @param onBindItem 绑定候选条目
 * @param onSelected 选择候选项
 * @param onLoadMore 滚动到底部或列表未填满时请求下一页
 * @param onDismissed 候选窗口关闭
 */
class AppCandidatePopup<T, VD : Any>(
    context: Context,
    private val anchor: View,
    delegate: ViewHolderDelegate<VD>,
    val maxCandidates: Int = 5,
    onBindItem: (VD, T) -> Unit,
    private val onSelected: (T) -> Unit,
    private val onLoadMore: () -> Unit,
    onDismissed: () -> Unit = {}
) : PopupWindow(context, null, AppCompat_R.attr.popupMenuStyle) {

    private companion object {
        const val MAX_HEIGHT_DP = 280
        const val ITEM_CLICK_DELAY_MS = 150L
    }

    private val binding = PopupMenuBinding.inflate(context.layoutInflater)
    private val windowRoot = context.requireHostActivity().window.decorView
    private var submissionId = 0
    private var selectedPosition = RecyclerView.NO_POSITION
    private var isSelectionPending = false
    private var clickJob: Job? = null
    private val layoutListener = ViewTreeObserver.OnGlobalLayoutListener { if (isShowing) show() }

    private val adapter = binding.menuList.bindAdapter<T>(
        RecyclerCosmetic.fromLinearVertical(context, rowSpacing = 4.toPx(context)).preserveItemOffsets()
    ) {
        onBindDiffer(areItemsTheSame = { old, new -> old == new }, areContentsTheSame = { old, new -> old == new })
        onBindItemView(delegate) { itemView, item, position ->
            onBindItem(itemView, item)
            delegate.getView(itemView).apply {
                isSelected = position.value == selectedPosition
                background?.jumpToCurrentState()
            }
        }
        onItemViewClick { _, item, position ->
            if (clickJob == null && isShowing && !isSelectionPending && selectedPosition != RecyclerView.NO_POSITION) {
                selectPosition(position)
                clickJob = anchor.requireLifecycleOwner().runDelayed(ITEM_CLICK_DELAY_MS) {
                    clickJob = null
                    onSelected(item)
                    dismiss()
                }
            }
        }
    }

    init {
        require(maxCandidates > 0) { "maxCandidates must be greater than 0" }
        contentView = binding.root
        isFocusable = false
        isOutsideTouchable = true
        inputMethodMode = INPUT_METHOD_NEEDED
        animationStyle = R.style.Animation_AppErrorTracker_PopupMenu_Left
        binding.menuList.apply {
            updateLayoutParams { width = LayoutParamsMatchParent }
            itemAnimator = null
            addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
                override fun onChildViewAttachedToWindow(view: View) {
                    view.isSelected = getChildAdapterPosition(view) == selectedPosition
                    view.background?.jumpToCurrentState()
                }

                override fun onChildViewDetachedFromWindow(view: View) = Unit
            })
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    if (dy > 0 && this@AppCandidatePopup.adapter.itemCount < maxCandidates && !recyclerView.canScrollVertically(1))
                        onLoadMore()
                }
            })
        }
        setOnDismissListener {
            clickJob?.cancel()
            clickJob = null
            anchor.viewTreeObserver.removeOnGlobalLayoutListener(layoutListener)
            if (anchor.rootView !== windowRoot) windowRoot.viewTreeObserver.removeOnGlobalLayoutListener(layoutListener)
            onDismissed()
        }
    }

    /** 提交候选快照；新查询可要求滚动到首项 */
    fun submitItems(items: List<T>, scrollToTop: Boolean = false) {
        val id = ++submissionId
        adapter.submitList(items.take(maxCandidates)) {
            if (id != submissionId || !anchor.isAttachedToWindow) return@submitList
            if (items.isEmpty()) dismiss()
            else {
                isSelectionPending = false
                if (scrollToTop || !isShowing || selectedPosition !in 0 until adapter.itemCount) selectPosition(0)
                // 换序不一定触发条目重新绑定，统一按新位置更新选中状态
                adapter.wrapper.notifyItemRangeChanged(0, adapter.itemCount, selectedPosition)
                if (scrollToTop) binding.menuList.scrollToFirstPosition()
                show()
                binding.menuList.post {
                    if (id == submissionId && isShowing && adapter.itemCount < maxCandidates && !binding.menuList.canScrollVertically(1))
                        onLoadMore()
                }
            }
        }
    }

    /** 查询变化时暂停候选回填，保留高亮直到新候选提交 */
    fun invalidateSelection() {
        submissionId++
        clickJob?.cancel()
        clickJob = null
        isSelectionPending = true
    }

    /** 切换当前候选，返回是否已处理 */
    fun moveSelection(offset: Int): Boolean {
        if (!isShowing || isSelectionPending || selectedPosition == RecyclerView.NO_POSITION || clickJob != null) return false
        selectPosition((selectedPosition + offset).coerceIn(0, adapter.itemCount - 1))
        binding.menuList.scrollToPosition(selectedPosition)
        return true
    }

    /** 回填当前选中的候选，返回是否已处理 */
    fun confirmSelection(): Boolean {
        if (!isShowing || isSelectionPending || selectedPosition == RecyclerView.NO_POSITION) return false
        if (clickJob != null) return true
        val item = adapter.differ?.currentList?.getOrNull(selectedPosition) ?: return false
        onSelected(item)
        dismiss()
        return true
    }

    override fun dismiss() {
        invalidateSelection()
        selectPosition(RecyclerView.NO_POSITION)
        // 关闭候选并使尚未提交的列表结果失效
        super.dismiss()
    }

    private fun selectPosition(position: Int) {
        val previous = selectedPosition
        if (previous == position) return
        selectedPosition = position
        binding.menuList.findViewHolderForAdapterPosition(previous)?.itemView?.apply {
            isSelected = false
            background?.jumpToCurrentState()
        }
        binding.menuList.findViewHolderForAdapterPosition(position)?.itemView?.apply {
            isSelected = position != RecyclerView.NO_POSITION
            background?.jumpToCurrentState()
        }
    }

    private fun show() {
        if (!anchor.isAttachedToWindow || anchor.width == 0) return
        // 对话框自身可能完全位于键盘上方，其可见区域不能表示下拉窗口可用的屏幕范围
        val frame = Rect().also(windowRoot::getWindowVisibleDisplayFrame)
        val location = IntArray(2).also(anchor::getLocationOnScreen)
        // 只使用输入框下方且未被键盘遮挡的空间，避免下拉窗口翻到输入框上方
        val available = (frame.bottom - location[1] - anchor.height).coerceAtLeast(0)
        val padding = Rect().also { background?.getPadding(it) }
        val contentWidth = (anchor.width - padding.left - padding.right).coerceAtLeast(0)
        val contentHeight = (minOf(available, MAX_HEIGHT_DP.toPx(anchor.context)) - padding.top - padding.bottom).coerceAtLeast(0)
        if (contentWidth == 0 || contentHeight == 0) return dismiss()
        contentView.measure(
            View.MeasureSpec.makeMeasureSpec(contentWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(contentHeight, View.MeasureSpec.AT_MOST)
        )
        val popupHeight = contentView.measuredHeight + padding.top + padding.bottom
        if (isShowing) {
            if (width != anchor.width || height != popupHeight) update(anchor, 0, 0, anchor.width, popupHeight)
        } else {
            width = anchor.width
            height = popupHeight
            anchor.viewTreeObserver.addOnGlobalLayoutListener(layoutListener)
            if (anchor.rootView !== windowRoot) windowRoot.viewTreeObserver.addOnGlobalLayoutListener(layoutListener)
            showAsDropDown(anchor, 0, 0, Gravity.START)
        }
    }
}