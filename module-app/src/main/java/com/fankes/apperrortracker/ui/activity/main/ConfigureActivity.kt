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
import androidx.core.view.isVisible
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppFiltersBean
import com.fankes.apperrortracker.bean.AppInfoBean
import com.fankes.apperrortracker.bean.enum.AppFiltersType
import com.fankes.apperrortracker.data.AppErrorConfigData
import com.fankes.apperrortracker.data.enum.AppErrorConfigType
import com.fankes.apperrortracker.databinding.ActivityConfigBinding
import com.fankes.apperrortracker.databinding.AdapterAppInfoBinding
import com.fankes.apperrortracker.databinding.DiaAppConfigBinding
import com.fankes.apperrortracker.databinding.DiaAppsFilterBinding
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.utils.factory.appIconOf
import com.fankes.apperrortracker.utils.factory.isSystemAppOf
import com.fankes.apperrortracker.utils.factory.newThread
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.highcapable.betterandroid.ui.component.adapter.factory.bindAdapter
import com.highcapable.betterandroid.ui.component.adapter.recycler.factory.scrollToFirstPosition
import com.highcapable.betterandroid.ui.extension.component.OnBackPressedCallback
import com.highcapable.betterandroid.ui.extension.view.textToString

class ConfigureActivity : BaseActivity<ActivityConfigBinding>() {

    /** 保存应用及其显示配置，避免差分时读取已经变化的偏好值。 */
    private data class AppConfigItem(val app: AppInfoBean, val type: AppErrorConfigType)

    /** 过滤条件 */
    private var appFilters = AppFiltersBean()

    /** 当前是否设置了过滤条件 */
    private val isFiltering get() = appFilters.name.isNotBlank() || appFilters.type != AppFiltersType.USER

    /** 过滤状态下先恢复过滤条件，再次返回才关闭界面 */
    private val restoreFilterCallback = OnBackPressedCallback(false) {
        appFilters = AppFiltersBean()
        updateList()
    }

    /** 回调适配器改变 */
    private var onChanged: ((scrollToTop: Boolean) -> Unit)? = null

    /** 已安装的 APP 信息快照 - 进入页面时获取一次，之后的过滤都在快照上进行 */
    private val allApps = ArrayList<AppInfoBean>()

    /** 当前显示的 APP 信息 */
    private val listData = ArrayList<AppInfoBean>()

