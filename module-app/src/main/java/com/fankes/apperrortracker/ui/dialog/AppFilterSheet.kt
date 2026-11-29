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
 * This file is created by fankes on 2026/11/23.
 */
package com.fankes.apperrortracker.ui.dialog

import android.content.Context
import androidx.core.widget.doAfterTextChanged
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppConfigFiltersBean
import com.fankes.apperrortracker.bean.ReportHistoryBean
import com.fankes.apperrortracker.bean.ReportStorageResult
import com.fankes.apperrortracker.bean.enum.AppFiltersType
import com.fankes.apperrortracker.data.enum.AppErrorConfigType
import com.fankes.apperrortracker.databinding.SheetAppsFilterBinding
import com.fankes.apperrortracker.ui.widget.AppCandidateInput
import com.fankes.apperrortracker.utils.factory.showBottomSheet
import com.fankes.apperrortracker.utils.factory.storageStatusMessageRes
import com.fankes.apperrortracker.utils.factory.toast
import com.highcapable.betterandroid.ui.extension.view.textToString
import com.highcapable.betterandroid.ui.extension.view.updateText

/**
 * 带应用候选和完整包名标签的过滤面板，仅在确认时提交草稿
 * @param context 当前实例
 * @param initialFilters 当前过滤条件
 * @param maxCandidates 候选数量上限，默认为 5
 * @param showCandidatesOnEmptyClick 是否在点击空输入框时展开候选，默认为 false
 * @param loadCandidates 按名称或包名读取候选及完整包名匹配的应用
 * @param onConfirm 提交应用过滤条件
 * @param onFailure 候选读取失败时的反馈
 */
class AppFilterSheet(
    private val context: Context,
    private val initialFilters: AppConfigFiltersBean,
    private val maxCandidates: Int = 5,
    private val showCandidatesOnEmptyClick: Boolean = false,
    private val loadCandidates: (
        ReportHistoryBean.AppCandidatesRequest,
        (ReportStorageResult<ReportHistoryBean.AppCandidatesPage>) -> Unit
    ) -> Unit,
    private val onConfirm: (AppConfigFiltersBean) -> Unit,
    private val onFailure: (ReportStorageResult.Status) -> Unit = { context.toast(msg = context.getString(it.storageStatusMessageRes())) }
) {

    /** 显示过滤条件及按输入更新的应用候选 */
    fun show() = context.showBottomSheet<SheetAppsFilterBinding> {
        title = context.getString(R.string.filter_by_condition)
        binding.categoryUser.isChecked = initialFilters.type == AppFiltersType.USER
        binding.categorySystem.isChecked = initialFilters.type == AppFiltersType.SYSTEM
        var selectedApp = initialFilters.app?.copy()
        val configOptions = listOf(
            binding.configGlobal to AppErrorConfigType.GLOBAL,
            binding.configDialog to AppErrorConfigType.DIALOG,
            binding.configNotify to AppErrorConfigType.NOTIFY,
            binding.configToast to AppErrorConfigType.TOAST,
            binding.configNothing to AppErrorConfigType.NOTHING
        )
        configOptions.forEach { (chip, type) -> chip.isChecked = type in initialFilters.configTypes }
        binding.appSearchEdit.updateText(selectedApp?.packageName ?: initialFilters.name)
        val selectedConfigTypes = { configOptions.filter { it.first.isChecked }.map { it.second }.toSet() }
        val selectedAppType = {
            when {
                binding.categoryUser.isChecked -> AppFiltersType.USER
                binding.categorySystem.isChecked -> AppFiltersType.SYSTEM
                else -> AppFiltersType.ALL
            }
        }
        fun updateResetIcon() = firstAction.setVisible(
            binding.appSearchEdit.textToString().isNotBlank() || selectedAppType() != AppFiltersType.ALL || selectedConfigTypes().isNotEmpty()
        )
        var confirmedFilters: AppConfigFiltersBean? = null
        val confirm = {
            if (!isCloseRequested) {
                confirmedFilters = AppConfigFiltersBean(
                    name = if (selectedApp == null) binding.appSearchEdit.textToString().trim() else "",
                    type = selectedAppType(), app = selectedApp?.copy(), configTypes = selectedConfigTypes()
                )
                dismiss()
            }
        }
        val input = AppCandidateInput(context, binding.appSearchEdit, binding.appSearchInput,
            maxCandidates, showCandidatesOnEmptyClick, selectedAppType, loadCandidates, onFailure,
            onSubmit = confirm, onAppChanged = { selectedApp = it?.copy() })
        firstAction.apply {
            icon = R.drawable.ic_sheet_reset
            description = context.getString(R.string.history_reset_filters)
            setMargins(end = -3)
            onClick {
                binding.appSearchEdit.text?.clear()
                selectedApp = null
                binding.categoryGroup.clearCheck()
                binding.configGroup.clearCheck()
                binding.appSearchEdit.clearFocus()
                updateResetIcon()
            }
        }
        secondAction.apply {
            icon = R.drawable.ic_sheet_confirm
            description = context.getString(R.string.history_apply_filters)
            setVisible(true, animated = false)
            onClick(confirm)
        }
        binding.categoryGroup.setOnCheckedStateChangeListener { _, _ ->
            if (selectedApp == null) input.refreshCategory(showCandidatesOnEmptyClick)
            updateResetIcon()
        }
        binding.configGroup.setOnCheckedStateChangeListener { _, _ -> updateResetIcon() }
        binding.appSearchEdit.doAfterTextChanged { updateResetIcon() }
        input.restore(selectedApp)
        updateResetIcon()
        onClosing(input::release)
        onDismiss {
            input.release()
            val filters = confirmedFilters
            confirmedFilters = null
            filters?.let(onConfirm)
        }
    }
}