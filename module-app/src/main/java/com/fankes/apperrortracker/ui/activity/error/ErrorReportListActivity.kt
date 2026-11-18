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
 * This file is created by fankes on 2022/5/11.
 */
@file:Suppress("SetTextI18n")

package com.fankes.apperrortracker.ui.activity.error

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppErrorReportBean
import com.fankes.apperrortracker.bean.AppFiltersBean
import com.fankes.apperrortracker.bean.AppInfoBean
import com.fankes.apperrortracker.bean.enum.AppFiltersType
import com.fankes.apperrortracker.databinding.ActivityErrorReportDetailBinding
import com.fankes.apperrortracker.databinding.ActivityErrorReportHistoryBinding
import com.fankes.apperrortracker.databinding.AdapterErrorReportListBinding
import com.fankes.apperrortracker.databinding.DiaAppsFilterBinding
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.ui.activity.error.controller.ErrorReportController
import com.fankes.apperrortracker.ui.activity.error.controller.ReportLogExport
import com.fankes.apperrortracker.ui.widget.VerticalFastScroller
import com.fankes.apperrortracker.ui.window.AppPopupMenu
import com.fankes.apperrortracker.utils.factory.openSelfSetting
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.factory.toFileTime
import com.fankes.apperrortracker.utils.factory.toast
import com.fankes.apperrortracker.utils.tool.AppIconLoader
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.fankes.apperrortracker.utils.tool.StackTraceShareHelper
import com.fankes.apperrortracker.utils.tool.ZipFileTool
import com.highcapable.betterandroid.ui.component.adapter.factory.bindAdapter
import com.highcapable.betterandroid.ui.component.adapter.recycler.factory.smoothScrollToFirstPosition
import com.highcapable.betterandroid.ui.extension.component.OnBackPressedCallback
import com.highcapable.betterandroid.ui.extension.component.launch
import com.highcapable.betterandroid.ui.extension.component.runDelayed
import com.highcapable.betterandroid.ui.extension.view.textToString
import java.io.File
import java.io.FileInputStream

class ErrorReportListActivity : BaseActivity<ActivityErrorReportHistoryBinding>() {

    companion object {

        /** 导出时每批获取的异常报告数量 */
        private const val EXPORT_BATCH_SIZE = 10

        private const val STATE_REPORT_FILE = "report_file"
    }

    /**
     * 保存条目内容和本次刷新的相对时间，供差分比较
     * @param errors 异常报告 - 按问题聚合时为该问题最近的一条
     * @param appName APP 名称快照
     * @param timeText 相对时间
     * @param reports 按问题聚合时该问题的全部报告 - 未聚合时为空
     */
    private data class RecordItem(
        val errors: AppErrorReportBean.SummaryBean,
        val appName: String,
        val timeText: String,
        val reports: List<AppErrorReportBean.SummaryBean> = emptyList()
    )

    /** 当前导出文件的路径 */
    private var outPutFilePath = ""

