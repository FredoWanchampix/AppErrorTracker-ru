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
 * This file is created by fankes on 2026/11/25.
 */
package com.fankes.apperrortracker.ui.dialog

import android.text.format.DateFormat
import android.view.MotionEvent
import android.view.View
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.FragmentActivity
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppFiltersBean
import com.fankes.apperrortracker.bean.AppInfoBean
import com.fankes.apperrortracker.bean.ReportFiltersBean
import com.fankes.apperrortracker.bean.ReportHistoryBean
import com.fankes.apperrortracker.bean.ReportStorageResult
import com.fankes.apperrortracker.bean.ReportTimeRangeBean
import com.fankes.apperrortracker.bean.enum.AppFiltersType
import com.fankes.apperrortracker.data.enum.AppErrorType
import com.fankes.apperrortracker.databinding.AdapterHistoryFilterOptionBinding
import com.fankes.apperrortracker.databinding.SheetHistoryFilterBinding
import com.fankes.apperrortracker.ui.widget.AppCandidateInput
import com.fankes.apperrortracker.utils.factory.BottomSheetBuilder
import com.fankes.apperrortracker.utils.factory.showBottomSheet
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.google.android.material.datepicker.MaterialDatePicker
import com.highcapable.betterandroid.ui.extension.component.fragmentManager
import com.highcapable.betterandroid.ui.extension.view.layoutInflater
import com.highcapable.betterandroid.ui.extension.view.textToString
import com.highcapable.betterandroid.ui.extension.view.updateText
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

/**
 * 异常历史筛选面板，仅在确认时提交草稿
 * @param context 当前实例
 * @param initialQuery 当前历史查询条件
 * @param onConfirm 提交新的历史查询条件
 * @param onCandidateFailure 候选读取失败时的反馈
 */
