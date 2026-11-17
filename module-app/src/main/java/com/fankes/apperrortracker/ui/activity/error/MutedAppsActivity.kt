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

import androidx.core.view.isVisible
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppInfoBean
import com.fankes.apperrortracker.bean.MutedAppBean
import com.fankes.apperrortracker.databinding.ActivityMutedAppsBinding
import com.fankes.apperrortracker.databinding.AdapterMutedAppsBinding
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.ui.widget.VerticalFastScroller
import com.fankes.apperrortracker.utils.factory.currentUserId
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.tool.AppIconLoader
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.highcapable.betterandroid.ui.component.adapter.factory.bindAdapter
import com.highcapable.betterandroid.ui.component.adapter.recycler.factory.smoothScrollToFirstPosition
import com.highcapable.betterandroid.ui.extension.component.runDelayed

class MutedAppsActivity : BaseActivity<ActivityMutedAppsBinding>() {

    /** 保存忽略配置和 APP 名称快照，供差分比较 */
    private data class MutedAppItem(val app: MutedAppBean, val name: String)

    /** 忽略配置没有用户字段，使用当前进程所属用户 */
    private val userId = currentUserId

    /** 宿主返回的 APP 信息快照 */
    private val appInfos = HashMap<String, AppInfoBean>()

    /** APP 图标加载器 */
    private val iconLoader = AppIconLoader(this)

    /** 当前列表刷新请求，忽略较早返回的数据 */
    private var refreshRequestId = 0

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
                confirmButton { FrameworkTool.unmuteAllErrorApps(context) { if (it) refreshData() } }
                cancelButton()
            }
        }
        // 设置列表元素和 Adapter
        binding.listView.bindAdapter<MutedAppItem> {
            onBindDiffer(
                areItemsTheSame = { oldItem, newItem -> oldItem.app.packageName == newItem.app.packageName },
                areContentsTheSame = { oldItem, newItem -> oldItem == newItem }
            )
            onBindItemView<AdapterMutedAppsBinding> { binding, item, _ ->
                val bean = item.app
                iconLoader.load(binding.appIcon, bean.packageName, userId)
                binding.appNameText.text = item.name
                binding.muteTypeText.text = when (bean.type) {
                    MutedAppBean.MuteType.UNTIL_UNLOCKS -> getString(R.string.mute_if_unlock)
                    MutedAppBean.MuteType.UNTIL_REBOOTS -> getString(R.string.mute_if_restart)
                }
                binding.unmuteButton.setOnClickListener { FrameworkTool.unmuteErrorApp(this@MutedAppsActivity, bean) { if (it) refreshData() } }
            }
        }.apply {
            onChanged = { scrollToTop ->
                submitList(listData.map { bean ->
                    val name = appInfos[bean.packageName]?.name?.ifBlank { bean.packageName } ?: bean.packageName
                    MutedAppItem(bean.copy(), name)
                }) {
                    if (scrollToTop && isDestroyed.not()) binding.listView.smoothScrollToFirstPosition()
                }
            }
        }
    }

    /** 更新列表数据，可在提交后平滑回顶 */
    private fun refreshData(scrollToTop: Boolean = false) {
        val requestId = ++refreshRequestId
        binding.swipeRefreshLayout.isRefreshing = scrollToTop.not()
        FrameworkTool.fetchMutedErrorAppsData(context = this) { apps ->
            if (isDestroyed || requestId != refreshRequestId) return@fetchMutedErrorAppsData
            if (apps == null) {
                binding.swipeRefreshLayout.isRefreshing = false
                return@fetchMutedErrorAppsData
            }
            /** 元数据返回后再提交列表，空响应保留已有快照 */
            fun submitApps() {
                binding.swipeRefreshLayout.isRefreshing = false
                listData.clear()
                listData.addAll(apps)
                onChanged?.invoke(scrollToTop)
                binding.unmuteAllIcon.isVisible = listData.isNotEmpty()
                binding.listNoDataView.isVisible = listData.isEmpty()
            }
            val packages = apps.map { it.packageName to userId }.distinct()
            if (packages.isEmpty()) submitApps()
            else FrameworkTool.fetchAppInfos(this, packages) { infos ->
                if (isDestroyed || requestId != refreshRequestId) return@fetchAppInfos
                infos.filter { it.userId == userId }.forEach { appInfos[it.packageName] = it }
                submitApps()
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
}