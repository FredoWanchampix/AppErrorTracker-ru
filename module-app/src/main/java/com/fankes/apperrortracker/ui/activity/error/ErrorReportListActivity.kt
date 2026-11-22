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
import android.graphics.Rect
import android.os.Bundle
import android.os.Parcelable
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.AdapterListUpdateCallback
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListUpdateCallback
import androidx.recyclerview.widget.RecyclerView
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
import com.fankes.apperrortracker.ui.activity.controller.ListSelection
import com.fankes.apperrortracker.ui.activity.error.controller.ErrorReportController
import com.fankes.apperrortracker.ui.activity.error.controller.ReportLogExport
import com.fankes.apperrortracker.ui.widget.VerticalFastScroller
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.factory.toFileTime
import com.fankes.apperrortracker.utils.factory.toast
import com.fankes.apperrortracker.utils.tool.AppIconLoader
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.fankes.apperrortracker.utils.tool.StackTraceShareHelper
import com.fankes.apperrortracker.utils.tool.ZipFileTool
import com.highcapable.betterandroid.system.extension.component.getParcelableCompat
import com.highcapable.betterandroid.ui.component.adapter.RecyclerAdapterBuilder
import com.highcapable.betterandroid.ui.component.adapter.factory.bindAdapter
import com.highcapable.betterandroid.ui.component.adapter.recycler.cosmetic.RecyclerCosmetic
import com.highcapable.betterandroid.ui.component.adapter.recycler.factory.DiffUtilCallback
import com.highcapable.betterandroid.ui.component.adapter.recycler.factory.smoothScrollToFirstPosition
import com.highcapable.betterandroid.ui.component.adapter.recycler.layoutmanager.LinearLayoutManager
import com.highcapable.betterandroid.ui.extension.component.OnBackPressedCallback
import com.highcapable.betterandroid.ui.extension.component.base.getColorCompat
import com.highcapable.betterandroid.ui.extension.component.launch
import com.highcapable.betterandroid.ui.extension.component.runDelayed
import com.highcapable.betterandroid.ui.extension.insets.factory.handleOnWindowInsetsChanged
import com.highcapable.betterandroid.ui.extension.view.layoutManager
import com.highcapable.betterandroid.ui.extension.view.textToString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

class ErrorReportListActivity : BaseActivity<ActivityErrorReportHistoryBinding>() {

    companion object {

        /** 导出时每批获取的异常报告数量 */
        private const val EXPORT_BATCH_SIZE = 10

        private const val GROUP_PRE_LAYOUT_MAX_ROWS = 1_000

        private const val STATE_REPORT_FILE = "report_file"
        private const val STATE_ISSUE_KEY = "issue_key"
        private const val STATE_ISSUE_LIST = "issue_list"
        private const val STATE_FILTER_NAME = "issue_filter_name"
        private const val STATE_FILTER_TYPE = "issue_filter_type"
        private const val STATE_GROUP_MODE = "history_group_mode"
        private const val STATE_FILTER_ENABLED_LAST = "filter_enabled_last"
        private const val PAYLOAD_GROUP_MODE = "group_mode"
    }

    private enum class ViewMode { FILTER, GROUP, SELECTION }

    private object ListDiff {

        /** 返回新列表提交后需要派发的差分更新 */
        fun <T : Any> calculate(oldItems: List<T>, newItems: List<T>, callback: DiffUtil.ItemCallback<T>): (ListUpdateCallback) -> Unit {
            if (oldItems.isEmpty()) return { if (newItems.isNotEmpty()) it.onInserted(0, newItems.size) }
            if (newItems.isEmpty()) return { it.onRemoved(0, oldItems.size) }
            val diff = DiffUtil.calculateDiff(
                DiffUtilCallback(oldItems, newItems, callback::areItemsTheSame, callback::areContentsTheSame, callback::getChangePayload)
            )
            return { diff.dispatchUpdatesTo(it) }
        }

