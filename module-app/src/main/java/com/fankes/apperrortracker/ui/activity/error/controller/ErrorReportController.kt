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

import android.animation.ValueAnimator
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Rect
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.content.FileProvider
import androidx.core.text.PrecomputedTextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppErrorReportBean
import com.fankes.apperrortracker.bean.AppInfoBean
import com.fankes.apperrortracker.bean.MutedAppBean
import com.fankes.apperrortracker.bean.ReportStorageResult
import com.fankes.apperrortracker.const.MimeType
import com.fankes.apperrortracker.data.ConfigData
import com.fankes.apperrortracker.data.enum.AppErrorType
import com.fankes.apperrortracker.data.enum.ReportShareField
import com.fankes.apperrortracker.data.factory.bind
import com.fankes.apperrortracker.databinding.ActivityErrorReportDetailBinding
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.ui.window.AppPopupMenu
import com.fankes.apperrortracker.utils.factory.copyToClipboard
import com.fankes.apperrortracker.utils.factory.currentUserId
import com.fankes.apperrortracker.utils.factory.openSelfSetting
import com.fankes.apperrortracker.utils.factory.showReportStorageNotice
import com.fankes.apperrortracker.utils.factory.timedMuteText
import com.fankes.apperrortracker.utils.factory.toast
import com.fankes.apperrortracker.utils.tool.AppIconLoader
import com.fankes.apperrortracker.utils.tool.CrashFloodTracker
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.fankes.apperrortracker.utils.tool.StackTraceShareHelper
import com.highcapable.betterandroid.ui.extension.component.base.getColorCompat
import com.highcapable.betterandroid.ui.extension.component.launch
import com.highcapable.betterandroid.ui.extension.component.runDelayed
import com.highcapable.betterandroid.ui.extension.view.textColor
import com.highcapable.yukihookapi.hook.log.YLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 在独立 Activity 和历史页内复用同一份报告内容与操作
 * @param activity 当前页面
 * @param binding 报告布局
 * @param logExport 报告导出入口
 * @param onFilterApp 只看此应用的回调，传入时显示入口
 * @param onBack 收起报告或返回上一页
 */
