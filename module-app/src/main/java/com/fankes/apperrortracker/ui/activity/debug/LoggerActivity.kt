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
 * This file is created by fankes on 2022/10/4.
 */

package com.fankes.apperrortracker.ui.activity.debug

import android.content.res.ColorStateList
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.DebugLogBean
import com.fankes.apperrortracker.const.MimeType
import com.fankes.apperrortracker.databinding.ActivityLoggerBinding
import com.fankes.apperrortracker.databinding.AdapterLoggerBinding
import com.fankes.apperrortracker.databinding.DiaLoggerFilterBinding
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.ui.widget.VerticalFastScroller
import com.fankes.apperrortracker.ui.window.AppPopupMenu
import com.fankes.apperrortracker.utils.factory.copyToClipboard
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.factory.toFileTime
import com.fankes.apperrortracker.utils.factory.toast
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.highcapable.betterandroid.ui.component.adapter.factory.bindAdapter
import com.highcapable.betterandroid.ui.component.adapter.recycler.cosmetic.RecyclerCosmetic
import com.highcapable.betterandroid.ui.component.adapter.recycler.factory.smoothScrollToFirstPosition
import com.highcapable.betterandroid.ui.extension.component.OnBackPressedCallback
import com.highcapable.betterandroid.ui.extension.component.repeatWithDelay
import com.highcapable.betterandroid.ui.extension.component.runDelayed
import kotlinx.coroutines.Job
import java.text.SimpleDateFormat
import java.util.Date

class LoggerActivity : BaseActivity<ActivityLoggerBinding>() {

    companion object {

        /** 每次获取的最新日志条数上限 */
        private const val LOG_FETCH_LIMIT = 500

        /** 自动刷新间隔时间 */
        private const val AUTO_REFRESH_INTERVAL_MS = 5000L
    }

    /** 回调适配器改变 */
    private var onChanged: ((isScrollToFirst: Boolean) -> Unit)? = null

    /** 过滤条件 */
    private var filters = arrayListOf("D", "I", "W", "E")

    /** 当前是否设置了过滤条件 */
    private val isFiltering get() = filters.size < 4

    /** 过滤状态下先恢复过滤条件，再次返回才关闭界面 */
    private val restoreFilterCallback = OnBackPressedCallback(false) {
        filters = arrayListOf("D", "I", "W", "E")
        updateList()
    }

    /** 当前显示的调试日志数据 */
    private val listData = mutableListOf<DebugLogBean>()

    /** 全部的调试日志数据 */
    private val allData = mutableListOf<DebugLogBean>()

