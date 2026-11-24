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
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.widget.doAfterTextChanged
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppFiltersBean
import com.fankes.apperrortracker.bean.AppInfoBean
import com.fankes.apperrortracker.bean.ReportHistoryBean
import com.fankes.apperrortracker.bean.ReportStorageResult
import com.fankes.apperrortracker.bean.enum.AppFiltersType
import com.fankes.apperrortracker.databinding.AdapterAppCandidateBinding
import com.fankes.apperrortracker.databinding.DiaAppsFilterBinding
import com.fankes.apperrortracker.ui.window.AppCandidatePopup
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.factory.storageStatusMessageRes
import com.fankes.apperrortracker.utils.factory.toast
import com.fankes.apperrortracker.utils.tool.AppIconLoader
import com.highcapable.betterandroid.ui.component.adapter.viewholder.delegate.base.ViewHolderDelegate
import com.highcapable.betterandroid.ui.extension.component.requireLifecycleOwner
import com.highcapable.betterandroid.ui.extension.component.runDelayed
import com.highcapable.betterandroid.ui.extension.view.layoutInflater
import com.highcapable.betterandroid.ui.extension.view.textToString
import kotlinx.coroutines.Job

/**
 * 带应用候选和完整包名标签的过滤对话框，确认时提交包名
 * @param context 当前实例
 * @param initialFilters 当前过滤条件
 * @param isFiltering 是否显示清除过滤按钮
 * @param maxCandidates 候选数量上限，默认为 5
 * @param showCandidatesOnEmptyClick 是否在点击空输入框时展开候选，默认为 false
 * @param loadCandidates 按名称或包名读取候选及完整包名匹配的应用
 * @param onConfirm 提交过滤条件
 * @param onClear 清除过滤条件
 * @param onFailure 候选读取失败时的反馈
 */
