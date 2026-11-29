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
 * This file is created by fankes on 2022/5/7.
 */

package com.fankes.apperrortracker.ui.activity.error

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.view.isVisible
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppErrorReportBean
import com.fankes.apperrortracker.bean.ReportStorageResult
import com.fankes.apperrortracker.databinding.ActivityErrorReportDetailBinding
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.ui.activity.error.controller.ErrorReportController
import com.fankes.apperrortracker.ui.activity.error.controller.ReportLogExport
import com.fankes.apperrortracker.utils.factory.navigate
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.factory.showReportStorageNotice
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.fankes.apperrortracker.wrapper.BuildConfigWrapper
import com.highcapable.betterandroid.system.extension.component.getSerializableExtraCompat
import com.highcapable.kavaref.extension.classOf

class ErrorReportDetailActivity : BaseActivity<ActivityErrorReportDetailBinding>() {

    companion object {

        /** [AppErrorReportBean] 传值 */
        private const val EXTRA_APP_ERROR_REPORT = "app_error_report_extra"

        /** 异常进程 ID 传值 - 用于从通知打开时向宿主获取 [AppErrorReportBean] */
        private const val EXTRA_APP_ERROR_PID = "app_error_pid_extra"

        /** 异常信息文件名传值 - 用于从列表打开时向宿主获取 [AppErrorReportBean] */
        private const val EXTRA_APP_ERROR_FILE_NAME = "app_error_file_name_extra"

        /**
         * 创建通过报告文件名打开 [ErrorReportDetailActivity] 的 [Intent]
         * @param fileName 异常报告文件名
         * @return [Intent]
         */
        fun intent(fileName: String) = Intent().apply {
            component = ComponentName(BuildConfigWrapper.APPLICATION_ID, classOf<ErrorReportDetailActivity>().name)
            putExtra(EXTRA_APP_ERROR_FILE_NAME, fileName)
        }

        /**
         * 启动 [ErrorReportDetailActivity]
         * @param context 实例
         * @param appErrorReport 应用异常信息
         */
        fun start(context: Context, appErrorReport: AppErrorReportBean) =
            context.navigate<ErrorReportDetailActivity> { putExtra(EXTRA_APP_ERROR_REPORT, appErrorReport) }

        /**
         * 启动 [ErrorReportDetailActivity]
         * @param context 实例
         * @param fileName 异常信息文件名 - [AppErrorReportBean.SummaryBean.fileName]
         */
        fun start(context: Context, fileName: String) =
            context.navigate<ErrorReportDetailActivity> { putExtra(EXTRA_APP_ERROR_FILE_NAME, fileName) }
    }

    private val logExport = ReportLogExport(this)
    private lateinit var report: ErrorReportController
    private var reportRequestId = 0
    private var isClosingForStorage = false

    override fun onCreate() {
        report = ErrorReportController(this, binding, logExport) { onBackPressedDispatcher.onBackPressed() }
        loadReport(intent)
    }

    override fun onResume() {
        super.onResume()
        report.onResume()
    }

    override fun onDestroy() {
        report.release()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        loadReport(intent)
    }

    private fun loadReport(intent: Intent) {
        val requestId = ++reportRequestId
        val pid = intent.getIntExtra(EXTRA_APP_ERROR_PID, -1)
        val fileName = intent.getStringExtra(EXTRA_APP_ERROR_FILE_NAME)
        fun show(bean: AppErrorReportBean, extra: String) {
            if (isClosingForStorage || isDestroyed || requestId != reportRequestId) return
            if (!bean.isEmpty) {
                intent.removeExtra(extra)
                intent.putExtra(EXTRA_APP_ERROR_REPORT, bean)
            }
            showReport(bean)
        }
        fun showFailure(status: ReportStorageResult.Status) {
            if (isClosingForStorage || isDestroyed || requestId != reportRequestId) return
            isClosingForStorage = true
            showReportStorageNotice(status)
        }
        fun showResult(status: ReportStorageResult.Status, bean: AppErrorReportBean?, extra: String) {
            if (status == ReportStorageResult.Status.READY) show(bean ?: AppErrorReportBean(), extra)
            else showFailure(status)
        }
        when {
            pid >= 0 -> FrameworkTool.fetchAppErrorReportData(this, pid) { result ->
                showResult(result.status, result.value, EXTRA_APP_ERROR_PID)
            }
            fileName != null -> FrameworkTool.fetchAppErrorReportsDetail(this, listOf(fileName)) { result ->
                showResult(result.status, result.value?.firstOrNull(), EXTRA_APP_ERROR_FILE_NAME)
            }
            else -> {
                val bean = runCatching { intent.getSerializableExtraCompat<AppErrorReportBean>(EXTRA_APP_ERROR_REPORT) }.getOrNull()
                if (bean == null) toastAndFinish(name = "AppErrorReport")
                else FrameworkTool.fetchAppErrorCount(this) {
                    if (isClosingForStorage || isDestroyed || requestId != reportRequestId) return@fetchAppErrorCount
                    if (it.status == ReportStorageResult.Status.READY) showReport(bean) else showFailure(it.status)
                }
            }
        }
    }

    private fun showReport(bean: AppErrorReportBean) {
        if (!bean.isEmpty) {
            report.show(bean)
            return
        }
        binding.appPanelScrollView.isVisible = false
        showDialog {
            title = getString(R.string.notice)
            msg = getString(R.string.unable_get_app_errors_record_tip)
            confirmButton(getString(R.string.got_it)) {
                cancel()
                finish()
            }
            cancelButton(getString(R.string.go_now)) {
                cancel()
                finish()
                navigate<ErrorReportListActivity>()
            }
            noCancelable()
        }
    }
}