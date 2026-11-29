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
 * This file is created by fankes on 2022/6/4.
 */
package com.fankes.apperrortracker.ui.activity.main

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppConfigFiltersBean
import com.fankes.apperrortracker.bean.AppFiltersBean
import com.fankes.apperrortracker.bean.AppInfoBean
import com.fankes.apperrortracker.bean.AppUserBean
import com.fankes.apperrortracker.bean.ReportHistoryBean
import com.fankes.apperrortracker.bean.ReportStorageResult
import com.fankes.apperrortracker.bean.enum.AppFiltersType
import com.fankes.apperrortracker.data.AppErrorConfigData
import com.fankes.apperrortracker.data.ConfigData
import com.fankes.apperrortracker.data.enum.AppErrorConfigType
import com.fankes.apperrortracker.databinding.ActivityConfigBinding
import com.fankes.apperrortracker.databinding.AdapterAppConfigContentBinding
import com.fankes.apperrortracker.databinding.AdapterAppInfoBinding
import com.fankes.apperrortracker.databinding.AdapterAppUserBinding
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.ui.activity.controller.ListSelection
import com.fankes.apperrortracker.ui.dialog.AppFilterSheet
import com.fankes.apperrortracker.ui.widget.ExpandableListPanel
import com.fankes.apperrortracker.ui.widget.FilterSummary
import com.fankes.apperrortracker.ui.widget.VerticalFastScroller
import com.fankes.apperrortracker.ui.window.AppPopupMenu
import com.fankes.apperrortracker.utils.factory.currentUserId
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.tool.AppIconLoader
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.highcapable.betterandroid.ui.component.adapter.RecyclerAdapterBuilder
import com.highcapable.betterandroid.ui.component.adapter.factory.bindAdapter
import com.highcapable.betterandroid.ui.component.adapter.recycler.cosmetic.RecyclerCosmetic
import com.highcapable.betterandroid.ui.component.adapter.recycler.factory.scrollToFirstPosition
import com.highcapable.betterandroid.ui.component.adapter.recycler.factory.smoothScrollToFirstPosition
import com.highcapable.betterandroid.ui.component.adapter.recycler.layoutmanager.LinearLayoutManager
import com.highcapable.betterandroid.ui.component.adapter.viewholder.delegate.base.ViewHolderDelegate
import com.highcapable.betterandroid.ui.extension.component.OnBackPressedCallback
import com.highcapable.betterandroid.ui.extension.component.base.getColorCompat
import com.highcapable.betterandroid.ui.extension.component.runDelayed
import com.highcapable.betterandroid.ui.extension.view.layoutInflater
import com.highcapable.betterandroid.ui.extension.view.layoutManager
import com.highcapable.betterandroid.ui.extension.view.tag
import java.text.Collator
import java.util.Locale
import java.util.WeakHashMap

class ConfigureActivity : BaseActivity<ActivityConfigBinding>() {

    private enum class SortOption { NAME, FIRST_INSTALL, LAST_UPDATE, ASCENDING, DESCENDING }

    /**
     * 保存应用及其显示配置，避免差分时读取已经变化的偏好值
     */
    private data class AppConfigItem(val app: AppInfoBean, var type: AppErrorConfigType) {
        val key get() = app.packageName to app.userId
    }

    private inner class ConfigPanel(val binding: AdapterAppInfoBinding) {
        val expansion = ExpandableListPanel<Pair<String, Int>>(
            this@ConfigureActivity.binding.listView, binding.root, binding.configContent, binding.configArrow
        ) { it == expandedApp }

        init {
            binding.root.layoutTransition?.setAnimateParentHierarchy(false)
            binding.appHeader.layoutTransition?.setAnimateParentHierarchy(false)
        }
    }

    private val configOptions = listOf(
        R.string.follow_global_config to AppErrorConfigType.GLOBAL,
        R.string.show_errors_dialog to AppErrorConfigType.DIALOG,
        R.string.show_errors_notify to AppErrorConfigType.NOTIFY,
        R.string.show_errors_toast to AppErrorConfigType.TOAST,
        R.string.show_nothing to AppErrorConfigType.NOTHING
    )

    /** 过滤条件 */
    private var appFilters = AppConfigFiltersBean()

    /** 当前是否设置了过滤条件 */
    private val isFiltering get() = appFilters.isActive

