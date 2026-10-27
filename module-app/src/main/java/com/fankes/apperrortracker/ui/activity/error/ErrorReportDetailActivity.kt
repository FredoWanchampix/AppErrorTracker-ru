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
@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")

package com.fankes.apperrortracker.ui.activity.error

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.TextView
import androidx.core.content.FileProvider
import androidx.core.view.isGone
import androidx.core.view.isVisible
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppErrorReportBean
import com.fankes.apperrortracker.data.ConfigData
import com.fankes.apperrortracker.data.factory.bind
import com.fankes.apperrortracker.databinding.ActivityErrorReportDetailBinding
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.utils.factory.appIconOf
import com.fankes.apperrortracker.utils.factory.appNameOf
import com.fankes.apperrortracker.utils.factory.copyToClipboard
import com.fankes.apperrortracker.utils.factory.navigate
import com.fankes.apperrortracker.utils.factory.openSelfSetting
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.factory.toast
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.fankes.apperrortracker.utils.tool.StackTraceShareHelper
import com.fankes.apperrortracker.wrapper.BuildConfigWrapper
import com.highcapable.betterandroid.system.extension.component.getSerializableExtraCompat
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.hook.log.YLog
import java.io.File

class ErrorReportDetailActivity : BaseActivity<ActivityErrorReportDetailBinding>() {

    companion object {

        /** 请求保存文件回调标识 */
        private const val WRITE_REQUEST_CODE = 0

        /** [AppErrorReportBean] 传值 */
        private const val EXTRA_APP_ERROR_REPORT = "app_error_report_extra"

        /** 异常进程 ID 传值 - 用于从通知打开时向宿主获取 [AppErrorReportBean] */
        private const val EXTRA_APP_ERRORS_PID = "app_errors_pid_extra"

        /**
         * 创建通过进程 ID 打开 [ErrorReportDetailActivity] 的 [Intent]
         * @param pid 异常进程 ID
         * @return [Intent]
         */
        fun intent(pid: Int) = Intent().apply {
            component = ComponentName(BuildConfigWrapper.APPLICATION_ID, classOf<ErrorReportDetailActivity>().name)
            putExtra(EXTRA_APP_ERRORS_PID, pid)
        }

        /**
         * 启动 [ErrorReportDetailActivity]
         * @param context 实例
         * @param appErrorReport 应用异常信息
         */
        fun start(context: Context, appErrorReport: AppErrorReportBean) =
            context.navigate<ErrorReportDetailActivity> { putExtra(EXTRA_APP_ERROR_REPORT, appErrorReport) }
    }

    /** 预导出的异常堆栈 */
    private var stackTrace = ""

    /**
     * 如果 [Intent] 中携带的是进程 ID，向宿主获取 [AppErrorReportBean] 后再继续
     * @param intent 当前 [Intent]
     * @param onReady 数据就绪回调
     */
    private fun resolveByPid(intent: Intent?, onReady: () -> Unit) {
        val pid = intent?.getIntExtra(EXTRA_APP_ERRORS_PID, -1) ?: -1
        if (pid < 0) return onReady()
        FrameworkTool.fetchAppErrorReportData(this, pid) {
            intent?.removeExtra(EXTRA_APP_ERRORS_PID)
            intent?.putExtra(EXTRA_APP_ERROR_REPORT, it)
            onReady()
        }
    }

    override fun onCreate() = resolveByPid(intent) { initialize() }

    private fun initialize() {
        if (initUi(intent).not()) return
        binding.titleBackIcon.setOnClickListener { onBackPressed() }
        binding.autoWrapErrorStackTraceSwitch.bind(ConfigData.ENABLE_AUTO_WRAP_ERROR_STACK_TRACE) {
            onInitialize {
                binding.errorStackTraceScrollView.isGone = it
                binding.errorStackTraceFixedText.isVisible = it
            }
            onChanged {
                reinitialize()
                resetScrollView()
            }
        }
        binding.detailTitleText.setOnClickListener { binding.appPanelScrollView.smoothScrollTo(0, 0) }
        resetScrollView()
    }

