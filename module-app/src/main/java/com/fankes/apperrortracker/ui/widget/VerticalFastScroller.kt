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
import androidx.annotation.DrawableRes
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.highcapable.betterandroid.ui.extension.component.base.getDrawableCompat
import com.highcapable.betterandroid.ui.extension.component.base.toPx
import com.highcapable.betterandroid.ui.extension.component.requireLifecycleOwner
import com.highcapable.betterandroid.ui.extension.component.runDelayed
import com.highcapable.betterandroid.ui.extension.graphics.AttrState
import kotlinx.coroutines.Job
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 支持拖动定位和自动淡出的竖向快速滚动条
 * @param recyclerView 目标列表
 * @param thumbDrawableRes 滑块资源
 * @param trackDrawableRes 轨道资源
 * @param onDraggingChanged 滑块按下、松开或取消拖动时回调
 * @param totalItems 分页列表的完整条数，默认使用适配器条数
 * @param firstLoadedPosition 已加载窗口在完整列表中的起点
 * @param scrollToItem 分页列表的全局定位回调
 */
class VerticalFastScroller(
    private val recyclerView: RecyclerView,
    @DrawableRes thumbDrawableRes: Int,
    @DrawableRes trackDrawableRes: Int,
    private val onDraggingChanged: (Boolean) -> Unit = {},
    private val totalItems: (() -> Int)? = null,
    private val firstLoadedPosition: () -> Int = { 0 },
    private val scrollToItem: ((Int) -> Unit)? = null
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

    private val thumbDrawable = recyclerView.context.getDrawableCompat<StateListDrawable>(thumbDrawableRes)
    private val trackDrawable = recyclerView.context.getDrawableCompat(trackDrawableRes)

    private val thumbWidth = thumbDrawable.intrinsicWidth.coerceAtLeast(1)
    private val minimumThumbHeight = thumbDrawable.intrinsicHeight.coerceAtLeast(1)
    private val trackWidth = trackDrawable.intrinsicWidth.coerceAtLeast(1)
    private val minimumTouchTargetSize = MINIMUM_TOUCH_TARGET_SIZE_DP.toPx(recyclerView.context)
    private var hideJob: Job? = null

    private val fadeAnimator = ValueAnimator().apply {
        duration = FADE_DURATION
        addUpdateListener {
            setDrawableAlpha(it.animatedValue as Int)
            recyclerView.postInvalidateOnAnimation()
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

    init {
        setDrawableAlpha(0)
        recyclerView.addItemDecoration(this)
        recyclerView.addOnItemTouchListener(this)
        recyclerView.addOnScrollListener(scrollListener)
        recyclerView.post {
            updateScrollPosition()
            if (needsScrollbar) show()
        }
    }

    override fun onDrawOver(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        updateScrollPosition()
        if (!needsScrollbar || drawableAlpha == 0) return

        val isLayoutRtl = recyclerView.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val thumbLeft = if (isLayoutRtl) 0 else recyclerView.width - thumbWidth
        val trackLeft = if (isLayoutRtl)
            (thumbWidth - trackWidth) / 2
        else recyclerView.width - (thumbWidth + trackWidth) / 2
        val thumbTop = thumbCenterY - thumbHeight / 2

        trackDrawable.setBounds(trackLeft, 0, trackLeft + trackWidth, recyclerView.height)
        thumbDrawable.setBounds(thumbLeft, thumbTop, thumbLeft + thumbWidth, thumbTop + thumbHeight)
        trackDrawable.draw(canvas)
        thumbDrawable.draw(canvas)
    }

    override fun onInterceptTouchEvent(recyclerView: RecyclerView, event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN && isPointInsideThumb(event.x, event.y)) {
            startDragging()
            return true
        }
        return isDragging
    }

    override fun onTouchEvent(recyclerView: RecyclerView, event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (isPointInsideThumb(event.x, event.y)) startDragging()
            MotionEvent.ACTION_MOVE -> if (isDragging) dragTo(event.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (isDragging) stopDragging()
        }
    }

    override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) = Unit

    private fun updateScrollPosition() {
        val visibleLength = recyclerView.height
        val range = recyclerView.computeVerticalScrollRange()
        val loaded = recyclerView.adapter?.itemCount ?: 0
        val rowHeight = if (loaded > 0) range.toDouble() / loaded else 0.0
        val contentLength = totalItems?.let { (rowHeight * it()).toInt() } ?: range
        val scrollableLength = contentLength - visibleLength
        needsScrollbar = visibleLength > 0 && scrollableLength > 0
        if (!needsScrollbar) return

        val proportionalHeight = (
            visibleLength.toLong() * visibleLength / contentLength
        ).toInt()
        thumbHeight = max(minimumThumbHeight, proportionalHeight).coerceAtMost(visibleLength)

        val thumbTravel = visibleLength - thumbHeight
        val loadedOffset = (rowHeight * firstLoadedPosition()).toInt()
        val scrollOffset = (recyclerView.computeVerticalScrollOffset().toLong() + loadedOffset).coerceIn(0, scrollableLength.toLong())
        if (!isDragging) thumbCenterY = thumbHeight / 2 + (
            thumbTravel.toLong() * scrollOffset / scrollableLength
        ).toInt()
    }

    private fun isPointInsideThumb(x: Float, y: Float): Boolean {
        if (!needsScrollbar || drawableAlpha == 0) return false
        val touchTargetWidth = max(thumbWidth, minimumTouchTargetSize)
        val touchTargetHeight = max(thumbHeight, minimumTouchTargetSize)
        val isInsideX = if (recyclerView.layoutDirection == View.LAYOUT_DIRECTION_RTL)
            x <= touchTargetWidth
        else x >= recyclerView.width - touchTargetWidth

        return isInsideX &&
            y >= thumbCenterY - touchTargetHeight / 2 &&
            y <= thumbCenterY + touchTargetHeight / 2
    }

    private fun startDragging() {
        if (isDragging) return
        isDragging = true
        onDraggingChanged(true)
        lastTargetPosition = RecyclerView.NO_POSITION
        recyclerView.stopScroll()
        // 列表外有下拉刷新控件，拖动滑块时不能让父层接管手势
        recyclerView.parent?.requestDisallowInterceptTouchEvent(true)
        thumbDrawable.state = PRESSED_STATE
        show()
    }

    private fun stopDragging() {
        isDragging = false
        lastTargetPosition = RecyclerView.NO_POSITION
        recyclerView.parent?.requestDisallowInterceptTouchEvent(false)
        thumbDrawable.state = EMPTY_STATE
        scheduleHide(HIDE_DELAY_AFTER_DRAGGING)
        onDraggingChanged(false)
    }

    private fun dragTo(y: Float) {
        val thumbTravel = recyclerView.height - thumbHeight
        if (thumbTravel <= 0) return

        val targetCenter = y.coerceIn(thumbHeight / 2f, recyclerView.height - thumbHeight / 2f)
        val itemCount = totalItems?.invoke() ?: recyclerView.adapter?.itemCount ?: return
        if (itemCount <= 0) return

        thumbCenterY = targetCenter.roundToInt()
        recyclerView.postInvalidateOnAnimation()

        val progress = (targetCenter - thumbHeight / 2f) / thumbTravel
        val targetPosition = (progress * (itemCount - 1)).roundToInt()
        if (targetPosition == lastTargetPosition) return

        lastTargetPosition = targetPosition
        scrollToItem?.let { return it(targetPosition) }
        val layoutManager = recyclerView.layoutManager
        if (layoutManager is LinearLayoutManager)
            layoutManager.scrollToPositionWithOffset(targetPosition, 0)
        else recyclerView.scrollToPosition(targetPosition)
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
        hideJob = recyclerView.requireLifecycleOwner().runDelayed(delayMillis) {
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