    private var sortBy = when (ConfigData.configSort) {
        SortOption.FIRST_INSTALL.ordinal -> SortOption.FIRST_INSTALL
        SortOption.LAST_UPDATE.ordinal -> SortOption.LAST_UPDATE
        else -> SortOption.NAME
    }
    private var sortDirection = if (ConfigData.isConfigSortDescending) SortOption.DESCENDING else SortOption.ASCENDING

    private val selection = ListSelection(AppConfigItem::key)

    /** 记录筛选是否在进入多选后启用 */
    private var filterEnabledLast = false

    /** 按启用顺序逐步退出多选或清除筛选 */
    private val restoreViewCallback = OnBackPressedCallback(false) {
        if (selection.isActive && (!isFiltering || !filterEnabledLast)) setSelecting(false)
        else applyAppFilters(AppConfigFiltersBean())
    }

    /** 返回时收起屏幕内的展开条目，条目不可见时直接继续返回 */
    private val collapsePanelCallback = OnBackPressedCallback(false) {
        val index = configAdapter.differ?.currentList?.indexOfFirst { it.key == expandedApp } ?: -1
        val layoutManager = binding.listView.layoutManager<LinearLayoutManager>()
        val isExpandedItemVisible = index >= 0 && layoutManager != null &&
            index >= layoutManager.findFirstVisibleItemPosition() && index <= layoutManager.findLastVisibleItemPosition()
        updateExpandedPanel(null)
        if (isExpandedItemVisible.not()) onBackPressedDispatcher.onBackPressed()
    }

    private lateinit var configAdapter: RecyclerAdapterBuilder<AppConfigItem>.Instance
    private lateinit var filterSummary: FilterSummary

    /** 更新当前结果的配置显示，不重新筛选；条目保留到下次应用筛选或刷新列表 */
    private var onChanged: ((scrollToTop: Boolean) -> Unit)? = null

    /** 已安装的 APP 信息快照 - 进入页面或下拉刷新时获取，过滤都在快照上进行 */
    private val allApps = ArrayList<AppInfoBean>()

    private var selectedUserId = currentUserId
    private val users = ArrayList<AppUserBean>()
    private val userPills = mutableMapOf<Int, TextView>()

    /** 是否已收到应用列表请求的结果 */
    private var hasFetchedApps = false

    /** 当前列表刷新请求，忽略较早返回的数据 */
    private var refreshRequestId = 0

    /** 当前显示的 APP 信息 */
    private val listData = ArrayList<AppInfoBean>()

    /** 当前展开配置面板的应用，按包名和用户记录 */
    private var expandedApp: Pair<String, Int>? = null

    /** APP 图标加载器 - 图标只在列表项显示时才加载 */
    private val iconLoader = AppIconLoader(this)

