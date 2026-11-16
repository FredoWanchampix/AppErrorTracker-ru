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

import android.content.res.ColorStateList
import android.graphics.Rect
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.view.View
import androidx.core.view.children
import androidx.core.view.isVisible
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppFiltersBean
import com.fankes.apperrortracker.bean.AppInfoBean
import com.fankes.apperrortracker.bean.enum.AppFiltersType
import com.fankes.apperrortracker.data.AppErrorConfigData
import com.fankes.apperrortracker.data.enum.AppErrorConfigType
import com.fankes.apperrortracker.databinding.ActivityConfigBinding
import com.fankes.apperrortracker.databinding.AdapterAppConfigContentBinding
import com.fankes.apperrortracker.databinding.AdapterAppInfoBinding
import com.fankes.apperrortracker.databinding.DiaAppsFilterBinding
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.ui.window.AppPopupMenu
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.tool.AppIconLoader
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.highcapable.betterandroid.ui.component.adapter.factory.bindAdapter
import com.highcapable.betterandroid.ui.component.adapter.recycler.factory.scrollToFirstPosition
import com.highcapable.betterandroid.ui.extension.component.OnBackPressedCallback
import com.highcapable.betterandroid.ui.extension.component.base.getColorCompat
import com.highcapable.betterandroid.ui.extension.view.animate
import com.highcapable.betterandroid.ui.extension.view.textToString

class ConfigureActivity : BaseActivity<ActivityConfigBinding>() {

    /** 保存应用及其显示配置，避免差分时读取已经变化的偏好值 */
    private data class AppConfigItem(val app: AppInfoBean, var type: AppErrorConfigType)

    private val configOptions = listOf(
        R.string.follow_global_config to AppErrorConfigType.GLOBAL,
        R.string.show_errors_dialog to AppErrorConfigType.DIALOG,
        R.string.show_errors_notify to AppErrorConfigType.NOTIFY,
        R.string.show_errors_toast to AppErrorConfigType.TOAST,
        R.string.show_nothing to AppErrorConfigType.NOTHING
    )

    /** 过滤条件 */
    private var appFilters = AppFiltersBean(type = AppFiltersType.ALL)

    /** 当前是否设置了过滤条件 */
    private val isFiltering get() = appFilters.name.isNotBlank() || appFilters.type != AppFiltersType.ALL

    /** 过滤状态下先恢复过滤条件，再次返回才关闭界面 */
    private val restoreFilterCallback = OnBackPressedCallback(false) {
        appFilters = AppFiltersBean(type = AppFiltersType.ALL)
        updateList()
    }

    /** 返回时收起屏幕内的展开条目，条目不可见时直接继续返回 */
    private val collapsePanelCallback = OnBackPressedCallback(false) {
        val isExpandedItemVisible = binding.listView.children.any {
            AdapterAppInfoBinding.bind(it).configContent.isVisible && it.getLocalVisibleRect(Rect())
        }
        updateExpandedPanel(null)
        if (isExpandedItemVisible.not()) onBackPressedDispatcher.onBackPressed()
    }

    /** 回调适配器改变 */
    private var onChanged: ((scrollToTop: Boolean) -> Unit)? = null

    /** 已安装的 APP 信息快照 - 进入页面时获取一次，之后的过滤都在快照上进行 */
    private val allApps = ArrayList<AppInfoBean>()

    /** 当前显示的 APP 信息 */
    private val listData = ArrayList<AppInfoBean>()

    /** 当前展开配置面板的应用，按包名和用户记录 */
    private var expandedApp: Pair<String, Int>? = null

    /** APP 图标加载器 - 图标只在列表项显示时才加载 */
    private val iconLoader = AppIconLoader(this)