        /**
         * 计算聚合切换的更新，只有前后都存在的报告参与差分
         * @param oldItems 旧列表
         * @param newItems 新列表
         * @param callback 保留条目的比较规则
         * @param fileName 条目的唯一报告文件名，分组条目使用代表报告的文件名
         */
        fun <T : Any> calculateGroupSwitch(
            oldItems: List<T>,
            newItems: List<T>,
            callback: DiffUtil.ItemCallback<T>,
            fileName: (T) -> String
        ): (ListUpdateCallback) -> Unit {
            val oldNames = oldItems.mapTo(HashSet(), fileName)
            val newNames = newItems.mapTo(HashSet(), fileName)
            val oldSurvivors = ArrayList<T>()
            val newSurvivors = ArrayList<T>()
            val removals = collectMissingRanges(oldItems, newNames, fileName, oldSurvivors)
            val insertions = collectMissingRanges(newItems, oldNames, fileName, newSurvivors)
            val survivorUpdates = calculate(oldSurvivors, newSurvivors, callback)
            return { updates ->
                // 保留组头的身份，用真实的插入和删除让 RecyclerView 继续播放逐条转场
                removals.asReversed().forEach { updates.onRemoved(it.first, it.last - it.first + 1) }
                survivorUpdates(updates)
                insertions.forEach { updates.onInserted(it.first, it.last - it.first + 1) }
            }
        }

        private fun <T : Any> collectMissingRanges(
            items: List<T>,
            otherNames: Set<String>,
            fileName: (T) -> String,
            survivors: MutableList<T>
        ): List<IntRange> {
            val ranges = mutableListOf<IntRange>()
            var rangeStart = -1
            items.forEachIndexed { position, item ->
                if (fileName(item) in otherNames) {
                    if (rangeStart >= 0) ranges.add(rangeStart until position)
                    rangeStart = -1
                    survivors.add(item)
                } else if (rangeStart < 0) rangeStart = position
            }
            if (rangeStart >= 0) ranges.add(rangeStart until items.size)
            return ranges
        }
    }

    /**
     * 保存条目内容和本次刷新的相对时间，供差分比较
     * @param errors 异常报告 - 按问题聚合时为该问题最近的一条
     * @param rowTitle 条目标题，主列表为应用名称，问题子页为版本
     * @param timeText 相对时间
     * @param reports 问题组中的全部报告 - 未聚合时为空
     */
    private data class RecordItem(
        val errors: AppErrorReportBean.SummaryBean,
        val rowTitle: String,
        val timeText: String,
        val reports: List<AppErrorReportBean.SummaryBean> = emptyList()
    ) {
        val isIssue get() = reports.isNotEmpty()
        val reportsInRow get() = reports.ifEmpty { listOf(errors) }

        // 由指纹标识问题组，最新报告变化时仍保留同一个条目
        val rowKey get() = if (isIssue) "issue:${errors.fingerprint}" else errors.fileName

        // 最新报告变化后，不再从同一个组头播放旧报告的转场
        val sourceKey get() = if (reports.isEmpty()) errors.fileName else "$rowKey:${errors.fileName}"
    }

    private data class ListAnchor(val fileName: String, val fingerprint: String, val offset: Int)

    private data class IssuePage(val key: String, val binding: ActivityErrorReportHistoryBinding, val historyAnchor: ListAnchor?)
    private data class IssueRestore(val key: String, val listState: Parcelable?, val reportFile: String?)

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

    private var skipHistoryPreLayout = false
    private var displayedItems = emptyList<RecordItem>()
    private var displayedGroupMode = false
    private var listUpdateJob: Job? = null
    private var listUpdateId = 0

    private val recordDiff = object : DiffUtil.ItemCallback<RecordItem>() {
        override fun areItemsTheSame(oldItem: RecordItem, newItem: RecordItem) =
            if (oldItem.isIssue && newItem.isIssue) oldItem.errors.fingerprint == newItem.errors.fingerprint
            else oldItem.errors.fileName == newItem.errors.fileName

        override fun areContentsTheSame(oldItem: RecordItem, newItem: RecordItem) = oldItem == newItem

        override fun getChangePayload(oldItem: RecordItem, newItem: RecordItem) =
            PAYLOAD_GROUP_MODE.takeIf { oldItem.isIssue != newItem.isIssue }
    }

    // 差分可能被更新的列表提交取代，滚动锚点由实际提交成功的那次更新处理
    private var pendingHistoryAnchor: ListAnchor? = null

