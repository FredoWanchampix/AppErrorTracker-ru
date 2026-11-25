/*
 * AppErrorTracker - Track app errors in the system.
 * Copyright (C) 2017 Fankes Studio(qzmmcn@163.com)
 * https://github.com/KitsunePie/AppErrorTracker
 *
 * This software is non-free but opensource software: you can redistribute it
 * and/or modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either
 * version 3 of the License, or (at your option) any later version.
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

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.core.view.updatePaddingRelative
import com.google.android.material.R
import com.google.android.material.textfield.TextInputLayout
import com.highcapable.betterandroid.ui.extension.view.parent

/**
 * 辅助文字和错误提示从输入框边缘开始对齐的输入布局
 */
class AppTextInputLayout(context: Context, attrs: AttributeSet? = null) : TextInputLayout(context, attrs) {

    init {
        addOnEditTextAttachedListener { removeIndicatorStartPadding() }
    }

    override fun setErrorEnabled(enabled: Boolean) {
        super.setErrorEnabled(enabled)
        // 启用错误提示时同步移除提示区的起始缩进
        removeIndicatorStartPadding()
    }

    override fun setHelperTextEnabled(enabled: Boolean) {
        super.setHelperTextEnabled(enabled)
        // 启用辅助文字时同步移除提示区的起始缩进
        removeIndicatorStartPadding()
    }

    private fun removeIndicatorStartPadding() {
        val caption = findViewById<View>(R.id.textinput_error) ?: findViewById(R.id.textinput_helper_text) ?: return
        // Material 1.13.0 没有提示区 padding 的公开接口，提示文字的两层父容器依次为 captionArea 和 indicatorArea
        caption.parent().parent().updatePaddingRelative(start = 0)
    }
}