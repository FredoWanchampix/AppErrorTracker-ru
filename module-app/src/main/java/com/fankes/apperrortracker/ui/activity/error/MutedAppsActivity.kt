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
 * This file is created by fankes on 2022/6/3.
 */
@file:Suppress("DEPRECATION")

package com.fankes.apperrortracker.ui.activity.error

import android.content.ComponentName
import android.content.Intent
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppInfoBean
import com.fankes.apperrortracker.bean.MutedAppBean
import com.fankes.apperrortracker.bean.ReportStorageResult
import com.fankes.apperrortracker.databinding.ActivityMutedAppsBinding
import com.fankes.apperrortracker.databinding.AdapterMutedAppsBinding
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.ui.widget.VerticalFastScroller
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.factory.showReportStorageNotice
import com.fankes.apperrortracker.utils.tool.AppIconLoader
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.fankes.apperrortracker.wrapper.BuildConfigWrapper
import com.highcapable.betterandroid.ui.component.adapter.factory.bindAdapter
import com.highcapable.betterandroid.ui.component.adapter.recycler.factory.smoothScrollToFirstPosition
import com.highcapable.betterandroid.ui.extension.component.launch
import com.highcapable.betterandroid.ui.extension.component.runDelayed
import com.highcapable.kavaref.extension.classOf
import java.util.Calendar
import java.util.Date

class MutedAppsActivity : BaseActivity<ActivityMutedAppsBinding>() {

