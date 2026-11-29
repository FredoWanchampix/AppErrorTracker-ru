/*
 * AppErrorTracker - Track app errors in the system.
 * Copyright (C) 2017 Fankes Studio(qzmmcn@163.com)
 * https://github.com/KitsunePie/AppErrorTracker
 *
 * This software is non-free but opensource software: you can redistribute it
 * and/or modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation, either version 3 of the License,
 * or (at your option) any later version.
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
 * This file is created by fankes on 2026/11/18.
 */
package com.fankes.apperrortracker.ui.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import androidx.core.animation.doOnEnd
import androidx.core.graphics.Insets
import androidx.core.graphics.withSave
import androidx.core.view.drawToBitmap
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import com.fankes.apperrortracker.R
import com.highcapable.betterandroid.ui.extension.insets.factory.setInsetsPadding
import com.highcapable.betterandroid.ui.extension.view.firstChild
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 在同一窗口内将来源视图展开为前景内容，并在关闭时收回
 */
class AppContainerLayout(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {

    private companion object {

        const val OPEN_DURATION = 385L
        const val CLOSE_DURATION = 346L
        const val HANDOFF_DURATION = 100f

        val LINEAR = LinearInterpolator()
    }

    private data class Anchor(
        val view: View,
        val bounds: RectF,
        val visible: Rect,
        val bitmap: Bitmap,
        val alpha: Float,
        val isValid: (View) -> Boolean
    )

    private val backgroundContent get() = firstChild
    private val density get() = resources.displayMetrics.density
    private val panel = RectF()
    private val card = RectF()
    private val clip = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val rootPosition = IntArray(2)
    private val sourcePosition = IntArray(2)
    private var foregroundContent: View? = null
    private var anchor: Anchor? = null
    private var animator: ValueAnimator? = null
    private var elapsed = 0f
    private var opening = false
    private var reversing = false
    private var onOpened: (() -> Unit)? = null
    private var onClosed: (() -> Unit)? = null
    private var contentInsets = Insets.NONE

    /** 安全区留白只加到页面内容，转场容器仍覆盖系统栏背后 */
    fun setContentInsets(insets: Insets) {
        contentInsets = insets
        backgroundContent.applyContentInsets()
        foregroundContent?.applyContentInsets()
    }

    private fun View.applyContentInsets() {
        if (this is AppContainerLayout) setContentInsets(this@AppContainerLayout.contentInsets)
        else setInsetsPadding(this@AppContainerLayout.contentInsets)
    }

    /** 添加待展开的前景视图，展开完成后通知调用方，展开前继续显示原内容 */
    fun prepare(view: View, onOpened: (() -> Unit)? = null, onClosed: () -> Unit) {
        foregroundContent = view
        this.onOpened = onOpened
        this.onClosed = onClosed
        view.isInvisible = true
        view.applyContentInsets()
        addView(view)
    }

    /**
     * 前景完成布局后，从仍然可见的来源视图展开
     * @param sourceView 来源视图，为空时直接显示前景
     * @param isSourceValid 判断来源视图是否仍代表原内容，用于处理视图复用
     */
    fun open(sourceView: View?, isSourceValid: (View) -> Boolean = { true }) {
        if (foregroundContent == null) return
        val visible = Rect()
        if (sourceView != null && sourceView.isAttachedToWindow && sourceView.isLaidOut && sourceView.width > 0 && sourceView.height > 0 &&
            isSourceValid(sourceView) && sourceView.getLocalVisibleRect(visible)) {
            anchor = Anchor(sourceView, boundsOf(sourceView, visible), visible, sourceView.drawToBitmap(), sourceView.alpha, isSourceValid)
            animate(open = true)
        } else settle(showForeground = true)
    }

    /** 未展开时直接关闭，展开中反转，已展开时播放收起动画 */
    fun close() {
        val running = animator
        if (running != null) {
            if (opening && !reversing) {
                reversing = true
                running.reverse()
            }
            return
        }
        val source = anchor
        if (foregroundContent?.isVisible == true && source != null && source.view.isAttachedToWindow &&
            source.isValid(source.view) && boundsOf(source.view, source.visible) == source.bounds)
            animate(open = false)
        else settle(showForeground = false)
    }

    /** 取消动画并恢复来源视图，不执行关闭回调 */
    fun release() {
        onOpened = null
        onClosed = null
        animator?.removeAllListeners()
        animator?.cancel()
        animator = null
        settle(showForeground = false)
    }

    /** 来源视图绑定新内容后若不再匹配，恢复原来的透明度 */
    fun onSourceChanged(view: View) {
        val source = anchor ?: return
        if (source.view === view && !source.isValid(view)) view.alpha = source.alpha
    }

    private fun boundsOf(view: View, visible: Rect): RectF {
        getLocationOnScreen(rootPosition)
        view.getLocationOnScreen(sourcePosition)
        val x = (sourcePosition[0] - rootPosition[0]).toFloat()
        val y = (sourcePosition[1] - rootPosition[1]).toFloat()
        return RectF(x + visible.left, y + visible.top, x + visible.right, y + visible.bottom)
    }

    private fun animate(open: Boolean) {
        val source = anchor ?: return
        opening = open
        reversing = false
        elapsed = 0f
        backgroundContent.isInvisible = true
        foregroundContent?.isInvisible = true
        source.view.alpha = 0f
        val duration = if (open) OPEN_DURATION else CLOSE_DURATION
        val driver = ValueAnimator.ofFloat(0f, duration.toFloat()).apply {
            this.duration = duration
            interpolator = LINEAR
            addUpdateListener {
                elapsed = it.animatedValue as Float
                invalidate()
            }
            doOnEnd { settle(showForeground = open && !reversing) }
        }
        animator = driver
        driver.start()
    }

    private fun settle(showForeground: Boolean) {
        animator = null
        anchor?.let { it.view.alpha = it.alpha }
        backgroundContent.isInvisible = showForeground
        foregroundContent?.isVisible = showForeground
        if (showForeground) {
            val callback = onOpened
            onOpened = null
            callback?.invoke()
        } else {
            onOpened = null
            foregroundContent?.let(::removeView)
            foregroundContent = null
            anchor = null
            val callback = onClosed
            onClosed = null
            callback?.invoke()
        }
        invalidate()
    }

    override fun dispatchTouchEvent(ev: MotionEvent) = foregroundContent?.isInvisible == true || super.dispatchTouchEvent(ev)

    override fun dispatchDraw(canvas: Canvas) {
        val source = anchor
        val foreground = foregroundContent
        if (animator == null || source == null || foreground == null) return super.dispatchDraw(canvas)
        val progress = if (opening) spring(elapsed, OPEN_DURATION.toFloat(), 0.40) else spring(elapsed, CLOSE_DURATION.toFloat(), 0.36)
        val expanded = if (opening) progress else 1f - progress
        val cardAlpha = if (opening) 1f - (elapsed / HANDOFF_DURATION).coerceIn(0f, 1f)
        else ((elapsed - HANDOFF_DURATION) / HANDOFF_DURATION).coerceIn(0f, 1f)
        val foregroundAlpha = if (opening) progress
        else 1f - spring((elapsed - HANDOFF_DURATION).coerceAtLeast(0f), CLOSE_DURATION - HANDOFF_DURATION, 0.36)
        drawBackgroundContent(canvas, expanded)
        drawForegroundContent(canvas, source, foreground, expanded, cardAlpha, foregroundAlpha)
    }

    private fun drawBackgroundContent(canvas: Canvas, expanded: Float) {
        canvas.withSave {
            val scale = 1f - 0.1f * expanded
            canvas.scale(scale, scale, width / 2f, height / 2f)
            drawChild(canvas, backgroundContent, drawingTime)
        }
        canvas.drawColor(Color.argb((128f * expanded).roundToInt(), 0, 0, 0))
    }

    private fun drawForegroundContent(canvas: Canvas, source: Anchor, foreground: View, expanded: Float, cardAlpha: Float, foregroundAlpha: Float) {
        val bounds = source.bounds
        panel.set(
            bounds.left * (1f - expanded),
            bounds.top * (1f - expanded),
            bounds.right + (width - bounds.right) * expanded,
            bounds.bottom + (height - bounds.bottom) * expanded
        )
        val layer = canvas.save()
        val radius = (15f + 7f * expanded) * density
        clip.rewind()
        clip.addRoundRect(panel, radius, radius, Path.Direction.CW)
        canvas.clipPath(clip)
        canvas.drawColor(context.getColor(R.color.colorThemeBackground))
        if (cardAlpha > 0f) {
            val scale = panel.width() / source.visible.width()
            card.set(panel.left, panel.top, panel.right, panel.top + source.visible.height() * scale)
            paint.alpha = (255f * cardAlpha).roundToInt()
            canvas.drawBitmap(source.bitmap, source.visible, card, paint)
        }
        if (foregroundAlpha > 0f) {
            val contentLayer = if (foregroundAlpha >= 1f) canvas.save() else canvas.saveLayerAlpha(panel, (255f * foregroundAlpha).roundToInt())
            // 以整个容器等比缩放并裁切；前景仍使用留白后的布局尺寸
            val scale = maxOf(panel.width() / width, panel.height() / height)
            canvas.translate(panel.left, panel.top)
            canvas.scale(scale, scale)
            drawChild(canvas, foreground, drawingTime)
            canvas.restoreToCount(contentLayer)
        }
        canvas.restoreToCount(layer)
    }

    private fun spring(elapsed: Float, duration: Float, response: Double): Float {
        if (elapsed >= duration) return 1f
        val seconds = elapsed / 1000.0
        val omega = 2 * PI / response
        val decay = 0.9 * omega
        val frequency = sqrt(1 - 0.9 * 0.9) * omega
        return (1 - exp(-decay * seconds) * (cos(frequency * seconds) + decay / frequency * sin(frequency * seconds)))
            .toFloat().coerceIn(0f, 1f)
    }
}