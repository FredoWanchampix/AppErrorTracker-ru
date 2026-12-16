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
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.const.MimeType
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.utils.factory.toast
import com.highcapable.betterandroid.ui.extension.component.addObserver
import java.io.File

/**
 * 在 Activity 创建时注册文件选择器，并保留正在导出的内容
 * @param activity 当前页面
 * @param successMessage 导出成功提示的字符串资源 ID
 * @param failureMessage 导出失败提示的字符串资源 ID
 */
class ReportLogExport(
    private val activity: BaseActivity<*>,
    @StringRes private val successMessage: Int = R.string.export_error_report_success,
    @StringRes private val failureMessage: Int = R.string.export_error_report_fail
) {

    private companion object {
        const val STATE_EXPORT = "report_log_export"
        const val STATE_FILE = "file"
    }

    private var pendingExportFile: File? = null
    private val launcher = activity.registerForActivityResult(object : ActivityResultContracts.CreateDocument(MimeType.LOG) {
        override fun createIntent(context: Context, input: String) = super.createIntent(context, input).apply {
            type = if (input.endsWith(".md")) MimeType.MD else MimeType.LOG
        }
    }) { uri ->
        val file = pendingExportFile
        pendingExportFile = null
        val result = runCatching {
            if (uri != null) requireNotNull(file).inputStream().use { input ->
                requireNotNull(activity.contentResolver.openOutputStream(uri)).use { input.copyTo(it) }
            }
        }.also { file?.delete() }
        if (uri != null) activity.toast(activity.getString(if (result.isSuccess) successMessage else failureMessage))
    }

    init {
        activity.savedStateRegistry.registerSavedStateProvider(STATE_EXPORT) {
            Bundle().apply { putString(STATE_FILE, pendingExportFile?.path) }
        }
        activity.lifecycle.addObserver(
            onCreate = {
                pendingExportFile = activity.savedStateRegistry.consumeRestoredStateForKey(STATE_EXPORT)
                    ?.getString(STATE_FILE)?.let { File(it) }
            },
            onDestroy = {
                if (activity.isFinishing) {
                    pendingExportFile?.delete()
                    pendingExportFile = null
                }
            }
        )
    }

    /**
     * 选择文件保存位置
     * @param fileName 文件名
     * @param content 文件内容
     */
    fun launch(fileName: String, content: String) {
        if (pendingExportFile != null) return
        val prepared = runCatching {
            File.createTempFile("report_export_", ".tmp", activity.cacheDir).also {
                pendingExportFile = it
                it.writeText(content)
            }
        }
        if (prepared.isFailure) {
            pendingExportFile?.delete()
            pendingExportFile = null
            activity.toast(activity.getString(failureMessage))
            return
        }
        runCatching { launcher.launch(fileName) }.onFailure {
            pendingExportFile?.delete()
            pendingExportFile = null
            activity.toast(msg = "Start Android SAF failed")
        }
    }
}