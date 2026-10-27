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
 * This file is created by fankes on 2026/10/28.
 */
package com.fankes.apperrortracker.ui.widget

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.util.AttributeSet
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.fankes.apperrortracker.R
import com.highcapable.betterandroid.ui.extension.component.base.DisplayDensity
import com.highcapable.betterandroid.ui.extension.view.textColor

/**
 * 可整体点击选中的选项条目，左侧始终显示对钩，选中时对钩变白并显示背景色
 *
 * 设置 multiple 后为多选条目，点击时自行切换选中状态，否则选项之间的单选关系由使用者自行维护
 */
class OptionItemLayout(context: Context, attrs: AttributeSet?) : LinearLayout(context, attrs), DisplayDensity {

    private val checkIcon = ImageView(context).apply { setImageResource(R.drawable.ic_check) }

    private val textView = TextView(context).apply {
        maxLines = 1
        textSize = 15f
    }

    /** 选项文字 */
    var text: CharSequence?
        get() = textView.text
        set(value) {
            textView.text = value
        }

    /** 是否选中 */
    var isChecked
        get() = isSelected
        set(value) {
            isSelected = value
            // 对钩始终显示，对钩和文字使用同一个颜色
            val color = if (value) Color.WHITE else context.getColor(R.color.colorTextDark)
            checkIcon.imageTintList = ColorStateList.valueOf(color)
            textView.textColor = color
        }

    init {
        gravity = Gravity.CENTER or Gravity.START
        setBackgroundResource(R.drawable.bg_option_item)
        setPadding(14.dp, 12.dp, 14.dp, 12.dp)
        isClickable = true
        addView(checkIcon, LayoutParams(20.dp, 20.dp).apply { marginEnd = 10.dp })
        addView(textView, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        context.obtainStyledAttributes(attrs, R.styleable.OptionItemLayout).also {
            text = it.getText(R.styleable.OptionItemLayout_android_text)
            isChecked = it.getBoolean(R.styleable.OptionItemLayout_android_checked, false)
            if (it.getBoolean(R.styleable.OptionItemLayout_multiple, false)) setOnClickListener { isChecked = isChecked.not() }
            it.recycle()
        }
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        alpha = if (enabled) 1f else 0.5f
    }
}