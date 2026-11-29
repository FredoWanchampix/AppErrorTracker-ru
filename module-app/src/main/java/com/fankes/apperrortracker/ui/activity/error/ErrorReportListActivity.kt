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
import android.text.format.DateFormat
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
import com.fankes.apperrortracker.bean.ReportFiltersBean
import com.fankes.apperrortracker.bean.ReportHistoryBean
import com.fankes.apperrortracker.bean.ReportStorageResult
import com.fankes.apperrortracker.bean.ReportTimeRangeBean
import com.fankes.apperrortracker.bean.enum.AppFiltersType
import com.fankes.apperrortracker.data.ConfigData
import com.fankes.apperrortracker.data.enum.AppErrorType
import com.fankes.apperrortracker.data.enum.ReportShareField
import com.fankes.apperrortracker.databinding.ActivityErrorReportDetailBinding
import com.fankes.apperrortracker.databinding.ActivityErrorReportHistoryBinding
import com.fankes.apperrortracker.databinding.AdapterErrorReportListBinding
import com.fankes.apperrortracker.databinding.DiaProgressBinding
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.ui.activity.controller.ListSelection
import com.fankes.apperrortracker.ui.activity.error.controller.ErrorReportController
import com.fankes.apperrortracker.ui.activity.error.controller.ReportLogExport
import com.fankes.apperrortracker.ui.dialog.HistoryFilterSheet
import com.fankes.apperrortracker.ui.widget.FilterSummary
import com.fankes.apperrortracker.ui.widget.VerticalFastScroller
import com.fankes.apperrortracker.ui.window.AppPopupMenu
import com.fankes.apperrortracker.utils.factory.preserveItemOffsets
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.factory.showReportStorageNotice
import com.fankes.apperrortracker.utils.factory.storageStatusMessageRes
import com.fankes.apperrortracker.utils.factory.toFileTime
import com.fankes.apperrortracker.utils.factory.toast
import com.fankes.apperrortracker.utils.tool.AppIconLoader
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.fankes.apperrortracker.utils.tool.StackTraceShareHelper
import com.fankes.apperrortracker.utils.tool.ZipFileTool
import com.highcapable.betterandroid.system.extension.component.getParcelableCompat
import com.highcapable.betterandroid.system.extension.component.getSerializableCompat
import com.highcapable.betterandroid.ui.component.adapter.RecyclerAdapterBuilder
import com.highcapable.betterandroid.ui.component.adapter.factory.bindAdapter
import com.highcapable.betterandroid.ui.component.adapter.recycler.cosmetic.RecyclerCosmetic
import com.highcapable.betterandroid.ui.component.adapter.recycler.factory.DiffUtilCallback
import com.highcapable.betterandroid.ui.component.adapter.recycler.factory.notifyAllItemsChanged
import com.highcapable.betterandroid.ui.component.adapter.recycler.factory.smoothScrollToFirstPosition
import com.highcapable.betterandroid.ui.component.adapter.recycler.layoutmanager.LinearLayoutManager
import com.highcapable.betterandroid.ui.extension.component.OnBackPressedCallback
import com.highcapable.betterandroid.ui.extension.component.base.getColorCompat
import com.highcapable.betterandroid.ui.extension.component.launch
import com.highcapable.betterandroid.ui.extension.component.runDelayed
import com.highcapable.betterandroid.ui.extension.insets.factory.handleOnWindowInsetsChanged
import com.highcapable.betterandroid.ui.extension.view.layoutManager
import com.highcapable.betterandroid.ui.extension.view.setIntervalOnClickListener
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Date

class ErrorReportListActivity : BaseActivity<ActivityErrorReportHistoryBinding>() {

    private companion object {

        const val PAGE_PREFETCH = 8
        const val GROUP_PRE_LAYOUT_MAX_ROWS = 1_000
        const val REFRESH_INDICATOR_DELAY_MS = 500L

        const val STATE_REPORT_FILE = "report_file"
        const val STATE_ISSUE_KEY = "issue_key"
        const val STATE_ISSUE_LIST = "issue_list"
        const val STATE_FILTER_NAME = "issue_filter_name"
        const val STATE_FILTER_TYPE = "issue_filter_type"
        const val STATE_CONDITIONS = "history_conditions"
        const val STATE_TIME_PERIOD = "history_time_period"
        const val STATE_TIME_START = "history_time_start"
        const val STATE_TIME_END = "history_time_end"
        const val STATE_GROUP_MODE = "history_group_mode"
        const val STATE_SORT = "history_sort"
        const val STATE_SORT_DESCENDING = "history_sort_descending"
        const val STATE_FILTER_ENABLED_LAST = "filter_enabled_last"
        const val PAYLOAD_GROUP_MODE = "group_mode"
    }

    private enum class ViewMode { FILTER, GROUP, SELECTION }

    private enum class PageLoadMode { APPEND, PREPEND, JUMP }

    private enum class SortOption { DEFAULT, OCCURRENCES, ASCENDING, DESCENDING }

    /**
     * 保存条目内容和本次刷新的相对时间，供差分比较
     * @param errors 异常报告 - 按问题聚合时为该问题最近的一条
     * @param rowTitle 条目标题，主列表为应用名称，问题子页为版本
     * @param timeText 相对时间
     * @param memberCount 问题组中的报告数量
     * @param firstVersion 最早的应用版本
     * @param lastVersion 最新的应用版本
     * @param selectedFiles 选中问题时保存的报告文件名
     * @param sortCount 当前筛选范围内同一问题的报告数，用于恢复排序锚点
     */
    private data class RecordItem(
        val errors: AppErrorReportBean.SummaryBean,
        val rowTitle: String,
        val timeText: String,
        val memberCount: Int = 0,
        val firstVersion: String = "",
        val lastVersion: String = "",
        val selectedFiles: List<String> = emptyList(),
        val sortCount: Int = 0
    ) {
        val isIssue get() = memberCount > 0
        val files get() = if (isIssue) selectedFiles else listOf(errors.fileName)

        // 由指纹标识问题组，最新报告变化时仍保留同一个条目
        val rowKey get() = if (isIssue) "issue:${errors.fingerprint}" else errors.fileName

        // 最新报告变化后，不再从同一个组头播放旧报告的转场
        val sourceKey get() = if (!isIssue) errors.fileName else "$rowKey:${errors.fileName}"
    }

    private data class ListAnchor(val fileName: String, val fingerprint: String, val timestamp: Long, val offset: Int, val memberCount: Int)

    private data class IssuePage(val key: String, val binding: ActivityErrorReportHistoryBinding, val historyAnchor: ListAnchor?)
    private data class IssueRestore(val key: String, val listState: Parcelable?, val reportFile: String?)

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

    /** 等待写入用户所选位置的导出压缩包 */
    private var pendingExportArchive: File? = null
    private var exportJob: Job? = null

