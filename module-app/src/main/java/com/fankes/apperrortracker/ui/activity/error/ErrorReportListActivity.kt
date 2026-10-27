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
import com.fankes.apperrortracker.databinding.ActivityErrorReportListBinding
import com.fankes.apperrortracker.databinding.AdapterErrorReportListBinding
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.ui.widget.setContextPopupMenu
import com.fankes.apperrortracker.utils.factory.appIconOf
import com.fankes.apperrortracker.utils.factory.appNameOf
import com.fankes.apperrortracker.utils.factory.openSelfSetting
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.factory.toUtcTime
import com.fankes.apperrortracker.utils.factory.toast
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.fankes.apperrortracker.utils.tool.StackTraceShareHelper
import com.fankes.apperrortracker.utils.tool.ZipFileTool
import com.highcapable.betterandroid.ui.component.adapter.factory.bindAdapter
import com.highcapable.betterandroid.ui.extension.component.OnBackPressedCallback
import java.io.File
import java.io.FileInputStream

class ErrorReportListActivity : BaseActivity<ActivityErrorReportListBinding>() {

    companion object {

        /** 请求保存文件回调标识 */
        private const val WRITE_REQUEST_CODE = 0
    }

    /**
     * 保存条目内容和本次刷新的相对时间，供差分比较。
     * @param errors 异常报告 - 按问题聚合时为该问题最近的一条
     * @param timeText 相对时间
     * @param reports 按问题聚合时该问题的全部报告 - 未聚合时为空
     */
    private data class RecordItem(
        val errors: AppErrorReportBean,
        val timeText: String,
        val reports: List<AppErrorReportBean> = emptyList()
    )

    /** 当前导出文件的路径 */
    private var outPutFilePath = ""

    /** 回调适配器改变 */
    private var onChanged: ((List<RecordItem>) -> Unit)? = null

    /** 是否按问题聚合显示 */
    private var isGroupMode = false

    /** 聚合模式下先退出聚合，再次返回才关闭界面 */
    private val exitGroupModeCallback = OnBackPressedCallback(false) {
        setGroupMode(false)
    }

    /** 全部的 APP 异常信息 */
    private val listData = ArrayList<AppErrorReportBean>()

    override fun onCreate() {
        onBackPressedDispatcher.addCallback(this, exitGroupModeCallback)
        binding.titleBackIcon.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.groupModeIcon.setOnClickListener { setGroupMode(isGroupMode.not()) }
        binding.clearAllIcon.setOnClickListener {
            showDialog {
                title = getString(R.string.notice)
                msg = getString(R.string.are_you_sure_clear_errors)
                confirmButton {
                    FrameworkTool.clearAppErrorReportsData(context) {
                        refreshData()
                        toast(getString(R.string.all_errors_clear_success))
                    }
                }
                cancelButton()
            }
        }
        binding.exportAllIcon.setOnClickListener {
            showDialog {
                title = getString(R.string.notice)
                msg = getString(R.string.are_you_sure_export_all_errors)
                confirmButton { exportAll() }
                cancelButton()
            }
        }
        // 设置列表元素和 Adapter
        binding.listView.apply {
            bindAdapter<RecordItem> {
                onBindDiffer(
                    areItemsTheSame = { oldItem, newItem -> oldItem.errors.jsonFileName == newItem.errors.jsonFileName },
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
                onItemViewClick { _, item, _ -> ErrorReportDetailActivity.start(context, item.errors) }
                setContextPopupMenu(binding.listView, R.menu.menu_list_detail_action) { itemId, item ->
                    val bean = item.errors
                    when (itemId) {
                        R.id.aerrors_view_detail -> ErrorReportDetailActivity.start(context = this@ErrorReportListActivity, bean)
                        R.id.aerrors_app_info -> openSelfSetting(bean.packageName)
                        R.id.aerrors_remove_record ->
                            showDialog {
                                title = getString(R.string.notice)
                                msg = if (item.reports.isNotEmpty())
                                    getString(R.string.are_you_sure_remove_issue, item.reports.size)
                                else getString(R.string.are_you_sure_remove_record)
                                confirmButton { removeReports(item.reports.ifEmpty { listOf(bean) }) }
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
            binding.groupModeIcon.isVisible = it.isNotEmpty()
            binding.clearAllIcon.isVisible = it.isNotEmpty()
            binding.exportAllIcon.isVisible = it.isNotEmpty()
            binding.listView.isVisible = it.isNotEmpty()
            binding.listNoDataView.isVisible = it.isEmpty()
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
        exitGroupModeCallback.isEnabled = isEnabled
        binding.groupModeIcon.imageTintList = ColorStateList.valueOf(getColor(if (isEnabled) R.color.colorGroupActive else R.color.colorTextGray))
        updateList()
    }

    /** 按当前显示模式更新列表和标题数量 */
    private fun updateList() {
        val items = if (isGroupMode)
            listData.groupBy { it.fingerprint }.values.map { reports ->
                val sorted = reports.sortedByDescending { it.timestamp }
                RecordItem(sorted.first().copy(), sorted.first().crossTime(this), sorted)
            }.sortedByDescending { it.errors.timestamp }
        else listData.map { RecordItem(it.copy(), it.crossTime(this)) }
        binding.titleCountText.text = if (isGroupMode)
            resources.getQuantityString(R.plurals.issue_count, items.size, items.size)
        else resources.getQuantityString(R.plurals.record_count, listData.size, listData.size)
        onChanged?.invoke(items)
    }

    /**
     * 依次移除指定的异常报告，全部移除后刷新列表
     * @param reports 要移除的异常报告
     */
    private fun removeReports(reports: List<AppErrorReportBean>) {
        if (reports.isEmpty()) return refreshData()
        FrameworkTool.removeAppErrorReportData(context = this, reports.first()) { removeReports(reports.drop(1)) }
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

    /** 打包导出全部 */
    private fun exportAll() {
        clearAllExportTemp()
        StackTraceShareHelper.showChoose(context = this, getString(R.string.export_all)) { sDeviceBrand, sDeviceModel, sDisplay, sPackageName ->
            ("${cacheDir.absolutePath}/temp").also { path ->
                File(path).mkdirs()
                listData.takeIf { it.isNotEmpty() }?.forEachIndexed { index, bean ->
                    val packageName = if (sPackageName) bean.packageName else "anonymous_$index"
                    File("$path/${packageName}_${bean.utcTime}.log")
                        .writeText(bean.stackOutputFileContent(sDeviceBrand, sDeviceModel, sDisplay, sPackageName))
                }
                outPutFilePath = "${cacheDir.absolutePath}/temp_${System.currentTimeMillis()}.zip"
                ZipFileTool.zipMultiFile(path, outPutFilePath)
                runCatching {
                    startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/application"
                        putExtra(Intent.EXTRA_TITLE, "app_error_reports_${System.currentTimeMillis().toUtcTime()}.zip")
                    }, WRITE_REQUEST_CODE)
                }.onFailure { toast(msg = "Start Android SAF failed") }
            }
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
                toast(getString(R.string.export_all_errors_success))
            } ?: toast(getString(R.string.export_all_errors_fail))
        }.onFailure { toast(getString(R.string.export_all_errors_fail)) }
    }

    override fun onResume() {
        super.onResume()
        // 执行更新
        refreshData()
    }
}