class AppFilterDialog(
    private val context: Context,
    private val initialFilters: AppFiltersBean,
    private val isFiltering: Boolean,
    private val maxCandidates: Int = 5,
    private val showCandidatesOnEmptyClick: Boolean = false,
    private val loadCandidates: (
        ReportHistoryBean.AppCandidatesRequest,
        (ReportStorageResult<ReportHistoryBean.AppCandidatesPage>) -> Unit
    ) -> Unit,
    private val onConfirm: (AppFiltersBean) -> Unit,
    private val onClear: () -> Unit,
    private val onFailure: (ReportStorageResult.Status) -> Unit = { context.toast(msg = context.getString(it.storageStatusMessageRes())) }
) {

    private companion object {
        const val QUERY_DELAY_MS = 100L
    }

    private val iconLoader = AppIconLoader(context)
    private val candidates = arrayListOf<AppInfoBean>()
    private lateinit var binding: DiaAppsFilterBinding
    private lateinit var popup: AppCandidatePopup<AppInfoBean, AdapterAppCandidateBinding>
    private var queryJob: Job? = null
    private var queryGeneration = 0
    private var query = ""
    private var hasMore = false
    private var isLoading = false
    private var isClosed = false
    private var isSuppressed = false
    private var isFillingCandidate = false
    private var textWatcher: TextWatcher? = null

    private fun initializeCandidates(onSubmit: () -> Unit) {
        popup = AppCandidatePopup(
            context, binding.appFiltersInputLayout,
            delegate = object : ViewHolderDelegate<AdapterAppCandidateBinding>() {
                override fun create(context: Context, parent: ViewGroup?) =
                    AdapterAppCandidateBinding.inflate(context.layoutInflater, parent, false)

                override fun getView(instance: AdapterAppCandidateBinding) = instance.root
            },
            maxCandidates = maxCandidates,
            onBindItem = { row, app ->
                row.appNameText.text = app.name
                row.packageNameText.text = app.packageName
                row.root.contentDescription = if (app.userId > 0)
                    "${app.name}, ${app.packageName}, ${context.getString(R.string.user_id, app.userId.toString())}"
                else "${app.name}, ${app.packageName}"
                iconLoader.load(row.appIcon, app.packageName, app.userId)
            },
            onSelected = ::fillCandidate,
            onLoadMore = { loadNextPage() },
            onDismissed = {
                isSuppressed = true
                queryJob?.cancel()
                queryJob = null
            }
        )
        val input = binding.appFiltersEdit
        textWatcher = input.doAfterTextChanged {
            if (!isFillingCandidate && !input.isAppShown) updateQuery(input.textToString())
        }
        input.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) popup.dismiss()
        }
        input.onAppEditing = ::suppressCandidates
        if (showCandidatesOnEmptyClick) input.setOnClickListener {
            if (input.textToString().isEmpty()) updateQuery("", allowEmpty = true, delayMs = 0L)
        }
        input.setOnKeyListener { _, keyCode, event ->
            if (!popup.isShowing || !event.hasNoModifiers() ||
                (keyCode != KeyEvent.KEYCODE_DPAD_UP && keyCode != KeyEvent.KEYCODE_DPAD_DOWN)
            ) false
            else {
                if (event.action == KeyEvent.ACTION_DOWN) popup.moveSelection(if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) 1 else -1)
                true
            }
        }
        input.setOnEditorActionListener { _, actionId, event ->
            val isEnter = event != null && event.hasNoModifiers() &&
                (event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
            if (actionId != EditorInfo.IME_ACTION_DONE && !isEnter) false
            else {
                if (event == null || event.action == KeyEvent.ACTION_UP) {
                    if (popup.isShowing) popup.confirmSelection() else onSubmit()
                }
                true
            }
        }
        binding.filtersChipGroup.setOnCheckedStateChangeListener { _, _ ->
            updateQuery(input.appPackageName ?: input.textToString(), allowShow = false,
                allowEmpty = showCandidatesOnEmptyClick && popup.isShowing, delayMs = 0L)
        }
    }

    private fun selectedAppType() = when {
        binding.filtersChipUser.isChecked -> AppFiltersType.USER
        binding.filtersChipSystem.isChecked -> AppFiltersType.SYSTEM
        else -> AppFiltersType.ALL
    }

    private fun release() {
        if (isClosed) return
        isClosed = true
        queryGeneration++
        queryJob?.cancel()
        queryJob = null
        textWatcher?.let(binding.appFiltersEdit::removeTextChangedListener)
        binding.appFiltersEdit.onAppEditing = null
        binding.appFiltersEdit.onFocusChangeListener = null
        binding.appFiltersEdit.setOnClickListener(null)
        binding.appFiltersEdit.setOnKeyListener(null)
        binding.appFiltersEdit.setOnEditorActionListener(null)
        popup.dismiss()
        iconLoader.release()
    }

    private fun updateQuery(text: String, allowShow: Boolean = true, allowEmpty: Boolean = false, delayMs: Long = QUERY_DELAY_MS) {
        popup.invalidateSelection()
        queryGeneration++
        queryJob?.cancel()
        queryJob = null
        candidates.clear()
        query = text
        isLoading = false
        isSuppressed = !allowShow && (isSuppressed || !popup.isShowing)
        hasMore = query.isNotEmpty() || allowEmpty
        if (!hasMore) popup.dismiss()
        else if (isSuppressed) {
            popup.dismiss()
            loadNextPage(resolveOnly = true)
        } else if (delayMs == 0L) loadNextPage()
        else queryJob = context.requireLifecycleOwner().runDelayed(delayMs) {
            queryJob = null
            loadNextPage()
        }
    }

    private fun loadNextPage(resolveOnly: Boolean = false) {
        if (isClosed || isLoading || !resolveOnly && (isSuppressed || !hasMore || !binding.appFiltersEdit.hasFocus())) return
        val generation = queryGeneration
        val last = candidates.lastOrNull()
        val request = ReportHistoryBean.AppCandidatesRequest(
            query, last?.packageName.orEmpty(), last?.userId ?: Int.MIN_VALUE, type = selectedAppType(),
            limit = maxCandidates - candidates.size, resolveOnly = resolveOnly
        )
        isLoading = true
        loadCandidates(request) { result ->
            if (isClosed || generation != queryGeneration) return@loadCandidates
            isLoading = false
            val page = result.value
            if (isSuppressed && !resolveOnly && page?.exactMatch == null) return@loadCandidates
            if (page == null) {
                hasMore = false
                if (resolveOnly) binding.appFiltersEdit.clearApp()
                popup.dismiss()
                onFailure(result.status)
                return@loadCandidates
            }
            page.exactMatch?.let {
                showMatchedApp(it)
                return@loadCandidates
            }
            if (resolveOnly) {
                binding.appFiltersEdit.clearApp()
                return@loadCandidates
            }
            val firstPage = candidates.isEmpty()
            candidates.addAll(page.apps.take(maxCandidates - candidates.size))
            hasMore = page.hasMore && candidates.size < maxCandidates
            popup.submitItems(candidates, scrollToTop = firstPage)
        }
    }

    private fun suppressCandidates() {
        queryGeneration++
        queryJob?.cancel()
        queryJob = null
        isSuppressed = true
        isLoading = false
        hasMore = false
        popup.dismiss()
    }

    private fun showMatchedApp(app: AppInfoBean) {
        suppressCandidates()
        val generation = queryGeneration
        iconLoader.load(app.packageName, app.userId) { icon ->
            if (!isClosed && generation == queryGeneration) binding.appFiltersEdit.showApp(app, icon)
        }
    }

    private fun fillCandidate(app: AppInfoBean) {
        isFillingCandidate = true
        binding.appFiltersEdit.apply {
            setText(app.packageName)
            setSelection(app.packageName.length)
        }
        isFillingCandidate = false
        showMatchedApp(app)
    }

    /** 显示过滤条件及按输入更新的应用候选 */
    fun show() = context.showDialog<DiaAppsFilterBinding> {
        this@AppFilterDialog.binding = binding
        title = context.getString(R.string.filter_by_condition)
        binding.filtersChipUser.isChecked = initialFilters.type == AppFiltersType.USER
        binding.filtersChipSystem.isChecked = initialFilters.type == AppFiltersType.SYSTEM
        binding.appFiltersEdit.apply {
            setText(initialFilters.name)
            setSelection(initialFilters.name.length)
            requestFocus()
        }
        val confirm = {
            onConfirm(initialFilters.copy(name = binding.appFiltersEdit.textToString().trim(), type = selectedAppType()))
        }
        initializeCandidates {
            confirm()
            dismiss()
        }
        query = binding.appFiltersEdit.textToString()
        if (query.isNotEmpty()) loadNextPage(resolveOnly = true)
        confirmButton(callback = confirm)
        cancelButton()
        if (isFiltering) neutralButton(context.getString(R.string.clear_filters)) { onClear() }
        onDismiss(::release)
    }
}