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
 * This file is created by fankes on 2026/11/24.
 */
package com.fankes.apperrortracker.ui.widget

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ImageSpan
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import androidx.core.graphics.withTranslation
import androidx.core.widget.doAfterTextChanged
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppInfoBean
import com.google.android.material.chip.ChipDrawable
import com.google.android.material.color.MaterialColors
import com.google.android.material.textfield.TextInputEditText
import com.highcapable.betterandroid.ui.extension.component.base.toPx
import com.highcapable.betterandroid.ui.extension.view.textToString
import com.google.android.material.R as MaterialR

/**
 * 将完整包名显示为应用标签的输入框，底层文字仍保留包名
 */
class AppCandidateEditText(context: Context, attrs: AttributeSet? = null) : TextInputEditText(context, attrs) {

    private var appInfo: AppInfoBean? = null
    private var appDrawable: ChipDrawable? = null
    private var appSpan: ImageSpan? = null
    private var appStart = 0
    private var isAppClick = true

    /** 当前是否以应用标签显示包名 */
    val isAppShown get() = appInfo != null

    /** 标签对应的完整包名，不包含标签外的文字 */
    val appPackageName get() = appInfo?.packageName

    /** 点击标签还原为包名时回调 */
    var onAppEditing: (() -> Unit)? = null

    init {
        doAfterTextChanged {
            val app = appInfo ?: return@doAfterTextChanged
            val span = appSpan ?: return@doAfterTextChanged
            val start = it?.getSpanStart(span)?.takeIf { position -> position >= 0 } ?: appStart
            val end = start + app.packageName.length
            if (it != null && end <= it.length && it.subSequence(start, end).toString() == app.packageName) {
                appStart = start
                updateAppSpan()
            } else clearApp()
        }
    }

