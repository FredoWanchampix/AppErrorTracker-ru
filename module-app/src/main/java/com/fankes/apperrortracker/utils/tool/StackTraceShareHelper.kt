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
 * This file is created by fankes on 2023/11/3.
 */
package com.fankes.apperrortracker.utils.tool

import android.content.Context
import android.view.Gravity
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.data.ConfigData
import com.fankes.apperrortracker.data.enum.ReportShareField
import com.fankes.apperrortracker.ui.window.AppPopupMenu
import com.fankes.apperrortracker.utils.factory.showDialog

/**
 * 异常堆栈分享工具类
 */
object StackTraceShareHelper {

    /**
     * 显示报告分享或导出对话框，选项的调整仅对本次操作生效
     * @param context 当前实例
     * @param title 对话框标题
     * @param actionText 执行操作的按钮文本
     * @param message 操作的补充说明
     * @param onChoose 回调本次包含的信息快照
     */
    fun showChoose(
        context: Context,
        title: String,
        actionText: String,
        message: String? = null,
        onChoose: (Set<ReportShareField>) -> Unit
    ) {
        val includedFields = ReportShareField.entries.filterTo(mutableSetOf()) { ConfigData.getBoolean(it.preference) }
        context.showDialog {
            this.title = title
            msg = listOfNotNull(
                message,
                context.getString(R.string.stack_trace_share_top_tip)
            ).joinToString("\n\n")
            confirmButton(actionText) { onChoose(includedFields.toSet()) }
            cancelButton()
            neutralButton(context.getString(R.string.options), autoDismiss = false) { anchor ->
                AppPopupMenu(
                    context,
                    ReportShareField.entries.map { it.titleRes to it },
                    isMultiSelectEnabled = true,
                    initialSelectedItems = includedFields
                ) { field ->
                    if (!includedFields.add(field)) includedFields.remove(field)
                    false
                }.show(anchor, gravity = Gravity.START)
            }
        }
    }
}