    private val selection = ListSelection(RecordItem::rowKey)

    /** 按启用顺序记录历史列表的显示模式 */
    private val viewModes = linkedSetOf<ViewMode>()

    /** 是否按问题聚合显示 */
    private val isGroupMode get() = ViewMode.GROUP in viewModes

    /** 过滤条件 - 默认显示全部应用 */
    private var appFilters = AppFiltersBean(type = AppFiltersType.ALL)

    /** 当前是否设置了过滤条件 */
    private val isFiltering get() = appFilters.name.isNotBlank() || appFilters.type != AppFiltersType.ALL

    /** 先返回子页，再逐步撤销历史列表的显示设置 */
    private val restoreViewCallback = OnBackPressedCallback(false) {
        val pending = pendingIssueRestore
        when {
            pending?.reportFile != null -> pendingIssueRestore = pending.copy(reportFile = null)
            pending != null -> pendingIssueRestore = null
            else -> when (viewModes.lastOrNull()) {
                ViewMode.FILTER -> clearAppFilters()
                ViewMode.GROUP -> setGroupMode(false)
                ViewMode.SELECTION -> setSelecting(false)
                null -> Unit
            }
        }
    }

    private lateinit var reportAdapter: RecyclerAdapterBuilder<RecordItem>.Instance

    private var issuePage: IssuePage? = null
    private var pendingIssueRestore: IssueRestore? = null
    private val reportContainer get() = issuePage?.binding?.root ?: binding.root
    private val reportList get() = issuePage?.binding?.history?.listView ?: history.listView

    private val issueBackCallback = OnBackPressedCallback(false) {
        reportList.stopScroll()
        binding.root.close()
    }

    private val reportBackCallback = OnBackPressedCallback(false) { reportContainer.close() }
    private val reportLogExport = ReportLogExport(this)
    private var reportController: ErrorReportController? = null