    override fun onCreate() {
        onBackPressedDispatcher.addCallback(this, restoreFilterCallback)
        binding.titleBackIcon.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.globalIcon.setOnClickListener {
            showAppConfigDialog(getString(R.string.global_config), isShowGlobalConfig = false) { type ->
                AppErrorConfigData.putAppShowingType(type)
                FrameworkTool.refreshFrameworkPrefsData(this@ConfigureActivity)
                onChanged?.invoke(false)
            }
        }
        binding.batchIcon.setOnClickListener {
            showAppConfigDialog(resources.getQuantityString(R.plurals.batch_operations_number, listData.size, listData.size), isNotSetDefaultValue = true) { type ->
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
                binding.filtersRadioUser.isChecked = appFilters.type == AppFiltersType.USER
                binding.filtersRadioSystem.isChecked = appFilters.type == AppFiltersType.SYSTEM
                binding.filtersRadioAll.isChecked = appFilters.type == AppFiltersType.ALL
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
                        binding.filtersRadioUser.isChecked -> AppFiltersType.USER
                        binding.filtersRadioSystem.isChecked -> AppFiltersType.SYSTEM
                        binding.filtersRadioAll.isChecked -> AppFiltersType.ALL
                        else -> error("Invalid app filters type")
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
                        appFilters = AppFiltersBean()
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
                    binding.appIcon.setImageDrawable(bean.icon)
                    binding.appNameText.text = bean.name
                    binding.configTypeText.text = when (item.type) {
                        AppErrorConfigType.GLOBAL -> getString(R.string.follow_global_config)
                        AppErrorConfigType.DIALOG -> getString(R.string.show_errors_dialog)
                        AppErrorConfigType.NOTIFY -> getString(R.string.show_errors_notify)
                        AppErrorConfigType.TOAST -> getString(R.string.show_errors_toast)
                        AppErrorConfigType.NOTHING -> getString(R.string.show_nothing)
                    }
                }
                onItemViewClick { _, item, _ ->
                    val bean = item.app
                    showAppConfigDialog(bean.name, bean.packageName) { type ->
                        AppErrorConfigData.putAppShowingType(type, bean.packageName)
                        FrameworkTool.refreshFrameworkPrefsData(this@ConfigureActivity)
                        onChanged?.invoke(false)
                    }
                }
            }.apply {
                onChanged = { scrollToTop ->
                    val items = listData.map { bean ->
                        val type = AppErrorConfigType.entries.first { AppErrorConfigData.isAppShowingType(it, bean.packageName) }
                        AppConfigItem(bean.copy(), type)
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
                noCancelable()
            }
        // 获取已安装应用快照
        fetchData()
    }

    /**
     * 显示应用配置对话框
     * @param title 对话框标题
     * @param packageName APP 包名 - 默认空 (空时使用全局配置的默认值)
     * @param isNotSetDefaultValue 是否不设置选项的默认值 - 默认否
     * @param isShowGlobalConfig 是否显示跟随全局配置选项 - 默认是
     * @param result 回调类型结果
     */
    private fun showAppConfigDialog(
        title: String,
        packageName: String = "",
        isNotSetDefaultValue: Boolean = false,
        isShowGlobalConfig: Boolean = true,
        result: (AppErrorConfigType) -> Unit
    ) {
        showDialog<DiaAppConfigBinding> {
            this.title = title
            binding.configRadio0.isVisible = isShowGlobalConfig
            if (isNotSetDefaultValue.not()) {
                if (isShowGlobalConfig) binding.configRadio0.isChecked =
                    AppErrorConfigData.isAppShowingType(AppErrorConfigType.GLOBAL, packageName)
                binding.configRadio1.isChecked = AppErrorConfigData.isAppShowingType(AppErrorConfigType.DIALOG, packageName)
                binding.configRadio2.isChecked = AppErrorConfigData.isAppShowingType(AppErrorConfigType.NOTIFY, packageName)
                binding.configRadio3.isChecked = AppErrorConfigData.isAppShowingType(AppErrorConfigType.TOAST, packageName)
                binding.configRadio4.isChecked = AppErrorConfigData.isAppShowingType(AppErrorConfigType.NOTHING, packageName)
            }
            confirmButton {
                result(
                    when {
                        binding.configRadio0.isChecked -> AppErrorConfigType.GLOBAL
                        binding.configRadio1.isChecked -> AppErrorConfigType.DIALOG
                        binding.configRadio2.isChecked -> AppErrorConfigType.NOTIFY
                        binding.configRadio3.isChecked -> AppErrorConfigType.TOAST
                        binding.configRadio4.isChecked -> AppErrorConfigType.NOTHING
                        else -> error("Invalid config type")
                    }
                )
            }
            cancelButton()
        }
    }

    /** 获取已安装应用快照 */
    private fun fetchData() {
        binding.listProgressView.isVisible = true
        binding.titleCountText.text = getString(R.string.loading)
        FrameworkTool.fetchAppListData(context = this, AppFiltersBean(type = AppFiltersType.ALL)) {
            /** 设置一个临时变量用于更新快照数据 */
            val tempsData = ArrayList<AppInfoBean>()
            newThread {
                runCatching {
                    it.takeIf { e -> e.isNotEmpty() }?.forEach { e ->
                        tempsData.add(e)
                        e.icon = appIconOf(e.packageName)
                    }
                }
                if (isDestroyed.not()) runOnUiThread {
                    allApps.clear()
                    allApps.addAll(tempsData)
                    binding.listProgressView.isVisible = false
                    binding.globalIcon.isVisible = true
                    binding.filterIcon.isVisible = true
                    updateList()
                } else tempsData.clear()
            }
        }
    }

    /** 按过滤条件从快照更新列表 */
    private fun updateList() {
        restoreFilterCallback.isEnabled = isFiltering
        binding.filterIcon.imageTintList = ColorStateList.valueOf(getColor(if (isFiltering) R.color.colorGroupActive else R.color.colorTextGray))
        listData.clear()
        listData.addAll(allApps.filter { app ->
            val isNameMatched = appFilters.name.isBlank() || app.packageName.contains(appFilters.name, ignoreCase = true) ||
                app.name.contains(appFilters.name, ignoreCase = true)
            isNameMatched && when (appFilters.type) {
                AppFiltersType.USER -> isSystemAppOf(app.packageName).not()
                AppFiltersType.SYSTEM -> isSystemAppOf(app.packageName)
                AppFiltersType.ALL -> true
            }
        })
        onChanged?.invoke(true)
        binding.batchIcon.isVisible = listData.isNotEmpty()
        binding.listNoDataView.isVisible = listData.isEmpty()
        binding.titleCountText.text = resources.getQuantityString(R.plurals.result_count, listData.size, listData.size)
    }
}