    /** 使用主题背景、应用图标和名称显示当前包名，不修改底层文字 */
    fun showApp(app: AppInfoBean, icon: Drawable) {
        val current = appDrawable
        if (current != null && appInfo?.packageName == app.packageName) {
            appInfo = app
            current.text = app.name
            current.chipIcon = icon.constantState?.newDrawable(resources)?.mutate() ?: icon
            updateAppBounds()
            updateAppSpan(refreshAppearance = true)
            invalidate()
            return
        }
        if (textToString() != app.packageName) return
        clearApp()
        appInfo = app
        val labelPaint = TextPaint(paint).apply { textSize *= 0.85f }
        val drawable = ChipDrawable.createFromAttributes(context, null, 0, R.style.Widget_AppErrorTracker_Chip).apply {
            isCheckable = false
            isCheckedIconVisible = false
            isCloseIconVisible = false
            isChipIconVisible = true
            chipIconTint = null
            chipIcon = icon.constantState?.newDrawable(resources)?.mutate() ?: icon
            text = app.name
            setTextSize(labelPaint.textSize)
            setTextColor(this@AppCandidateEditText.textColors)
            chipBackgroundColor = ColorStateList.valueOf(MaterialColors.getColor(this@AppCandidateEditText, MaterialR.attr.colorSecondaryContainer))
            chipIconSize = 18.toPx(context).toFloat()
            chipMinHeight = maxOf(22.toPx(context), labelPaint.fontMetricsInt.run { descent - ascent } + 4.toPx(context)).toFloat()
            chipStartPadding = 6.toPx(context).toFloat()
            chipEndPadding = 6.toPx(context).toFloat()
            iconEndPadding = 4.toPx(context).toFloat()
            textStartPadding = 0f
            textEndPadding = 0f
            ellipsize = TextUtils.TruncateAt.END
            state = drawableState
        }
        appDrawable = drawable
        // 默认 ImageSpan 将整个图标高度计入 ascent，这里保留输入文字的行高并居中绘制
        appSpan = object : ImageSpan(drawable) {
            override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
                if (fm != null) paint.getFontMetricsInt(fm)
                return drawable.bounds.width()
            }

            override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float,
                top: Int, y: Int, bottom: Int, paint: Paint) {
                val metrics = paint.fontMetrics
                val center = y + (metrics.ascent + metrics.descent) / 2
                canvas.withTranslation(x, center - drawable.bounds.height() / 2f) {
                    drawable.draw(this)
                }
            }
        }
        updateAppBounds()
        onSelectionChanged(selectionStart, selectionEnd)
    }

    /** 去掉标签外观，保留可继续编辑和复制的包名 */
    fun clearApp() {
        appSpan?.let { text?.removeSpan(it) }
        appSpan = null
        appDrawable = null
        appInfo = null
        appStart = 0
    }

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val span = appSpan
            val content = text
            val textLayout = layout
            isAppClick = if (span != null && content != null && textLayout != null) {
                val start = content.getSpanStart(span)
                val end = content.getSpanEnd(span)
                if (start < 0 || end < 0) false
                else {
                    val left = textLayout.getPrimaryHorizontal(start)
                    val right = textLayout.getPrimaryHorizontal(end)
                    val x = event.x - totalPaddingLeft + scrollX
                    val y = event.y - totalPaddingTop + scrollY
                    val line = textLayout.getLineForOffset(start)
                    x >= minOf(left, right) && x <= maxOf(left, right) &&
                        y >= textLayout.getLineTop(line) && y <= textLayout.getLineBottom(line)
                }
            } else false
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        val app = appInfo
        if (app != null && isAppClick) {
            val end = appStart + app.packageName.length
            clearApp()
            onAppEditing?.invoke()
            setSelection(end)
        }
        return super.performClick()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent) =
        (event.hasNoModifiers() && selectionStart == selectionEnd && when (keyCode) {
            KeyEvent.KEYCODE_DEL -> deleteApp(1, 0)
            KeyEvent.KEYCODE_FORWARD_DEL -> deleteApp(0, 1)
            else -> false
        }) || super.onKeyDown(keyCode, event)

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val connection = super.onCreateInputConnection(outAttrs) ?: return null
        // 软键盘可直接删除字符，不经过实体键盘对 ReplacementSpan 的边界处理
        return object : InputConnectionWrapper(connection, false) {
            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int) =
                deleteApp(beforeLength, afterLength) || super.deleteSurroundingText(beforeLength, afterLength)

            override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int) =
                deleteApp(beforeLength, afterLength, inCodePoints = true) || super.deleteSurroundingTextInCodePoints(beforeLength, afterLength)
        }
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        val app = appInfo ?: return
        if (selStart < 0 || selEnd < 0) return
        val start = appStart
        val end = start + app.packageName.length
        if (end > length()) return
        if (selStart == selEnd) {
            if (selStart in (start + 1)..<end) setSelection(end)
        } else {
            val adjustedStart = if (selStart in (start + 1)..<end) if (selStart < selEnd) start else end else selStart
            val adjustedEnd = if (selEnd in (start + 1)..<end) if (selStart < selEnd) end else start else selEnd
            if (adjustedStart != selStart || adjustedEnd != selEnd) setSelection(adjustedStart, adjustedEnd)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw) updateAppBounds()
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        appDrawable?.state = drawableState
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        appInfo?.let { info.contentDescription = "${it.name}, ${it.packageName}" }
    }

    private fun deleteApp(beforeLength: Int, afterLength: Int, inCodePoints: Boolean = false): Boolean {
        val app = appInfo ?: return false
        val content = text ?: return false
        if (beforeLength < 0 || afterLength < 0 || (beforeLength == 0 && afterLength == 0) ||
            selectionStart < 0 || selectionEnd < 0) return false
        val selectionLeft = minOf(selectionStart, selectionEnd)
        val selectionRight = maxOf(selectionStart, selectionEnd)
        val value = content.toString()
        val left = if (inCodePoints)
            value.offsetByCodePoints(selectionLeft, -minOf(beforeLength, value.codePointCount(0, selectionLeft)))
        else selectionLeft - beforeLength.coerceAtMost(selectionLeft)
        val right = if (inCodePoints)
            value.offsetByCodePoints(selectionRight, minOf(afterLength, value.codePointCount(selectionRight, value.length)))
        else selectionRight + afterLength.coerceAtMost(content.length - selectionRight)
        val end = appStart + app.packageName.length
        if (left >= end || right <= appStart) return false
        val deleteStart = minOf(left, appStart)
        val deleteEnd = maxOf(right, end)
        clearApp()
        content.delete(deleteStart, deleteEnd)
        setSelection(deleteStart)
        return true
    }

    private fun updateAppBounds() {
        val drawable = appDrawable ?: return
        val available = width - compoundPaddingLeft - compoundPaddingRight
        if (available > 0) drawable.maxWidth = available
        if (drawable.bounds.width() == drawable.intrinsicWidth && drawable.bounds.height() == drawable.intrinsicHeight) return
        drawable.setBounds(0, 0, drawable.intrinsicWidth, drawable.intrinsicHeight)
        updateAppSpan()
        requestLayout()
        invalidate()
    }

    private fun updateAppSpan(refreshAppearance: Boolean = false) {
        val span = appSpan ?: return
        val app = appInfo ?: return
        val end = appStart + app.packageName.length
        text?.apply {
            // 只覆盖原包名，标签外新增的空格和文字不进入 Span
            // 图标尺寸不变时也需发送 Span 变更，通知文本系统刷新已记录的绘制内容
            if (refreshAppearance || getSpanStart(span) != appStart || getSpanEnd(span) != end)
                setSpan(span, appStart, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}