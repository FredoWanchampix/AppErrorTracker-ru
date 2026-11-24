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
 * This file is created by fankes on 2026/11/18.
 */
package com.fankes.apperrortracker.ui.activity.error.controller

import android.content.Context
import androidx.activity.result.contract.ActivityResultContracts
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.const.MimeType
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.utils.factory.toast

/**
 * 在 Activity 创建时注册文件选择器，并保留正在导出的内容
 */
class ReportLogExport(private val activity: BaseActivity<*>) {

    private var stackTrace = ""
    private val launcher = activity.registerForActivityResult(object : ActivityResultContracts.CreateDocument(MimeType.LOG) {
        override fun createIntent(context: Context, input: String) = super.createIntent(context, input).apply {
            type = if (input.endsWith(".md")) MimeType.MD else MimeType.LOG
        }
    }) { uri ->
        if (uri != null) runCatching {
            activity.contentResolver.openOutputStream(uri)?.use { it.write(stackTrace.toByteArray()) }
            activity.toast(activity.getString(R.string.export_error_report_success))
        }.onFailure { activity.toast(activity.getString(R.string.export_error_report_fail)) }
    }

    /** 选择文件保存位置 */
    fun launch(fileName: String, content: String) {
        stackTrace = content
        runCatching { launcher.launch(fileName) }.onFailure { activity.toast(msg = "Start Android SAF failed") }
    }
}