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

import android.app.Activity
import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.Window
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toDrawable
import androidx.core.text.PrecomputedTextCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppErrorReportBean
import com.fankes.apperrortracker.const.MimeType
import com.fankes.apperrortracker.data.ConfigData
import com.fankes.apperrortracker.data.factory.bind
import com.fankes.apperrortracker.databinding.ActivityErrorReportDetailBinding
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.ui.transition.ContainerTransformReverser
import com.fankes.apperrortracker.utils.factory.copyToClipboard
import com.fankes.apperrortracker.utils.factory.navigate
import com.fankes.apperrortracker.utils.factory.openSelfSetting
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.factory.toast
import com.fankes.apperrortracker.utils.tool.AppIconLoader
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.fankes.apperrortracker.utils.tool.StackTraceShareHelper
import com.fankes.apperrortracker.wrapper.BuildConfigWrapper
import com.google.android.material.transition.platform.MaterialContainerTransform
import com.google.android.material.transition.platform.MaterialContainerTransformSharedElementCallback
import com.highcapable.betterandroid.system.extension.component.getSerializableExtraCompat
import com.highcapable.betterandroid.ui.extension.component.OnBackPressedCallback
import com.highcapable.betterandroid.ui.extension.component.base.getColorCompat
import com.highcapable.betterandroid.ui.extension.component.launch
import com.highcapable.betterandroid.ui.extension.component.trigger
import com.highcapable.betterandroid.ui.extension.view.textColor
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.hook.log.YLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class ErrorReportDetailActivity : BaseActivity<ActivityErrorReportDetailBinding>() {

    companion object {

        /** [AppErrorReportBean] 传值 */
        private const val EXTRA_APP_ERROR_REPORT = "app_error_report_extra"

        /** 异常进程 ID 传值 - 用于从通知打开时向宿主获取 [AppErrorReportBean] */
        private const val EXTRA_APP_ERROR_PID = "app_error_pid_extra"

        /** 异常信息文件名传值 - 用于从列表打开时向宿主获取 [AppErrorReportBean] */
        private const val EXTRA_APP_ERROR_FILE_NAME = "app_error_file_name_extra"

        /** 历史条目与全屏报告共享的容器名称 */
        private const val EXTRA_SHARED_ELEMENT = "shared_element_extra"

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

        /**
         * 从异常历史条目展开到全屏报告
         * @param activity 异常历史页面
         * @param fileName 异常报告文件名
         * @param sourceView 被点击的历史条目
         */
        fun start(activity: Activity, fileName: String, sourceView: View) {
            ContainerTransformReverser.captureSource(sourceView)
            val options = ActivityOptions.makeSceneTransitionAnimation(activity, sourceView, fileName)
            activity.navigate<ErrorReportDetailActivity>(options = options.toBundle()) {
                // 共享元素需要报告与来源页面处于同一个任务，不能使用 navigate 默认的 NEW_TASK。
                flags = 0
                putExtra(EXTRA_APP_ERROR_FILE_NAME, fileName)
                putExtra(EXTRA_SHARED_ELEMENT, fileName)
            }
        }
    }

    /** 当前报告所属应用 - 按包名和用户区分 */
    private var reportApp: Pair<String, Int>? = null

    /** 宿主返回的 APP 名称，标题滚动时直接使用 */
    private var reportAppName = ""

    /** 当前报告请求，忽略旧 Intent 的延迟回复 */
    private var reportRequestId = 0

    /** 当前 APP 信息请求，忽略较早返回的元数据 */
    private var appInfoRequestId = 0

    /** APP 图标加载器 */
    private val iconLoader = AppIconLoader(this)

    /** 预导出的异常堆栈 */
    private var stackTrace = ""

    /** 共享元素进入动画等待报告文本、名称和图标就绪 */
    private var isSharedElementPending = false
    private var isAppNameReady = false
    private var isAppIconReady = false
    private var isStackTraceReady = false

    private var containerTransformReverser: ContainerTransformReverser? = null
    private var isReportClosing = false

    /** 选择保存位置后写入异常报告 */
    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument(MimeType.LOG)) { uri ->
        if (uri != null) runCatching {
            contentResolver?.openOutputStream(uri)?.apply { write(stackTrace.toByteArray()) }?.close()
            toast(getString(R.string.export_error_report_success))
        }.onFailure { toast(getString(R.string.export_error_report_fail)) }
    }

    /**
     * 如果 [Intent] 中携带的是进程 ID 或文件名，向宿主获取 [AppErrorReportBean] 后再继续
     * @param intent 当前 [Intent]
     * @param onReady 数据就绪回调
     */
    private fun resolveExtra(intent: Intent?, onReady: () -> Unit) {
        val requestId = ++reportRequestId
        val pid = intent?.getIntExtra(EXTRA_APP_ERROR_PID, -1) ?: -1
        val fileName = intent?.getStringExtra(EXTRA_APP_ERROR_FILE_NAME)
        when {
            pid >= 0 -> FrameworkTool.fetchAppErrorReportData(this, pid) {
                if (isDestroyed || requestId != reportRequestId) return@fetchAppErrorReportData
                intent?.removeExtra(EXTRA_APP_ERROR_PID)
                intent?.putExtra(EXTRA_APP_ERROR_REPORT, it ?: AppErrorReportBean())
                onReady()
            }
            fileName != null -> FrameworkTool.fetchAppErrorReportsDetail(this, listOf(fileName)) {
                if (isDestroyed || requestId != reportRequestId) return@fetchAppErrorReportsDetail
                intent.removeExtra(EXTRA_APP_ERROR_FILE_NAME)
                // 记录在打开前已被移除时得到空的异常信息，界面会提示无法获取
                intent.putExtra(EXTRA_APP_ERROR_REPORT, it?.firstOrNull() ?: AppErrorReportBean())
                onReady()
            }
            else -> onReady()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        if (intent.hasExtra(EXTRA_SHARED_ELEMENT)) {
            window.requestFeature(Window.FEATURE_ACTIVITY_TRANSITIONS)
            setEnterSharedElementCallback(object : MaterialContainerTransformSharedElementCallback() {
                override fun onMapSharedElements(names: MutableList<String>, sharedElements: MutableMap<String, View>) {
                    super.onMapSharedElements(names, sharedElements)
                    // 中途反转可能耗时接近两次展开，背景恢复前窗口必须保持透明
                    window.transitionBackgroundFadeDuration = window.transitionBackgroundFadeDuration * 2 + 50L
                }
            })
            window.sharedElementsUseOverlay = false
            val enterTransform = createContainerTransform(entering = true)
            // 结束前隐藏报告并清空背景，避免 Material 恢复视图时提交全屏帧
            containerTransformReverser = ContainerTransformReverser(enterTransform) {
                if (!isDestroyed) {
                    binding.root.isVisible = false
                    window.setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
                    ContainerTransformReverser.restoreSource()
                    finishWithoutTransition()
                }
            }
            window.sharedElementEnterTransition = enterTransform
            window.sharedElementReturnTransition = createContainerTransform(entering = false)
            window.enterTransition = null
            window.returnTransition = null
            isSharedElementPending = true
            postponeEnterTransition()
        }
        super.onCreate(savedInstanceState)
    }

    private fun createContainerTransform(entering: Boolean) = MaterialContainerTransform(this, entering).apply {
        addTarget(R.id.root_view)
        setAllContainerColors(getColorCompat(R.color.colorThemeBackground))
        fadeMode = MaterialContainerTransform.FADE_MODE_THROUGH
    }

    private fun closeReport() {
        if (isReportClosing) return
        isReportClosing = true
        if (containerTransformReverser?.reverse() != true) finishAfterTransition()
    }

    private fun finishWithoutTransition() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun startSharedElementWhenReady() {
        if (!isSharedElementPending || !isAppNameReady || !isAppIconReady || !isStackTraceReady) return
        isSharedElementPending = false
        binding.root.doOnPreDraw { startPostponedEnterTransition() }
    }

    override fun onCreate() {
        binding.root.transitionName = intent.getStringExtra(EXTRA_SHARED_ELEMENT)
        onBackPressedDispatcher.addCallback(this, OnBackPressedCallback {
            intent?.removeExtra(EXTRA_APP_ERROR_REPORT)
            if (intent.hasExtra(EXTRA_SHARED_ELEMENT)) closeReport()
            else trigger(onBackPressedDispatcher)
        })
        resolveExtra(intent) { initialize() }
    }

    private fun initialize() {
        if (initUi(intent).not()) {
            isSharedElementPending = false
            binding.root.doOnPreDraw { startPostponedEnterTransition() }
            return
        }
        binding.titleBackIcon.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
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
        val app = appErrorReport.packageName to appErrorReport.userId
        if (reportApp != app) {
            reportAppName = appErrorReport.packageName
            binding.appInfoItem.setOnClickListener(null)
            binding.appInfoItem.isClickable = false
        }
        reportApp = app
        binding.printIcon.setOnClickListener {
            YLog.error(msg = appErrorReport.stackTrace)
            toast(getString(R.string.print_to_logcat_success))
        }
        binding.copyIcon.setOnClickListener {
            StackTraceShareHelper.showChoose(context = this, getString(R.string.copy_error_stack)) { sDeviceBrand, sDeviceModel, sDisplay, sPackageName ->
                copyToClipboard(appErrorReport.stackOutputShareContent(sDeviceBrand, sDeviceModel, sDisplay, sPackageName))
            }
        }
        /**
         * 选择要包含的内容后生成错误报告
         * @param title 对话框标题
         * @param callback 回调文件名和文件内容
         */
        fun chooseReport(title: String, callback: (fileName: String, content: String) -> Unit) =
            StackTraceShareHelper.showChoose(context = this, title) { sDeviceBrand, sDeviceModel, sDisplay, sPackageName ->
                val packageName = if (sPackageName) appErrorReport.packageName else "anonymous"
                callback(
                    "${packageName}_${appErrorReport.fileTime}.log",
                    appErrorReport.stackOutputFileContent(sDeviceBrand, sDeviceModel, sDisplay, sPackageName)
                )
            }
        binding.exportIcon.setOnClickListener {
            chooseReport(getString(R.string.export_to_file)) { fileName, content ->
                stackTrace = content
                runCatching { exportLauncher.launch(fileName) }.onFailure { toast(msg = "Start Android SAF failed") }
            }
        }
        binding.shareIcon.setOnClickListener {
            chooseReport(getString(R.string.share_error_report)) { fileName, content ->
                runCatching {
                    val file = File(cacheDir, fileName)
                    file.deleteOnExit()
                    file.writeText(content)
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "application/octet-stream"
                        putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(this@ErrorReportDetailActivity, "$packageName.provider", file))
                    }, getString(R.string.share_error_report)))
                }.onFailure { toast(msg = "Create temp file failed") }
            }
        }
        val requestId = reportRequestId
        iconLoader.load(binding.appIcon, appErrorReport.packageName, appErrorReport.userId) {
            if (requestId != reportRequestId) return@load
            isAppIconReady = true
            startSharedElementWhenReady()
        }
        binding.appNameText.text = reportAppName
        updateAppInfoItem()
        binding.appVersionText.text = appErrorReport.versionBrand
        binding.appUserIdText.isVisible = appErrorReport.userId > 0
        binding.appUserIdText.text = getString(R.string.user_id, appErrorReport.userId.toString())
        binding.appCpuAbiText.text = appErrorReport.cpuAbi.ifBlank { getString(R.string.no_cpu_abi) }
        binding.appTargetSdkText.text = getString(R.string.app_target_sdk, appErrorReport.targetSdk.toString())
        binding.appMinSdkText.text = getString(R.string.app_min_sdk, appErrorReport.minSdk.toString())
        binding.jvmErrorPanel.isGone = appErrorReport.isNativeCrash
        binding.errorTypeIcon.setImageResource(if (appErrorReport.isNativeCrash) R.drawable.ic_cpp else R.drawable.ic_java)
        binding.errorProcessItem.isVisible = appErrorReport.processName.isNotBlank() && appErrorReport.processName != appErrorReport.packageName
        binding.errorProcessText.text = appErrorReport.processName
        binding.errorInfoText.text = appErrorReport.exceptionMessage
        binding.errorTypeText.text = appErrorReport.exceptionClassName
        binding.errorFileNameText.text = appErrorReport.throwFileName
        binding.errorThrowClassText.text = appErrorReport.throwClassName
        binding.errorThrowMethodText.text = appErrorReport.throwMethodName
        binding.errorLineNumberText.text = appErrorReport.throwLineNumber.toString()
        binding.errorRecordTimeText.text = appErrorReport.dateTime
        bindStackTrace(appErrorReport.stackTrace)
        binding.appPanelScrollView.setOnScrollChangeListener { _, _, y, _, _ ->
            binding.detailTitleText.text = if (y >= 30.dp)
                reportAppName
            else getString(R.string.error_report)
        }
        return true
    }

    private fun bindStackTrace(text: String) {
        isStackTraceReady = false
        val requestId = reportRequestId
        val movableParams = TextViewCompat.getTextMetricsParams(binding.errorStackTraceMovableText)
        val fixedParams = TextViewCompat.getTextMetricsParams(binding.errorStackTraceFixedText)
        launch {
            // 长堆栈的字形测量不能占用页面进入动画的主线程
            val (movable, fixed) = withContext(Dispatchers.Default) {
                PrecomputedTextCompat.create(text, movableParams) to PrecomputedTextCompat.create(text, fixedParams)
            }
            if (requestId != reportRequestId) return@launch
            TextViewCompat.setPrecomputedText(binding.errorStackTraceMovableText, movable)
            TextViewCompat.setPrecomputedText(binding.errorStackTraceFixedText, fixed)
            isStackTraceReady = true
            resetScrollView()
            startSharedElementWhenReady()
        }
    }

    /** 修复在一些小屏设备上设置了 [TextView.setTextIsSelectable] 后布局自动上滑问题 */
    private fun resetScrollView() {
        binding.rootView.post {
            binding.appPanelScrollView.scrollTo(0, 0)
            binding.errorStackTraceScrollView.scrollTo(0, 0)
        }
    }

    /** 从宿主刷新名称和安装状态，点击时再次确认后打开应用信息 */
    private fun updateAppInfoItem(openSettings: Boolean = false) {
        val app = reportApp ?: return
        val requestId = ++appInfoRequestId
        FrameworkTool.fetchAppInfos(this, listOf(app)) { infos ->
            if (isDestroyed || requestId != appInfoRequestId || reportApp != app) return@fetchAppInfos
            isAppNameReady = true
            startSharedElementWhenReady()
            // 空响应可能是通信超时，保留已有名称和安装状态
            val info = infos.firstOrNull { it.packageName == app.first && it.userId == app.second } ?: return@fetchAppInfos
            reportAppName = info.name.ifBlank { app.first }
            binding.appNameText.text = reportAppName
            binding.detailTitleText.text = if (binding.appPanelScrollView.scrollY >= 30.dp) reportAppName else getString(R.string.error_report)
            binding.appInfoItem.setOnClickListener(null)
            binding.appInfoItem.isClickable = false
            if (info.isInstalled) {
                binding.appInfoItem.setOnClickListener { updateAppInfoItem(openSettings = true) }
                if (openSettings) openSelfSetting(app.first)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val alwaysDark = ConfigData.getBoolean(ConfigData.ALWAYS_USE_DARK_STACK_TRACE)
        val backgroundTint = ColorStateList.valueOf(getColorCompat(if (alwaysDark) R.color.colorStackBackgroundDark else R.color.colorStackBackground))
        val textColor = getColorCompat(if (alwaysDark) R.color.colorStackTextDark else R.color.colorStackText)
        binding.errorStackTraceScrollView.backgroundTintList = backgroundTint
        binding.errorStackTraceFixedText.backgroundTintList = backgroundTint
        binding.errorStackTraceMovableText.textColor = textColor
        binding.errorStackTraceFixedText.textColor = textColor
        updateAppInfoItem()
    }

    override fun onDestroy() {
        containerTransformReverser?.release()
        containerTransformReverser = null
        super.onDestroy()
        iconLoader.release()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        appInfoRequestId++
        reportApp = null
        binding.appInfoItem.setOnClickListener(null)
        binding.appInfoItem.isClickable = false
        resolveExtra(intent) { if (initUi(intent)) binding.appPanelScrollView.scrollTo(0, 0) }
    }
}