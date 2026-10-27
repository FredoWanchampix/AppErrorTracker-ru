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
@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION", "SetTextI18n")

package com.fankes.apperrortracker.ui.activity.error

import android.content.Intent
import android.content.res.ColorStateList
import androidx.core.view.isVisible
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppErrorReportBean
import com.fankes.apperrortracker.bean.AppFiltersBean
import com.fankes.apperrortracker.bean.enum.AppFiltersType
import com.fankes.apperrortracker.databinding.ActivityErrorReportListBinding
import com.fankes.apperrortracker.databinding.AdapterErrorReportListBinding
import com.fankes.apperrortracker.databinding.DiaAppsFilterBinding
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.ui.widget.setContextPopupMenu
import com.fankes.apperrortracker.utils.factory.appIconOf
import com.fankes.apperrortracker.utils.factory.appNameOf
import com.fankes.apperrortracker.utils.factory.isSystemAppOf
import com.fankes.apperrortracker.utils.factory.openSelfSetting
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.factory.toFileTime
import com.fankes.apperrortracker.utils.factory.toast
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.fankes.apperrortracker.utils.tool.StackTraceShareHelper
import com.fankes.apperrortracker.utils.tool.ZipFileTool
import com.highcapable.betterandroid.ui.component.adapter.factory.bindAdapter
import com.highcapable.betterandroid.ui.extension.component.OnBackPressedCallback
import com.highcapable.betterandroid.ui.extension.view.textToString
import java.io.File
import java.io.FileInputStream

class ErrorReportListActivity : BaseActivity<ActivityErrorReportListBinding>() {

    companion object {

        /** 请求保存文件回调标识 */
        private const val WRITE_REQUEST_CODE = 0

        /** 导出时每批获取的异常报告数量 */
        private const val EXPORT_BATCH_SIZE = 10
    }

    /**
     * 保存条目内容和本次刷新的相对时间，供差分比较。
     * @param errors 异常报告 - 按问题聚合时为该问题最近的一条
     * @param timeText 相对时间
     * @param reports 按问题聚合时该问题的全部报告 - 未聚合时为空
     */
    private data class RecordItem(
        val errors: AppErrorReportBean.SummaryBean,
        val timeText: String,
        val reports: List<AppErrorReportBean.SummaryBean> = emptyList()
    )

    /** 当前导出文件的路径 */
    private var outPutFilePath = ""

    /** 回调适配器改变 */
    private var onChanged: ((List<RecordItem>) -> Unit)? = null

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

    /** 全部的 APP 异常信息 */
    private val listData = ArrayList<AppErrorReportBean.SummaryBean>()