class HistoryFilterSheet(
    private val context: FragmentActivity,
    private val initialQuery: ReportHistoryBean,
    private val onConfirm: (ReportHistoryBean) -> Unit,
    private val onCandidateFailure: (ReportStorageResult.Status) -> Unit
) {

    private val binding get() = sheet.binding

    private lateinit var sheet: BottomSheetBuilder<SheetHistoryFilterBinding>
    private lateinit var appCandidateInput: AppCandidateInput

    private var selectedApp = initialQuery.conditions.app?.copy()
    private var selectedUserIds = initialQuery.conditions.userIds
    private val selectedVersions = initialQuery.conditions.versions.filterNot { it.isUnknown }.toMutableSet()
    private var category = initialQuery.filters.type
    private var period = initialQuery.timeRange.period
    private var startDate = initialQuery.timeRange.start.takeIf { period == ReportTimeRangeBean.Period.CUSTOM }
    private var endDate = initialQuery.timeRange.end
        ?.let { dateInZone(it - 1, TimeZone.getDefault(), TimeZone.getDefault()).timeInMillis }
        .takeIf { period == ReportTimeRangeBean.Period.CUSTOM }
    private var versionsGeneration = 0
    private var usersGeneration = 0
    private var appUsers: List<AppInfoBean>? = null
    private var pendingCandidateUserId: Int? = null
    private val hasMultipleUsers get() = (appUsers?.size ?: 0) > 1
    private var isRendering = false
    private var isClosed = false
    private var dateValidationRequested = false
    private var datePicker: MaterialDatePicker<Long>? = null
    private var confirmedQuery: ReportHistoryBean? = null

    private fun initializeContent() {
        isRendering = true
        binding.appSearchEdit.updateText(selectedApp?.packageName ?: initialQuery.filters.name)
        binding.keywordEdit.updateText(initialQuery.conditions.keyword)
        binding.typeJvm.text = AppErrorType.JVM.explicitName
        binding.typeNative.text = AppErrorType.NATIVE.explicitName
        binding.typeAnr.text = AppErrorType.ANR.explicitName
        binding.typeJvm.isChecked = AppErrorType.JVM in initialQuery.conditions.types
        binding.typeNative.isChecked = AppErrorType.NATIVE in initialQuery.conditions.types
        binding.typeAnr.isChecked = AppErrorType.ANR in initialQuery.conditions.types
        binding.stateForeground.isChecked = ReportFiltersBean.State.FOREGROUND in initialQuery.conditions.states
        binding.stateBackground.isChecked = ReportFiltersBean.State.BACKGROUND in initialQuery.conditions.states
        renderCategoryAndTime()
        isRendering = false
        updateResetIcon()
        binding.categoryGroup.setOnCheckedStateChangeListener { _, checked ->
            if (isRendering) return@setOnCheckedStateChangeListener
            category = when (checked.firstOrNull()) {
                R.id.category_user -> AppFiltersType.USER
                R.id.category_system -> AppFiltersType.SYSTEM
                else -> AppFiltersType.ALL
            }
            // 类别与明确应用按条件组合，不替换已选应用
            if (selectedApp == null) appCandidateInput.refreshCategory(allowEmpty = true)
            updateResetIcon()
        }
        binding.timeGroup.setOnCheckedStateChangeListener { _, checked ->
            if (isRendering) return@setOnCheckedStateChangeListener
            period = when (checked.firstOrNull()) {
                R.id.time_day -> ReportTimeRangeBean.Period.LAST_DAY
                R.id.time_week -> ReportTimeRangeBean.Period.LAST_WEEK
                R.id.time_custom -> ReportTimeRangeBean.Period.CUSTOM
                else -> ReportTimeRangeBean.Period.ALL
            }
            renderDates()
            updateResetIcon()
        }
        binding.typeGroup.setOnCheckedStateChangeListener { _, _ -> if (!isRendering) updateResetIcon() }
        binding.stateGroup.setOnCheckedStateChangeListener { _, _ -> if (!isRendering) updateResetIcon() }
        binding.keywordEdit.doAfterTextChanged { if (!isRendering) updateResetIcon() }
        binding.appSearchEdit.doAfterTextChanged { if (!isRendering) updateResetIcon() }
        appCandidateInput = AppCandidateInput(context, binding.appSearchEdit, binding.appSearchInput,
            showCandidatesOnEmptyClick = true,
            appType = { category },
            loadCandidates = { request, callback -> FrameworkTool.fetchReportAppCandidates(context, request, callback) },
            onFailure = onCandidateFailure,
            onSubmit = ::confirmFilters,
            onAppChanged = ::selectApp,
            onCandidateSelected = { app ->
                if (appUsers == null) pendingCandidateUserId = app.userId
                else selectUsers(selectedUserIds + app.userId)
            }
        )
        listOf(binding.startDateEdit, binding.endDateEdit).forEach { edit ->
            edit.keyListener = null
            edit.isFocusableInTouchMode = true
            // 在按下时聚焦，避免首次点击只获取焦点而不打开日期选择器
            @Suppress("ClickableViewAccessibility")
            edit.setOnTouchListener { view, event ->
                if (event.action == MotionEvent.ACTION_DOWN) view.requestFocus()
                false
            }
            edit.setOnLongClickListener {
                if (edit == binding.startDateEdit) startDate = null else endDate = null
                renderDates()
                updateResetIcon()
                true
            }
        }
        binding.startDateEdit.setOnClickListener { showDatePicker(isStart = true) }
        binding.endDateEdit.setOnClickListener { showDatePicker(isStart = false) }
        appCandidateInput.restore(selectedApp)
        loadUsers()
        loadVersions()
        FrameworkTool.fetchAppUsers(context) {
            if (!isClosed && !sheet.isCloseRequested) renderUsers()
        }
    }

    private fun selectApp(app: AppInfoBean?) {
        val samePackage = selectedApp?.packageName == app?.packageName
        selectedApp = app?.copy()
        if (samePackage) return
        selectedUserIds = emptySet()
        pendingCandidateUserId = null
        loadUsers()
        selectedVersions.clear()
        loadVersions()
        updateResetIcon()
    }

    private fun loadUsers() {
        val generation = ++usersGeneration
        appUsers = null
        renderUsers()
        val app = selectedApp ?: return
        FrameworkTool.fetchReportAppUsers(context, ReportHistoryBean.AppUsersRequest(app.packageName)) { result ->
            if (isClosed || sheet.isCloseRequested || generation != usersGeneration) return@fetchReportAppUsers
            val users = result.value
            if (users == null) onCandidateFailure(result.status)
            else {
                appUsers = users
                val userIds = (pendingCandidateUserId?.let { selectedUserIds + it } ?: selectedUserIds)
                    .filterTo(linkedSetOf()) { id -> hasMultipleUsers && users.any { it.userId == id } }
                val changed = selectedUserIds != userIds
                selectUsers(userIds)
                if (!changed) loadVersions()
                pendingCandidateUserId = null
            }
        }
    }

    private fun selectUsers(userIds: Set<Int>) {
        val users = if (hasMultipleUsers) userIds else emptySet()
        val changed = selectedUserIds != users
        selectedUserIds = users
        renderUsers()
        if (changed) {
            selectedVersions.clear()
            loadVersions()
            updateResetIcon()
        }
    }

    private fun renderUsers() {
        binding.userGroup.apply {
            removeAllViews()
            isVisible = selectedApp != null && hasMultipleUsers
            if (!isVisible) return
            appUsers.orEmpty().forEach { app ->
                val chip = AdapterHistoryFilterOptionBinding.inflate(context.layoutInflater, this, false).root
                chip.id = View.generateViewId()
                chip.text = FrameworkTool.appUserName(context, app.userId)
                chip.isChecked = app.userId in selectedUserIds
                chip.setOnClickListener {
                    selectUsers(if (chip.isChecked) selectedUserIds + app.userId else selectedUserIds - app.userId)
                }
                addView(chip)
            }
        }
    }

    private fun loadVersions() {
        val generation = ++versionsGeneration
        val app = selectedApp
        renderVersions()
        if (app == null || appUsers == null) return
        FrameworkTool.fetchReportVersions(context, ReportHistoryBean.VersionsRequest(app.packageName, selectedUserIds.takeIf { hasMultipleUsers }.orEmpty())) { result ->
            if (isClosed || sheet.isCloseRequested || generation != versionsGeneration) return@fetchReportVersions
            val page = result.value
            if (page == null) onCandidateFailure(result.status)
            else renderVersions(page.versions)
        }
    }

    private fun renderVersions(versions: List<ReportFiltersBean.Version> = emptyList()) {
        val items = if (selectedApp == null) emptyList()
        else (versions + selectedVersions).filterNot { it.isUnknown }.distinct()
        binding.versionGroup.apply {
            removeAllViews()
            isVisible = items.isNotEmpty()
            items.forEach { version ->
                val chip = AdapterHistoryFilterOptionBinding.inflate(context.layoutInflater, this, false).root
                chip.id = View.generateViewId()
                chip.text = version.label
                chip.isChecked = version in selectedVersions
                chip.setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedVersions.add(version) else selectedVersions.remove(version)
                    updateResetIcon()
                }
                addView(chip)
            }
        }
    }

    private fun renderCategoryAndTime() {
        when (category) {
            AppFiltersType.USER -> binding.categoryGroup.check(R.id.category_user)
            AppFiltersType.SYSTEM -> binding.categoryGroup.check(R.id.category_system)
            else -> binding.categoryGroup.clearCheck()
        }
        when (period) {
            ReportTimeRangeBean.Period.LAST_DAY -> binding.timeGroup.check(R.id.time_day)
            ReportTimeRangeBean.Period.LAST_WEEK -> binding.timeGroup.check(R.id.time_week)
            ReportTimeRangeBean.Period.CUSTOM -> binding.timeGroup.check(R.id.time_custom)
            ReportTimeRangeBean.Period.ALL -> binding.timeGroup.clearCheck()
        }
        renderDates()
    }

    private fun renderDates() {
        binding.customDates.isVisible = period == ReportTimeRangeBean.Period.CUSTOM
        val format = DateFormat.getDateFormat(context)
        binding.startDateEdit.setText(startDate?.let { format.format(Date(it)) }.orEmpty())
        binding.endDateEdit.setText(endDate?.let { format.format(Date(it)) }.orEmpty())
        if (dateValidationRequested && period == ReportTimeRangeBean.Period.CUSTOM) validateDates()
        else {
            binding.startDateInput.isErrorEnabled = false
            binding.endDateInput.isErrorEnabled = false
        }
    }

    private fun showDatePicker(isStart: Boolean) {
        if (datePicker != null) return
        binding.appSearchEdit.clearFocus()
        binding.keywordEdit.clearFocus()
        val local = TimeZone.getDefault()
        val utc = TimeZone.getTimeZone("UTC")
        val selectedDate = if (isStart) startDate else endDate
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(if (isStart) R.string.history_start_date_title else R.string.history_end_date_title)
            .setSelection(selectedDate?.let { dateInZone(it, local, utc).timeInMillis } ?: MaterialDatePicker.todayInUtcMilliseconds())
            .build()
        datePicker = picker
        picker.addOnPositiveButtonClickListener { date ->
            // Material 的 UTC 日期按年月日换算为本地零点，保留本地夏令时边界
            val value = dateInZone(date, utc, local).timeInMillis
            if (isStart) startDate = value else endDate = value
            renderDates()
            updateResetIcon()
        }
        picker.addOnDismissListener { datePicker = null }
        picker.show(context.fragmentManager(), "history_filter_date")
    }

    private fun dateInZone(time: Long, from: TimeZone, to: TimeZone): Calendar {
        val date = Calendar.getInstance(from).apply { timeInMillis = time }
        return Calendar.getInstance(to).apply {
            clear()
            set(date.get(Calendar.YEAR), date.get(Calendar.MONTH), date.get(Calendar.DAY_OF_MONTH))
        }
    }

    private fun validateDates(): Boolean {
        val start = startDate
        val end = endDate
        binding.startDateInput.error = if (start == null) context.getString(R.string.history_start_date_required) else null
        binding.endDateInput.error = when {
            end == null -> context.getString(R.string.history_end_date_required)
            start != null && end < start -> context.getString(R.string.history_date_order_error)
            else -> null
        }
        binding.startDateInput.isErrorEnabled = binding.startDateInput.error != null
        binding.endDateInput.isErrorEnabled = binding.endDateInput.error != null
        return start != null && end != null && end >= start
    }

    private fun draftConditions() = ReportFiltersBean(
        app = selectedApp?.copy(),
        userIds = selectedUserIds.takeIf { hasMultipleUsers }.orEmpty(),
        versions = selectedVersions.toSet(),
        keyword = binding.keywordEdit.textToString().trim(),
        types = buildSet {
            if (binding.typeJvm.isChecked) add(AppErrorType.JVM)
            if (binding.typeNative.isChecked) add(AppErrorType.NATIVE)
            if (binding.typeAnr.isChecked) add(AppErrorType.ANR)
        },
        states = buildSet {
            if (binding.stateForeground.isChecked) add(ReportFiltersBean.State.FOREGROUND)
            if (binding.stateBackground.isChecked) add(ReportFiltersBean.State.BACKGROUND)
        }
    )

    private fun updateResetIcon() {
        val visible = category != AppFiltersType.ALL || period != ReportTimeRangeBean.Period.ALL ||
            draftConditions().isFiltering || binding.appSearchEdit.textToString().isNotBlank() || startDate != null || endDate != null
        sheet.firstAction.setVisible(visible)
    }

    private fun resetDraft() {
        isRendering = true
        selectedApp = null
        selectedUserIds = emptySet()
        pendingCandidateUserId = null
        selectedVersions.clear()
        category = AppFiltersType.ALL
        period = ReportTimeRangeBean.Period.ALL
        startDate = null
        endDate = null
        dateValidationRequested = false
        binding.keywordEdit.text?.clear()
        binding.appSearchEdit.text?.clear()
        binding.typeGroup.clearCheck()
        binding.stateGroup.clearCheck()
        renderCategoryAndTime()
        isRendering = false
        loadUsers()
        loadVersions()
        binding.appSearchEdit.clearFocus()
        updateResetIcon()
    }

    private fun confirmFilters() {
        if (sheet.isCloseRequested) return
        if (period == ReportTimeRangeBean.Period.CUSTOM) {
            dateValidationRequested = true
            if (!validateDates()) {
                sheet.contentScroll.smoothScrollTo(0, binding.customDates.top)
                return
            }
        }
        val range = if (period == ReportTimeRangeBean.Period.CUSTOM) ReportTimeRangeBean(
            period, startDate,
            endDate?.let { date ->
                Calendar.getInstance().apply {
                    timeInMillis = date
                    add(Calendar.DAY_OF_MONTH, 1)
                }.timeInMillis
            }
        ) else ReportTimeRangeBean(period)
        confirmedQuery = initialQuery.copy(
            filters = AppFiltersBean(name = binding.appSearchEdit.textToString().trim().takeIf { selectedApp == null }.orEmpty(), type = category),
            conditions = draftConditions(),
            timeRange = range
        )
        sheet.dismiss()
    }

    private fun release() {
        if (isClosed) return
        isClosed = true
        appCandidateInput.release()
        versionsGeneration++
        usersGeneration++
        datePicker?.apply {
            clearOnPositiveButtonClickListeners()
            clearOnDismissListeners()
            dismissAllowingStateLoss()
        }
        datePicker = null
    }

    /** 展开面板；返回或点击遮罩均不提交草稿 */
    fun show() {
        context.showBottomSheet<SheetHistoryFilterBinding> {
            sheet = this
            title = context.getString(R.string.filter_by_condition)
            firstAction.apply {
                icon = R.drawable.ic_sheet_reset
                description = context.getString(R.string.history_reset_filters)
                setMargins(end = -3)
                onClick(::resetDraft)
            }
            secondAction.apply {
                icon = R.drawable.ic_sheet_confirm
                description = context.getString(R.string.history_apply_filters)
                setVisible(true, animated = false)
                onClick(::confirmFilters)
            }
            onClosing { appCandidateInput.release() }
            onDismiss {
                release()
                val query = confirmedQuery
                confirmedQuery = null
                query?.let(onConfirm)
            }
            initializeContent()
        }
    }
}