    private var openedReportFile: String? = null
    private var pendingRefresh = false
    private var pendingScrollToTop = false
    private var activeRefreshScrollToTop: Boolean? = null
    private var submittedScrollToTop: Boolean? = null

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
        val reportFile = savedInstanceState?.getString(STATE_REPORT_FILE)
        val issueKey = savedInstanceState?.getString(STATE_ISSUE_KEY)
        if (savedInstanceState != null) {
            val filterType = savedInstanceState.getString(STATE_FILTER_TYPE)
            appFilters = AppFiltersBean(
                name = savedInstanceState.getString(STATE_FILTER_NAME).orEmpty(),
                type = AppFiltersType.entries.firstOrNull { it.name == filterType } ?: AppFiltersType.ALL
            )
            val groupEnabled = savedInstanceState.getBoolean(STATE_GROUP_MODE, issueKey != null)
            val filterEnabledLast = savedInstanceState.getBoolean(STATE_FILTER_ENABLED_LAST)
            if (isFiltering && !filterEnabledLast) viewModes.add(ViewMode.FILTER)
            if (groupEnabled) viewModes.add(ViewMode.GROUP)
            if (isFiltering && filterEnabledLast) viewModes.add(ViewMode.FILTER)
        }
        if (issueKey != null) {
            pendingIssueRestore = IssueRestore(
                issueKey,
                savedInstanceState.getParcelableCompat(STATE_ISSUE_LIST),
                reportFile
            )
        }
        super.onCreate(savedInstanceState)
        if (issueKey == null && reportFile != null) openReport(reportFile, row = null)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val pending = pendingIssueRestore
        (openedReportFile ?: pending?.reportFile)?.let { outState.putString(STATE_REPORT_FILE, it) }
        outState.putString(STATE_FILTER_NAME, appFilters.name)
        outState.putString(STATE_FILTER_TYPE, appFilters.type.name)
        outState.putBoolean(STATE_GROUP_MODE, isGroupMode)
        outState.putBoolean(STATE_FILTER_ENABLED_LAST, viewModes.lastOrNull { it != ViewMode.SELECTION } == ViewMode.FILTER)
        val issueKey = issuePage?.key ?: pending?.key ?: return
        outState.putString(STATE_ISSUE_KEY, issueKey)
        outState.putParcelable(STATE_ISSUE_LIST, issuePage?.binding?.history?.listView?.layoutManager?.onSaveInstanceState() ?: pending?.listState)
    }

    override fun onCreate() {
        // 两层转场都覆盖完整窗口，系统栏留白由各自的页面内容处理
        binding.root.handleOnWindowInsetsChanged(animated = true) { root, insets ->
            root.setContentInsets(insets.safeDrawingIgnoringIme.toInsets())
        }
        history.titleBar.layoutTransition?.setAnimateParentHierarchy(false)
        restoreViewCallback.isEnabled = viewModes.isNotEmpty()
        onBackPressedDispatcher.addCallback(this, restoreViewCallback)
        onBackPressedDispatcher.addCallback(this, issueBackCallback)
        onBackPressedDispatcher.addCallback(this, reportBackCallback)
        history.titleBackIcon.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        history.swipeRefreshLayout.setOnRefreshListener {
            history.swipeRefreshLayout.isRefreshing = false
            // 刷新球收起后再请求和提交数据，避免列表通知打断收起动画
            runDelayed(250) { refreshData(scrollToTop = true) }
        }
        bindHistoryScrolling(history.listView)
        history.groupModeIcon.setOnClickListener { setGroupMode(isGroupMode.not()) }
        history.multiSelectIcon.setOnClickListener { anchor ->
            if (pendingIssueRestore != null) return@setOnClickListener
            if (selection.isActive) selection.showMenu(anchor, { displayedItems }) {
                updateSelectionViews()
                reportAdapter.wrapper.notifyItemRangeChanged(0, reportAdapter.itemCount, selection)
            } else setSelecting(true)
        }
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
                confirmButton {
                    val type = when {
                        binding.filtersChipUser.isChecked -> AppFiltersType.USER
                        binding.filtersChipSystem.isChecked -> AppFiltersType.SYSTEM
                        else -> AppFiltersType.ALL
                    }
                    applyAppFilters(appFilters.copy(name = binding.appFiltersEdit.textToString().trim(), type = type))
                }
                cancelButton()
                if (isFiltering) neutralButton(getString(R.string.clear_filters)) { clearAppFilters() }
            }
        }
        history.removeRecordsIcon.setOnClickListener {
            val reports = selectedReports()
            if (reports.isEmpty()) return@setOnClickListener
            val fileNames = reports.map { it.fileName }
            val areAllReportsSelected = reports.size == listData.size
            showDialog {
                title = resources.getQuantityString(R.plurals.clear_records, reports.size, reports.size)
                msg = getString(R.string.are_you_sure_clear_error_reports)
                confirmButton {
                    fun onRemoved(isRemoved: Boolean) {
                        if (isRemoved) {
                            refreshData()
                            toast(getString(R.string.error_reports_clear_success))
                        }
                    }
                    if (areAllReportsSelected) FrameworkTool.clearAppErrorReportsData(context, fileNames, ::onRemoved)
                    else FrameworkTool.removeAppErrorReportsData(context, fileNames, ::onRemoved)
                }
                cancelButton()
            }
        }
        history.exportRecordsIcon.setOnClickListener {
            val reports = selectedReports()
            if (reports.isEmpty()) return@setOnClickListener
            showDialog {
                title = resources.getQuantityString(R.plurals.export_records, reports.size, reports.size)
                msg = getString(R.string.are_you_sure_export_error_reports)
                confirmButton { exportReports(reports) }
                cancelButton()
            }
        }
        history.listView.apply {
            val layout = object : LinearLayoutManager(context) {
                override fun supportsPredictiveItemAnimations() = !skipHistoryPreLayout && super.supportsPredictiveItemAnimations()
                override fun onLayoutCompleted(state: RecyclerView.State) {
                    super.onLayoutCompleted(state)
                    skipHistoryPreLayout = false
                }
            }
            val decoration = RecyclerCosmetic.fromLinearVertical(context).itemDecoration
            reportAdapter = bindAdapter<RecordItem>(RecyclerCosmetic.from(layout, decoration)) {
                onBindData { displayedItems }
                onBindItemView<AdapterErrorReportListBinding> { header, item, position ->
                    bindRecordHeader(header, item, if (item.isIssue) item.issueSummary() else item.errors.exceptionMessage)
                    if (header.root.isAttachedToWindow && header.itemCheck.isVisible != selection.isActive) {
                        // 卡片和内部内容一起过渡，保持右侧图标与文字对齐
                        TransitionManager.beginDelayedTransition(header.root, TransitionSet().apply {
                            addTransition(ChangeBounds())
                            addTransition(Fade().addTarget(R.id.item_check))
                        })
                    }
                    selection.bind(header.root, header.itemCheck, item)
                    header.itemCheck.setOnClickListener {
                        val index = position.value
                        val current = displayedItems.getOrNull(index) ?: return@setOnClickListener
                        if (current.sourceKey == item.sourceKey) toggleSelection(current, index)
                    }
                    header.itemCheck.setOnLongClickListener {
                        if (selection.isActive) setSelecting(false)
                        true
                    }
                    binding.root.onSourceChanged(header.root)
                }
                onItemViewClick { view, item, position ->
                    when {
                        selection.isActive -> toggleSelection(item, position)
                        item.isIssue -> openIssue(item, view)
                        else -> openReport(item.errors.fileName, view, item.sourceKey)
                    }
                }
                onItemViewLongClick { _, item, _ ->
                    if (selection.isActive) setSelecting(false)
                    else if (pendingIssueRestore == null) setSelecting(true, item)
                    true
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

    private fun AppErrorReportBean.SummaryBean.errorTypeLabel() = if (isNativeCrash) "Native crash" else exceptionClassName.simpleThwName()
    private fun AppErrorReportBean.SummaryBean.errorTypeIcon() = if (isNativeCrash) R.drawable.ic_cpp else R.drawable.ic_java

    private fun bindRecordHeader(header: AdapterErrorReportListBinding, item: RecordItem, message: String, showErrorType: Boolean = true) {
        val bean = item.errors
        header.root.setTag(R.id.report_file_name, item.sourceKey)
        iconLoader.load(header.appIcon, bean.packageName, bean.userId)
        header.appNameText.text = item.rowTitle
        header.appUserIdText.isVisible = bean.userId > 0
        header.appUserIdText.text = getString(R.string.user_id, bean.userId.toString())
        header.errorsTimeText.text = item.timeText
        header.errorTypeIcon.isVisible = showErrorType
        header.errorTypeText.isVisible = showErrorType
        if (showErrorType) {
            header.errorTypeIcon.setImageResource(bean.errorTypeIcon())
            header.errorTypeText.text = bean.errorTypeLabel()
        }
        header.errorCountText.isVisible = item.isIssue
        header.errorCountText.text = getString(R.string.issue_occurrences, item.reports.size)
        header.errorMsgText.text = message
    }

    private fun bindHistoryScrolling(listView: RecyclerView) {
        iconLoader.bindScrollState(listView)
        VerticalFastScroller(
            recyclerView = listView,
            thumbDrawableRes = R.drawable.fast_scroll_vertical_thumb,
            trackDrawableRes = R.drawable.fast_scroll_vertical_track,
            onDraggingChanged = iconLoader::setFastScrolling
        )
    }

    private fun openIssue(item: RecordItem, row: View?, listState: Parcelable? = null) {
        if (issuePage != null || openedReportFile != null) return
        val page = ActivityErrorReportHistoryBinding.inflate(layoutInflater, binding.root, false)
        // 两个列表使用同一布局，子页滚动位置单独保存
        page.root.isSaveFromParentEnabled = false
        val reports = item.reports
        page.history.apply {
            titleText.text = item.rowTitle
            titleCountText.text = resources.getQuantityString(R.plurals.record_count, reports.size, reports.size)
            titleErrorTypeText.text = item.errors.errorTypeLabel()
            titleErrorTypeText.isVisible = true
            titleErrorTypeIcon.setImageResource(item.errors.errorTypeIcon())
            titleErrorTypeIcon.isVisible = true
            titleBackIcon.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
            swipeRefreshLayout.isEnabled = false
            bindHistoryScrolling(listView)
            listView.bindAdapter<AppErrorReportBean.SummaryBean> {
                onBindData { reports }
                onBindItemView<AdapterErrorReportListBinding> { header, report, _ ->
                    val record = RecordItem(report, report.versionBrand, report.crossTime(this@ErrorReportListActivity))
                    bindRecordHeader(header, record, report.exceptionMessage, showErrorType = false)
                    page.root.onSourceChanged(header.root)
                }
                onItemViewClick { view, report, _ -> openReport(report.fileName, view) }
            }
            if (listState != null) listView.layoutManager?.onRestoreInstanceState(listState)
        }
        history.listView.stopScroll()
        val active = IssuePage(item.rowKey, page, findListAnchor())
        deferHistoryRefresh()
        issuePage = active
        issueBackCallback.isEnabled = true
        binding.root.prepare(page.root) {
            page.root.release()
            iconLoader.setFastScrolling(false)
            issuePage = null
            issueBackCallback.isEnabled = false
            resumeHistoryRefresh(active.historyAnchor)
        }
        if (row == null) binding.root.open(null)
        else binding.root.doOnPreDraw {
            if (issuePage === active) binding.root.open(row) { it.getTag(R.id.report_file_name) == item.sourceKey }
        }
    }

    private fun restoreIssue(items: List<RecordItem>) {
        val pending = pendingIssueRestore ?: return
        pendingIssueRestore = null
        val item = items.firstOrNull { it.rowKey == pending.key } ?: return
        openIssue(item, row = null, listState = pending.listState)
        pending.reportFile?.takeIf { file -> item.reports.any { it.fileName == file } }?.let { openReport(it, row = null) }
    }

    private fun openReport(fileName: String, row: View?, sourceKey: String = fileName) {
        if (openedReportFile != null) return
        openedReportFile = fileName
        reportBackCallback.isEnabled = true
        reportList.stopScroll()
        deferHistoryRefresh()
        val container = reportContainer
        val detailBinding = ActivityErrorReportDetailBinding.inflate(layoutInflater, container, false)
        val controller = ErrorReportController(this, detailBinding, reportLogExport) { container.close() }
        reportController = controller
        container.prepare(detailBinding.root, onClosed = ::onReportClosed)
        controller.onResume()
        FrameworkTool.fetchAppErrorReportsDetail(this, listOf(fileName)) { reports ->
            if (isDestroyed || reportController !== controller) return@fetchAppErrorReportsDetail
            val report = reports?.firstOrNull()
            if (report == null || report.isEmpty) {
                container.close()
                showDialog {
                    title = getString(R.string.notice)
                    msg = getString(R.string.unable_get_app_errors_record_tip)
                    confirmButton(getString(R.string.got_it)) { cancel() }
                }
                return@fetchAppErrorReportsDetail
            }
            controller.show(report) {
                container.doOnPreDraw {
                    if (reportController === controller) container.open(row) {
                        it.getTag(R.id.report_file_name) == sourceKey
                    }
                }
                // 最后返回的元数据可能为空，没有任何视图更新触发下一帧
                container.invalidate()
            }
        }
    }

    private fun onReportClosed() {
        reportController?.release()
        reportController = null
        openedReportFile = null
        reportBackCallback.isEnabled = false
        if (issuePage == null) resumeHistoryRefresh()
    }

    private fun deferHistoryRefresh() {
        activeRefreshScrollToTop?.let { scrollToTop ->
            refreshRequestId++
            pendingRefresh = true
            pendingScrollToTop = pendingScrollToTop || scrollToTop
            activeRefreshScrollToTop = null
            history.swipeRefreshLayout.isRefreshing = false
        }
        submittedScrollToTop?.let { scrollToTop ->
            // 作废尚未提交的更新，保留详情转场来源
            listUpdateId++
            listUpdateJob?.cancel()
            submittedScrollToTop = null
            pendingRefresh = true
            pendingScrollToTop = pendingScrollToTop || scrollToTop
        }
    }

    private fun resumeHistoryRefresh(anchor: ListAnchor? = null) {
        val scrollToTop = pendingScrollToTop
        pendingScrollToTop = false
        if (pendingRefresh) {
            pendingRefresh = false
            if (!scrollToTop && anchor != null) pendingHistoryAnchor = anchor
            refreshData(scrollToTop)
        } else if (scrollToTop) history.listView.smoothScrollToFirstPosition()
    }

    /** 更新列表数据，仅手动下拉时在提交后回顶 */
    private fun refreshData(scrollToTop: Boolean = false) {
        if (openedReportFile != null || issuePage != null) {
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
                if (pendingIssueRestore == null) updateList()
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

    private fun applyAppFilters(filters: AppFiltersBean) {
        appFilters = filters
        if (isFiltering) viewModes.add(ViewMode.FILTER) else viewModes.remove(ViewMode.FILTER)
        updateList()
    }

    private fun clearAppFilters() = applyAppFilters(AppFiltersBean(type = AppFiltersType.ALL))

    /**
     * 切换是否按问题聚合显示
     * @param isEnabled 是否启用
     */
    private fun setGroupMode(isEnabled: Boolean) {
        if (isGroupMode != isEnabled) {
            history.listView.stopScroll()
            pendingHistoryAnchor = findListAnchor() ?: pendingHistoryAnchor
            if (selection.count > 0) {
                selection.clear()
                updateSelectionViews()
                reportAdapter.wrapper.notifyItemRangeChanged(0, reportAdapter.itemCount, selection)
            }
            if (isEnabled) viewModes.add(ViewMode.GROUP) else viewModes.remove(ViewMode.GROUP)
        }
        updateList()
    }

    private fun toggleSelection(item: RecordItem, position: Int) {
        if (!selection.isActive || position < 0) return
        selection.toggle(item)
        updateSelectionViews()
        reportAdapter.wrapper.notifyItemChanged(position, selection)
    }

    private fun setSelecting(isEnabled: Boolean, initialItem: RecordItem? = null) {
        selection.isActive = isEnabled
        if (isEnabled) {
            viewModes.add(ViewMode.SELECTION)
            initialItem?.let(selection::toggle)
        } else viewModes.remove(ViewMode.SELECTION)
        restoreViewCallback.isEnabled = viewModes.isNotEmpty()
        updateSelectionViews()
        reportAdapter.wrapper.notifyItemRangeChanged(0, reportAdapter.itemCount, selection)
    }

    private fun updateSelectionViews() {
        val itemCount = reportAdapter.itemCount
        history.multiSelectIcon.isVisible = itemCount > 0 || selection.isActive
        history.multiSelectIcon.imageTintList = ColorStateList.valueOf(
            getColorCompat(if (selection.isActive) R.color.colorGroupActive else R.color.colorTextGray)
        )
        listOf(history.removeRecordsIcon, history.exportRecordsIcon).forEach { icon ->
            icon.isEnabled = selection.isActive && selection.count > 0
            icon.imageAlpha = if (icon.isEnabled) 255 else 128
            icon.isVisible = selection.isActive
        }
        history.titleCountText.text = when {
            selection.isActive -> getString(R.string.selected_count, selection.count)
            isGroupMode -> resources.getQuantityString(R.plurals.issue_count, itemCount, itemCount)
            isFiltering -> resources.getQuantityString(R.plurals.result_count, itemCount, itemCount)
            else -> resources.getQuantityString(R.plurals.record_count, listData.size, listData.size)
        }
    }

    private fun retainAvailableSelection() {
        val previousCount = selection.count
        if (previousCount == 0) return
        val fileNames = listData.mapTo(HashSet()) { it.fileName }
        val keys = selection.items.filter { item ->
            item.isIssue == isGroupMode && item.reportsInRow.any { it.fileName in fileNames }
        }.mapTo(HashSet()) { it.rowKey }
        selection.retainKeys(keys)
        if (selection.count != previousCount)
            reportAdapter.wrapper.notifyItemRangeChanged(0, reportAdapter.itemCount, selection)
    }

    private fun selectedReports(): List<AppErrorReportBean.SummaryBean> {
        if (!selection.isActive) return emptyList()
        // 按选中时的分组成员处理，避免将后来出现的报告纳入批量操作
        val fileNames = selection.items.flatMapTo(HashSet()) { item -> item.reportsInRow.map { it.fileName } }
        return listData.filter { it.fileName in fileNames }
    }

    private fun findListAnchor(): ListAnchor? {
        val list = history.listView
        val layout = list.layoutManager<LinearLayoutManager>() ?: return null
        val view = layout.findViewByPosition(layout.findFirstVisibleItemPosition()) ?: return null
        val item = displayedItems.getOrNull(list.getChildAdapterPosition(view)) ?: return null
        val bounds = Rect().also { layout.getDecoratedBoundsWithMargins(view, it) }
        return ListAnchor(item.errors.fileName, item.errors.fingerprint, bounds.top - list.paddingTop)
    }

    private fun List<RecordItem>.anchorPosition(anchor: ListAnchor) = indexOfFirst { it.errors.fileName == anchor.fileName }
        .takeIf { it >= 0 } ?: indexOfFirst { it.errors.fingerprint == anchor.fingerprint }

    private fun restoreListAnchor(items: List<RecordItem>, anchor: ListAnchor) {
        val position = items.anchorPosition(anchor)
        if (position >= 0) history.listView.layoutManager<LinearLayoutManager>()?.scrollToPositionWithOffset(position, anchor.offset)
    }

    private fun submitHistoryList(items: List<RecordItem>, scrollToTop: Boolean) {
        val updateId = ++listUpdateId
        listUpdateJob?.cancel()
        submittedScrollToTop = scrollToTop
        val oldItems = displayedItems
        val groupMode = isGroupMode
        val groupModeChanged = groupMode != displayedGroupMode
        val listView = history.listView

        fun commit(updates: (ListUpdateCallback) -> Unit) {
            if (isDestroyed || updateId != listUpdateId) return
            submittedScrollToTop = null
            displayedItems = items
            displayedGroupMode = groupMode
            // 大列表切换时跳过屏外条目的预测布局，可见条目仍由 ItemAnimator 处理
            if (groupModeChanged && maxOf(oldItems.size, items.size) > GROUP_PRE_LAYOUT_MAX_ROWS) skipHistoryPreLayout = true
            updates(AdapterListUpdateCallback(reportAdapter))
            retainAvailableSelection()
            updateSelectionViews()
            val anchor = pendingHistoryAnchor
            pendingHistoryAnchor = null
            if (anchor != null && !scrollToTop) restoreListAnchor(items, anchor)
            restoreIssue(items)
            if (scrollToTop) {
                if (openedReportFile == null && issuePage == null) listView.smoothScrollToFirstPosition()
                else pendingScrollToTop = true
            }
        }

        if (oldItems.isEmpty() || items.isEmpty()) commit(ListDiff.calculate(oldItems, items, recordDiff))
        else listUpdateJob = launch {
            val updates = withContext(Dispatchers.Default) {
                if (groupModeChanged) ListDiff.calculateGroupSwitch(oldItems, items, recordDiff) { it.errors.fileName }
                else ListDiff.calculate(oldItems, items, recordDiff)
            }
            commit(updates)
        }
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
                val latest = sorted.first()
                RecordItem(latest.copy(), appNameOfReport(latest), latest.crossTime(this), sorted)
            }.sortedByDescending { it.errors.timestamp }
        else data.map { RecordItem(it.copy(), appNameOfReport(it), it.crossTime(this)) }
        restoreViewCallback.isEnabled = viewModes.isNotEmpty()
        history.filterIcon.imageTintList = ColorStateList.valueOf(getColorCompat(if (isFiltering) R.color.colorGroupActive else R.color.colorTextGray))
        history.groupModeIcon.imageTintList = ColorStateList.valueOf(getColorCompat(if (isGroupMode) R.color.colorGroupActive else R.color.colorTextGray))
        history.groupModeIcon.isVisible = items.isNotEmpty()
        history.listNoDataView.isVisible = items.isEmpty()
        history.listNoDataView.text = getString(if (isFiltering) R.string.no_list_result else R.string.no_list_data)
        submitHistoryList(items, scrollToTop)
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
                    runCatching {
                        exportLauncher.launch("app_error_reports_${System.currentTimeMillis().toFileTime()}.zip")
                    }.onFailure { toast(msg = "Start Android SAF failed") }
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
        issuePage?.binding?.root?.release()
        binding.root.release()
        super.onDestroy()
        iconLoader.release()
    }
}