    /** 选择保存位置后写入导出的压缩包 */
    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) runCatching {
            contentResolver?.openOutputStream(uri)?.apply { write(FileInputStream(outPutFilePath).readBytes()) }?.close()
            clearAllExportTemp()
            toast(getString(R.string.export_error_reports_success))
        }.onFailure { toast(getString(R.string.export_error_reports_fail)) }
    }

    /** 回调适配器改变 */
    private var onChanged: ((List<RecordItem>, scrollToTop: Boolean) -> Unit)? = null

    /** 是否按问题聚合显示 */
    private var isGroupMode = false

    /** 过滤条件 - 默认显示全部应用 */
    private var appFilters = AppFiltersBean(type = AppFiltersType.ALL)

    /** 当前是否设置了过滤条件 */
    private val isFiltering get() = appFilters.name.isNotBlank() || appFilters.type != AppFiltersType.ALL

    /** 聚合或过滤状态下先恢复显示，再次返回才关闭界面 */
    private val restoreViewCallback = OnBackPressedCallback(false) {
        appFilters = AppFiltersBean(type = AppFiltersType.ALL)
        setGroupMode(false)
    }

    private val reportBackCallback = OnBackPressedCallback(false) { binding.root.close() }
    private val reportLogExport = ReportLogExport(this)
    private var reportController: ErrorReportController? = null
    private var openedReportFile: String? = null
    private var pendingRefresh = false
    private var pendingScrollToTop = false
    private var activeRefreshScrollToTop: Boolean? = null
    private val history get() = binding.history

    /** 全部的 APP 异常信息 */
    private val listData = ArrayList<AppErrorReportBean.SummaryBean>()

    /** APP 图标加载器 */
    private val iconLoader = AppIconLoader(this)

    /** 宿主返回的 APP 信息快照 - 按包名和用户区分 */
    private val appInfos = HashMap<Pair<String, Int>, AppInfoBean>()

    /** 当前列表刷新请求，忽略较早返回的数据 */
    private var refreshRequestId = 0

    /** 最近一次请求对应的记录版本，详情返回时未变更就不刷新 */
    private var reportsVersion = FrameworkTool.appErrorReportsVersion.value

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString(STATE_REPORT_FILE)?.let { openReport(it, row = null) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        openedReportFile?.let { outState.putString(STATE_REPORT_FILE, it) }
    }

    override fun onCreate() {
        onBackPressedDispatcher.addCallback(this, restoreViewCallback)
        onBackPressedDispatcher.addCallback(this, reportBackCallback)
        history.titleBackIcon.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        history.swipeRefreshLayout.setOnRefreshListener {
            history.swipeRefreshLayout.isRefreshing = false
            // 刷新球收起后再请求和提交数据，避免列表通知打断收起动画
            runDelayed(250) { refreshData(scrollToTop = true) }
        }
        iconLoader.bindScrollState(history.listView)
        VerticalFastScroller(
            recyclerView = history.listView,
            thumbDrawableRes = R.drawable.fast_scroll_vertical_thumb,
            trackDrawableRes = R.drawable.fast_scroll_vertical_track,
            onDraggingChanged = iconLoader::setFastScrolling
        )
        history.groupModeIcon.setOnClickListener { setGroupMode(isGroupMode.not()) }
        history.filterIcon.setOnClickListener {
            showDialog<DiaAppsFilterBinding> {
                title = getString(R.string.filter_by_condition)
                binding.filtersChipUser.isChecked = appFilters.type == AppFiltersType.USER
                binding.filtersChipSystem.isChecked = appFilters.type == AppFiltersType.SYSTEM
                binding.appFiltersEdit.apply {
                    requestFocus()
                    invalidate()
                    if (appFilters.name.isNotBlank()) {
                        setText(appFilters.name)
                        setSelection(appFilters.name.length)
                    }
                }
                /** 设置 [AppFiltersBean.type] */
                fun setAppFiltersType() {
                    appFilters.type = when {
                        binding.filtersChipUser.isChecked -> AppFiltersType.USER
                        binding.filtersChipSystem.isChecked -> AppFiltersType.SYSTEM
                        else -> AppFiltersType.ALL
                    }
                }
                confirmButton {
                    setAppFiltersType()
                    appFilters.name = binding.appFiltersEdit.textToString().trim()
                    updateList()
                }
                cancelButton()
                if (isFiltering)
                    neutralButton(getString(R.string.clear_filters)) {
                        appFilters = AppFiltersBean(type = AppFiltersType.ALL)
                        updateList()
                    }
            }
        }
        history.clearAllIcon.setOnClickListener {
            val reports = filteredData()
            showDialog {
                title = resources.getQuantityString(R.plurals.clear_records, reports.size, reports.size)
                msg = getString(R.string.are_you_sure_clear_error_reports)
                confirmButton {
                    /** 清空完成后刷新列表 */
                    fun onCleared() {
                        refreshData()
                        toast(getString(R.string.error_reports_clear_success))
                    }
                    if (isFiltering) FrameworkTool.removeAppErrorReportsData(context, reports.map { it.fileName }) { if (it) onCleared() }
                    else FrameworkTool.clearAppErrorReportsData(context) { if (it) onCleared() }
                }
                cancelButton()
            }
        }
        history.exportAllIcon.setOnClickListener {
            val reports = filteredData()
            showDialog {
                title = resources.getQuantityString(R.plurals.export_records, reports.size, reports.size)
                msg = getString(R.string.are_you_sure_export_error_reports)
                confirmButton { exportReports(reports) }
                cancelButton()
            }
        }
        // 设置列表元素和 Adapter
        history.listView.apply {
            bindAdapter<RecordItem> {
                onBindDiffer(
                    areItemsTheSame = { oldItem, newItem -> oldItem.errors.fileName == newItem.errors.fileName },
                    areContentsTheSame = { oldItem, newItem -> oldItem == newItem }
                )
                onBindItemView<AdapterErrorReportListBinding> { binding, item, _ ->
                    val bean = item.errors
                    binding.root.setTag(R.id.report_file_name, bean.fileName)
                    this@ErrorReportListActivity.binding.root.onSourceChanged(binding.root)
                    iconLoader.load(binding.appIcon, bean.packageName, bean.userId)
                    binding.appNameText.text = item.appName
                    binding.appUserIdText.isVisible = bean.userId > 0
                    binding.appUserIdText.text = getString(R.string.user_id, bean.userId.toString())
                    binding.errorsTimeText.text = item.timeText
                    binding.errorTypeIcon.setImageResource(if (bean.isNativeCrash) R.drawable.ic_cpp else R.drawable.ic_java)
                    binding.errorTypeText.text = if (bean.isNativeCrash) "Native crash" else bean.exceptionClassName.simpleThwName()
                    binding.errorCountText.isVisible = item.reports.isNotEmpty()
                    binding.errorCountText.text = getString(R.string.issue_occurrences, item.reports.size)
                    binding.errorMsgText.text = if (item.reports.isNotEmpty()) item.issueSummary() else bean.exceptionMessage
                }
                onItemViewClick { view, item, _ -> openReport(item.errors.fileName, view) }
                AppPopupMenu.create(this, history.listView) { item, itemView ->
                    val bean = item.errors
                    val actions = listOf(
                        R.string.filter to R.string.filter,
                        R.string.view_detail to R.string.view_detail,
                        R.string.app_info to R.string.app_info,
                        R.string.remove_record to R.string.remove_record
                    ).filter {
                        when (it.second) {
                            R.string.filter -> appFilters.name.equals(bean.packageName, ignoreCase = true).not()
                            R.string.app_info -> appInfos[bean.packageName to bean.userId]?.isInstalled == true
                            else -> true
                        }
                    }
                    AppPopupMenu(context, actions) { action ->
                        when (action) {
                            R.string.filter -> {
                                appFilters.name = bean.packageName
                                updateList()
                            }
                            R.string.view_detail -> openReport(bean.fileName, itemView)
                            R.string.app_info -> FrameworkTool.fetchAppInfos(this@ErrorReportListActivity, listOf(bean.packageName to bean.userId)) { infos ->
                                if (isDestroyed) return@fetchAppInfos
                                val info = infos.firstOrNull { it.packageName == bean.packageName && it.userId == bean.userId } ?: return@fetchAppInfos
                                appInfos[info.packageName to info.userId] = info
                                updateList()
                                if (info.isInstalled) openSelfSetting(bean.packageName)
                            }
                            R.string.remove_record ->
                                showDialog {
                                    title = getString(R.string.notice)
                                    msg = if (item.reports.isNotEmpty())
                                        getString(R.string.are_you_sure_remove_issue, item.reports.size)
                                    else getString(R.string.are_you_sure_remove_record)
                                    confirmButton { FrameworkTool.removeAppErrorReportsData(context, item.reports.ifEmpty { listOf(bean) }.map { it.fileName }) { if (it) refreshData() } }
                                    cancelButton()
                                }
                        }
                    }
                }
            }.apply {
                onChanged = { items, scrollToTop ->
                    submitList(items) {
                        if (scrollToTop && !isDestroyed) {
                            if (openedReportFile == null) history.listView.smoothScrollToFirstPosition()
                            else pendingScrollToTop = true
                        }
                    }
                }
            }
        }
        refreshData()
        launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                FrameworkTool.appErrorReportsVersion.collect { version ->
                    if (reportsVersion != version) refreshData()
                }
            }
        }
    }

    private fun openReport(fileName: String, row: View?) {
        if (openedReportFile != null) return
        openedReportFile = fileName
        reportBackCallback.isEnabled = true
        history.listView.stopScroll()
        activeRefreshScrollToTop?.let { scrollToTop ->
            // 已发出的请求等报告关闭后再重新请求，避免替换动画中的条目
            refreshRequestId++
            pendingRefresh = true
            pendingScrollToTop = pendingScrollToTop || scrollToTop
            activeRefreshScrollToTop = null
            history.swipeRefreshLayout.isRefreshing = false
        }
        val detailBinding = ActivityErrorReportDetailBinding.inflate(layoutInflater, binding.root, false)
        val controller = ErrorReportController(this, detailBinding, reportLogExport) { binding.root.close() }
        reportController = controller
        binding.root.prepare(detailBinding.root, onClosed = ::onReportClosed)
        controller.onResume()
        FrameworkTool.fetchAppErrorReportsDetail(this, listOf(fileName)) { reports ->
            if (isDestroyed || reportController !== controller) return@fetchAppErrorReportsDetail
            val report = reports?.firstOrNull()
            if (report == null || report.isEmpty) {
                binding.root.close()
                showDialog {
                    title = getString(R.string.notice)
                    msg = getString(R.string.unable_get_app_errors_record_tip)
                    confirmButton(getString(R.string.got_it)) { cancel() }
                }
                return@fetchAppErrorReportsDetail
            }
            controller.show(report) {
                binding.root.doOnPreDraw {
                    if (reportController === controller) binding.root.open(row) { it.getTag(R.id.report_file_name) == fileName }
                }
                // 最后返回的元数据可能为空，没有任何视图更新触发下一帧
                binding.root.invalidate()
            }
        }
    }

    private fun onReportClosed() {
        reportController?.release()
        reportController = null
        openedReportFile = null
        reportBackCallback.isEnabled = false
        val scrollToTop = pendingScrollToTop
        pendingScrollToTop = false
        if (pendingRefresh) {
            pendingRefresh = false
            refreshData(scrollToTop)
        } else if (scrollToTop) history.listView.smoothScrollToFirstPosition()
    }

    /** 更新列表数据，仅手动下拉时在提交后回顶 */
    private fun refreshData(scrollToTop: Boolean = false) {
        if (openedReportFile != null) {
            pendingRefresh = true
            pendingScrollToTop = pendingScrollToTop || scrollToTop
            return
        }
        val requestId = ++refreshRequestId
        activeRefreshScrollToTop = scrollToTop
        reportsVersion = FrameworkTool.appErrorReportsVersion.value
        history.swipeRefreshLayout.isRefreshing = scrollToTop.not()
        FrameworkTool.fetchAppErrorReportsData(context = this) { reports ->
            if (isDestroyed || requestId != refreshRequestId) return@fetchAppErrorReportsData
            if (reports == null) {
                activeRefreshScrollToTop = null
                reportsVersion = -1L
                history.swipeRefreshLayout.isRefreshing = false
                updateList()
                return@fetchAppErrorReportsData
            }
            /** 元数据返回后再提交列表，空响应保留已有快照 */
            fun submitReports() {
                activeRefreshScrollToTop = null
                history.swipeRefreshLayout.isRefreshing = false
                history.filterIcon.isVisible = reports.isNotEmpty()
                listData.clear()
                listData.addAll(reports)
                updateList(scrollToTop)
            }
            val apps = reports.map { it.packageName to it.userId }.distinct()
            if (apps.isEmpty()) submitReports()
            else FrameworkTool.fetchAppInfos(this, apps) { infos ->
                if (isDestroyed || requestId != refreshRequestId) return@fetchAppInfos
                infos.forEach { appInfos[it.packageName to it.userId] = it }
                submitReports()
            }
        }
    }

    /**
     * 切换是否按问题聚合显示
     * @param isEnabled 是否启用
     */
    private fun setGroupMode(isEnabled: Boolean) {
        isGroupMode = isEnabled
        history.groupModeIcon.imageTintList = ColorStateList.valueOf(getColor(if (isEnabled) R.color.colorGroupActive else R.color.colorTextGray))
        updateList()
    }

    /**
     * 获取符合过滤条件的异常报告
     * @return [List]<[AppErrorReportBean.SummaryBean]>
     */
    private fun filteredData(): List<AppErrorReportBean.SummaryBean> {
        if (isFiltering.not()) return listData
        return listData.filter { report ->
            val info = appInfos[report.packageName to report.userId]
            val isNameMatched = appFilters.name.isBlank() || report.packageName.contains(appFilters.name, ignoreCase = true) ||
                info?.name?.contains(appFilters.name, ignoreCase = true) == true
            isNameMatched && when (appFilters.type) {
                AppFiltersType.USER -> info?.isSystemApp == false
                AppFiltersType.SYSTEM -> info?.isSystemApp == true
                AppFiltersType.ALL -> true
            }
        }
    }

    /** 从宿主快照获取报告所属应用的名称 */
    private fun appNameOfReport(report: AppErrorReportBean.SummaryBean) =
        appInfos[report.packageName to report.userId]?.name?.ifBlank { report.packageName } ?: report.packageName

    /** 按当前显示模式和过滤条件更新列表和标题数量，可在提交后回顶 */
    private fun updateList(scrollToTop: Boolean = false) {
        val data = filteredData()
        val items = if (isGroupMode)
            data.groupBy { it.fingerprint }.values.map { reports ->
                val sorted = reports.sortedByDescending { it.timestamp }
                RecordItem(sorted.first().copy(), appNameOfReport(sorted.first()), sorted.first().crossTime(this), sorted)
            }.sortedByDescending { it.errors.timestamp }
        else data.map { RecordItem(it.copy(), appNameOfReport(it), it.crossTime(this)) }
        history.titleCountText.text = when {
            isGroupMode -> resources.getQuantityString(R.plurals.issue_count, items.size, items.size)
            isFiltering -> resources.getQuantityString(R.plurals.result_count, items.size, items.size)
            else -> resources.getQuantityString(R.plurals.record_count, listData.size, listData.size)
        }
        restoreViewCallback.isEnabled = isGroupMode || isFiltering
        history.filterIcon.imageTintList = ColorStateList.valueOf(getColor(if (isFiltering) R.color.colorGroupActive else R.color.colorTextGray))
        history.groupModeIcon.isVisible = items.isNotEmpty()
        history.clearAllIcon.isVisible = items.isNotEmpty()
        history.exportAllIcon.isVisible = items.isNotEmpty()
        history.listNoDataView.isVisible = items.isEmpty()
        history.listNoDataView.text = getString(if (isFiltering) R.string.no_list_result else R.string.no_list_data)
        onChanged?.invoke(items, scrollToTop)
    }

    /**
     * 获取按问题聚合后的摘要 - 抛出位置和涉及的应用版本
     * @return [String]
     */
    private fun RecordItem.issueSummary(): String {
        val versions = reports.sortedBy { it.versionCode }.map { it.versionBrand }.distinct()
        val versionText = if (versions.size > 1) "${versions.first()} ~ ${versions.last()}" else versions.first()
        return listOf(errors.throwLocation, versionText).filter { it.isNotBlank() }.joinToString(" · ")
    }

    /**
     * 打包导出指定的异常报告
     *
     * 完整的异常报告需要从系统框架分批获取，每批的数据量不能太大
     * @param reports 要导出的异常报告
     */
    private fun exportReports(reports: List<AppErrorReportBean.SummaryBean>) {
        clearAllExportTemp()
        StackTraceShareHelper.showChoose(context = this, getString(R.string.export)) { sDeviceBrand, sDeviceModel, sDisplay, sPackageName ->
            val path = "${cacheDir.absolutePath}/temp"
            File(path).mkdirs()

            /** 是否已取消导出 */
            var isCancelled = false

            /** 已写入的数量 */
            var count = 0
            showDialog {
                title = getString(R.string.notice)
                progressContent = "${getString(R.string.loading)} (0/${reports.size})"
                onCancel { isCancelled = true }
                fetchReportsInBatches(reports.map { it.fileName }, isCancelled = { isCancelled }, onBatch = { batch ->
                    batch.forEach { bean ->
                        val packageName = if (sPackageName) bean.packageName else "anonymous_$count"
                        File("$path/${packageName}_${bean.fileTime}.log")
                            .writeText(bean.stackOutputFileContent(sDeviceBrand, sDeviceModel, sDisplay, sPackageName))
                        count++
                    }
                    progressContent = "${getString(R.string.loading)} ($count/${reports.size})"
                }, onFailure = {
                    cancel()
                    clearAllExportTemp()
                    toast(getString(R.string.export_error_reports_fail))
                }) {
                    cancel()
                    outPutFilePath = "${cacheDir.absolutePath}/temp_${System.currentTimeMillis()}.zip"
                    ZipFileTool.zipMultiFile(path, outPutFilePath)
                    runCatching { exportLauncher.launch("app_error_reports_${System.currentTimeMillis().toFileTime()}.zip") }.onFailure { toast(msg = "Start Android SAF failed") }
                }
            }
        }
    }

    /**
     * 分批获取完整的异常报告
     * @param fileNames 异常信息文件名
     * @param isCancelled 是否已取消
     * @param onBatch 每批数据的回调
     * @param onFailure 获取失败的回调
     * @param onFinish 全部获取完成的回调
     */
    private fun fetchReportsInBatches(
        fileNames: List<String>,
        isCancelled: () -> Boolean,
        onBatch: (List<AppErrorReportBean>) -> Unit,
        onFailure: () -> Unit,
        onFinish: () -> Unit
    ) {
        if (isCancelled()) return
        if (fileNames.isEmpty()) return onFinish()
        FrameworkTool.fetchAppErrorReportsDetail(context = this, fileNames.take(EXPORT_BATCH_SIZE)) {
            if (isCancelled()) return@fetchAppErrorReportsDetail
            if (it == null) return@fetchAppErrorReportsDetail onFailure()
            onBatch(it)
            fetchReportsInBatches(fileNames.drop(EXPORT_BATCH_SIZE), isCancelled, onBatch, onFailure, onFinish)
        }
    }

    /** 清空导出的临时文件 */
    private fun clearAllExportTemp() {
        cacheDir.deleteRecursively()
        cacheDir.mkdirs()
    }

    /**
     * 获取异常的精简名称
     * @return [String]
     */
    private fun String.simpleThwName() =
        let { text -> if (text.contains(".")) text.split(".").let { e -> e[e.lastIndex] } else text }

    override fun onResume() {
        super.onResume()
        reportController?.onResume()
    }

    override fun onDestroy() {
        reportController?.release()
        binding.root.release()
        super.onDestroy()
        iconLoader.release()
    }
}