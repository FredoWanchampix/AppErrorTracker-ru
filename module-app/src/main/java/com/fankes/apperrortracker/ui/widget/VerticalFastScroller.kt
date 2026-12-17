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
package com.fankes.apperrortracker.ui.widget

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.drawable.StateListDrawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.core.view.isEmpty
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.highcapable.betterandroid.ui.extension.component.base.getDrawableCompat
import com.highcapable.betterandroid.ui.extension.component.base.toPx
import com.highcapable.betterandroid.ui.extension.component.requireLifecycleOwner
import com.highcapable.betterandroid.ui.extension.component.runDelayed
import com.highcapable.betterandroid.ui.extension.graphics.AttrState
import com.highcapable.betterandroid.ui.extension.view.firstChild
import kotlinx.coroutines.Job
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 支持拖动定位和自动淡出的竖向快速滚动条
 * @param recyclerView 目标列表，与 scrollView 二选一
 * @param thumbDrawableRes 滑块资源
 * @param trackDrawableRes 轨道资源
 * @param onDraggingChanged 滑块按下、松开或取消拖动时回调
 * @param totalItems 分页列表的完整条数，默认使用适配器条数
 * @param firstLoadedPosition 已加载窗口在完整列表中的起点
 * @param scrollToItem 分页列表的全局定位回调
 * @param scrollView 目标纵向滚动区域，与 recyclerView 二选一
 * @param edgeInset 滚动条与视口侧边的间距，单位为像素
 * @param minimumContentScreens 内容超过多少个视口高度才启用滚动条
 */