    companion object {

        /** 构建系统宿主打开已忽略应用列表的 [Intent] */
        fun intent() = Intent().apply {
            component = ComponentName(BuildConfigWrapper.APPLICATION_ID, classOf<MutedAppsActivity>().name)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
    }

    /** 保存忽略配置和 APP 名称快照，供差分比较 */
    private data class MutedAppItem(val app: MutedAppBean, val name: String)

    /** 宿主返回的 APP 信息快照 */
    private val appInfos = HashMap<Pair<String, Int>, AppInfoBean>()
    private var mutedAppsVersion = FrameworkTool.mutedErrorAppsVersion.value

    /** APP 图标加载器 */
    private val iconLoader = AppIconLoader(this)

    /** 当前列表刷新请求，忽略较早返回的数据 */
    private var refreshRequestId = 0
    private var isClosingForStorage = false

    /** 手动刷新被更新的请求替换后仍在本次提交时回顶 */
    private var pendingScrollToTop = false

    /** 回调适配器改变 */
    private var onChanged: ((scrollToTop: Boolean) -> Unit)? = null

    /** 全部的已忽略异常的 APP 信息 */
    private val listData = ArrayList<MutedAppBean>()

    override fun onCreate() {
        binding.titleBackIcon.setOnClickListener { onBackPressed() }
        binding.swipeRefreshLayout.setOnRefreshListener {
            binding.swipeRefreshLayout.isRefreshing = false
            // 刷新球收起后再请求和提交数据，避免列表通知打断收起动画
            runDelayed(250) { refreshData(scrollToTop = true) }
        }
        iconLoader.bindScrollState(binding.listView)
        VerticalFastScroller(
            recyclerView = binding.listView,
            thumbDrawableRes = R.drawable.fast_scroll_vertical_thumb,
            trackDrawableRes = R.drawable.fast_scroll_vertical_track,
            onDraggingChanged = iconLoader::setFastScrolling
        )
        binding.unmuteAllIcon.setOnClickListener {
            showDialog {
                title = getString(R.string.notice)
                msg = getString(R.string.are_you_sure_unmute_all)
                confirmButton { FrameworkTool.unmuteAllErrorApps(context, ::onUnmuteResult) }
                cancelButton()
            }
        }
        // 设置列表元素和 Adapter
        binding.listView.bindAdapter<MutedAppItem> {
            onBindDiffer(
                areItemsTheSame = { oldItem, newItem ->
                    oldItem.app.packageName == newItem.app.packageName && oldItem.app.type == newItem.app.type &&
                        oldItem.app.userId == newItem.app.userId
                },
                areContentsTheSame = { oldItem, newItem -> oldItem == newItem }
            )
            onBindItemView<AdapterMutedAppsBinding> { binding, item, _ ->
                val bean = item.app
                iconLoader.load(binding.appIcon, bean.packageName, bean.userId)
                binding.appNameText.text = item.name
                binding.appUserIdText.isVisible = bean.userId > 0
                binding.appUserIdText.text = getString(R.string.user_id, bean.userId.toString())
                binding.muteTypeText.text = when (bean.type) {
                    MutedAppBean.MuteType.UNTIL_UNLOCKS -> getString(R.string.mute_if_unlock)
                    MutedAppBean.MuteType.UNTIL_REBOOTS -> getString(R.string.mute_if_restart)
                    MutedAppBean.MuteType.TIMED -> timedMuteText(bean.expiresAt)
                }
                binding.unmuteButton.setOnClickListener { FrameworkTool.unmuteErrorApp(this@MutedAppsActivity, bean, ::onUnmuteResult) }
            }
        }.apply {
            onChanged = { scrollToTop ->
                submitList(listData.map { bean ->
                    val name = appInfos[bean.packageName to bean.userId]?.name?.ifBlank { bean.packageName } ?: bean.packageName
                    MutedAppItem(bean, name)
                }) {
                    if (scrollToTop && isDestroyed.not()) binding.listView.smoothScrollToFirstPosition()
                }
            }
        }
        launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                FrameworkTool.mutedErrorAppsVersion.collect { version ->
                    if (mutedAppsVersion != version) refreshData(showIndicator = false)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        iconLoader.release()
    }

    override fun onResume() {
        super.onResume()
        // 执行更新
        refreshData()
    }

    private fun timedMuteText(expiresAt: Long): String {
        val now = Calendar.getInstance()
        val end = (now.clone() as Calendar).apply {
            timeInMillis += (expiresAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        }
        val label = if (now.get(Calendar.DAY_OF_YEAR) == end.get(Calendar.DAY_OF_YEAR)) R.string.mute_until_today
        else R.string.mute_until_tomorrow
        return getString(label, DateFormat.getTimeFormat(this).format(Date(end.timeInMillis)))
    }

    /** 更新列表数据，可在提交后平滑回顶 */
    private fun refreshData(scrollToTop: Boolean = false, showIndicator: Boolean = !scrollToTop) {
        if (isClosingForStorage) return
        val requestId = ++refreshRequestId
        if (scrollToTop) pendingScrollToTop = true
        mutedAppsVersion = FrameworkTool.mutedErrorAppsVersion.value
        binding.swipeRefreshLayout.isRefreshing = showIndicator
        FrameworkTool.fetchMutedErrorAppsData(context = this) { result ->
            if (isDestroyed || requestId != refreshRequestId) return@fetchMutedErrorAppsData
            val apps = result.value
            if (apps == null) {
                pendingScrollToTop = false
                binding.swipeRefreshLayout.isRefreshing = false
                showStorageFailure(result.status)
                return@fetchMutedErrorAppsData
            }
            /** 元数据返回后再提交列表，空响应保留已有快照 */
            fun submitApps() {
                binding.swipeRefreshLayout.isRefreshing = false
                val now = SystemClock.elapsedRealtime()
                listData.clear()
                listData.addAll(apps.filter { it.type != MutedAppBean.MuteType.TIMED || now < it.expiresAt })
                val shouldScrollToTop = pendingScrollToTop
                pendingScrollToTop = false
                onChanged?.invoke(shouldScrollToTop)
                binding.unmuteAllIcon.isVisible = listData.isNotEmpty()
                binding.listNoDataView.isVisible = listData.isEmpty()
            }
            val packages = apps.map { it.packageName to it.userId }.distinct()
            if (packages.isEmpty()) submitApps()
            else FrameworkTool.fetchAppInfos(this, packages) { infos ->
                if (isDestroyed || requestId != refreshRequestId) return@fetchAppInfos
                infos.forEach { appInfos[it.packageName to it.userId] = it }
                submitApps()
            }
        }
    }

    private fun onUnmuteResult(result: ReportStorageResult<Unit>) {
        if (result.status == ReportStorageResult.Status.READY) refreshData() else showStorageFailure(result.status)
    }

    private fun showStorageFailure(status: ReportStorageResult.Status) {
        if (isClosingForStorage || isFinishing || isDestroyed) return
        if (status == ReportStorageResult.Status.BUSY) {
            isClosingForStorage = true
            showReportStorageNotice(status, ::finish)
        } else showReportStorageNotice(status)
    }
}