    /**
     * 从 [Intent] 中解析 [AppErrorReportBean] 并加载至界面
     *
     * @param intent 用于获取并解析 [AppErrorReportBean] 的 [Intent] 实例
     * @return [Boolean] 是否解析成功：true 为成功；false 为失败，可能是 [Intent] 为空或者 [AppErrorReportBean] 为空
     */
    private fun initUi(intent: Intent?): Boolean {
        val appErrorReport = runCatching { intent?.getSerializableExtraCompat<AppErrorReportBean>(EXTRA_APP_ERROR_REPORT) }.getOrNull()
        if (appErrorReport == null) {
            toastAndFinish(name = "AppErrorReport")
            return false
        }
        if (appErrorReport.isEmpty) {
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
            return false
        }
        binding.appInfoItem.setOnClickListener { openSelfSetting(appErrorReport.packageName) }
        binding.printIcon.setOnClickListener {
            YLog.error(msg = appErrorReport.stackTrace)
            toast(getString(R.string.print_to_logcat_success))
        }
        binding.copyIcon.setOnClickListener {
            StackTraceShareHelper.showChoose(context = this, getString(R.string.copy_error_stack)) { sDeviceBrand, sDeviceModel, sDisplay, sPackageName ->
                copyToClipboard(appErrorReport.stackOutputShareContent(sDeviceBrand, sDeviceModel, sDisplay, sPackageName))
            }
        }
        binding.exportIcon.setOnClickListener {
            StackTraceShareHelper.showChoose(context = this, getString(R.string.export_to_file)) { sDeviceBrand, sDeviceModel, sDisplay, sPackageName ->
                stackTrace = appErrorReport.stackOutputFileContent(sDeviceBrand, sDeviceModel, sDisplay, sPackageName)
                runCatching {
                    startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/application"
                        val packageName = if (sPackageName) appErrorReport.packageName else "anonymous"
                        putExtra(Intent.EXTRA_TITLE, "${packageName}_${appErrorReport.utcTime}.log")
                    }, WRITE_REQUEST_CODE)
                }.onFailure { toast(msg = "Start Android SAF failed") }
            }
        }
        binding.shareIcon.setOnClickListener {
            StackTraceShareHelper.showChoose(context = this, getString(R.string.share_error_stack)) { sDeviceBrand, sDeviceModel, sDisplay, sPackageName ->
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    val content = appErrorReport.stackOutputShareContent(sDeviceBrand, sDeviceModel, sDisplay, sPackageName)
                    if (ConfigData.isShareWithFile) {
                        type = "application/octet-stream"
                        runCatching {
                            val file = File.createTempFile("app_errors_stacktrace_", ".log", cacheDir)
                            file.deleteOnExit()
                            file.writeText(content)
                            putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(this@ErrorReportDetailActivity, "$packageName.provider", file))
                        }.onFailure {
                            toast(msg = "Create temp file failed")
                        }
                    } else {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, content)
                    }
                }, getString(R.string.share_error_stack)))
            }
        }
        binding.appIcon.setImageDrawable(appIconOf(appErrorReport.packageName))
        binding.appNameText.text = appNameOf(appErrorReport.packageName).ifBlank { appErrorReport.packageName }
        binding.appVersionText.text = appErrorReport.versionBrand
        binding.appUserIdText.isVisible = appErrorReport.userId > 0
        binding.appUserIdText.text = getString(R.string.user_id, appErrorReport.userId.toString())
        binding.appCpuAbiText.text = appErrorReport.cpuAbi.ifBlank { getString(R.string.no_cpu_abi) }
        binding.appTargetSdkText.text = getString(R.string.app_target_sdk, appErrorReport.targetSdk.toString())
        binding.appMinSdkText.text = getString(R.string.app_min_sdk, appErrorReport.minSdk.toString())
        binding.jvmErrorPanel.isGone = appErrorReport.isNativeCrash
        binding.errorTypeIcon.setImageResource(if (appErrorReport.isNativeCrash) R.drawable.ic_cpp else R.drawable.ic_java)
        binding.errorInfoText.text = appErrorReport.exceptionMessage
        binding.errorTypeText.text = appErrorReport.exceptionClassName
        binding.errorFileNameText.text = appErrorReport.throwFileName
        binding.errorThrowClassText.text = appErrorReport.throwClassName
        binding.errorThrowMethodText.text = appErrorReport.throwMethodName
        binding.errorLineNumberText.text = appErrorReport.throwLineNumber.toString()
        binding.errorRecordTimeText.text = appErrorReport.dateTime
        binding.errorStackTraceMovableText.text = appErrorReport.stackTrace
        binding.errorStackTraceFixedText.text = appErrorReport.stackTrace
        binding.appPanelScrollView.setOnScrollChangeListener { _, _, y, _, _ ->
            binding.detailTitleText.text = if (y >= 30.dp)
                appNameOf(appErrorReport.packageName).ifBlank { appErrorReport.packageName }
            else getString(R.string.error_report)
        }
        return true
    }

    /** 修复在一些小屏设备上设置了 [TextView.setTextIsSelectable] 后布局自动上滑问题 */
    private fun resetScrollView() {
        binding.rootView.post {
            binding.appPanelScrollView.scrollTo(0, 0)
            binding.errorStackTraceScrollView.scrollTo(0, 0)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == WRITE_REQUEST_CODE && resultCode == RESULT_OK) runCatching {
            data?.data?.let {
                contentResolver?.openOutputStream(it)?.apply { write(stackTrace.toByteArray()) }?.close()
                toast(getString(R.string.export_error_report_success))
            } ?: toast(getString(R.string.export_error_report_fail))
        }.onFailure { toast(getString(R.string.export_error_report_fail)) }
    }

    @SuppressLint("GestureBackNavigation")
    override fun onBackPressed() {
        intent?.removeExtra(EXTRA_APP_ERROR_REPORT)
        super.onBackPressed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        resolveByPid(intent) { if (initUi(intent)) binding.appPanelScrollView.scrollTo(0, 0) }
    }
}