    /** 选择保存位置后写入导出的压缩包 */
    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val archive = pendingExportArchive ?: return@registerForActivityResult
        launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (uri != null) requireNotNull(contentResolver.openOutputStream(uri)).use { output ->
                        archive.inputStream().use { it.copyTo(output) }
                    }
                }.also { archive.delete() }
            }
            pendingExportArchive = null
            if (uri != null)
                toast(getString(if (result.isSuccess) R.string.export_error_reports_success else R.string.export_error_reports_fail))
        }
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
    private var isSelectingScope = false
    private var selectionScopeId = 0
    private var selectionScopeJob: Job? = null
    private var pendingScopeInvert: Boolean? = null

    /** 按启用顺序记录历史列表的显示模式 */
    private val viewModes = linkedSetOf<ViewMode>()

    /** 是否按问题聚合显示 */
    private val isGroupMode get() = ViewMode.GROUP in viewModes

    /** 过滤条件 - 默认显示全部应用 */
    private var appFilters = AppFiltersBean(type = AppFiltersType.ALL)

    /** 历史时间范围，与应用过滤条件共同作用于完整查询 */
    private var timeRange = ReportTimeRangeBean()
    private var conditions = ReportFiltersBean()
    private var sort = ReportHistoryBean.Sort.entries.getOrNull(ConfigData.historySort) ?: ReportHistoryBean.Sort.DEFAULT
    private var sortDescending = ConfigData.isHistorySortDescending

    /** 当前是否设置了过滤条件 */
    private val isFiltering get() = appFilters.name.isNotBlank() || appFilters.type != AppFiltersType.ALL ||
        timeRange.period != ReportTimeRangeBean.Period.ALL || conditions.isFiltering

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

    private lateinit var filterSummary: FilterSummary
    private var pendingFilterSummaryScroll = false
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
    private var pendingReportAppFilter: AppInfoBean? = null
    private var pendingRefresh = false
    private var pendingScrollToTop = false
    private var activeRefreshScrollToTop: Boolean? = null
    private var submittedScrollToTop: Boolean? = null
    private var pendingHistoryCommit: (() -> Unit)? = null

    private val history get() = binding.history

    private var totalRows = 0
    private var totalReports = 0
    private var pageOffset = 0
    private var pageRevision: String? = null
    private val historyQuery get() = ReportHistoryBean(
        appFilters, isGroupMode, timeRange = timeRange, conditions = conditions, sort = sort, descending = sortDescending
    )
    private var committedQuery = ReportHistoryBean()
    private var isLoadingPage = false
    private var pendingPageTarget: Int? = null
    private var isClosingForStorage = false
    private var isRecordingPaused = false
    private var recordingStatusRequestId = 0

    /** APP 图标加载器 */
    private val iconLoader = AppIconLoader(this)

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
            conditions = savedInstanceState.getSerializableCompat(STATE_CONDITIONS) ?: ReportFiltersBean()
            sort = ReportHistoryBean.Sort.entries.firstOrNull { it.name == savedInstanceState.getString(STATE_SORT) }
                ?: sort
            sortDescending = savedInstanceState.getBoolean(STATE_SORT_DESCENDING, sortDescending)
            val period = savedInstanceState.getString(STATE_TIME_PERIOD)
            timeRange = ReportTimeRangeBean(
                period = ReportTimeRangeBean.Period.entries.firstOrNull { it.name == period } ?: ReportTimeRangeBean.Period.ALL,
                start = savedInstanceState.takeIf { it.containsKey(STATE_TIME_START) }?.getLong(STATE_TIME_START),
                end = savedInstanceState.takeIf { it.containsKey(STATE_TIME_END) }?.getLong(STATE_TIME_END)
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
        if (issueKey == null && reportFile != null) openReport(reportFile, row = null, onFilterApp = ::filterAppReports)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val pending = pendingIssueRestore
        (openedReportFile ?: pending?.reportFile)?.let { outState.putString(STATE_REPORT_FILE, it) }
        outState.putSerializable(STATE_CONDITIONS, conditions)
        outState.putString(STATE_SORT, sort.name)
        outState.putBoolean(STATE_SORT_DESCENDING, sortDescending)
        outState.putString(STATE_FILTER_NAME, appFilters.name)
        outState.putString(STATE_FILTER_TYPE, appFilters.type.name)
        outState.putString(STATE_TIME_PERIOD, timeRange.period.name)
        timeRange.start?.let { outState.putLong(STATE_TIME_START, it) }
        timeRange.end?.let { outState.putLong(STATE_TIME_END, it) }
        outState.putBoolean(STATE_GROUP_MODE, isGroupMode)
        outState.putBoolean(STATE_FILTER_ENABLED_LAST, viewModes.lastOrNull { it != ViewMode.SELECTION } == ViewMode.FILTER)
        val issueKey = issuePage?.key ?: pending?.key ?: return
        outState.putString(STATE_ISSUE_KEY, issueKey)
        outState.putParcelable(
            STATE_ISSUE_LIST,
            issuePage?.binding?.history?.listView?.layoutManager?.onSaveInstanceState() ?: pending?.listState
        )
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
        bindHistoryScrolling(history.listView, { totalRows }, { pageOffset }) { target ->
            loadHistoryPage(target, mode = PageLoadMode.JUMP)
        }
        history.groupModeIcon.setOnClickListener { if (it.isEnabled) setGroupMode(isGroupMode.not()) }
        history.multiSelectIcon.setOnClickListener { anchor ->
            if (pendingIssueRestore != null) return@setOnClickListener
            if (selection.isActive) showSelectionMenu(anchor) else setSelecting(true)
        }
        history.sortIcon.setOnClickListener { if (!selection.isActive) showHistorySort(it) }
        history.filterIcon.setIntervalOnClickListener { if (it.isEnabled) showHistoryFilters() }
        history.clearFiltersButton.setOnClickListener { clearAppFilters() }
        filterSummary = FilterSummary(history.filterSummary, history.activeFiltersList) { history.filterIcon.performClick() }
        history.removeRecordsIcon.setOnClickListener { withSelectedFiles(::showDeleteReportsDialog) }
        history.exportRecordsIcon.setOnClickListener { withSelectedFiles(::showExportReportsDialog) }
        history.listView.apply {
            val layout = object : LinearLayoutManager(context) {
                override fun supportsPredictiveItemAnimations() = !skipHistoryPreLayout && super.supportsPredictiveItemAnimations()
                override fun onLayoutCompleted(state: RecyclerView.State) {
                    super.onLayoutCompleted(state)
                    skipHistoryPreLayout = false
                }
            }
            val decoration = RecyclerCosmetic.fromLinearVertical(context).itemDecoration
            reportAdapter = bindAdapter<RecordItem>(RecyclerCosmetic.from(layout, decoration).preserveItemOffsets()) {
                onBindData { displayedItems }
                onBindItemView<AdapterErrorReportListBinding> { header, item, position ->
                    bindRecordHeader(header, item, if (item.isIssue) item.issueSummary() else item.errors.summaryMessage())
                    if (header.root.isAttachedToWindow && header.itemCheck.isVisible != selection.isActive) {
                        // 卡片和内部内容一起过渡，保持右侧图标与文字对齐
                        TransitionManager.beginDelayedTransition(header.root, TransitionSet().apply {
                            addTransition(ChangeBounds())
                            addTransition(Fade().addTarget(R.id.item_check))
                        })
                    }
                    val isChecked = pendingScopeInvert?.let { !it || !selection.contains(item) } ?: selection.contains(item)
                    selection.bind(header.root, header.itemCheck, item, isChecked)
                    header.itemCheck.isEnabled = pendingScopeInvert == null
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
                        else -> openReport(item.errors.fileName, view, item.sourceKey, onFilterApp = ::filterAppReports)
                    }
                }
                onItemViewLongClick { _, item, _ ->
                    if (selection.isActive) setSelecting(false)
                    else if (pendingIssueRestore == null) setSelecting(true, item)
                    true
                }
            }
        }
        history.listView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy == 0 || isLoadingPage || activeRefreshScrollToTop != null ||
                    submittedScrollToTop != null || issuePage != null || openedReportFile != null) return
                val layout = recyclerView.layoutManager<LinearLayoutManager>() ?: return
                prefetchHistoryPage(dy, layout, pageOffset, displayedItems.size, totalRows, ::loadHistoryPage)
            }
        })
        refreshData()
        launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                FrameworkTool.appErrorReportsVersion.collect { version ->
                    if (reportsVersion != version) refreshData()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        reportController?.onResume()
        refreshRecordingStatus()
        FrameworkTool.fetchAppUsers(this) {
            if (it == null || isDestroyed) return@fetchAppUsers
            if (displayedItems.isNotEmpty()) reportAdapter.wrapper.notifyItemRangeChanged(0, displayedItems.size)
            issuePage?.binding?.history?.listView?.adapter?.let { adapter ->
                if (adapter.itemCount > 0) adapter.notifyAllItemsChanged()
            }
            updateFilterSummary()
        }
    }

    override fun onDestroy() {
        filterSummary.release()
        exportJob?.cancel()
        reportController?.release()
        issuePage?.binding?.root?.release()
        binding.root.release()
        super.onDestroy()
        iconLoader.release()
    }

    private fun AppErrorReportBean.SummaryBean.summaryMessage() = when (type) {
        AppErrorType.JVM -> jvmExceptionMessage
        AppErrorType.NATIVE -> nativeExceptionMessage
        AppErrorType.ANR -> anrReason
    }

    private fun AppErrorReportBean.SummaryBean.errorTypeLabel() = when (type) {
        AppErrorType.ANR -> type.explicitName
        AppErrorType.NATIVE -> "Native crash"
        AppErrorType.JVM -> jvmExceptionClassName.simpleThwName()
    }

    private fun AppErrorReportBean.SummaryBean.errorTypeIcon() = when (type) {
        AppErrorType.ANR -> R.drawable.ic_anr
        AppErrorType.NATIVE -> R.drawable.ic_cpp
        AppErrorType.JVM -> R.drawable.ic_java
    }

    private fun bindRecordHeader(header: AdapterErrorReportListBinding, item: RecordItem, message: String, showErrorType: Boolean = true) {
        val bean = item.errors
        header.root.setTag(R.id.report_file_name, item.sourceKey)
        iconLoader.load(header.appIcon, bean.packageName, bean.userId)
        header.appNameText.text = item.rowTitle
        header.errorBackgroundText.isVisible = !item.isIssue && bean.isForeground == false
        header.appUserIdText.isVisible = bean.userId > 0
        header.appUserIdText.text = FrameworkTool.appUserName(this, bean.userId)
        header.errorsTimeText.text = item.timeText
        header.errorTypeIcon.isVisible = showErrorType
        header.errorTypeText.isVisible = showErrorType
        if (showErrorType) {
            header.errorTypeIcon.setImageResource(bean.errorTypeIcon())
            header.errorTypeText.text = bean.errorTypeLabel()
        }
        header.errorCountText.isVisible = item.isIssue
        header.errorCountText.text = getString(R.string.issue_occurrences, item.memberCount)
        header.errorMsgText.text = message
    }

    private fun bindHistoryScrolling(
        listView: RecyclerView,
        totalItems: () -> Int,
        firstLoadedPosition: () -> Int,
        scrollToItem: (Int) -> Unit
    ) {
        iconLoader.bindScrollState(listView)
        VerticalFastScroller(
            recyclerView = listView,
            thumbDrawableRes = R.drawable.fast_scroll_vertical_thumb,
            trackDrawableRes = R.drawable.fast_scroll_vertical_track,
            onDraggingChanged = iconLoader::setFastScrolling,
            totalItems = totalItems,
            firstLoadedPosition = firstLoadedPosition,
            scrollToItem = scrollToItem
        )
    }

    private fun prefetchHistoryPage(
        scrollDelta: Int,
        layout: LinearLayoutManager,
        pageOffset: Int,
        loadedCount: Int,
        totalCount: Int,
        loadPage: (Int, PageLoadMode) -> Unit
    ) {
        val end = pageOffset + loadedCount
        if (scrollDelta > 0 && end < totalCount && layout.findLastVisibleItemPosition() >= loadedCount - PAGE_PREFETCH)
            loadPage(end, PageLoadMode.APPEND)
        else if (scrollDelta < 0 && pageOffset > 0 && layout.findFirstVisibleItemPosition() < PAGE_PREFETCH)
            loadPage((pageOffset - ReportHistoryBean.PAGE_SIZE).coerceAtLeast(0), PageLoadMode.PREPEND)
    }

    // 跳到末尾时从目标前补足一页，让列表仍能向前滚动
    private fun jumpPageOffset(target: Int, total: Int) = target.coerceAtMost((total - ReportHistoryBean.PAGE_SIZE).coerceAtLeast(0))

    private fun openIssue(item: RecordItem, row: View?, listState: Parcelable? = null, restoreFile: String? = null) {
        if (issuePage != null || openedReportFile != null) return
        val page = ActivityErrorReportHistoryBinding.inflate(layoutInflater, binding.root, false)
        // 两个列表使用同一布局，子页滚动位置单独保存
        page.root.isSaveFromParentEnabled = false
        val reports = arrayListOf<AppErrorReportBean.SummaryBean>()
        var offset = 0
        var loading = false
        var revision = pageRevision
        var isInitialPage = true
        var pendingTarget: Int? = null
        val query = committedQuery.copy(grouped = false, fingerprint = item.errors.fingerprint)
        lateinit var adapter: RecyclerAdapterBuilder<AppErrorReportBean.SummaryBean>.Instance
        val active = IssuePage(item.rowKey, page, findListAnchor())

        fun load(target: Int, mode: PageLoadMode = PageLoadMode.APPEND) {
            if (loading) {
                if (mode == PageLoadMode.JUMP) pendingTarget = target
                return
            }
            val layout = page.history.listView.layoutManager<LinearLayoutManager>()
            if (mode == PageLoadMode.JUMP && target - offset in reports.indices) {
                layout?.scrollToPositionWithOffset(target - offset, 0)
                return
            }
            loading = true
            val start = if (mode == PageLoadMode.JUMP) jumpPageOffset(target, item.memberCount) else target
            val limit = if (mode == PageLoadMode.PREPEND) (offset - start).coerceAtLeast(1) else ReportHistoryBean.PAGE_SIZE
            val request = ReportHistoryBean.Request(
                query = query,
                offset = start,
                revision = revision,
                anchorFile = restoreFile.takeIf { isInitialPage },
                limit = limit
            )
            FrameworkTool.fetchAppErrorReportsData(this, request) { result ->
                loading = false
                if (issuePage !== active || isDestroyed) return@fetchAppErrorReportsData
                val data = result.value ?: run {
                    val hasChanged = result.status == ReportStorageResult.Status.CHANGED
                    if (hasChanged) pendingRefresh = true
                    if (isInitialPage || hasChanged) binding.root.close()
                    showStorageFailure(result.status)
                    return@fetchAppErrorReportsData
                }
                revision = data.revision
                val shouldOpen = isInitialPage
                isInitialPage = false
                val rows = data.rows.map { it.report }
                if (mode == PageLoadMode.JUMP || reports.isEmpty()) {
                    reports.clear()
                    reports.addAll(rows)
                    offset = data.offset
                    adapter.wrapper.notifyDataSetChanged()
                    when {
                        data.anchorPosition >= 0 -> layout?.scrollToPositionWithOffset(data.anchorPosition - offset, 0)
                        mode == PageLoadMode.JUMP -> layout?.scrollToPositionWithOffset(target - offset, 0)
                        listState != null && target == 0 -> layout?.onRestoreInstanceState(listState)
                        else -> layout?.scrollToPositionWithOffset(0, 0)
                    }
                } else if (mode == PageLoadMode.PREPEND) {
                    reports.addAll(0, rows)
                    offset = data.offset
                    adapter.wrapper.notifyItemRangeInserted(0, rows.size)
                } else {
                    val start = reports.size
                    reports.addAll(rows)
                    adapter.wrapper.notifyItemRangeInserted(start, rows.size)
                }
                if (shouldOpen) {
                    if (row == null) {
                        binding.root.open(null)
                        if (restoreFile != null && data.anchorPosition >= 0) openReport(restoreFile, null)
                    } else {
                        // 先完成首批成员布局，再开始卡片展开
                        binding.root.doOnPreDraw {
                            if (issuePage === active) binding.root.open(row) { it.getTag(R.id.report_file_name) == item.sourceKey }
                        }
                    }
                }
                pendingTarget?.let {
                    pendingTarget = null
                    load(it, mode = PageLoadMode.JUMP)
                }
            }
        }

        page.history.apply {
            titleText.text = item.rowTitle
            storageWarning.isVisible = isRecordingPaused
            titleCountText.text = resources.getQuantityString(R.plurals.record_count, item.memberCount, item.memberCount)
            titleErrorTypeText.text = item.errors.errorTypeLabel()
            titleErrorTypeText.isVisible = true
            titleErrorTypeIcon.setImageResource(item.errors.errorTypeIcon())
            titleErrorTypeIcon.isVisible = true
            titleBackIcon.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
            swipeRefreshLayout.isEnabled = false
            bindHistoryScrolling(listView, { item.memberCount }, { offset }) { target ->
                load(target, mode = PageLoadMode.JUMP)
            }
            adapter = listView.bindAdapter<AppErrorReportBean.SummaryBean>(RecyclerCosmetic.fromLinearVertical(listView.context).preserveItemOffsets()) {
                onBindData { reports }
                onBindItemView<AdapterErrorReportListBinding> { header, report, _ ->
                    val record = RecordItem(report, report.versionBrand, report.crossTime(this@ErrorReportListActivity))
                    bindRecordHeader(header, record, report.summaryMessage(), showErrorType = false)
                    page.root.onSourceChanged(header.root)
                }
                onItemViewClick { view, report, _ -> openReport(report.fileName, view) }
            }
            listView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    if (loading || dy == 0 || openedReportFile != null) return
                    val layout = recyclerView.layoutManager<LinearLayoutManager>() ?: return
                    prefetchHistoryPage(dy, layout, offset, reports.size, item.memberCount, ::load)
                }
            })
        }
        history.listView.stopScroll()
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
        load(0)
    }

    private fun restoreIssue(items: List<RecordItem>) {
        val pending = pendingIssueRestore ?: return
        pendingIssueRestore = null
        val item = items.firstOrNull { it.rowKey == pending.key } ?: return
        openIssue(item, row = null, listState = pending.listState, restoreFile = pending.reportFile)
    }

    private fun openReport(fileName: String, row: View?, sourceKey: String = fileName, onFilterApp: ((AppInfoBean) -> Unit)? = null) {
        if (openedReportFile != null) return
        openedReportFile = fileName
        reportBackCallback.isEnabled = true
        reportList.stopScroll()
        deferHistoryRefresh()
        val container = reportContainer
        val detailBinding = ActivityErrorReportDetailBinding.inflate(layoutInflater, container, false)
        val controller = ErrorReportController(this, detailBinding, reportLogExport, onFilterApp) { container.close() }
        reportController = controller
        container.prepare(detailBinding.root, onOpened = controller::onOpened, onClosed = ::onReportClosed)
        controller.onResume()
        FrameworkTool.fetchAppErrorReportsDetail(this, listOf(fileName)) { reports ->
            if (isDestroyed || reportController !== controller) return@fetchAppErrorReportsDetail
            if (reports.status != ReportStorageResult.Status.READY) {
                container.close()
                return@fetchAppErrorReportsDetail showStorageFailure(reports.status)
            }
            val report = reports.value?.firstOrNull()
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
        val app = pendingReportAppFilter
        pendingReportAppFilter = null
        if (app != null) {
            val query = historyQuery
            FrameworkTool.fetchReportAppUsers(this, ReportHistoryBean.AppUsersRequest(app.packageName)) { result ->
                if (isDestroyed || historyQuery != query || openedReportFile != null) return@fetchReportAppUsers
                val users = result.value
                if (users == null) {
                    showStorageFailure(result.status)
                    if (issuePage == null) resumeHistoryRefresh()
                    return@fetchReportAppUsers
                }
                val userIds = if (users.size > 1) setOf(app.userId) else emptySet()
                val sameApp = conditions.app?.packageName == app.packageName && conditions.userIds == userIds
                applyHistoryFilters(query.copy(
                    filters = appFilters.copy(name = ""),
                    conditions = conditions.copy(app = app, userIds = userIds, versions = if (sameApp) conditions.versions else emptySet())
                ))
            }
        } else if (issuePage == null) resumeHistoryRefresh()
    }

    private fun deferHistoryRefresh() {
        isLoadingPage = false
        pendingPageTarget = null
        refreshRequestId++
        setHistoryViewControlsEnabled(true)
        history.swipeRefreshLayout.isRefreshing = false
        activeRefreshScrollToTop?.let { scrollToTop ->
            pendingRefresh = true
            pendingScrollToTop = pendingScrollToTop || scrollToTop
            activeRefreshScrollToTop = null
        }
        submittedScrollToTop?.let { scrollToTop ->
            // 作废尚未提交的更新，保留详情转场来源
            pendingHistoryCommit = null
            listUpdateId++
            listUpdateJob?.cancel()
            submittedScrollToTop = null
            pendingRefresh = true
            pendingScrollToTop = pendingScrollToTop || scrollToTop
        }
    }

    private fun resumeHistoryRefresh(anchor: ListAnchor? = null) {
        val scrollToTop = pendingScrollToTop
        val commit = pendingHistoryCommit
        pendingScrollToTop = false
        pendingHistoryCommit = null
        if (pendingRefresh) {
            pendingRefresh = false
            if (!scrollToTop && anchor != null) pendingHistoryAnchor = anchor
            refreshData(scrollToTop)
        } else {
            commit?.invoke()
            if (scrollToTop) history.listView.smoothScrollToFirstPosition()
        }
    }

    private fun showStorageFailure(status: ReportStorageResult.Status) {
        if (isClosingForStorage || isFinishing || isDestroyed) return
        if (status == ReportStorageResult.Status.BUSY) {
            refreshRecordingStatus { paused ->
                if (paused == true || isClosingForStorage) return@refreshRecordingStatus
                isClosingForStorage = true
                showReportStorageNotice(status, ::finish)
            }
        } else toast(getString(status.storageStatusMessageRes()))
    }

    private fun ReportHistoryBean.Row.toRecordItem() = RecordItem(
        errors = report,
        rowTitle = appName.ifBlank { report.packageName },
        timeText = report.crossTime(this@ErrorReportListActivity),
        memberCount = memberCount,
        firstVersion = firstVersion,
        lastVersion = lastVersion,
        sortCount = sortCount
    )

    private fun refreshRecordingStatus(onResult: (Boolean?) -> Unit = {}) {
        val requestId = ++recordingStatusRequestId
        FrameworkTool.fetchReportRecordingPaused(this) { paused ->
            if (isDestroyed || isFinishing || requestId != recordingStatusRequestId) return@fetchReportRecordingPaused
            if (paused != null) {
                isRecordingPaused = paused
                history.storageWarning.isVisible = paused
                issuePage?.binding?.history?.storageWarning?.isVisible = paused
            }
            onResult(paused)
        }
    }

    /** 更新列表数据，仅手动下拉时在提交后回顶 */
    private fun refreshData(scrollToTop: Boolean = false, prepareWhileReportOpen: Boolean = false) {
        refreshRecordingStatus()
        if (isClosingForStorage) return
        if ((openedReportFile != null && !prepareWhileReportOpen) || issuePage != null) {
            pendingRefresh = true
            pendingScrollToTop = pendingScrollToTop || scrollToTop
            return
        }
        pendingRefresh = false
        pendingHistoryCommit = null
        val resolvedRange = timeRange.resolve()
        if (resolvedRange != timeRange) {
            timeRange = resolvedRange
            selection.clear()
            notifySelectionChanged()
        }
        val query = historyQuery
        if (isSelectingScope) {
            cancelSelectionOperation()
            notifySelectionChanged()
        }
        // 顶部表示查询结果的起点，不能用首个存活条目作为筛选往返的位置锚点
        val keepAtTop = pendingHistoryAnchor == null && pageOffset == 0 && !history.listView.canScrollVertically(-1)
        val anchor = if (!scrollToTop && !keepAtTop) pendingHistoryAnchor ?: findListAnchor() else null
        if (anchor != null) pendingHistoryAnchor = anchor
        val requestId = ++refreshRequestId
        listUpdateId++
        listUpdateJob?.cancel()
        submittedScrollToTop = null
        isLoadingPage = false
        pendingPageTarget = null
        activeRefreshScrollToTop = scrollToTop
        setHistoryViewControlsEnabled(false)
        reportsVersion = FrameworkTool.appErrorReportsVersion.value
        if (scrollToTop) history.swipeRefreshLayout.isRefreshing = false
        else if (!history.swipeRefreshLayout.isRefreshing) runDelayed(REFRESH_INDICATOR_DELAY_MS) {
            if (requestId == refreshRequestId && (activeRefreshScrollToTop != null || submittedScrollToTop != null))
                history.swipeRefreshLayout.isRefreshing = true
        }
        val request = ReportHistoryBean.Request(
            query = query,
            anchorFile = anchor?.fileName,
            anchorFingerprint = pendingIssueRestore?.key?.removePrefix("issue:") ?: anchor?.fingerprint,
            anchorTimestamp = anchor?.timestamp?.takeUnless { displayedGroupMode && !query.grouped },
            anchorMemberCount = anchor?.memberCount
        )
        FrameworkTool.fetchAppErrorReportsData(this, request) { result ->
            if (isDestroyed || requestId != refreshRequestId) return@fetchAppErrorReportsData
            activeRefreshScrollToTop = null
            val data = result.value
            if (data == null) {
                setHistoryViewControlsEnabled(true)
                history.swipeRefreshLayout.isRefreshing = false
                if (displayedItems.isEmpty() && result.status != ReportStorageResult.Status.BUSY) {
                    history.titleCountText.text = getString(result.status.storageStatusMessageRes())
                    history.listNoDataView.text = getString(result.status.storageStatusMessageRes())
                    history.listNoDataView.isVisible = true
                    history.filterEmptyActions.isVisible = false
                }
                showStorageFailure(result.status)
                return@fetchAppErrorReportsData
            }
            submitHistoryList(data.rows.map { it.toRecordItem() }, scrollToTop, keepAtTop, data.anchorPosition - data.offset) {
                totalRows = data.total
                totalReports = data.allReports
                pageOffset = data.offset
                pageRevision = data.revision
                committedQuery = query
                setHistoryViewControlsEnabled(true)
                history.swipeRefreshLayout.isRefreshing = false
                updateHistoryIndicators()
            }
        }
    }

    private fun loadHistoryPage(target: Int, mode: PageLoadMode = PageLoadMode.APPEND) {
        val revision = pageRevision ?: return
        if (isClosingForStorage || activeRefreshScrollToTop != null || submittedScrollToTop != null) return
        if (isLoadingPage) {
            if (mode == PageLoadMode.JUMP) pendingPageTarget = target
            return
        }
        if (mode == PageLoadMode.JUMP && target - pageOffset in displayedItems.indices) {
            history.listView.layoutManager<LinearLayoutManager>()?.scrollToPositionWithOffset(target - pageOffset, 0)
            return
        }
        isLoadingPage = true
        val requestId = refreshRequestId
        val start = if (mode == PageLoadMode.JUMP) jumpPageOffset(target, totalRows) else target
        val limit = if (mode == PageLoadMode.PREPEND) pageOffset - start else ReportHistoryBean.PAGE_SIZE
        val request = ReportHistoryBean.Request(query = committedQuery, offset = start, revision = revision, limit = limit)
        FrameworkTool.fetchAppErrorReportsData(this, request) { result ->
            if (isDestroyed || requestId != refreshRequestId) return@fetchAppErrorReportsData
            isLoadingPage = false
            val data = result.value
            if (data == null) {
                if (result.status == ReportStorageResult.Status.CHANGED) refreshData() else showStorageFailure(result.status)
                return@fetchAppErrorReportsData
            }
            val rows = data.rows.map { it.toRecordItem() }
            val before = displayedItems.size
            when (mode) {
                PageLoadMode.JUMP -> {
                    displayedItems = rows
                    pageOffset = data.offset
                    reportAdapter.wrapper.notifyDataSetChanged()
                    history.listView.layoutManager<LinearLayoutManager>()?.scrollToPositionWithOffset(target - pageOffset, 0)
                }
                PageLoadMode.PREPEND -> {
                    displayedItems = rows + displayedItems
                    pageOffset = data.offset
                    reportAdapter.wrapper.notifyItemRangeInserted(0, rows.size)
                }
                PageLoadMode.APPEND -> {
                    displayedItems += rows
                    reportAdapter.wrapper.notifyItemRangeInserted(before, rows.size)
                }
            }
            pendingPageTarget?.let {
                pendingPageTarget = null
                loadHistoryPage(it, mode = PageLoadMode.JUMP)
            }
        }
    }

    private fun showHistorySort(anchor: View) {
        val items = listOf(R.string.sort_default to SortOption.DEFAULT, R.string.sort_occurrences to SortOption.OCCURRENCES)
        val directions = listOf(R.string.sort_ascending to SortOption.ASCENDING, R.string.sort_descending to SortOption.DESCENDING)
        AppPopupMenu(
            this, items,
            selectedItem = if (sort == ReportHistoryBean.Sort.DEFAULT) SortOption.DEFAULT else SortOption.OCCURRENCES,
            minWidthDp = 0,
            dismissOnItemSelected = false,
            secondSection = AppPopupMenu.Section(
                directions, selectedItem = if (sortDescending) SortOption.DESCENDING else SortOption.ASCENDING
            )
        ) { option ->
            if (!selection.isActive) {
                val previousQuery = historyQuery
                when (option) {
                    SortOption.DEFAULT -> sort = ReportHistoryBean.Sort.DEFAULT
                    SortOption.OCCURRENCES -> sort = ReportHistoryBean.Sort.OCCURRENCES
                    SortOption.ASCENDING -> sortDescending = false
                    SortOption.DESCENDING -> sortDescending = true
                }
                if (historyQuery != previousQuery) {
                    if (sort != previousQuery.sort) ConfigData.historySort = sort.ordinal
                    if (sortDescending != previousQuery.descending) ConfigData.isHistorySortDescending = sortDescending
                    history.listView.stopScroll()
                    pendingHistoryAnchor = null
                    refreshData(scrollToTop = true)
                }
            }
            false
        }.show(anchor, verticalOffsetDp = 16)
    }

    private fun showHistoryFilters() = HistoryFilterSheet(this, historyQuery, ::applyHistoryFilters, ::showStorageFailure).show()

    private fun applyHistoryFilters(query: ReportHistoryBean) {
        if (appFilters != query.filters || timeRange != query.timeRange || conditions != query.conditions) {
            pendingFilterSummaryScroll = true
            cancelSelectionOperation()
            selection.clear()
            notifySelectionChanged()
        }
        appFilters = query.filters
        timeRange = query.timeRange
        conditions = query.conditions
        if (isFiltering) viewModes.add(ViewMode.FILTER) else viewModes.remove(ViewMode.FILTER)
        updateFilterSummary()
        refreshData(prepareWhileReportOpen = true)
    }

    private fun clearAppFilters() = applyHistoryFilters(ReportHistoryBean())

    private fun filterAppReports(app: AppInfoBean) {
        // 筛选会更新摘要并查询历史，等报告关闭动画结束后再执行
        pendingReportAppFilter = app
        binding.root.close()
    }

    /**
     * 切换是否按问题聚合显示
     * @param isEnabled 是否启用
     */
    private fun setGroupMode(isEnabled: Boolean) {
        if (isGroupMode != isEnabled) {
            history.listView.stopScroll()
            pendingHistoryAnchor = findListAnchor() ?: pendingHistoryAnchor
            val hasSelection = selection.count > 0 || pendingScopeInvert != null
            cancelSelectionOperation()
            if (hasSelection) {
                selection.clear()
                notifySelectionChanged()
            }
            if (isEnabled) viewModes.add(ViewMode.GROUP) else viewModes.remove(ViewMode.GROUP)
        }
        refreshData()
    }

    private fun toggleSelection(item: RecordItem, position: Int) {
        if (!selection.isActive || isSelectingScope || position < 0 || committedQuery != historyQuery) return
        if (!item.isIssue || selection.contains(item)) {
            selection.toggle(item)
            updateSelectionViews()
            reportAdapter.wrapper.notifyItemChanged(position, selection)
        } else withSelectionOperation { operation ->
            val query = committedQuery.copy(grouped = false, fingerprint = item.errors.fingerprint)
            fetchSelectionScope(query, pageRevision, operation) { result ->
                if (!finishSelectionOperation(operation)) return@fetchSelectionScope
                val members = result.value ?: return@fetchSelectionScope showStorageFailure(result.status)
                if (members.isNotEmpty()) selection.select(item.copy(selectedFiles = members.map { it.fileName }))
                notifySelectionChanged()
            }
        }
    }

    private fun setSelecting(isEnabled: Boolean, initialItem: RecordItem? = null) {
        cancelSelectionOperation()
        selection.isActive = isEnabled
        if (isEnabled) viewModes.add(ViewMode.SELECTION) else viewModes.remove(ViewMode.SELECTION)
        restoreViewCallback.isEnabled = viewModes.isNotEmpty()
        notifySelectionChanged()
        initialItem?.let { toggleSelection(it, displayedItems.indexOf(it)) }
    }

    private fun notifySelectionChanged() {
        updateSelectionViews()
        reportAdapter.wrapper.notifyItemRangeChanged(0, reportAdapter.itemCount, selection)
    }

    private fun updateSelectionViews() {
        history.sortIcon.isVisible = !selection.isActive && (totalReports > 0 || isFiltering)
        history.multiSelectIcon.isVisible = totalRows > 0 || selection.isActive
        history.multiSelectIcon.imageTintList = ColorStateList.valueOf(
            getColorCompat(if (selection.isActive) R.color.colorGroupActive else R.color.colorTextGray)
        )
        val hasSelection = selection.isActive && selection.count > 0
        listOf(history.removeRecordsIcon, history.exportRecordsIcon).forEach { icon ->
            icon.isEnabled = hasSelection && !isSelectingScope
            icon.imageAlpha = if (hasSelection) 255 else 128
            icon.isVisible = selection.isActive
        }
        history.titleCountText.text = when {
            pendingScopeInvert != null -> getString(R.string.loading)
            selection.isActive -> getString(R.string.selected_count, selection.count)
            isGroupMode -> resources.getQuantityString(R.plurals.issue_count, totalRows, totalRows)
            else -> resources.getQuantityString(R.plurals.record_count, totalRows, totalRows)
        }
    }

    private fun showSelectionMenu(anchor: View) {
        if (isSelectingScope || committedQuery != historyQuery) return
        selection.showMenu(anchor) { action ->
            if (action == R.string.deselect_all) {
                selection.clear()
                notifySelectionChanged()
            } else selectScope(invert = action == R.string.invert_selection)
        }
    }

    private fun withSelectionOperation(action: (Int) -> Unit) {
        if (isSelectingScope || !selection.isActive) return
        isSelectingScope = true
        updateSelectionViews()
        action(++selectionScopeId)
    }

    private fun finishSelectionOperation(operation: Int): Boolean {
        if (isDestroyed || operation != selectionScopeId) return false
        isSelectingScope = false
        selectionScopeJob = null
        pendingScopeInvert = null
        updateSelectionViews()
        return selection.isActive
    }

    private fun cancelSelectionOperation() {
        selectionScopeId++
        selectionScopeJob?.cancel()
        selectionScopeJob = null
        isSelectingScope = false
        pendingScopeInvert = null
    }

    private fun selectScope(invert: Boolean) {
        if (committedQuery != historyQuery || activeRefreshScrollToTop != null || submittedScrollToTop != null) return
        withSelectionOperation { operation ->
            val query = committedQuery
            pendingScopeInvert = invert
            notifySelectionChanged()
            fetchSelectionScope(query, pageRevision, operation) { result ->
                if (isDestroyed || operation != selectionScopeId || !selection.isActive) return@fetchSelectionScope
                val reports = result.value
                if (reports == null) {
                    finishSelectionOperation(operation)
                    notifySelectionChanged()
                    showStorageFailure(result.status)
                    return@fetchSelectionScope
                }
                val selectedItems = selection.items
                selectionScopeJob = launch {
                    val prepared = withContext(Dispatchers.Default) {
                        val updated = ListSelection(RecordItem::rowKey)
                        selectedItems.forEach(updated::select)
                        val items = if (query.grouped) reports.groupBy { it.fingerprint }.values.map { group ->
                            RecordItem(AppErrorReportBean.SummaryBean(fingerprint = group.first().fingerprint), "", "",
                                memberCount = group.size, selectedFiles = group.map { it.fileName })
                        } else reports.map { RecordItem(AppErrorReportBean.SummaryBean(fileName = it.fileName), "", "") }
                        items.forEach { if (invert) updated.toggle(it) else updated.select(it) }
                        updated
                    }
                    if (isDestroyed || operation != selectionScopeId || !selection.isActive) return@launch
                    selection.swapWith(prepared)
                    finishSelectionOperation(operation)
                    notifySelectionChanged()
                }
            }
        }
    }

    private fun fetchSelectionScope(
        query: ReportHistoryBean,
        revision: String?,
        requestId: Int,
        callback: (ReportStorageResult<List<ReportHistoryBean.Key>>) -> Unit
    ) {
        val keys = arrayListOf<ReportHistoryBean.Key>()
        fun load(after: String, expected: String?) {
            val request = ReportHistoryBean.ScopeRequest(query = query, revision = expected, after = after)
            FrameworkTool.fetchReportSelectionScope(this, request) { result ->
                if (requestId != selectionScopeId) return@fetchReportSelectionScope
                val data = result.value ?: return@fetchReportSelectionScope callback(ReportStorageResult(result.status))
                keys.addAll(data.keys)
                if (data.nextKey != null) load(data.nextKey, data.revision)
                else callback(ReportStorageResult(ReportStorageResult.Status.READY, keys))
            }
        }
        load("", revision)
    }

    private fun withSelectedFiles(action: (List<String>) -> Unit) = withSelectionOperation { operation ->
        val selected = selection.items
        val names = selected.flatMap { it.files }.distinct()
        if (names.size == totalReports && totalReports > 0 && reportsVersion == FrameworkTool.appErrorReportsVersion.value &&
            activeRefreshScrollToTop == null && submittedScrollToTop == null) {
            if (finishSelectionOperation(operation)) action(names)
            return@withSelectionOperation
        }
        val existing = hashSetOf<String>()
        fun load(offset: Int) {
            if (operation != selectionScopeId) return
            if (offset >= names.size) {
                if (!finishSelectionOperation(operation)) return
                selection.retainKeys(selected.filter { row -> row.files.any { it in existing } }.mapTo(hashSetOf()) { it.rowKey })
                notifySelectionChanged()
                if (existing.isNotEmpty()) action(names.filter { it in existing })
                return
            }
            val end = (offset + ReportHistoryBean.FILE_NAME_BATCH_SIZE).coerceAtMost(names.size)
            FrameworkTool.fetchExistingReportNames(this, names.subList(offset, end)) { result ->
                val values = result.value
                if (values == null) {
                    if (finishSelectionOperation(operation)) showStorageFailure(result.status)
                } else {
                    existing.addAll(values)
                    load(end)
                }
            }
        }
        load(0)
    }

    private fun findListAnchor(): ListAnchor? {
        val list = history.listView
        val layout = list.layoutManager<LinearLayoutManager>() ?: return null
        val view = layout.findViewByPosition(layout.findFirstVisibleItemPosition()) ?: return null
        val item = displayedItems.getOrNull(list.getChildAdapterPosition(view)) ?: return null
        val bounds = Rect().also { layout.getDecoratedBoundsWithMargins(view, it) }
        return ListAnchor(item.errors.fileName, item.errors.fingerprint, item.errors.timestamp, bounds.top - list.paddingTop, item.sortCount)
    }

    private fun restoreListAnchor(items: List<RecordItem>, anchor: ListAnchor, fallbackPosition: Int) {
        val position = items.indexOfFirst { it.errors.fileName == anchor.fileName }.takeIf { it >= 0 }
            ?: items.indexOfFirst { it.isIssue && it.errors.fingerprint == anchor.fingerprint }.takeIf { it >= 0 }
            ?: fallbackPosition
        if (position in items.indices) history.listView.layoutManager<LinearLayoutManager>()?.scrollToPositionWithOffset(position, anchor.offset)
    }

    private fun submitHistoryList(items: List<RecordItem>, scrollToTop: Boolean, keepAtTop: Boolean, anchorPosition: Int, onCommit: () -> Unit) {
        val updateId = ++listUpdateId
        listUpdateJob?.cancel()
        submittedScrollToTop = scrollToTop
        val oldItems = displayedItems
        val groupMode = isGroupMode
        val groupModeChanged = groupMode != displayedGroupMode
        val listView = history.listView

        fun commit(updates: (ListUpdateCallback) -> Unit) {
            if (isDestroyed || updateId != listUpdateId) return
            // 先准备查询结果和列表差分，收起完成后再替换转场使用的来源条目
            if (openedReportFile != null || issuePage != null) {
                pendingHistoryCommit = { commit(updates) }
                return
            }
            submittedScrollToTop = null
            displayedItems = items
            displayedGroupMode = groupMode
            // 大列表切换时跳过屏外条目的预测布局，可见条目仍由 ItemAnimator 处理
            if (groupModeChanged && maxOf(oldItems.size, items.size) > GROUP_PRE_LAYOUT_MAX_ROWS) skipHistoryPreLayout = true
            updates(AdapterListUpdateCallback(reportAdapter))
            onCommit()
            updateSelectionViews()
            val anchor = pendingHistoryAnchor
            pendingHistoryAnchor = null
            if (!scrollToTop) {
                if (keepAtTop) listView.layoutManager<LinearLayoutManager>()?.scrollToPositionWithOffset(0, 0)
                else if (anchor != null) restoreListAnchor(items, anchor, anchorPosition)
            }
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

    private fun setHistoryViewControlsEnabled(isEnabled: Boolean) {
        history.groupModeIcon.isEnabled = isEnabled
        history.filterIcon.isEnabled = isEnabled
    }

    private fun updateHistoryIndicators() {
        restoreViewCallback.isEnabled = viewModes.isNotEmpty()
        history.filterIconContainer.isVisible = totalReports > 0 || isFiltering
        history.filterActiveBadge.isVisible = isFiltering
        history.filterIcon.contentDescription = getString(if (isFiltering) R.string.history_filter_active else R.string.filter_by_condition)
        history.filterIcon.imageTintList = ColorStateList.valueOf(
            getColorCompat(if (isFiltering) R.color.colorGroupActive else R.color.colorTextGray)
        )
        history.groupModeIcon.imageTintList = ColorStateList.valueOf(
            getColorCompat(if (isGroupMode) R.color.colorGroupActive else R.color.colorTextGray)
        )
        history.groupModeIcon.isVisible = totalRows > 0
        history.listNoDataView.isVisible = totalRows == 0 && !isFiltering
        history.filterEmptyActions.isVisible = totalRows == 0 && isFiltering
        updateFilterSummary()
        history.listNoDataView.text = getString(if (isFiltering) R.string.no_list_result else R.string.no_list_data)
    }

    private fun updateFilterSummary() {
        val items = arrayListOf<FilterSummary.Item>()
        val app = conditions.app
        if (app != null || appFilters.name.isNotBlank()) items.add(FilterSummary.Item(
            "app", getString(R.string.filter_summary_app, app?.packageName ?: appFilters.name)
        ))
        if (app != null) conditions.userIds.forEach { userId ->
            items.add(FilterSummary.Item("user:$userId", FrameworkTool.appUserName(this, userId)))
        }
        conditions.versions.forEach { version ->
            items.add(FilterSummary.Item("version:$version", if (version.isUnknown) getString(R.string.history_filter_version_unknown) else version.label))
        }
        if (appFilters.type != AppFiltersType.ALL) items.add(FilterSummary.Item(
            "category", getString(R.string.filter_summary_category,
                getString(if (appFilters.type == AppFiltersType.USER) R.string.user_apps else R.string.system_apps))
        ))
        if (conditions.keyword.isNotBlank()) items.add(FilterSummary.Item("keyword", getString(R.string.filter_summary_keyword, conditions.keyword)))
        conditions.types.forEach { type ->
            items.add(FilterSummary.Item("type:$type", getString(R.string.filter_summary_type, type.explicitName)))
        }
        conditions.states.forEach { state ->
            val label = getString(when (state) {
                ReportFiltersBean.State.FOREGROUND -> R.string.history_filter_foreground
                ReportFiltersBean.State.BACKGROUND -> R.string.history_filter_background
            })
            items.add(FilterSummary.Item("state:$state", getString(R.string.filter_summary_state, label)))
        }
        if (timeRange.period != ReportTimeRangeBean.Period.ALL) {
            val label = when (timeRange.period) {
                ReportTimeRangeBean.Period.LAST_DAY -> getString(R.string.time_range_day)
                ReportTimeRangeBean.Period.LAST_WEEK -> getString(R.string.time_range_week)
                ReportTimeRangeBean.Period.CUSTOM -> {
                    val format = DateFormat.getDateFormat(this)
                    getString(R.string.time_range_dates, timeRange.start?.let { format.format(Date(it)) }.orEmpty(),
                        timeRange.end?.let { format.format(Date(it - 1)) }.orEmpty())
                }
                ReportTimeRangeBean.Period.ALL -> ""
            }
            items.add(FilterSummary.Item("time", label))
        }
        filterSummary.submit(items, scrollToStart = pendingFilterSummaryScroll)
        pendingFilterSummaryScroll = false
    }

    private fun RecordItem.issueSummary(): String {
        val versionText = if (firstVersion != lastVersion) "$firstVersion ~ $lastVersion" else firstVersion
        return listOf(if (errors.type == AppErrorType.ANR) errors.anrReason else errors.throwLocation, versionText).filter { it.isNotBlank() }.joinToString(" · ")
    }

    private fun showDeleteReportsDialog(fileNames: List<String>) = showDialog {
        title = resources.getQuantityString(R.plurals.delete_records, fileNames.size, fileNames.size)
        msg = getString(R.string.are_you_sure_delete_error_reports)
        confirmButton {
            fun onReportsRemoved(status: ReportStorageResult.Status, isAllReportsDeleted: Boolean = false) {
                if (status != ReportStorageResult.Status.READY) return showStorageFailure(status)
                selection.clear()
                notifySelectionChanged()
                refreshData()
                val message = if (isAllReportsDeleted) R.string.all_error_reports_delete_success else R.string.error_reports_delete_success
                toast(getString(message))
            }
            if (fileNames.size == totalReports) FrameworkTool.clearAppErrorReportsData(context, fileNames) {
                onReportsRemoved(it.status, it.value == true)
            } else FrameworkTool.removeAppErrorReportsData(context, fileNames) { onReportsRemoved(it.status) }
        }
        cancelButton()
    }

    private fun showExportReportsDialog(fileNames: List<String>) {
        if (exportJob?.isCompleted == false || pendingExportArchive != null) return
        StackTraceShareHelper.showChoose(
            context = this,
            title = resources.getQuantityString(R.plurals.export_records, fileNames.size, fileNames.size),
            actionText = getString(R.string.export),
            message = getString(R.string.are_you_sure_export_error_reports)
        ) { includedFields ->
            if (exportJob?.isCompleted == false || pendingExportArchive != null) return@showChoose
            startReportExport(fileNames, includedFields)
        }
    }

    /** 分批读取报告并生成压缩包，整个过程使用一个可取消的协程 */
    private fun startReportExport(fileNames: List<String>, includedFields: Set<ReportShareField>) {
        val directory = File(cacheDir, "temp")
        val archive = File(cacheDir, "temp_${System.currentTimeMillis()}.zip")
        showDialog<DiaProgressBinding> {
            title = getString(R.string.please_wait)
            binding.messageText.text = getString(R.string.export_processing_progress, 0, fileNames.size)
            noCancelableOnTouchOutside()
            cancelButton { exportJob?.cancel() }
            onCancel { exportJob?.cancel() }
            exportJob = launch(start = CoroutineStart.LAZY) {
                var handedToPicker = false
                try {
                    val prepared = withContext(Dispatchers.IO) {
                        directory.deleteRecursively()
                        directory.isDirectory || directory.mkdirs()
                    }
                    if (!prepared) return@launch toast(getString(R.string.export_error_reports_fail))
                    val percentFormat = NumberFormat.getPercentInstance(resources.configuration.locales[0]).apply {
                        roundingMode = RoundingMode.DOWN
                    }
                    binding.linearProgress.max = fileNames.size
                    binding.linearProgress.isIndeterminate = false
                    binding.progressText.text = percentFormat.format(0.0)
                    binding.progressText.isVisible = true
                    val useMarkdown = ConfigData.getBoolean(ConfigData.USE_MARKDOWN_REPORT)
                    val extension = if (useMarkdown) "md" else "log"
                    var count = 0
                    for (offset in fileNames.indices step ReportHistoryBean.EXPORT_BATCH_SIZE) {
                        val end = (offset + ReportHistoryBean.EXPORT_BATCH_SIZE).coerceAtMost(fileNames.size)
                        val result = FrameworkTool.fetchExportReports(context, fileNames.subList(offset, end))
                        val reports = result.value ?: run {
                            dismiss()
                            showStorageFailure(result.status)
                            return@launch
                        }
                        val written = withContext(Dispatchers.IO) {
                            runCatching {
                                reports.forEachIndexed { index, bean ->
                                    ensureActive()
                                    val packageName = if (ReportShareField.PACKAGE_NAME in includedFields) bean.packageName
                                    else "anonymous_${count + index}"
                                    File(directory, "${packageName}_${bean.fileTime}_${bean.pid}.$extension")
                                        .writeText(bean.stackOutputFileContent(includedFields, useMarkdown))
                                }
                            }.also { ensureActive() }
                        }
                        if (written.isFailure) return@launch toast(getString(R.string.export_error_reports_fail))
                        count += reports.size
                        binding.messageText.text = getString(R.string.export_processing_progress, count, fileNames.size)
                        binding.linearProgress.setProgressCompat(count, true)
                        binding.progressText.text = percentFormat.format(count.toDouble() / fileNames.size)
                    }
                    val zipped = withContext(Dispatchers.IO) {
                        runCatching { ZipFileTool.zipMultiFile(directory.path, archive.path, checkActive = { ensureActive() }) }
                            .also { ensureActive() }
                    }
                    if (zipped.isFailure) return@launch toast(getString(R.string.export_error_reports_fail))
                    ensureActive()
                    handedToPicker = runCatching {
                        pendingExportArchive = archive
                        exportLauncher.launch("app_error_reports_${System.currentTimeMillis().toFileTime()}.zip")
                    }.isSuccess
                    if (!handedToPicker) toast(getString(R.string.export_error_reports_fail))
                } finally {
                    dismiss()
                    if (!handedToPicker) pendingExportArchive = null
                    withContext(NonCancellable + Dispatchers.IO) {
                        directory.deleteRecursively()
                        if (!handedToPicker) archive.delete()
                    }
                }
            }
        }
        exportJob?.start()
    }

    /**
     * 获取异常的精简名称
     * @return [String]
     */
    private fun String.simpleThwName() =
        let { text -> if (text.contains(".")) text.split(".").let { e -> e[e.lastIndex] } else text }
}