class ErrorReportController(
    private val activity: BaseActivity<*>,
    private val binding: ActivityErrorReportDetailBinding,
    private val logExport: ReportLogExport,
    private val onFilterApp: ((AppInfoBean) -> Unit)? = null,
    onBack: () -> Unit
) {

    private companion object {
        const val STACK_ACTION_FADE_DURATION = 150L
        const val STACK_ACTION_FEEDBACK_DURATION = 1_000L
        const val MUTE_REPORT_MAX_AGE = 600_000L
    }

    private val iconLoader = AppIconLoader(activity)
    private val titleScrollThreshold get() = with(activity) { 30.dp }
    private var reportApp: Pair<String, Int>? = null
    private var reportAppName = ""
    private var reportVersion = 0
    private var appInfoRequestId = 0
    private var isAppNameReady = false
    private var isAppIconReady = false
    private var isStackPreviewReady = false
    private var stackReport: AppErrorReportBean? = null
    private var stackRequestId = 0
    private var stackJob: Job? = null
    private var stackOpened: CompletableDeferred<Unit>? = null
    private var onReady: (() -> Unit)? = null
    private var reportTimestamp = 0L
    private var reportType = AppErrorType.JVM
    private var muteRequestId = 0
    private var mutePending = false
    private var muteExpiryJob: Job? = null
    private var muteMenu: AppPopupMenu<MutedAppBean.MuteType>? = null
    private val mutedAppsJob = activity.launch {
        activity.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            FrameworkTool.mutedErrorAppsVersion.collect { refreshMuteAction() }
        }
    }

    private val printStackAction = StackActionFeedback(binding.printIcon, R.drawable.ic_print, R.string.print_to_logcat_success)
    private val copyStackAction = StackActionFeedback(binding.copyStackIcon, R.drawable.ic_copy, R.string.copied)

    init {
        binding.titleBar.layoutTransition?.setAnimateParentHierarchy(false)
        binding.titleBackIcon.setOnClickListener { onBack() }
        binding.filterAppIcon.isVisible = onFilterApp != null
        binding.autoWrapErrorStackTraceSwitch.bind(ConfigData.ENABLE_AUTO_WRAP_ERROR_STACK_TRACE) {
            onInitialize { updateStackTraceMode(it) }
            onChanged { stackReport?.let { bindStackTrace(it, waitForSwitch = true) } }
        }
        binding.detailTitleText.setOnClickListener { binding.appPanelScrollView.smoothScrollTo(0, 0) }
    }

    /** 绑定报告；名称、图标和首屏堆栈就绪后转场，展开后加载完整正文 */
    fun show(appErrorReport: AppErrorReportBean, onReady: (() -> Unit)? = null) {
        reportVersion++
        isAppNameReady = false
        isAppIconReady = false
        isStackPreviewReady = false
        this.onReady = onReady
        stackOpened = if (onReady != null) CompletableDeferred() else null
        binding.appPanelScrollView.isVisible = true
        val app = appErrorReport.packageName to appErrorReport.userId
        if (reportApp != app) {
            reportAppName = appErrorReport.packageName
            binding.appInfoItem.setOnClickListener(null)
            binding.appInfoItem.isClickable = false
        }
        reportApp = app
        reportTimestamp = appErrorReport.timestamp
        reportType = appErrorReport.type
        mutePending = false
        setMuteActionVisible(false)
        refreshMuteAction()
        binding.muteAppIcon.setOnClickListener { showMuteMenu() }
        /**
         * 选择要包含的内容后生成错误报告
         * @param title 对话框标题
         * @param actionText 执行操作的按钮文本
         * @param callback 回调文件名和文件内容
         */
        fun chooseReport(title: String, actionText: String, callback: (fileName: String, content: String) -> Unit) =
            StackTraceShareHelper.showChoose(context = activity, title, actionText) { includedFields ->
                val packageName = if (ReportShareField.PACKAGE_NAME in includedFields) appErrorReport.packageName else "anonymous"
                val useMarkdown = ConfigData.getBoolean(ConfigData.USE_MARKDOWN_REPORT)
                val extension = if (useMarkdown) "md" else "log"
                callback(
                    "${packageName}_${appErrorReport.fileTime}.$extension",
                    appErrorReport.stackOutputFileContent(includedFields, useMarkdown)
                )
            }
        binding.filterAppIcon.setOnClickListener {
            onFilterApp?.invoke(AppInfoBean(reportAppName, appErrorReport.packageName, appErrorReport.userId))
        }
        binding.exportIcon.setOnClickListener {
            chooseReport(getString(R.string.export_to_file), getString(R.string.export)) { fileName, content ->
                logExport.launch(fileName, content)
            }
        }
        binding.shareIcon.setOnClickListener { anchor ->
            AppPopupMenu(activity, listOf(R.string.share_as_text to false, R.string.share_as_file to true), minWidthDp = 0) { asFile ->
                chooseReport(getString(R.string.share_error_report), getString(R.string.share)) { fileName, content ->
                    runCatching {
                        activity.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                            if (asFile) {
                                val file = File(activity.cacheDir, fileName)
                                file.deleteOnExit()
                                file.writeText(content)
                                type = if (file.extension == "md") MimeType.MD else MimeType.LOG
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(activity, "${activity.packageName}.provider", file))
                            } else {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, content)
                            }
                        }, getString(R.string.share_error_report)))
                    }.onFailure {
                        YLog.error("Cannot share error report", it)
                        activity.toast(getString(R.string.share_error_report_fail))
                    }
                }
                true
            }.show(anchor, verticalOffsetDp = 16)
        }
        val requestId = reportVersion
        iconLoader.load(binding.appIcon, appErrorReport.packageName, appErrorReport.userId) {
            if (requestId != reportVersion) return@load
            isAppIconReady = true
            notifyReady()
        }
        binding.appNameText.text = reportAppName
        updateAppInfoItem()
        binding.appVersionText.text = appErrorReport.versionBrand
        binding.errorBackgroundText.isVisible = appErrorReport.isForeground == false
        binding.appUserIdText.isVisible = appErrorReport.userId > 0
        refreshUserName()
        binding.appCpuAbiText.text = appErrorReport.cpuAbi.ifBlank { getString(R.string.no_cpu_abi) }
        binding.appTargetSdkText.text = getString(R.string.app_target_sdk, appErrorReport.targetSdk.toString())
        binding.appMinSdkText.text = getString(R.string.app_min_sdk, appErrorReport.minSdk.toString())
        binding.jvmErrorPanel.isGone = appErrorReport.type != AppErrorType.JVM
        binding.errorTypeItem.isVisible = appErrorReport.type != AppErrorType.NATIVE
        binding.errorTypeIcon.setImageResource(when (appErrorReport.type) {
            AppErrorType.ANR -> R.drawable.ic_anr
            AppErrorType.NATIVE -> R.drawable.ic_cpp
            AppErrorType.JVM -> R.drawable.ic_java
        })
        binding.errorProcessItem.isVisible = appErrorReport.processName.isNotBlank() && appErrorReport.processName != appErrorReport.packageName
        binding.errorProcessText.text = appErrorReport.processName
        binding.errorActivityItem.isVisible = appErrorReport.errorActivity.isNotEmpty()
        binding.errorActivityText.text = appErrorReport.errorActivity
        binding.errorProcessDivider.isVisible = binding.errorProcessItem.isVisible || binding.errorActivityItem.isVisible
        binding.errorInfoText.text = when (appErrorReport.type) {
            AppErrorType.JVM -> appErrorReport.jvmError.exceptionMessage
            AppErrorType.NATIVE -> appErrorReport.nativeError.exceptionMessage
            AppErrorType.ANR -> appErrorReport.anrError.reason
        }
        binding.errorTypeText.text = if (appErrorReport.type == AppErrorType.ANR) getString(R.string.anr_type) else appErrorReport.jvmError.exceptionClassName
        binding.errorFileNameText.text = appErrorReport.jvmError.throwFileName
        binding.errorThrowClassText.text = appErrorReport.jvmError.throwClassName
        binding.errorThrowMethodText.text = appErrorReport.jvmError.throwMethodName
        binding.errorLineNumberText.text = appErrorReport.jvmError.throwLineNumber.toString()
        binding.errorRecordTimeText.text = appErrorReport.dateTime
        stackReport = appErrorReport
        bindStackTrace(appErrorReport)
        binding.appPanelScrollView.setOnScrollChangeListener { _, _, y, _, _ ->
            binding.detailTitleText.text = if (y >= titleScrollThreshold)
                reportAppName
            else getString(R.string.error_report)
        }
    }

    /** 容器展开完成后，在下一帧开始加载堆栈 */
    fun onOpened() {
        val opened = stackOpened ?: return
        binding.rootView.postOnAnimation {
            if (stackOpened === opened) opened.complete(Unit)
        }
    }

    /** 更新主题配色，并在从系统应用设置返回时刷新安装状态 */
    fun onResume() {
        val alwaysDark = ConfigData.getBoolean(ConfigData.ALWAYS_USE_DARK_STACK_TRACE)
        val backgroundTint = ColorStateList.valueOf(activity.getColorCompat(if (alwaysDark) R.color.colorStackBackgroundDark else R.color.colorStackBackground))
        val textColor = activity.getColorCompat(if (alwaysDark) R.color.colorStackTextDark else R.color.colorStackText)
        val headerTextColor = activity.getColorCompat(if (alwaysDark) R.color.white else R.color.colorTextGray)
        binding.errorStackTracePanel.backgroundTintList = backgroundTint
        binding.autoWrapErrorStackTraceSwitch.textColor = headerTextColor
        binding.autoWrapErrorStackTraceSwitch.useDarkTrackColors(alwaysDark)
        binding.errorStackTraceDivider.setBackgroundColor(headerTextColor)
        binding.printIcon.isActivated = alwaysDark
        binding.copyStackIcon.isActivated = alwaysDark
        binding.errorStackTraceMovableText.textColor = textColor
        binding.errorStackTraceFixedText.textColor = textColor
        updateAppInfoItem()
        refreshUserName()
        refreshMuteAction()
    }

    /** 关闭嵌入报告或销毁页面时忽略尚未返回的结果 */
    fun release() {
        reportVersion++
        appInfoRequestId++
        onReady = null
        stackRequestId++
        stackJob?.cancel()
        stackOpened?.cancel()
        stackOpened = null
        stackReport = null
        muteRequestId++
        mutedAppsJob.cancel()
        setMuteActionVisible(false)
        printStackAction.cancelFeedback()
        copyStackAction.cancelFeedback()
        iconLoader.release()
    }

    private fun getString(id: Int, vararg args: Any) = if (args.isEmpty())
        activity.getString(id)
    else activity.getString(id, *args)

    private fun refreshUserName() {
        val userId = reportApp?.second ?: return
        binding.appUserIdText.text = FrameworkTool.appUserName(activity, userId)
        if (userId <= 0) return
        val requestId = reportVersion
        FrameworkTool.fetchAppUsers(activity) {
            if (requestId == reportVersion && !activity.isDestroyed)
                binding.appUserIdText.text = FrameworkTool.appUserName(activity, userId)
        }
    }

    private fun updateStackTraceMode(autoWrap: Boolean) {
        binding.errorStackTraceScrollView.isGone = autoWrap
        binding.errorStackTraceFixedText.isVisible = autoWrap
    }

    private fun bindStackTrace(report: AppErrorReportBean, waitForSwitch: Boolean = false) {
        stackJob?.cancel()
        val requestId = ++stackRequestId
        val opened = stackOpened
        stackJob = activity.launch {
            if (waitForSwitch) binding.autoWrapErrorStackTraceSwitch.awaitThumbSettled()
            if (requestId != stackRequestId) return@launch
            printStackAction.cancelFeedback()
            copyStackAction.cancelFeedback()
            binding.printIcon.isEnabled = false
            binding.copyStackIcon.isEnabled = false
            binding.errorStackTraceMovableText.text = ""
            binding.errorStackTraceFixedText.text = ""
            binding.errorStackTraceLoading.isVisible = true
            val autoWrap = ConfigData.getBoolean(ConfigData.ENABLE_AUTO_WRAP_ERROR_STACK_TRACE)
            updateStackTraceMode(autoWrap)
            val target = if (autoWrap) binding.errorStackTraceFixedText else binding.errorStackTraceMovableText
            val params = TextViewCompat.getTextMetricsParams(target)
            resetScrollView()
            isStackPreviewReady = false
            val laidOut = CompletableDeferred<Unit>()
            binding.errorStackTraceContent.doOnPreDraw { laidOut.complete(Unit) }
            binding.errorStackTraceContent.invalidate()
            laidOut.await()
            if (requestId != stackRequestId) return@launch
            val viewport = binding.appPanelScrollView
            val bounds = Rect(0, 0, target.width, target.height)
            viewport.offsetDescendantRectToMyCoords(target, bounds)
            val height = (viewport.height - viewport.paddingBottom - bounds.top - target.compoundPaddingTop).coerceAtLeast(0)
            val width = if (autoWrap) (target.width - target.compoundPaddingLeft - target.compoundPaddingRight).coerceAtLeast(1)
            else 1024 * 1024 // TextView 不换行布局使用的宽度
            val spacingExtra = target.lineSpacingExtra
            val spacingMultiplier = target.lineSpacingMultiplier
            val includePad = target.includeFontPadding
            val [content, preview] = withContext(Dispatchers.Default) {
                val content = report.diagnosticContent
                val preview = createStackPreview(content, params, width, height, spacingExtra, spacingMultiplier, includePad)
                content to PrecomputedTextCompat.create(preview, params)
            }
            if (requestId != stackRequestId) return@launch
            TextViewCompat.setPrecomputedText(target, preview)
            val previewLaidOut = CompletableDeferred<Unit>()
            binding.errorStackTraceContent.doOnPreDraw {
                if (requestId == stackRequestId) {
                    binding.errorStackTraceLoading.isVisible = false
                    isStackPreviewReady = true
                    notifyReady()
                }
                previewLaidOut.complete(Unit)
            }
            binding.errorStackTraceContent.invalidate()
            previewLaidOut.await()
            opened?.await()
            // 展开结束后才准备并提交全文，保留首屏预览直到替换完成
            val text = withContext(Dispatchers.Default) {
                PrecomputedTextCompat.create(content, params)
            }
            if (requestId != stackRequestId) return@launch
            TextViewCompat.setPrecomputedText(target, text)
            printStackAction.bind {
                YLog.error(msg = text.toString())
                true
            }
            copyStackAction.bind { activity.copyToClipboard(text.toString(), showSuccessToast = false) }
        }
    }

    private fun createStackPreview(
        content: String,
        params: PrecomputedTextCompat.Params,
        width: Int,
        height: Int,
        spacingExtra: Float,
        spacingMultiplier: Float,
        includePad: Boolean
    ): String {
        if (height <= 0 || content.isEmpty()) return ""
        var end = 0
        while (end < content.length) {
            // 逐段测量有限前缀，单段过长时分批读取，不能先排版整份报告
            val limit = (end + 1_024).coerceAtMost(content.length)
            val newline = (end until limit).firstOrNull { content[it] == '\n' }
            end = newline?.plus(1) ?: limit
            if (end < content.length && content[end - 1].isHighSurrogate() && content[end].isLowSurrogate()) end++
            val layout = StaticLayout.Builder.obtain(content, 0, end, params.textPaint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(checkNotNull(params.textDirection))
                .setBreakStrategy(params.breakStrategy)
                .setHyphenationFrequency(params.hyphenationFrequency)
                .setLineSpacing(spacingExtra, spacingMultiplier)
                .setIncludePad(includePad)
                .build()
            if (layout.height >= height || end == content.length) {
                val line = layout.getLineForVertical(height - 1)
                return content.substring(0, layout.getLineEnd(line))
            }
        }
        return content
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
        FrameworkTool.fetchAppInfos(activity, listOf(app)) { infos ->
            if (activity.isDestroyed || requestId != appInfoRequestId || reportApp != app) return@fetchAppInfos
            isAppNameReady = true
            notifyReady()
            // 空响应可能是通信超时，保留已有名称和安装状态
            val info = infos.firstOrNull { it.packageName == app.first && it.userId == app.second } ?: return@fetchAppInfos
            reportAppName = info.name.ifBlank { app.first }
            binding.appNameText.text = reportAppName
            binding.detailTitleText.text = if (binding.appPanelScrollView.scrollY >= titleScrollThreshold) reportAppName else getString(R.string.error_report)
            binding.appInfoItem.setOnClickListener(null)
            binding.appInfoItem.isClickable = false
            if (info.isInstalled) {
                binding.appInfoItem.setOnClickListener { updateAppInfoItem(openSettings = true) }
                if (openSettings) {
                    if (app.second != currentUserId)
                        FrameworkTool.openAppSettings(activity, app.first, app.second) { opened ->
                            if (!opened && !activity.isDestroyed) activity.toast(msg = "Cannot open \"${app.first}\"")
                        }
                    else activity.openSelfSetting(app.first)
                }
            }
        }
    }

    private fun muteActionRemaining(): Long {
        val age = System.currentTimeMillis() - reportTimestamp
        return if (reportTimestamp > 0 && age in 0 until MUTE_REPORT_MAX_AGE) MUTE_REPORT_MAX_AGE - age else 0L
    }

    private fun setMuteActionVisible(visible: Boolean) {
        muteExpiryJob?.cancel()
        muteExpiryJob = null
        binding.muteAppIcon.isVisible = visible
        if (!visible) {
            muteMenu?.dismiss()
            muteMenu = null
            return
        }
        muteExpiryJob = activity.runDelayed(muteActionRemaining()) { setMuteActionVisible(false) }
    }

    private fun refreshMuteAction() {
        val app = reportApp ?: return
        val requestId = ++muteRequestId
        if (mutePending || muteActionRemaining() == 0L) {
            setMuteActionVisible(false)
            return
        }
        FrameworkTool.fetchMutedErrorAppsData(activity) { result ->
            if (activity.isDestroyed || requestId != muteRequestId || reportApp != app) return@fetchMutedErrorAppsData
            val now = SystemClock.elapsedRealtime()
            val muted = result.value?.any {
                it.packageName == app.first && it.userId == app.second &&
                    (reportType != AppErrorType.ANR || it.type == MutedAppBean.MuteType.TIMED) &&
                    (it.type != MutedAppBean.MuteType.TIMED || now < it.expiresAt)
            } ?: true
            setMuteActionVisible(result.status == ReportStorageResult.Status.READY && !muted && !mutePending && muteActionRemaining() > 0L)
        }
    }

    private fun showMuteMenu() {
        if (!binding.muteAppIcon.isVisible || mutePending || muteActionRemaining() == 0L) {
            setMuteActionVisible(false)
            return
        }
        muteMenu?.dismiss()
        val timedText = activity.timedMuteText(SystemClock.elapsedRealtime() + CrashFloodTracker.MUTE_DURATION_MS)
        val items = if (reportType == AppErrorType.ANR)
            listOf(R.string.notify_mute_timed to MutedAppBean.MuteType.TIMED)
        else listOf(
            R.string.notify_mute_timed to MutedAppBean.MuteType.TIMED,
            R.string.mute_if_unlock to MutedAppBean.MuteType.UNTIL_UNLOCKS,
            R.string.mute_if_restart to MutedAppBean.MuteType.UNTIL_REBOOTS
        )
        muteMenu = AppPopupMenu(activity, items, minWidthDp = 0, itemText = { type ->
            when (type) {
                MutedAppBean.MuteType.TIMED -> timedText
                MutedAppBean.MuteType.UNTIL_UNLOCKS -> getString(R.string.mute_if_unlock)
                MutedAppBean.MuteType.UNTIL_REBOOTS -> getString(R.string.mute_if_restart)
            }
        }) { type ->
            val app = reportApp
            if (app != null && !mutePending && binding.muteAppIcon.isVisible && muteActionRemaining() > 0L) {
                mutePending = true
                muteRequestId++
                val version = reportVersion
                setMuteActionVisible(false)
                FrameworkTool.muteErrorApp(activity, MutedAppBean(type, app.first, app.second)) { result ->
                    if (activity.isDestroyed || version != reportVersion) return@muteErrorApp
                    mutePending = false
                    if (result.status != ReportStorageResult.Status.READY)
                        return@muteErrorApp activity.showReportStorageNotice(result.status)
                    refreshMuteAction()
                }
            }
            true
        }.also { it.show(binding.muteAppIcon, verticalOffsetDp = 16) }
    }

    private fun notifyReady() {
        if (!isAppNameReady || !isAppIconReady || !isStackPreviewReady) return
        val callback = onReady
        onReady = null
        callback?.invoke()
    }

    private inner class StackActionFeedback(
        private val button: ImageButton,
        private val defaultIconRes: Int,
        private val successLabelRes: Int
    ) {

        private var currentIconRes = defaultIconRes
        private var animator: ValueAnimator? = null
        private var resetFeedbackJob: Job? = null

        fun bind(action: () -> Boolean) {
            cancelFeedback()
            setFeedback(false, animated = false)
            button.setOnClickListener {
                if (!button.isEnabled) return@setOnClickListener
                button.isEnabled = false
                if (action()) {
                    setFeedback(true)
                    resetFeedbackJob = activity.runDelayed(STACK_ACTION_FEEDBACK_DURATION) {
                        resetFeedbackJob = null
                        setFeedback(false)
                    }
                } else button.isEnabled = true
            }
        }

        fun cancelFeedback() {
            resetFeedbackJob?.cancel()
            resetFeedbackJob = null
            animator?.cancel()
            animator = null
        }

        private fun setFeedback(succeeded: Boolean, animated: Boolean = true) {
            val iconRes = if (succeeded) R.drawable.ic_check else defaultIconRes
            animator?.cancel()
            animator = null
            ViewCompat.setStateDescription(button, if (succeeded) getString(successLabelRes) else null)
            if (!animated || !button.isShown) {
                setIcon(iconRes)
                button.imageAlpha = 255
                button.isEnabled = !succeeded
                return
            }
            val changeIcon = currentIconRes != iconRes
            animator = (if (changeIcon) ValueAnimator.ofInt(button.imageAlpha, 0, 255)
            else ValueAnimator.ofInt(button.imageAlpha, 255)).apply {
                duration = if (changeIcon) STACK_ACTION_FADE_DURATION else STACK_ACTION_FADE_DURATION / 2
                addUpdateListener { animation ->
                    if (currentIconRes != iconRes && animation.animatedFraction >= 0.5f) {
                        // 旧图标完全透明后再替换，避免两张图标重叠
                        button.imageAlpha = 0
                        setIcon(iconRes)
                    }
                    button.imageAlpha = animation.animatedValue as Int
                    if (!succeeded && animation.animatedFraction == 1f) button.isEnabled = true
                }
                start()
            }
        }

        private fun setIcon(iconRes: Int) {
            currentIconRes = iconRes
            button.setImageResource(iconRes)
        }
    }
}