    override fun onCreate() {
        onBackPressedDispatcher.addCallback(this, restoreFilterCallback)
        onBackPressedDispatcher.addCallback(this, collapsePanelCallback)
        binding.titleBackIcon.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.globalIcon.setOnClickListener { anchor ->
            showAppConfigMenu(anchor, isShowGlobalConfig = false, verticalOffsetDp = 16) { type ->
                AppErrorConfigData.putAppShowingType(type)
                FrameworkTool.refreshFrameworkPrefsData(this@ConfigureActivity)
                onChanged?.invoke(false)
            }
        }
        binding.batchIcon.setOnClickListener { anchor ->
            showAppConfigMenu(anchor, isNotSetDefaultValue = true, verticalOffsetDp = 16) { type ->
                showDialog {
                    title = getString(R.string.notice)
                    msg = resources.getQuantityString(R.plurals.are_you_sure_apply_site_apps, listData.size, listData.size)
                    confirmButton {
                        AppErrorConfigData.putAppsShowingType(type, listData.map { it.packageName })
                        FrameworkTool.refreshFrameworkPrefsData(this@ConfigureActivity)
                        onChanged?.invoke(false)
                    }
                    cancelButton()
                }
            }
        }
        binding.filterIcon.setOnClickListener {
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
        binding.listView.apply {
            bindAdapter<AppConfigItem> {
                onBindDiffer(
                    areItemsTheSame = { oldItem, newItem -> oldItem.app.packageName == newItem.app.packageName },
                    areContentsTheSame = { oldItem, newItem -> oldItem == newItem }
                )
                onBindItemView<AdapterAppInfoBinding> { binding, item, _ ->
                    val bean = item.app
                    iconLoader.load(binding.appIcon, bean.packageName, bean.userId)
                    binding.appNameText.text = bean.name
                    val appKey = bean.packageName to bean.userId
                    binding.configContent.isVisible = appKey == expandedApp
                    binding.configArrow.animate().cancel()
                    binding.configArrow.rotation = if (appKey == expandedApp) 90f else 0f
                    fun bindOptions() {
                        val content = binding.configContent.tag as? AdapterAppConfigContentBinding
                            ?: AdapterAppConfigContentBinding.inflate(layoutInflater, binding.configContent, true).also {
                                binding.configContent.tag = it
                            }
                        val options = listOf(content.configGlobal, content.configDialog, content.configNotify, content.configToast, content.configNothing)
                            .zip(configOptions)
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
                                AppErrorConfigData.putAppShowingType(type, bean.packageName)
                                FrameworkTool.refreshFrameworkPrefsData(this@ConfigureActivity)
                                item.type = type
                                updateSelection()
                            }
                        }
                    }
                    binding.configTypeText.text = getString(configOptions.first { it.second == item.type }.first)
                    if (appKey == expandedApp) bindOptions()
                    binding.appHeader.setOnClickListener {
                        val isExpanded = appKey != expandedApp
                        if (isExpanded) bindOptions()
                        updateExpandedPanel(if (isExpanded) appKey else null, if (isExpanded) binding.root else null)
                    }
                }
            }.apply {
                onChanged = { scrollToTop ->
                    val items = listData.map { bean ->
                        val type = AppErrorConfigType.entries.first { AppErrorConfigData.isAppShowingType(it, bean.packageName) }
                        AppConfigItem(bean, type)
                    }
                    submitList(items) {
                        if (scrollToTop && isDestroyed.not()) binding.listView.scrollToFirstPosition()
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

    private fun updateExpandedPanel(appKey: Pair<String, Int>?, expandedView: View? = null) {
        expandedApp = appKey
        collapsePanelCallback.isEnabled = appKey != null
        val listView = binding.listView
        val visibleItems = listView.children.map { AdapterAppInfoBinding.bind(it) }.toList()
        TransitionManager.beginDelayedTransition(listView, TransitionSet().apply {
            ordering = TransitionSet.ORDERING_TOGETHER
            addTransition(Fade())
            addTransition(ChangeBounds().apply {
                visibleItems.forEach {
                    excludeTarget(it.configContent, true)
                    excludeChildren(it.configContent, true)
                }
            })
        })
        visibleItems.forEach {
            val shouldExpand = it.root === expandedView
            it.configContent.isVisible = shouldExpand
            it.configArrow.animate { rotation(if (shouldExpand) 90f else 0f) }
        }
    }

    /**
     * 显示应用配置菜单
     * @param anchor 锚点视图
     * @param packageName APP 包名 - 默认空 (空时使用全局配置的默认值)
     * @param isNotSetDefaultValue 是否不设置选中项 - 默认否
     * @param isShowGlobalConfig 是否显示跟随全局配置选项 - 默认是
     * @param verticalOffsetDp 与锚点的垂直间距，单位 dp
     * @param result 回调类型结果
     */
    private fun showAppConfigMenu(
        anchor: View,
        packageName: String = "",
        isNotSetDefaultValue: Boolean = false,
        isShowGlobalConfig: Boolean = true,
        verticalOffsetDp: Int = 4,
        result: (AppErrorConfigType) -> Unit
    ) {
        val items = configOptions.filter { isShowGlobalConfig || it.second != AppErrorConfigType.GLOBAL }
        val selectedItem = if (isNotSetDefaultValue) null
        else items.first { AppErrorConfigData.isAppShowingType(it.second, packageName) }.second
        AppPopupMenu(this, items, selectedItem, minWidthDp = 144, onItemSelected = result).show(anchor, verticalOffsetDp = verticalOffsetDp)
    }

    /** 获取已安装应用快照 */
    private fun fetchData() {
        binding.listProgressView.isVisible = true
        binding.titleCountText.text = getString(R.string.loading)
        FrameworkTool.fetchAppListData(context = this, AppFiltersBean(type = AppFiltersType.ALL)) {
            if (isDestroyed) return@fetchAppListData
            binding.listProgressView.isVisible = false
            if (it != null) {
                allApps.clear()
                allApps.addAll(it)
            }
            binding.globalIcon.isVisible = true
            binding.filterIcon.isVisible = true
            updateList()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        iconLoader.release()
    }

    /** 按过滤条件从快照更新列表 */
    private fun updateList() {
        restoreFilterCallback.isEnabled = isFiltering
        binding.filterIcon.imageTintList = ColorStateList.valueOf(getColorCompat(if (isFiltering) R.color.colorGroupActive else R.color.colorTextGray))
        listData.clear()
        listData.addAll(allApps.filter { app ->
            val isNameMatched = appFilters.name.isBlank() || app.packageName.contains(appFilters.name, ignoreCase = true) ||
                app.name.contains(appFilters.name, ignoreCase = true)
            isNameMatched && when (appFilters.type) {
                AppFiltersType.USER -> app.isSystemApp.not()
                AppFiltersType.SYSTEM -> app.isSystemApp
                AppFiltersType.ALL -> true
            }
        })
        onChanged?.invoke(true)
        binding.batchIcon.isVisible = listData.isNotEmpty()
        binding.listNoDataView.isVisible = listData.isEmpty()
        binding.titleCountText.text = resources.getQuantityString(R.plurals.result_count, listData.size, listData.size)
    }
}