    /** 选择保存位置后写入调试日志 */
    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument(MimeType.LOG)) { uri ->
        if (uri != null) runCatching {
            contentResolver?.openOutputStream(uri)?.apply { write(listData.joinToString("") { e -> e.contents() }.toByteArray()) }?.close()
            toast(getString(R.string.export_all_logs_success))
        }.onFailure { toast(getString(R.string.export_all_logs_fail)) }
    }

    /** 自动刷新任务 */
    private var autoRefreshJob: Job? = null

    override fun onCreate() {
        onBackPressedDispatcher.addCallback(this, restoreFilterCallback)
        binding.titleBackIcon.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.swipeRefreshLayout.setOnRefreshListener {
            binding.swipeRefreshLayout.isRefreshing = false
            // 刷新球收起后再请求和提交数据，避免列表通知打断收起动画
            runDelayed(250) { refreshData(isScrollToFirst = true) }
        }
        VerticalFastScroller(
            recyclerView = binding.listView,
            thumbDrawableRes = R.drawable.fast_scroll_vertical_thumb,
            trackDrawableRes = R.drawable.fast_scroll_vertical_track
        )
        binding.filterIcon.setOnClickListener {
            showDialog<DiaLoggerFilterBinding> {
                title = getString(R.string.filter_by_condition)
                binding.configCheck0.isChecked = filters.any { it == "D" }
                binding.configCheck1.isChecked = filters.any { it == "I" }
                binding.configCheck2.isChecked = filters.any { it == "W" }
                binding.configCheck3.isChecked = filters.any { it == "E" }
                confirmButton {
                    filters.clear()
                    if (binding.configCheck0.isChecked) filters.add("D")
                    if (binding.configCheck1.isChecked) filters.add("I")
                    if (binding.configCheck2.isChecked) filters.add("W")
                    if (binding.configCheck3.isChecked) filters.add("E")
                    updateList()
                }
                cancelButton()
            }
        }
        binding.clearAllIcon.setOnClickListener {
            showDialog {
                title = getString(R.string.notice)
                msg = getString(R.string.are_you_sure_clear_logs)
                confirmButton {
                    FrameworkTool.clearDebugLogData(context) { success ->
                        if (success) {
                            refreshData()
                            toast(getString(R.string.all_logs_clear_success))
                        }
                    }
                }
                cancelButton()
            }
        }
        binding.exportAllIcon.setOnClickListener {
            runCatching {
                exportLauncher.launch("app_error_tracker_${System.currentTimeMillis().toFileTime()}.log")
            }.onFailure { toast(msg = "Start Android SAF failed") }
        }
        // 设置列表元素和 Adapter
        binding.listView.apply {
            bindAdapter<DebugLogBean>(RecyclerCosmetic.fromLinearVertical(context, rowSpacing = 5.dp)) {
                onBindDiffer(
                    areItemsTheSame = { oldItem, newItem ->
                        oldItem.timestamp == newItem.timestamp && oldItem.tag == newItem.tag &&
                            oldItem.processName == newItem.processName && oldItem.userId == newItem.userId &&
                            oldItem.priority == newItem.priority && oldItem.msg == newItem.msg
                    },
                    areContentsTheSame = { oldItem, newItem -> oldItem.stackTrace == newItem.stackTrace }
                )
                onBindItemView<AdapterLoggerBinding> { binding, bean, _ ->
                    binding.priorityText.apply {
                        text = bean.priority
                        setBackgroundResource(
                            when (bean.priority) {
                                "D" -> R.drawable.bg_logger_d_round
                                "I" -> R.drawable.bg_logger_i_round
                                "W" -> R.drawable.bg_logger_w_round
                                "E" -> R.drawable.bg_logger_e_round
                                else -> R.drawable.bg_logger_d_round
                            }
                        )
                    }
                    binding.messageText.text = bean.msg.format()
                    binding.timeText.text = bean.timestamp.format()
                    binding.throwableText.isVisible = bean.stackTrace.isNotBlank()
                    binding.throwableText.text = bean.stackTrace
                }
                onItemViewLongClick { itemView, bean, _ ->
                    AppPopupMenu(context, listOf(R.string.copy to Unit)) {
                        copyToClipboard(bean.let { e -> e.toString() + (e.stackTrace.takeIf { t -> t.isNotBlank() }?.let { t -> "\n$t" } ?: "") })
                        true
                    }.show(itemView)
                    true
                }
            }.apply {
                onChanged = { isScrollToFirst ->
                    submitList(listData.toList()) {
                        if (isScrollToFirst && isDestroyed.not()) binding.listView.smoothScrollToFirstPosition()
                    }
                }
            }
        }
    }

    /**
     * 更新列表数据
     * @param isScrollToFirst 更新后是否回顶 - 默认否，仅手动下拉时开启
     */
    private fun refreshData(isScrollToFirst: Boolean = false) {
        FrameworkTool.fetchDebugLogData(context = this, LOG_FETCH_LIMIT) { logData ->
            if (isDestroyed) return@fetchDebugLogData
            binding.swipeRefreshLayout.isRefreshing = false
            if (logData == null) return@fetchDebugLogData
            allData.clear()
            allData.addAll(logData.reversed())
            updateList(isScrollToFirst)
        }
    }

    /**
     * 按过滤条件更新列表显示
     * @param isScrollToFirst 更新后是否回顶 - 默认否，仅手动下拉时开启
     */
    private fun updateList(isScrollToFirst: Boolean = false) {
        listData.clear()
        allData.filter { filters.any { e -> it.priority == e } }.forEach { listData.add(it) }
        onChanged?.invoke(isScrollToFirst)
        restoreFilterCallback.isEnabled = isFiltering
        binding.filterIcon.imageTintList = ColorStateList.valueOf(getColor(if (isFiltering) R.color.colorGroupActive else R.color.colorTextGray))
        binding.filterIcon.isVisible = allData.isNotEmpty()
        binding.clearAllIcon.isVisible = listData.isNotEmpty()
        binding.exportAllIcon.isVisible = listData.isNotEmpty()
        binding.listNoDataView.isVisible = listData.isEmpty()
        binding.listNoDataView.text = if (isFiltering)
            getString(R.string.no_list_result)
        else getString(R.string.no_list_data)
    }

    /**
     * 格式化为本地时间格式
     * @return [String]
     */
    private fun Long.format() = SimpleDateFormat.getDateTimeInstance().format(Date(this))

    /**
     * 格式化消息字符串样式
     * @return [String]
     */
    private fun String.format() = replace("--", "\n--")

    override fun onResume() {
        super.onResume()
        // 执行更新并开始定时自动刷新
        refreshData(isScrollToFirst = false)
        autoRefreshJob = repeatWithDelay(times = Int.MAX_VALUE, timeMillis = AUTO_REFRESH_INTERVAL_MS) {
            refreshData(isScrollToFirst = false)
        }
    }

    override fun onPause() {
        super.onPause()
        autoRefreshJob?.cancel()
        autoRefreshJob = null
    }
}