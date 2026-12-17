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
 * This file is created by fankes on 2026/11/25.
 */
package com.fankes.apperrortracker.ui.widget

import android.animation.ValueAnimator
import android.view.View
import androidx.core.animation.doOnEnd
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.RecyclerView
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.databinding.AdapterHistoryFilterBinding
import com.fankes.apperrortracker.utils.factory.preserveItemOffsets
import com.highcapable.betterandroid.ui.component.adapter.factory.bindAdapter
import com.highcapable.betterandroid.ui.component.adapter.recycler.cosmetic.RecyclerCosmetic
import com.highcapable.betterandroid.ui.component.adapter.recycler.layoutmanager.LinearLayoutManager
import com.highcapable.betterandroid.ui.extension.component.base.toPx
import com.highcapable.betterandroid.ui.extension.view.LayoutParamsWrapContent
import com.highcapable.betterandroid.ui.extension.view.layoutManager
import com.highcapable.betterandroid.ui.extension.view.parent

/**
 * 横向筛选摘要栏，共用 Chip 样式、间距和显隐动画
 * @param summary 摘要栏容器
 * @param listView 条件列表
 * @param onClick 点击任意条件时打开筛选面板
 */
class FilterSummary(private val summary: View, private val listView: RecyclerView, onClick: () -> Unit) {

    /**
     * 摘要条件，以稳定标识进行差分
     */
    data class Item(val key: String, val label: String)

    private var animator: ValueAnimator? = null
    private var isVisible = false
    private var hasItems = false
    private var isClosed = false
    private var pendingScroll = false

    private val adapter = listView.bindAdapter<Item>(
        RecyclerCosmetic.fromLinearHorizontal(summary.context, right = 10.toPx(summary.context), lastRight = 0).preserveItemOffsets()
    ) {
        onBindDiffer(
            areItemsTheSame = { old, new -> old.key == new.key },
            areContentsTheSame = { old, new -> old == new }
        )
        onBindItemView<AdapterHistoryFilterBinding> { row, item, _ ->
            row.filterButton.text = item.label
            row.filterButton.isCheckable = false
            row.filterButton.contentDescription = "${summary.context.getString(R.string.filter_by_condition)}: ${item.label}"
        }
        onItemViewClick { _, _, _ -> onClick() }
    }

    init {
        listView.itemAnimator = null
    }

    /** 更新条件，新条件生效时可将摘要滚回首位 */
    fun submit(items: List<Item>, scrollToStart: Boolean = false) {
        if (isClosed) return
        hasItems = items.isNotEmpty()
        if (!hasItems) {
            // 收起时保留已绑定的条目，淡出完成前不清空内容
            show(false)
            pendingScroll = false
            return
        }
        pendingScroll = pendingScroll || scrollToStart
        adapter.submitList(items) {
            if (isClosed || !hasItems) return@submitList
            // 末项间距依赖条目总数，尾部增删不会自动刷新前一项的装饰缓存
            listView.invalidateItemDecorations()
            if (pendingScroll) {
                listView.stopScroll()
                listView.layoutManager<LinearLayoutManager>()?.scrollToPositionWithOffset(0, 0)
                pendingScroll = false
            }
            show(true)
        }
    }

    /** 页面关闭时停止摘要动画及异步提交回调 */
    fun release() {
        isClosed = true
        animator?.removeAllListeners()
        animator?.cancel()
        animator = null
    }

    private fun show(visible: Boolean) {
        if (isVisible == visible) return
        isVisible = visible
        animator?.removeAllListeners()
        animator?.cancel()
        animator = null
        val parent = summary.parent()
        if (!parent.isLaidOut) {
            summary.isVisible = visible
            return
        }
        val startHeight = if (summary.isVisible) summary.height else 0
        val startAlpha = if (summary.isVisible) summary.alpha else 0f
        // 外层高度动画不能压缩列表，否则 RecyclerView 会缓存被压扁的 Chip 尺寸
        if (visible) {
            listView.measure(
                View.MeasureSpec.makeMeasureSpec(
                    parent.width - parent.paddingLeft - parent.paddingRight - summary.paddingLeft - summary.paddingRight,
                    View.MeasureSpec.EXACTLY
                ),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            listView.updateLayoutParams { height = listView.measuredHeight }
        } else listView.updateLayoutParams { height = listView.height }
        val endHeight = if (visible) {
            summary.measure(
                View.MeasureSpec.makeMeasureSpec(parent.width - parent.paddingLeft - parent.paddingRight, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            summary.measuredHeight
        } else 0
        summary.updateLayoutParams { height = startHeight }
        summary.alpha = startAlpha
        summary.isVisible = true
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 200L
            addUpdateListener {
                val progress = it.animatedValue as Float
                summary.updateLayoutParams { height = (startHeight + (endHeight - startHeight) * progress).toInt() }
                summary.alpha = startAlpha + ((if (visible) 1f else 0f) - startAlpha) * progress
            }
            doOnEnd {
                summary.isVisible = visible
                summary.updateLayoutParams { height = LayoutParamsWrapContent }
                listView.updateLayoutParams { height = LayoutParamsWrapContent }
                summary.alpha = 1f
                animator = null
            }
        }.also { it.start() }
    }
}