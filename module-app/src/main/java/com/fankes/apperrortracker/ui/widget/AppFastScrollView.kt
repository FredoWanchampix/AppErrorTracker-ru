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
 * This file is created by fankes on 2026/11/30.
 */
package com.fankes.apperrortracker.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.core.graphics.withSave
import androidx.core.widget.NestedScrollView
import com.fankes.apperrortracker.R
import com.highcapable.betterandroid.ui.extension.component.base.toPx

/**
 * 内容超过两个视口高度时显示可拖动快速滚动条的纵向滚动区域
 */
class AppFastScrollView(context: Context, attrs: AttributeSet? = null) : NestedScrollView(context, attrs) {

    private var fastScroller: VerticalFastScroller? = null
    private var isFastDragging = false

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        fastScroller = VerticalFastScroller(
            scrollView = this,
            thumbDrawableRes = R.drawable.fast_scroll_vertical_thumb,
            trackDrawableRes = R.drawable.fast_scroll_vertical_track,
            edgeInset = 15.toPx(context),
            minimumContentScreens = 2
        )
    }

    override fun onDetachedFromWindow() {
        fastScroller?.release()
        fastScroller = null
        isFastDragging = false
        super.onDetachedFromWindow()
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        fastScroller?.onScrolled()
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        fastScroller?.onScrolled()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        canvas.withSave {
            canvas.translate(scrollX.toFloat(), scrollY.toFloat())
            fastScroller?.draw(canvas)
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val scroller = fastScroller ?: return super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            isFastDragging = scroller.interceptTouchEvent(event)
            if (isFastDragging) {
                // 原生 DOWN 停止惯性滚动，随即 CANCEL 结束原生拖动状态
                super.onTouchEvent(event)
                val cancel = MotionEvent.obtain(event)
                cancel.action = MotionEvent.ACTION_CANCEL
                super.onTouchEvent(cancel)
                cancel.recycle()
            }
        }
        if (!isFastDragging) return super.dispatchTouchEvent(event)
        scroller.handleTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) isFastDragging = false
        return true
    }
}