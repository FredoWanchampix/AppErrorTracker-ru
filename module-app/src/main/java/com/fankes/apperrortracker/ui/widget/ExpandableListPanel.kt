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
 * This file is created by fankes on 2026/11/21.
 */
package com.fankes.apperrortracker.ui.widget

import android.animation.ValueAnimator
import android.view.View
import androidx.core.animation.doOnEnd
import androidx.core.view.doOnNextLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.RecyclerView
import com.highcapable.betterandroid.ui.extension.view.LayoutParamsWrapContent
import android.R as Android_R

/**
 * 列表卡片内的展开面板，同步调整内容高度和箭头角度
 * @param listView 面板所在列表
 * @param row 列表条目
 * @param content 可展开的内容容器
 * @param arrow 展开指示箭头
 * @param shouldExpand 判断当前绑定的条目是否展开
 */
class ExpandableListPanel<K : Any>(
    private val listView: RecyclerView,
    private val row: View,
    private val content: View,
    private val arrow: View,
    private val shouldExpand: (K) -> Boolean
) {

    private var animator: ValueAnimator? = null
    private var key: K? = null
    private var expanded = false

    init {
        row.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = settle()
            override fun onViewDetachedFromWindow(view: View) = settle()
        })
    }

    /** 绑定条目，在面板需要展开时填充内容 */
    fun bind(key: K, bindContent: () -> Unit) {
        if (this.key != key) {
            this.key = key
            settle(false)
        }
        val isExpanded = shouldExpand(key)
        if (isExpanded) bindContent()
        show(isExpanded)
    }

    /** 取消正在播放的动画，立即应用当前展开状态 */
    fun settle() = settle(key?.let(shouldExpand) == true)

    private fun show(isExpanded: Boolean) {
        if (expanded == isExpanded) return
        if (!row.isAttachedToWindow || row.width == 0) {
            settle(isExpanded)
            return
        }
        cancelAnimation()
        expanded = isExpanded
        val startHeight = if (content.isVisible) content.height else 0
        val startRotation = arrow.rotation
        val endRotation = if (isExpanded) 90f else 0f
        val endHeight = if (isExpanded) {
            content.measure(
                View.MeasureSpec.makeMeasureSpec(row.width - row.paddingLeft - row.paddingRight, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            content.measuredHeight
        } else 0
        content.updateLayoutParams { height = startHeight }
        content.isVisible = true
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = row.resources.getInteger(Android_R.integer.config_shortAnimTime).toLong()
            addUpdateListener { animator ->
                val progress = animator.animatedValue as Float
                content.updateLayoutParams { height = (startHeight + (endHeight - startHeight) * progress).toInt() }
                arrow.rotation = startRotation + (endRotation - startRotation) * progress
                if (isExpanded) listView.doOnNextLayout {
                    if (this@ExpandableListPanel.animator !== animator || !expanded ||
                        !row.isAttachedToWindow || key?.let(shouldExpand) != true) return@doOnNextLayout
                    val overflow = row.bottom - (it.height - it.paddingBottom)
                    // 内容超过一屏时不把组头滚出列表
                    val offset = minOf(overflow, row.top - it.paddingTop)
                    if (offset > 0) it.scrollBy(0, offset)
                }
            }
            doOnEnd { settle(isExpanded) }
        }.also { it.start() }
    }

    private fun settle(isExpanded: Boolean) {
        cancelAnimation()
        expanded = isExpanded
        content.isVisible = isExpanded
        content.updateLayoutParams { height = LayoutParamsWrapContent }
        arrow.rotation = if (isExpanded) 90f else 0f
    }

    private fun cancelAnimation() {
        animator?.removeAllListeners()
        animator?.cancel()
        animator = null
    }
}