    /** 初始化配置列表、筛选和排序入口 */
    override fun onCreate() {
        binding.titleBar.layoutTransition?.setAnimateParentHierarchy(false)
        onBackPressedDispatcher.addCallback(this, restoreViewCallback)
        onBackPressedDispatcher.addCallback(this, collapsePanelCallback)
        binding.titleBackIcon.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.swipeRefreshLayout.setOnRefreshListener {
            binding.swipeRefreshLayout.isRefreshing = false
            // 刷新球收起后再请求和提交数据，避免列表通知打断收起动画
            runDelayed(250) { fetchData(scrollToTop = true) }
        }
        iconLoader.bindScrollState(binding.listView)
        VerticalFastScroller(
            recyclerView = binding.listView,
            thumbDrawableRes = R.drawable.fast_scroll_vertical_thumb,
            trackDrawableRes = R.drawable.fast_scroll_vertical_track,
            onDraggingChanged = iconLoader::setFastScrolling
        )
        binding.globalIcon.setOnClickListener { anchor ->
            showAppConfigMenu(anchor, isShowGlobalConfig = false, verticalOffsetDp = 16, result = ::updateGlobalConfig)
        }
        binding.batchIcon.setOnClickListener { anchor ->
            if (!selection.isActive) return@setOnClickListener
            val apps = selection.items.map { it.key }.distinct()
            if (apps.isEmpty()) return@setOnClickListener
            showAppConfigMenu(anchor, isNotSetDefaultValue = true, verticalOffsetDp = 16) { type ->
                showDialog {
                    title = getString(R.string.notice)
                    msg = resources.getQuantityString(R.plurals.are_you_sure_apply_site_apps, apps.size, apps.size)
                    confirmButton {
                        AppErrorConfigData.putAppsShowingType(type, apps)
                        FrameworkTool.refreshFrameworkPrefsData(this@ConfigureActivity)
                        onChanged?.invoke(false)
                    }
                    cancelButton()
                }
            }
        }
        binding.multiSelectIcon.setOnClickListener { anchor ->
            if (selection.isActive) selection.showMenu(anchor, { configAdapter.differ?.currentList.orEmpty() }) {
                updateSelectionViews()
                configAdapter.wrapper.notifyItemRangeChanged(0, configAdapter.itemCount, selection)
            } else setSelecting(true)
        }
        binding.sortIcon.setOnClickListener { anchor -> showSortMenu(anchor) }
        filterSummary = FilterSummary(binding.filterSummary, binding.activeFiltersList) { binding.filterIcon.performClick() }
        binding.clearFiltersButton.setOnClickListener { applyAppFilters(AppConfigFiltersBean()) }
        binding.filterIcon.setOnClickListener {
            val apps = allApps.filter { it.userId == selectedUserId }
            AppFilterSheet(
                context = this,
                initialFilters = appFilters,
                loadCandidates = { request, callback ->
                    fun matchesType(app: AppInfoBean) = when (request.type) {
                        AppFiltersType.USER -> !app.isSystemApp
                        AppFiltersType.SYSTEM -> app.isSystemApp
                        AppFiltersType.ALL -> true
                    }
                    val exactMatch = apps.singleOrNull { it.packageName == request.name && matchesType(it) }
                    val page = if (request.resolveOnly || exactMatch != null)
                        ReportHistoryBean.AppCandidatesPage(arrayListOf(), hasMore = false, exactMatch = exactMatch)
                    else {
                        val size = request.limit.coerceIn(1, ReportHistoryBean.APP_CANDIDATES_PAGE_SIZE)
                        val start = if (request.afterPackageName.isEmpty()) 0 else apps.indexOfFirst {
                            it.packageName == request.afterPackageName && it.userId == request.afterUserId
                        } + 1
                        val matches = apps.asSequence().drop(start).filter(::matchesType).filter {
                            it.name.contains(request.name, ignoreCase = true) || it.packageName.contains(request.name, ignoreCase = true)
                        }.take(size + 1).toList()
                        ReportHistoryBean.AppCandidatesPage(ArrayList(matches.take(size)), matches.size > size)
                    }
                    callback(ReportStorageResult(ReportStorageResult.Status.READY, page))
                },
                onConfirm = ::applyAppFilters
            ).show()
        }
        binding.listView.apply {
            val cosmetic = RecyclerCosmetic.fromLinearVertical(context)
            // FIXME: BetterAndroid 1.1.6 的间距装饰在移除动画中遇到 NO_POSITION 时丢失行间距
            // Workaround: 保留离场条目最近一次有效间距；升级到修复此缺陷的下个版本并验证后移除包装，直接使用 cosmetic
            val decoration = object : RecyclerView.ItemDecoration() {

                private val offsets = WeakHashMap<View, Rect>()

                override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
                    if (parent.getChildAdapterPosition(view) == RecyclerView.NO_POSITION)
                        offsets[view]?.let(outRect::set)
                    else {
                        cosmetic.itemDecoration.getItemOffsets(outRect, view, parent, state)
                        offsets.getOrPut(view) { Rect() }.set(outRect)
                    }
                }
            }
            configAdapter = bindAdapter<AppConfigItem>(RecyclerCosmetic.from(cosmetic.layoutManager, decoration)) {
                onBindDiffer(
                    areItemsTheSame = { oldItem, newItem -> oldItem.key == newItem.key },
                    areContentsTheSame = { oldItem, newItem -> oldItem == newItem }
                )
                onBindItemView(object : ViewHolderDelegate<ConfigPanel>() {
                    override fun create(context: Context, parent: ViewGroup?) =
                        ConfigPanel(AdapterAppInfoBinding.inflate(context.layoutInflater, parent, false))

                    override fun getView(instance: ConfigPanel) = instance.binding.root
                }) { panel, item, position ->
                    val binding = panel.binding
                    val bean = item.app
                    iconLoader.load(binding.appIcon, bean.packageName, bean.userId)
                    binding.appNameText.text = bean.name
                    fun bindOptions() {
                        val content = binding.configContent.tag<AdapterAppConfigContentBinding>()
                            ?: AdapterAppConfigContentBinding.inflate(layoutInflater, binding.configContent, true).also {
                                binding.configContent.tag = it
                            }
                        val options = listOf(
                            content.configGlobal, content.configDialog, content.configNotify, content.configToast, content.configNothing
                        ).zip(configOptions)
                        fun updateSelection() {
                            binding.configTypeText.text = getString(configOptions.first { it.second == item.type }.first)
                            options.forEach { (option, config) ->
                                option.optionCheck.isVisible = item.type == config.second
                                option.root.isSelected = item.type == config.second
                            }
                        }
                        updateSelection()
                        options.forEach { (option, config) ->
                            val (label, type) = config
                            option.optionText.setText(label)
                            option.root.setOnClickListener {
                                if (selection.isActive) return@setOnClickListener
                                AppErrorConfigData.putAppShowingType(type, bean.packageName, bean.userId)
                                FrameworkTool.refreshFrameworkPrefsData(this@ConfigureActivity)
                                item.type = type
                                updateSelection()
                            }
                        }
                    }
                    binding.configTypeText.text = getString(configOptions.first { it.second == item.type }.first)
                    panel.expansion.bind(item.key, ::bindOptions)
                    selection.bind(binding.root, binding.itemCheck, item)
                    binding.itemCheck.setOnClickListener { toggleSelection(item, position.value) }
                    binding.itemCheck.setOnLongClickListener {
                        if (selection.isActive) setSelecting(false)
                        true
                    }
                    binding.configArrow.isVisible = !selection.isActive
                }
                onItemViewClick { _, item, position ->
                    if (selection.isActive) toggleSelection(item, position)
                    else updateExpandedPanel(item.key.takeUnless { it == expandedApp })
                }
                onItemViewLongClick { _, item, _ ->
                    if (selection.isActive) setSelecting(false)
                    else if (expandedApp == null) setSelecting(true, item)
                    true
                }
            }.apply {
                onChanged = { scrollToTop ->
                    val keepAtTop = !binding.listView.canScrollVertically(-1)
                    val items = listData.map { bean ->
                        val type = AppErrorConfigType.entries.first { AppErrorConfigData.isAppShowingType(it, bean.packageName, bean.userId) }
                        AppConfigItem(bean, type)
                    }
                    submitList(items) {
                        if (!isDestroyed) {
                            if (scrollToTop) binding.listView.scrollToFirstPosition()
                            else if (keepAtTop) binding.listView.layoutManager<LinearLayoutManager>()?.scrollToPositionWithOffset(0, 0)
                        }
                    }
                }
            }
        }
        // 模块未完全激活将显示警告
        if (MainActivity.isModuleValied.not())
            showDialog {
                title = getString(R.string.notice)
                msg = getString(R.string.module_not_fully_activated_tip)
                confirmButton { FrameworkTool.restartSystem(context) }
                cancelButton()
                noCancelableOnTouchOutside()
            }
        // 获取已安装应用快照
        fetchData()
    }

    override fun onDestroy() {
        super.onDestroy()
        iconLoader.release()
        filterSummary.release()
    }

    private fun showSortMenu(anchor: View) {
        if (selection.isActive) return
        AppPopupMenu(
            this,
            items = listOf(
                R.string.sort_name to SortOption.NAME,
                R.string.sort_first_install to SortOption.FIRST_INSTALL,
                R.string.sort_last_update to SortOption.LAST_UPDATE
            ),
            selectedItem = sortBy,
            minWidthDp = 0,
            dismissOnItemSelected = false,
            secondSection = AppPopupMenu.Section(
                items = listOf(
                    R.string.sort_ascending to SortOption.ASCENDING,
                    R.string.sort_descending to SortOption.DESCENDING
                ),
                selectedItem = sortDirection
            )
        ) { option ->
            applySortOption(option)
            false
        }.show(anchor, verticalOffsetDp = 16)
    }

    private fun applySortOption(option: SortOption) {
        if (selection.isActive) return
        when (option) {
            SortOption.ASCENDING, SortOption.DESCENDING -> {
                if (sortDirection == option) return
                sortDirection = option
                ConfigData.isConfigSortDescending = option == SortOption.DESCENDING
            }
            else -> {
                if (sortBy == option) return
                sortBy = option
                ConfigData.configSort = option.ordinal
            }
        }
        updateList(scrollToTop = true)
    }

    private fun updateGlobalConfig(type: AppErrorConfigType) {
        val applyConfig = {
            AppErrorConfigData.putAppShowingType(type)
            FrameworkTool.refreshFrameworkPrefsData(this)
            onChanged?.invoke(false)
        }
        if (type != AppErrorConfigType.NOTHING || !ConfigData.isShowGlobalNoAlertConfirm) {
            applyConfig()
            return
        }
        showDialog {
            title = getString(R.string.notice)
            msg = getString(R.string.global_no_alert_confirmation)
            neutralButton(getString(R.string.do_not_remind_again)) {
                ConfigData.isShowGlobalNoAlertConfirm = false
                applyConfig()
            }
            cancelButton()
            confirmButton { applyConfig() }
        }
    }

    private fun applyAppFilters(filters: AppConfigFiltersBean) {
        val wasFiltering = isFiltering
        val filtersChanged = appFilters != filters
        appFilters = filters
        if (!wasFiltering && isFiltering) filterEnabledLast = true
        updateFilterSummary(scrollToStart = filtersChanged)
        updateList()
    }

    private fun toggleSelection(item: AppConfigItem, position: Int) {
        if (!selection.isActive || position < 0) return
        selection.toggle(item)
        updateSelectionViews()
        configAdapter.wrapper.notifyItemChanged(position, selection)
    }

    private fun setSelecting(isEnabled: Boolean, initialItem: AppConfigItem? = null) {
        selection.isActive = isEnabled
        if (isEnabled) {
            filterEnabledLast = false
            initialItem?.let(selection::toggle)
            updateExpandedPanel(null)
        }
        updateSelectionViews()
        configAdapter.wrapper.notifyItemRangeChanged(0, configAdapter.itemCount, selection)
    }

    private fun updateSelectionViews() {
        restoreViewCallback.isEnabled = isFiltering || selection.isActive
        binding.globalIcon.isVisible = hasFetchedApps && !selection.isActive
        binding.sortIcon.isVisible = hasFetchedApps && !selection.isActive
        binding.multiSelectIcon.isVisible = listData.isNotEmpty() || selection.isActive
        binding.multiSelectIcon.imageTintList = ColorStateList.valueOf(
            getColorCompat(if (selection.isActive) R.color.colorGroupActive else R.color.colorTextGray)
        )
        binding.batchIcon.apply {
            isEnabled = selection.isActive && selection.count > 0
            imageAlpha = if (isEnabled) 255 else 128
            isVisible = selection.isActive
        }
        binding.titleCountText.text = if (selection.isActive) getString(R.string.selected_count, selection.count)
        else resources.getQuantityString(R.plurals.result_count, listData.size, listData.size)
    }

    private fun updateExpandedPanel(appKey: Pair<String, Int>?) {
        val previousApp = expandedApp
        expandedApp = appKey
        collapsePanelCallback.isEnabled = appKey != null
        val items = configAdapter.differ?.currentList.orEmpty()
        listOfNotNull(previousApp, appKey).distinct().forEach { key ->
            val index = items.indexOfFirst { it.key == key }
            if (index >= 0) configAdapter.wrapper.notifyItemChanged(index, key)
        }
    }

    /**
     * 显示应用配置菜单
     * @param anchor 锚点视图
     * @param isNotSetDefaultValue 是否不设置选中项 - 默认否
     * @param isShowGlobalConfig 是否显示跟随全局配置选项 - 默认是
     * @param verticalOffsetDp 与锚点的垂直间距，单位 dp
     * @param result 回调类型结果
     */
    private fun showAppConfigMenu(
        anchor: View,
        isNotSetDefaultValue: Boolean = false,
        isShowGlobalConfig: Boolean = true,
        verticalOffsetDp: Int = 4,
        result: (AppErrorConfigType) -> Unit
    ) {
        val items = configOptions.filter { isShowGlobalConfig || it.second != AppErrorConfigType.GLOBAL }
        val selectedItem = if (isNotSetDefaultValue) null
        else items.first { AppErrorConfigData.isAppShowingType(it.second) }.second
        AppPopupMenu(this, items, selectedItem = selectedItem, minWidthDp = 0) { type ->
            if (type != selectedItem) result(type)
            true
        }.show(anchor, verticalOffsetDp = verticalOffsetDp)
    }

    /** 获取已安装应用快照，仅手动下拉时在提交后回顶 */
    private fun fetchData(scrollToTop: Boolean = false) {
        val requestId = ++refreshRequestId
        binding.swipeRefreshLayout.isRefreshing = scrollToTop.not()
        FrameworkTool.fetchAppUsers(this) { result ->
            if (isDestroyed || requestId != refreshRequestId) return@fetchAppUsers
            if (result != null) {
                users.clear()
                users.addAll(result)
                if (users.none { it.id == selectedUserId }) selectedUserId = users.firstOrNull()?.id ?: currentUserId
                renderUsers()
            }
            FrameworkTool.fetchAppListData(context = this, AppFiltersBean(type = AppFiltersType.ALL, allUsers = true)) {
                if (isDestroyed || requestId != refreshRequestId) return@fetchAppListData
                binding.swipeRefreshLayout.isRefreshing = false
                if (it != null) {
                    allApps.clear()
                    allApps.addAll(it)
                    if (selection.count > 0) selection.retainKeys(it.filter { app -> app.userId == selectedUserId }
                        .mapTo(HashSet()) { app -> app.packageName to app.userId })
                }
                hasFetchedApps = true
                binding.filterIconContainer.isVisible = true
                updateList(scrollToTop = scrollToTop && it != null)
            }
        }
    }

    private fun renderUsers() {
        binding.userPillsScroll.isVisible = users.size > 1
        binding.userPills.removeAllViews()
        userPills.clear()
        if (users.size <= 1) return
        users.forEach { user ->
            AdapterAppUserBinding.inflate(layoutInflater, binding.userPills, true).root.apply {
                userPills[user.id] = this
                text = FrameworkTool.appUserName(this@ConfigureActivity, user.id)
                isSelected = user.id == selectedUserId
                setOnClickListener {
                    if (selectedUserId == user.id) return@setOnClickListener binding.listView.smoothScrollToFirstPosition()
                    selectedUserId = user.id
                    selection.isActive = false
                    expandedApp = null
                    collapsePanelCallback.isEnabled = false
                    // 明确应用属于原用户，切换时保留包名条件，不把原用户身份带入新列表
                    appFilters.app?.let { appFilters = appFilters.copy(name = it.packageName, app = null) }
                    userPills.forEach { (id, pill) -> pill.isSelected = id == selectedUserId }
                    updateFilterSummary()
                    updateList(scrollToTop = true)
                }
            }
        }
    }

    private fun updateFilterSummary(scrollToStart: Boolean = false) {
        val items = arrayListOf<FilterSummary.Item>()
        val appName = appFilters.app?.packageName ?: appFilters.name
        if (appName.isNotBlank()) items.add(FilterSummary.Item("app", getString(R.string.filter_summary_app, appName)))
        if (appFilters.type != AppFiltersType.ALL) items.add(FilterSummary.Item(
            "category", getString(R.string.filter_summary_category,
                getString(if (appFilters.type == AppFiltersType.USER) R.string.user_apps else R.string.system_apps))
        ))
        configOptions.filter { it.second in appFilters.configTypes }.forEach { (label, type) ->
            items.add(FilterSummary.Item("configType:$type", getString(R.string.filter_summary_type, getString(label))))
        }
        filterSummary.submit(items, scrollToStart)
    }

    private fun appComparator(): Comparator<AppInfoBean> {
        val nameComparator = compareBy<AppInfoBean, String>(Collator.getInstance(Locale.getDefault())) { it.name }
            .thenBy { it.packageName }.thenBy { it.userId }
        val comparator = when (sortBy) {
            SortOption.FIRST_INSTALL -> compareBy { it.firstInstallTime }
            SortOption.LAST_UPDATE -> compareBy { it.lastUpdateTime }
            else -> nameComparator
        }
        val directedComparator = if (sortDirection == SortOption.DESCENDING) comparator.reversed() else comparator
        return if (sortBy == SortOption.NAME) directedComparator else directedComparator.then(nameComparator)
    }

    /** 按过滤和排序条件从快照更新列表 */
    private fun updateList(scrollToTop: Boolean = false) {
        binding.filterActiveBadge.isVisible = isFiltering
        binding.filterIcon.contentDescription = getString(if (isFiltering) R.string.history_filter_active else R.string.filter_by_condition)
        binding.filterIcon.imageTintList = ColorStateList.valueOf(
            getColorCompat(if (isFiltering) R.color.colorGroupActive else R.color.colorTextGray)
        )
        listData.clear()
        listData.addAll(allApps.filter { app ->
            if (app.userId != selectedUserId) return@filter false
            val type = AppErrorConfigType.entries.first { AppErrorConfigData.isAppShowingType(it, app.packageName, app.userId) }
            appFilters.matches(app, type)
        }.sortedWith(appComparator()))
        if (expandedApp != null && listData.none { it.packageName to it.userId == expandedApp }) updateExpandedPanel(null)
        onChanged?.invoke(scrollToTop)
        binding.listNoDataView.isVisible = listData.isEmpty() && !isFiltering
        binding.filterEmptyActions.isVisible = listData.isEmpty() && isFiltering
        updateSelectionViews()
    }
}