    override fun onCreate() {
        onBackPressedDispatcher.addCallback(this, restoreViewCallback)
        binding.titleBackIcon.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.groupModeIcon.setOnClickListener { setGroupMode(isGroupMode.not()) }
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
                        appFilters = AppFiltersBean(type = AppFiltersType.ALL)
                        updateList()
                    }
            }
        }
        binding.clearAllIcon.setOnClickListener {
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
                    if (isFiltering) FrameworkTool.removeAppErrorReportsData(context, reports.map { it.fileName }) { onCleared() }
                    else FrameworkTool.clearAppErrorReportsData(context) { onCleared() }
                }
                cancelButton()
            }
        }
        binding.exportAllIcon.setOnClickListener {
            val reports = filteredData()
            showDialog {
                title = resources.getQuantityString(R.plurals.export_records, reports.size, reports.size)
                msg = getString(R.string.are_you_sure_export_error_reports)
                confirmButton { exportReports(reports) }
                cancelButton()
            }
        }
        // 设置列表元素和 Adapter
        binding.listView.apply {
            bindAdapter<RecordItem> {
                onBindDiffer(
                    areItemsTheSame = { oldItem, newItem -> oldItem.errors.fileName == newItem.errors.fileName },
                    areContentsTheSame = { oldItem, newItem -> oldItem == newItem }
                )
                onBindItemView<AdapterErrorReportListBinding> { binding, item, _ ->
                    val bean = item.errors
                    binding.appIcon.setImageDrawable(appIconOf(bean.packageName))
                    binding.appNameText.text = appNameOf(bean.packageName).ifBlank { bean.packageName }
                    binding.appUserIdText.isVisible = bean.userId > 0
                    binding.appUserIdText.text = getString(R.string.user_id, bean.userId.toString())
                    binding.errorsTimeText.text = item.timeText
                    binding.errorTypeIcon.setImageResource(if (bean.isNativeCrash) R.drawable.ic_cpp else R.drawable.ic_java)
                    binding.errorTypeText.text = if (bean.isNativeCrash) "Native crash" else bean.exceptionClassName.simpleThwName()
                    binding.errorCountText.isVisible = item.reports.isNotEmpty()
                    binding.errorCountText.text = getString(R.string.issue_occurrences, item.reports.size)
                    binding.errorMsgText.text = if (item.reports.isNotEmpty()) item.issueSummary() else bean.exceptionMessage
                }
                onItemViewClick { _, item, _ -> ErrorReportDetailActivity.start(context, item.errors.fileName) }
                setContextPopupMenu(binding.listView, R.menu.menu_list_detail_action) { itemId, item ->
                    val bean = item.errors
                    when (itemId) {
                        R.id.aerrors_view_detail -> ErrorReportDetailActivity.start(context = this@ErrorReportListActivity, bean.fileName)
                        R.id.aerrors_app_info -> openSelfSetting(bean.packageName)
                        R.id.aerrors_remove_record ->
                            showDialog {
                                title = getString(R.string.notice)
                                msg = if (item.reports.isNotEmpty())
                                    getString(R.string.are_you_sure_remove_issue, item.reports.size)
                                else getString(R.string.are_you_sure_remove_record)
                                confirmButton { FrameworkTool.removeAppErrorReportsData(context, item.reports.ifEmpty { listOf(bean) }.map { it.fileName }) { refreshData() } }
                                cancelButton()
                            }
                    }
                }
            }.apply {
                onChanged = { submitList(it) }
            }
        }
    }

    /** 更新列表数据 */
    private fun refreshData() {
        FrameworkTool.fetchAppErrorReportsData(context = this) {
            binding.listProgressView.isVisible = false
            binding.filterIcon.isVisible = it.isNotEmpty()
            listData.clear()
            it.takeIf { e -> e.isNotEmpty() }?.forEach { e -> listData.add(e) }
            updateList()
        }
    }

    /**
     * 切换是否按问题聚合显示
     * @param isEnabled 是否启用
     */
    private fun setGroupMode(isEnabled: Boolean) {
        isGroupMode = isEnabled
        binding.groupModeIcon.imageTintList = ColorStateList.valueOf(getColor(if (isEnabled) R.color.colorGroupActive else R.color.colorTextGray))
        updateList()
    }

    /**
     * 获取符合过滤条件的异常报告
     * @return [List]<[AppErrorReportBean.SummaryBean]>
     */
    private fun filteredData(): List<AppErrorReportBean.SummaryBean> {
        if (isFiltering.not()) return listData
        val packages = listData.map { it.packageName }.distinct().filter { packageName ->
            val isNameMatched = appFilters.name.isBlank() || packageName.contains(appFilters.name, ignoreCase = true) ||
                appNameOf(packageName).contains(appFilters.name, ignoreCase = true)
            isNameMatched && when (appFilters.type) {
                AppFiltersType.USER -> isSystemAppOf(packageName).not()
                AppFiltersType.SYSTEM -> isSystemAppOf(packageName)
                AppFiltersType.ALL -> true
            }
        }.toSet()
        return listData.filter { it.packageName in packages }
    }

    /** 按当前显示模式和过滤条件更新列表和标题数量 */
    private fun updateList() {
        val data = filteredData()
        val items = if (isGroupMode)
            data.groupBy { it.fingerprint }.values.map { reports ->
                val sorted = reports.sortedByDescending { it.timestamp }
                RecordItem(sorted.first().copy(), sorted.first().crossTime(this), sorted)
            }.sortedByDescending { it.errors.timestamp }
        else data.map { RecordItem(it.copy(), it.crossTime(this)) }
        binding.titleCountText.text = when {
            isGroupMode -> resources.getQuantityString(R.plurals.issue_count, items.size, items.size)
            isFiltering -> resources.getQuantityString(R.plurals.result_count, items.size, items.size)
            else -> resources.getQuantityString(R.plurals.record_count, listData.size, listData.size)
        }
        restoreViewCallback.isEnabled = isGroupMode || isFiltering
        binding.filterIcon.imageTintList = ColorStateList.valueOf(getColor(if (isFiltering) R.color.colorGroupActive else R.color.colorTextGray))
        binding.groupModeIcon.isVisible = items.isNotEmpty()
        binding.clearAllIcon.isVisible = items.isNotEmpty()
        binding.exportAllIcon.isVisible = items.isNotEmpty()
        binding.listNoDataView.isVisible = items.isEmpty()
        binding.listNoDataView.text = getString(if (isFiltering) R.string.no_list_result else R.string.no_list_data)
        onChanged?.invoke(items)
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
                }) {
                    cancel()
                    outPutFilePath = "${cacheDir.absolutePath}/temp_${System.currentTimeMillis()}.zip"
                    ZipFileTool.zipMultiFile(path, outPutFilePath)
                    runCatching {
                        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "application/zip"
                            putExtra(Intent.EXTRA_TITLE, "app_error_reports_${System.currentTimeMillis().toFileTime()}.zip")
                        }, WRITE_REQUEST_CODE)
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
     * @param onFinish 全部获取完成的回调
     */
    private fun fetchReportsInBatches(
        fileNames: List<String>,
        isCancelled: () -> Boolean,
        onBatch: (List<AppErrorReportBean>) -> Unit,
        onFinish: () -> Unit
    ) {
        if (isCancelled()) return
        if (fileNames.isEmpty()) return onFinish()
        FrameworkTool.fetchAppErrorReportsDetail(context = this, fileNames.take(EXPORT_BATCH_SIZE)) {
            onBatch(it)
            fetchReportsInBatches(fileNames.drop(EXPORT_BATCH_SIZE), isCancelled, onBatch, onFinish)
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

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == WRITE_REQUEST_CODE && resultCode == RESULT_OK) runCatching {
            data?.data?.let {
                contentResolver?.openOutputStream(it)?.apply { write(FileInputStream(outPutFilePath).readBytes()) }?.close()
                clearAllExportTemp()
                toast(getString(R.string.export_error_reports_success))
            } ?: toast(getString(R.string.export_error_reports_fail))
        }.onFailure { toast(getString(R.string.export_error_reports_fail)) }
    }

    override fun onResume() {
        super.onResume()
        // 执行更新
        refreshData()
    }
}