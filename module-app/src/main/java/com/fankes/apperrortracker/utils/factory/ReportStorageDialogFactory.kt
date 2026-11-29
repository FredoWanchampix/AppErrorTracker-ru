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
 * This file is created by fankes on 2026/11/22.
 */
package com.fankes.apperrortracker.utils.factory

import android.app.Activity
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.ReportStorageResult

/** 获取历史不可用的原因，空结果不属于失败 */
fun ReportStorageResult.Status.storageStatusMessageRes() = when (this) {
    ReportStorageResult.Status.BUSY -> R.string.history_optimizing_notice
    ReportStorageResult.Status.TIMEOUT -> R.string.history_request_timeout
    ReportStorageResult.Status.CHANGED -> R.string.history_result_changed
    else -> R.string.history_storage_failed
}

/** 显示历史数据不可用提示，关闭后退出当前页面 */
fun Activity.showReportStorageNotice(status: ReportStorageResult.Status) = showDialog {
    title = getString(R.string.notice)
    msg = getString(when (status) {
        ReportStorageResult.Status.BUSY -> R.string.history_optimizing_notice_dialog
        ReportStorageResult.Status.TIMEOUT -> R.string.history_request_timeout_dialog
        ReportStorageResult.Status.CHANGED -> R.string.history_result_changed_dialog
        else -> R.string.history_storage_failed_dialog
    })
    confirmButton(getString(R.string.got_it))
    onDismiss { finish() }
}