class VerticalFastScroller(
    private val recyclerView: RecyclerView? = null,
    @DrawableRes thumbDrawableRes: Int,
    @DrawableRes trackDrawableRes: Int,
    private val onDraggingChanged: (Boolean) -> Unit = {},
    private val totalItems: (() -> Int)? = null,
    private val firstLoadedPosition: () -> Int = { 0 },
    private val scrollToItem: ((Int) -> Unit)? = null,
    private val scrollView: NestedScrollView? = null,
    private val edgeInset: Int = 0,
    private val minimumContentScreens: Int = 1
) : RecyclerView.ItemDecoration(), RecyclerView.OnItemTouchListener {

    private companion object {

        const val FULL_ALPHA = 255
        const val THUMB_OPACITY = 0.85f
        const val FADE_DURATION = 250L
        const val HIDE_DELAY = 1_500L
        const val HIDE_DELAY_AFTER_DRAGGING = 1_200L
        const val MINIMUM_TOUCH_TARGET_SIZE_DP = 48

        val PRESSED_STATE = intArrayOf(AttrState.PRESSED)
        val EMPTY_STATE = intArrayOf()
    }

    private val scrollTarget: View = checkNotNull(recyclerView ?: scrollView)
    private val thumbDrawable = scrollTarget.context.getDrawableCompat<StateListDrawable>(thumbDrawableRes)
    private val trackDrawable = scrollTarget.context.getDrawableCompat(trackDrawableRes)

    private val thumbWidth = thumbDrawable.intrinsicWidth.coerceAtLeast(1)
    private val minimumThumbHeight = thumbDrawable.intrinsicHeight.coerceAtLeast(1)
    private val trackWidth = trackDrawable.intrinsicWidth.coerceAtLeast(1)
    private val minimumTouchTargetSize = MINIMUM_TOUCH_TARGET_SIZE_DP.toPx(scrollTarget.context)
    private var hideJob: Job? = null

    private val fadeAnimator = ValueAnimator().apply {
        duration = FADE_DURATION
        addUpdateListener {
            setDrawableAlpha(it.animatedValue as Int)
            scrollTarget.postInvalidateOnAnimation()
        }
    }

    private val scrollListener = object : RecyclerView.OnScrollListener() {

        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
            updateScrollPosition()
            if (needsScrollbar) show()
        }
    }

    private var drawableAlpha = 0
    private var targetAlpha = 0
    private var thumbHeight = 0
    private var thumbCenterY = 0
    private var needsScrollbar = false
    private var isDragging = false
    private var lastTargetPosition = RecyclerView.NO_POSITION
    private val initialScroll = Runnable { onScrolled() }

    init {
        setDrawableAlpha(0)
        require((recyclerView == null) != (scrollView == null))
        require(minimumContentScreens >= 1)
        recyclerView?.addItemDecoration(this)
        recyclerView?.addOnItemTouchListener(this)
        recyclerView?.addOnScrollListener(scrollListener)
        scrollTarget.post(initialScroll)
    }

    override fun onDrawOver(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) = draw(canvas)

    /** 在目标视图的可见区域绘制滚动条，Canvas 原点须位于视口左上角 */
    fun draw(canvas: Canvas) {
        updateScrollPosition()
        if (!needsScrollbar || drawableAlpha == 0) return

        val isLayoutRtl = scrollTarget.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val thumbLeft = if (isLayoutRtl) edgeInset else scrollTarget.width - edgeInset - thumbWidth
        val trackLeft = thumbLeft + (thumbWidth - trackWidth) / 2
        val thumbTop = thumbCenterY - thumbHeight / 2

        trackDrawable.setBounds(trackLeft, 0, trackLeft + trackWidth, scrollTarget.height)
        thumbDrawable.setBounds(thumbLeft, thumbTop, thumbLeft + thumbWidth, thumbTop + thumbHeight)
        trackDrawable.draw(canvas)
        thumbDrawable.draw(canvas)
    }

    override fun onInterceptTouchEvent(recyclerView: RecyclerView, event: MotionEvent) = interceptTouchEvent(event)

    /** 命中可见滑块时接管手势，避免正文选择或滚动与滑块拖动冲突 */
    fun interceptTouchEvent(event: MotionEvent): Boolean {
        updateScrollPosition()
        if (event.actionMasked == MotionEvent.ACTION_DOWN && isPointInsideThumb(event.x, event.y)) {
            startDragging()
            return true
        }
        return isDragging
    }

    override fun onTouchEvent(recyclerView: RecyclerView, event: MotionEvent) = handleTouchEvent(event)

    /** 处理已经接管的滑块拖动手势 */
    fun handleTouchEvent(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (isPointInsideThumb(event.x, event.y)) startDragging()
            MotionEvent.ACTION_MOVE -> if (isDragging) dragTo(event.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (isDragging) stopDragging()
        }
    }

    override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) = Unit

    /** 滚动或正文尺寸变化后更新滑块并安排淡出 */
    fun onScrolled() {
        updateScrollPosition()
        if (needsScrollbar) show()
    }

    /** 移除监听并停止动画和延迟任务 */
    fun release() {
        scrollTarget.removeCallbacks(initialScroll)
        if (isDragging) stopDragging()
        hideJob?.cancel()
        hideJob = null
        fadeAnimator.cancel()
        recyclerView?.removeItemDecoration(this)
        recyclerView?.removeOnItemTouchListener(this)
        recyclerView?.removeOnScrollListener(scrollListener)
    }

    private fun scrollViewContentLength(): Int {
        val view = scrollView ?: return 0
        if (view.isEmpty()) return view.height
        val child = view.firstChild
        val margins = child.layoutParams as ViewGroup.MarginLayoutParams
        return child.height + margins.topMargin + margins.bottomMargin + view.paddingTop + view.paddingBottom
    }

    private fun updateScrollPosition() {
        val visibleLength = scrollTarget.height
        val range = recyclerView?.computeVerticalScrollRange() ?: scrollViewContentLength()
        val loaded = recyclerView?.adapter?.itemCount ?: 0
        val rowHeight = if (loaded > 0) range.toDouble() / loaded else 0.0
        val contentLength = totalItems?.let { (rowHeight * it()).toInt() } ?: range
        val scrollableLength = contentLength - visibleLength
        needsScrollbar = visibleLength > 0 && contentLength.toLong() > visibleLength.toLong() * minimumContentScreens
        if (!needsScrollbar) {
            if (isDragging) stopDragging()
            hideJob?.cancel()
            hideJob = null
            fadeAnimator.cancel()
            targetAlpha = 0
            setDrawableAlpha(0)
            return
        }

        val proportionalHeight = (
            visibleLength.toLong() * visibleLength / contentLength
        ).toInt()
        thumbHeight = max(minimumThumbHeight, proportionalHeight).coerceAtMost(visibleLength)

        val thumbTravel = visibleLength - thumbHeight
        val loadedOffset = (rowHeight * firstLoadedPosition()).toInt()
        val offset = recyclerView?.computeVerticalScrollOffset() ?: scrollTarget.scrollY
        val scrollOffset = (offset.toLong() + loadedOffset).coerceIn(0, scrollableLength.toLong())
        if (!isDragging) thumbCenterY = thumbHeight / 2 + (
            thumbTravel.toLong() * scrollOffset / scrollableLength
        ).toInt()
    }

    private fun isPointInsideThumb(x: Float, y: Float): Boolean {
        if (!needsScrollbar || drawableAlpha == 0) return false
        val touchTargetWidth = max(thumbWidth, minimumTouchTargetSize)
        val touchTargetHeight = max(thumbHeight, minimumTouchTargetSize)
        val isInsideX = if (scrollTarget.layoutDirection == View.LAYOUT_DIRECTION_RTL)
            x in edgeInset.toFloat()..(edgeInset + touchTargetWidth).toFloat()
        else x in (scrollTarget.width - edgeInset - touchTargetWidth).toFloat()..(scrollTarget.width - edgeInset).toFloat()

        return isInsideX &&
            y >= thumbCenterY - touchTargetHeight / 2 &&
            y <= thumbCenterY + touchTargetHeight / 2
    }

    private fun startDragging() {
        if (isDragging) return
        isDragging = true
        onDraggingChanged(true)
        lastTargetPosition = RecyclerView.NO_POSITION
        recyclerView?.stopScroll()
        // 拖动滑块时不能让父层滚动或下拉刷新接管手势
        scrollTarget.parent?.requestDisallowInterceptTouchEvent(true)
        thumbDrawable.state = PRESSED_STATE
        show()
    }

    private fun stopDragging() {
        isDragging = false
        lastTargetPosition = RecyclerView.NO_POSITION
        scrollTarget.parent?.requestDisallowInterceptTouchEvent(false)
        thumbDrawable.state = EMPTY_STATE
        scheduleHide(HIDE_DELAY_AFTER_DRAGGING)
        onDraggingChanged(false)
    }

    private fun dragTo(y: Float) {
        val thumbTravel = scrollTarget.height - thumbHeight
        if (thumbTravel <= 0) return

        val targetCenter = y.coerceIn(thumbHeight / 2f, scrollTarget.height - thumbHeight / 2f)
        if (scrollView != null) {
            thumbCenterY = targetCenter.roundToInt()
            val progress = (targetCenter - thumbHeight / 2f) / thumbTravel
            val offset = (progress * (scrollViewContentLength() - scrollTarget.height)).roundToInt()
            scrollView.scrollTo(scrollView.scrollX, offset)
            scrollTarget.postInvalidateOnAnimation()
            return
        }
        val itemCount = totalItems?.invoke() ?: recyclerView?.adapter?.itemCount ?: return
        if (itemCount <= 0) return

        thumbCenterY = targetCenter.roundToInt()
        scrollTarget.postInvalidateOnAnimation()

        val progress = (targetCenter - thumbHeight / 2f) / thumbTravel
        val targetPosition = (progress * (itemCount - 1)).roundToInt()
        if (targetPosition == lastTargetPosition) return

        lastTargetPosition = targetPosition
        scrollToItem?.let { return it(targetPosition) }
        val layoutManager = recyclerView?.layoutManager
        if (layoutManager is LinearLayoutManager)
            layoutManager.scrollToPositionWithOffset(targetPosition, 0)
        else recyclerView?.scrollToPosition(targetPosition)
    }

    private fun show() {
        animateTo(FULL_ALPHA)
        if (!isDragging) scheduleHide(HIDE_DELAY)
        else {
            hideJob?.cancel()
            hideJob = null
        }
    }

    private fun scheduleHide(delayMillis: Long) {
        hideJob?.cancel()
        hideJob = scrollTarget.requireLifecycleOwner().runDelayed(delayMillis) {
            hideJob = null
            animateTo(0)
        }
    }

    private fun animateTo(alpha: Int) {
        if (targetAlpha == alpha) return
        targetAlpha = alpha
        fadeAnimator.cancel()
        if (drawableAlpha == alpha) return
        fadeAnimator.setIntValues(drawableAlpha, alpha)
        fadeAnimator.start()
    }

    private fun setDrawableAlpha(alpha: Int) {
        drawableAlpha = alpha
        thumbDrawable.alpha = (alpha * THUMB_OPACITY).roundToInt()
        trackDrawable.alpha = alpha
    }
}