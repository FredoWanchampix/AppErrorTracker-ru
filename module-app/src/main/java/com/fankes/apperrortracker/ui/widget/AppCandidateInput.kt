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
package com.fankes.apperrortracker.ui.widget

import android.content.Context
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.widget.doAfterTextChanged
import com.fankes.apperrortracker.bean.AppInfoBean
import com.fankes.apperrortracker.bean.ReportHistoryBean
import com.fankes.apperrortracker.bean.ReportStorageResult
import com.fankes.apperrortracker.bean.enum.AppFiltersType
import com.fankes.apperrortracker.databinding.AdapterAppCandidateBinding
import com.fankes.apperrortracker.ui.window.AppCandidatePopup
import com.fankes.apperrortracker.utils.tool.AppIconLoader
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.highcapable.betterandroid.ui.component.adapter.viewholder.delegate.base.ViewHolderDelegate
import com.highcapable.betterandroid.ui.extension.component.requireLifecycleOwner
import com.highcapable.betterandroid.ui.extension.component.runDelayed
import com.highcapable.betterandroid.ui.extension.view.layoutInflater
import com.highcapable.betterandroid.ui.extension.view.textToString
import kotlinx.coroutines.Job

/**
 * 为应用输入框绑定候选弹窗、完整包名标签和键盘操作
 * @param anchor 输入框外层，用于定位候选窗口
 * @param loadCandidates 读取一页候选或解析完整包名
 * @param onAppChanged 已匹配的应用变化时回调，普通文本对应 null
 * @param onCandidateSelected 从候选列表明确选中应用时回调，不包含恢复或自动匹配
 */
class AppCandidateInput(
    private val context: Context,
    private val input: AppCandidateEditText,
    anchor: View,
    private val maxCandidates: Int = 5,
    showCandidatesOnEmptyClick: Boolean = false,
    private val appType: () -> AppFiltersType,
    private val loadCandidates: (
        ReportHistoryBean.AppCandidatesRequest,
        (ReportStorageResult<ReportHistoryBean.AppCandidatesPage>) -> Unit
    ) -> Unit,
    private val onFailure: (ReportStorageResult.Status) -> Unit,
    onSubmit: () -> Unit,
    private val onAppChanged: (AppInfoBean?) -> Unit = {},
    private val onCandidateSelected: (AppInfoBean) -> Unit = {}
) {

    private companion object {
        const val QUERY_DELAY_MS = 100L
    }

    private val iconLoader = AppIconLoader(context)
    private val originalFocusChangeListener = input.onFocusChangeListener
    private val candidates = arrayListOf<AppInfoBean>()
    private var queryJob: Job? = null
    private var queryGeneration = 0
    private var query = ""
    private var hasMore = false
    private var isLoading = false
    private var isClosed = false
    private var isSuppressed = false
    private var isFillingCandidate = false
    private var matchedApp: AppInfoBean? = null

    private val popup = AppCandidatePopup(
        context, anchor,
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
                "${app.name}, ${app.packageName}, ${FrameworkTool.appUserName(context, app.userId)}"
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

    private val textWatcher = input.doAfterTextChanged {
        if (!isFillingCandidate) {
            val text = input.textToString()
            // 标签外的文字不影响 Span，仅完整包名对应明确应用条件
            if (input.isAppShown) onAppChanged(matchedApp?.takeIf { it.packageName == text })
            else {
                if (matchedApp != null && matchedApp?.packageName != text) clearMatchedApp()
                updateQuery(text)
            }
        }
    }

    init {
        input.setOnFocusChangeListener { view, hasFocus ->
            // 保留 TextInputLayout 的末尾图标焦点显隐
            originalFocusChangeListener?.onFocusChange(view, hasFocus)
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
    }

    /** 恢复明确选择的应用，或解析输入框里已有的完整包名 */
    fun restore(app: AppInfoBean? = null) {
        if (app != null) showMatchedApp(app)
        else {
            query = input.textToString()
            if (query.isNotEmpty()) loadNextPage(resolveOnly = true)
        }
    }

    /** 按新类别更新候选，不主动打开已收起的弹窗 */
    fun refreshCategory(allowEmpty: Boolean = false) = updateQuery(input.appPackageName ?: input.textToString(), allowShow = false,
        allowEmpty = allowEmpty && popup.isShowing, delayMs = 0L)

    /** 取消候选请求并解除输入监听 */
    fun release() {
        if (isClosed) return
        isClosed = true
        queryGeneration++
        queryJob?.cancel()
        queryJob = null
        input.removeTextChangedListener(textWatcher)
        input.onAppEditing = null
        input.onFocusChangeListener = originalFocusChangeListener
        input.setOnClickListener(null)
        input.setOnKeyListener(null)
        input.setOnEditorActionListener(null)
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
        if (isClosed || isLoading || (!resolveOnly && (isSuppressed || !hasMore || !input.hasFocus()))) return
        val generation = queryGeneration
        val last = candidates.lastOrNull()
        val request = ReportHistoryBean.AppCandidatesRequest(
            query, last?.packageName.orEmpty(), last?.userId ?: Int.MIN_VALUE, type = appType(),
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
                if (resolveOnly) clearMatchedApp()
                popup.dismiss()
                onFailure(result.status)
                return@loadCandidates
            }
            page.exactMatch?.let {
                showMatchedApp(it)
                return@loadCandidates
            }
            if (resolveOnly) {
                clearMatchedApp()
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

    private fun clearMatchedApp() {
        input.clearApp()
        if (matchedApp == null) return
        matchedApp = null
        onAppChanged(null)
    }

    private fun showMatchedApp(app: AppInfoBean) {
        suppressCandidates()
        val generation = queryGeneration
        if (input.textToString() != app.packageName) return
        matchedApp = app
        onAppChanged(app)
        iconLoader.load(app.packageName, app.userId) { icon ->
            if (!isClosed && generation == queryGeneration) input.showApp(app, icon)
        }
    }

    private fun fillCandidate(app: AppInfoBean) {
        isFillingCandidate = true
        input.setText(app.packageName)
        input.setSelection(app.packageName.length)
        isFillingCandidate = false
        showMatchedApp(app)
        onCandidateSelected(app)
    }
}