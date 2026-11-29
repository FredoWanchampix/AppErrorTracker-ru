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
 * This file is created by fankes on 2022/5/14.
 */
@file:Suppress("SetTextI18n")

package com.fankes.apperrortracker.ui.activity.main

import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.view.View
import android.view.ViewGroup
import androidx.core.view.doOnNextLayout
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.viewpager2.widget.ViewPager2
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.ReportStorageResult
import com.fankes.apperrortracker.const.ModuleVersion
import com.fankes.apperrortracker.data.AppErrorConfigData
import com.fankes.apperrortracker.data.ConfigData
import com.fankes.apperrortracker.data.enum.AppErrorConfigType
import com.fankes.apperrortracker.data.enum.ReportShareField
import com.fankes.apperrortracker.data.factory.bind
import com.fankes.apperrortracker.databinding.ActivityMainBinding
import com.fankes.apperrortracker.databinding.PageAboutBinding
import com.fankes.apperrortracker.databinding.PageConfigBinding
import com.fankes.apperrortracker.databinding.PageHomeBinding
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.ui.activity.debug.LoggerActivity
import com.fankes.apperrortracker.ui.activity.error.ErrorReportListActivity
import com.fankes.apperrortracker.ui.activity.error.MutedAppsActivity
import com.fankes.apperrortracker.utils.factory.hideOrShowLauncherIcon
import com.fankes.apperrortracker.utils.factory.isLauncherIconShowing
import com.fankes.apperrortracker.utils.factory.navigate
import com.fankes.apperrortracker.utils.factory.openBrowser
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.factory.storageStatusMessageRes
import com.fankes.apperrortracker.utils.factory.toast
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.fankes.apperrortracker.utils.tool.GithubReleaseTool
import com.fankes.apperrortracker.wrapper.BuildConfigWrapper
import com.fankes.projectpromote.ProjectPromote
import com.highcapable.betterandroid.system.extension.utils.AndroidVersion
import com.highcapable.betterandroid.ui.component.adapter.factory.bindAdapter
import com.highcapable.betterandroid.ui.component.adapter.viewholder.delegate.base.ViewHolderDelegate
import com.highcapable.betterandroid.ui.extension.component.base.getColorCompat
import com.highcapable.betterandroid.ui.extension.component.launch
import com.highcapable.betterandroid.ui.extension.component.runDelayed
import com.highcapable.betterandroid.ui.extension.insets.factory.removeWindowInsetsListener
import com.highcapable.betterandroid.ui.extension.view.animate
import com.highcapable.betterandroid.ui.extension.view.walkThroughChildren
import com.highcapable.yukihookapi.YukiHook
import com.highcapable.yukihookapi.runtime.YukiHookRuntime
import kotlinx.coroutines.Job

class MainActivity : BaseActivity<ActivityMainBinding>() {

    companion object {

        private const val GITHUB_PROFILE_URL = "https://github.com/fankes"
        private const val GITHUB_REPO_URL = "https://github.com/KitsunePie/AppErrorTracker"
        private const val TELEGRAM_CI_URL = "https://t.me/AppErrorTracker_CI"
        private const val TELEGRAM_OFFICIAL_CHANNEL_URL = "https://t.me/AppErrorTracker"
        private const val TELEGRAM_CHANNEL_URL = "https://t.me/XiaofangDaily"
        private const val TELEGRAM_GROUP_URL = "https://t.me/XiaofangInternet"
        private const val QQ_GROUP_URL = "https://qm.qq.com/cgi-bin/qm/qr?k=dp2h5YhWiga9WWb_Oh7kSHmx01X8I8ii&jump_from=webapi&authKey=Za5CaFP0lk7+Zgsk2KpoBD7sSaYbeXbsDgFjiWelOeH4VSionpxFJ7V0qQBSqvFM"
        private const val QQ_CHANNEL_URL = "https://pd.qq.com/s/44gcy28h"
        private const val COOLAPK_PROFILE_URL = "https://www.coolapk.com/u/876977"
        private const val COOLAPK_PACKAGE_NAME = "com.coolapk.market"
        private const val AFDIAN_URL = "https://afdian.com/a/fankes"
        private const val BETTERANDROID_URL = "https://github.com/BetterAndroid/BetterAndroid"
        private const val YUKIHOOK_URL = "https://github.com/HighCapable/YukiHook"
        private const val KAVAREF_URL = "https://github.com/HighCapable/KavaRef"

        /** 系统版本 */
        private val systemVersion = "${AndroidVersion.name} (API ${AndroidVersion.code}) ${Build.DISPLAY}"

        /** 模块是否有效 */
        var isModuleValied = false
    }

    private val homeBinding by lazy { PageHomeBinding.inflate(layoutInflater, binding.mainViewPager, false) }
    private val configBinding by lazy { PageConfigBinding.inflate(layoutInflater, binding.mainViewPager, false) }
    private val aboutBinding by lazy { PageAboutBinding.inflate(layoutInflater, binding.mainViewPager, false) }

    private var historyStatus: ReportStorageResult.Status? = null
    private var historyCountRequestId = 0

    override val showSplashScreen = true

    override fun onCreate() {
        initPager()
        initHomeInfo()
        initListeners()
        launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                FrameworkTool.mutedErrorAppsVersion.collect {
                    if (isModuleValied) refreshMutedAppsCount()
                }
            }
        }
        launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                FrameworkTool.appErrorReportsVersion.collect { if (isModuleValied) refreshHistoryCount() }
            }
        }
        if (YukiHook.Status.runtime == YukiHookRuntime.LIBXPOSED) {
            var unavailableJob: Job? = null
            YukiHook.Status.observeFrameworkService(lifecycle) { available ->
                // 第一次回调可能是 false，稍后连上会再回调 true，所以 false 先等一会
                unavailableJob?.cancel()
                if (available) onCreate(available = true)
                else unavailableJob = runDelayed(500) { onCreate(available = false) }
            }
        } else onCreate(available = true)
    }

    override fun onResume() {
        super.onResume()
        refreshTemplateSummary()
        checkModuleStatus()
    }

    private fun onCreate(available: Boolean) {
        initConfigBindings(available)
        // Application 启动时框架服务还未连接，这时读到的应用配置是空的，需要在连接后重新读取
        AppErrorConfigData.refresh()
        refreshTemplateSummary()
        // 推广、恰饭
        if (available && YukiHook.Status.isModuleActive && ConfigData.isShowProjectPromotion) afterStartup {
            ProjectPromote.show(activity = this, ModuleVersion.toString())
        }
        // 显示开发者提示
        if (ConfigData.isShowDeveloperNotice) afterStartup {
            showDialog {
                title = getString(R.string.developer_notice)
                msg = getString(R.string.developer_notice_tip)
                confirmButton(getString(R.string.got_it)) { ConfigData.isShowDeveloperNotice = false }
                onCancel { ConfigData.isShowDeveloperNotice = false }
                noCancelableOnTouchOutside()
            }
        }
        checkModuleStatus()
        callStartupReady()
    }

    /** 初始化底栏和页面 (主页 | 配置 | 关于) */
    private fun initPager() {
        // 根布局已由 SystemBarsController 处理边距，避免底栏重复追加导航栏高度
        binding.mainBottomNav.removeWindowInsetsListener()
        val pages = listOf(homeBinding.root, configBinding.root, aboutBinding.root)
        val navIds = listOf(R.id.nav_home, R.id.nav_config, R.id.nav_about)
        // ViewPager2 不允许页面的布局动画影响父层级，否则滑动时可能抛出异常
        pages.forEach { page ->
            page.walkThroughChildren().filterIsInstance<ViewGroup>().forEach { it.layoutTransition?.setAnimateParentHierarchy(false) }
        }
        // 每个页面使用独立类型并常驻，保留现有绑定和页面状态
        binding.mainViewPager.offscreenPageLimit = pages.lastIndex
        binding.mainViewPager.bindAdapter<View> {
            onBindData { pages }
            onBindViewType { _, position -> position }
            pages.forEachIndexed { index, page ->
                onBindItemView(
                    delegate = object : ViewHolderDelegate<View>() {
                        override fun create(context: Context, parent: ViewGroup?) = page
                        override fun getView(instance: View) = instance
                    },
                    viewType = index
                )
            }
        }
        binding.mainViewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                binding.mainBottomNav.selectedItemId = navIds[position]
            }
        })
        binding.mainBottomNav.setOnItemSelectedListener {
            binding.mainViewPager.currentItem = navIds.indexOf(it.itemId)
            true
        }
        // 重复点击当前页面的底栏图标时平滑回到顶部
        binding.mainBottomNav.setOnItemReselectedListener { pages[navIds.indexOf(it.itemId)].smoothScrollTo(0, 0) }
    }

    /** 初始化主页的版本信息 */
    private fun initHomeInfo() {
        // 仅 Legacy 版本显示缎带
        homeBinding.mainTextLegacy.isVisible = BuildConfigWrapper.isLegacy
        // 检查更新
        GithubReleaseTool.checkingForUpdate(context = this, ModuleVersion.NAME) { version, function ->
            homeBinding.mainTextReleaseVersion.apply {
                text = getString(R.string.click_to_update, version)
                isVisible = true
                setOnClickListener { function() }
            }
        }
        // 设置 CI 自动构建标识
        if (ModuleVersion.isCiMode)
            homeBinding.mainTextReleaseVersion.apply {
                text = "CI ${ModuleVersion.GITHUB_COMMIT_ID}"
                isVisible = true
                setOnClickListener {
                    showDialog {
                        title = getString(R.string.ci_notice_dialog_title)
                        msg = getString(R.string.ci_notice_dialog_content, ModuleVersion.GITHUB_COMMIT_ID)
                        confirmButton(getString(R.string.got_it))
                    }
                }
            }
        homeBinding.mainTextVersion.text = "${ModuleVersion.NAME} (${ModuleVersion.CODE})"
        homeBinding.mainTextSystemVersion.text = "Android $systemVersion"
    }

    /**
     * 初始化读写偏好设置的开关绑定
     *
     * YukiHook 在 modern 下需要连接框架服务后才会装载偏好设置，否则读到的是回退的私有存储，所以必须在框架服务回调后调用
     * @param isAvailable 框架服务是否就绪
     */
    private fun initConfigBindings(isAvailable: Boolean) {
        configBinding.onlyShowErrorsInFrontSwitch.bind(ConfigData.ENABLE_ONLY_SHOW_ERRORS_IN_FRONT)
        configBinding.onlyShowErrorsInMainProcessSwitch.bind(ConfigData.ENABLE_ONLY_SHOW_ERRORS_IN_MAIN)
        configBinding.autoMuteCrashFloodsSwitch.bind(ConfigData.ENABLE_AUTO_MUTE_CRASH_FLOODS) {
            onChanged { FrameworkTool.refreshFrameworkPrefsData(this@MainActivity) }
        }
        configBinding.recordUnreportedErrorsSwitch.bind(ConfigData.ENABLE_RECORD_UNREPORTED_ERRORS) {
            onChanged { FrameworkTool.refreshFrameworkPrefsData(this@MainActivity) }
        }
        configBinding.autoPrintErrorStackToLogcatSwitch.bind(ConfigData.ENABLE_AUTO_PRINT_ERROR_STACK_TO_LOGCAT) {
            onChanged { FrameworkTool.refreshFrameworkPrefsData(this@MainActivity) }
        }
        configBinding.alwaysShowsReopenAppOptionsSwitch.bind(ConfigData.ENABLE_ALWAYS_SHOWS_REOPEN_APP_OPTIONS)
        configBinding.errorsDialogPreventMisoperationSwitch.bind(ConfigData.ENABLE_PREVENT_MISOPERATION_FOR_DIALOG)
        configBinding.enableMaterial3AppErrorsDialogSwitch.bind(ConfigData.ENABLE_MATERIAL3_STYLE_APP_ERRORS_DIALOG)
        configBinding.useMarkdownReportSwitch.bind(ConfigData.USE_MARKDOWN_REPORT)
        configBinding.alwaysUseDarkStackTraceSwitch.bind(ConfigData.ALWAYS_USE_DARK_STACK_TRACE)
        listOf(
            ReportShareField.DEVICE_BRAND to configBinding.deviceBrandSwitch,
            ReportShareField.DEVICE_MODEL to configBinding.deviceModelSwitch,
            ReportShareField.SYSTEM_BUILD_ID to configBinding.systemBuildIdSwitch,
            ReportShareField.PACKAGE_NAME to configBinding.packageNameSwitch
        ).forEach { (field, button) ->
            button.text = getString(field.titleRes)
            button.isEnabled = isAvailable
            if (isAvailable) button.bind(field.preference)
        }
        configBinding.showProjectPromotionSwitch.bind(ConfigData.SHOW_PROJECT_PROMOTION)
    }

    /** 初始化按钮的点击事件，它们不依赖模块是否激活 */
    private fun initListeners() {
        configBinding.recordUnreportedErrorsContainer.isVisible = AndroidVersion.isAtLeast(AndroidVersion.O)
        configBinding.privacySettingsItem.setOnClickListener {
            val content = configBinding.privacySettingsContent
            toggleExpandableGroup(configBinding.root, content, configBinding.privacySettingsArrow)
            if (content.isVisible) content.doOnNextLayout {
                if (it.isVisible) it.requestRectangleOnScreen(Rect(0, 0, it.width, it.height), false)
            }
        }
        // 系统版本点击事件
        homeBinding.mainTextSystemVersion.setOnClickListener {
            showDialog {
                title = getString(R.string.notice)
                msg = systemVersion
                confirmButton(getString(R.string.got_it))
            }
        }
        // 功能管理按钮点击事件
        homeBinding.viewErrorReportListItem.setOnClickListener {
            whenActivated {
                if (historyStatus != ReportStorageResult.Status.BUSY) navigate<ErrorReportListActivity>()
                else FrameworkTool.fetchReportRecordingPaused(this) { paused ->
                    if (!isDestroyed && !isFinishing && paused == true) navigate<ErrorReportListActivity>()
                }
            }
        }
        homeBinding.viewMutedErrorAppsItem.setOnClickListener {
            whenActivated { if (historyStatus != ReportStorageResult.Status.BUSY) navigate<MutedAppsActivity>() }
        }
        // 管理应用配置模板按钮点击事件
        homeBinding.viewAppsConfigTemplateItem.setOnClickListener { whenActivated { navigate<ConfigureActivity>() } }
        // 调试日志按钮点击事件
        binding.titleLoggerIcon.setOnClickListener { navigate<LoggerActivity>() }
        // 重启按钮点击事件
        binding.titleRestartIcon.setOnClickListener { FrameworkTool.restartSystem(context = this) }
        // 设置桌面图标显示隐藏
        homeBinding.hideIconInLauncherSwitch.isChecked = isLauncherIconShowing.not()
        homeBinding.hideIconInLauncherSwitch.setOnCheckedChangeListener { btn, b ->
            if (btn.isPressed.not()) return@setOnCheckedChangeListener
            hideOrShowLauncherIcon(b)
        }
        // 关于页面的链接点击事件
        aboutBinding.aboutProfileItem.setOnClickListener { openBrowser(url = GITHUB_PROFILE_URL) }
        aboutBinding.aboutRepoItem.setOnClickListener { openBrowser(url = GITHUB_REPO_URL) }
        aboutBinding.linkTelegram.setOnClickListener {
            toggleExpandableGroup(aboutBinding.root, aboutBinding.linkTelegramContent, aboutBinding.linkTelegramArrow)
        }
        aboutBinding.linkQq.setOnClickListener {
            toggleExpandableGroup(aboutBinding.root, aboutBinding.linkQqContent, aboutBinding.linkQqArrow)
        }
        aboutBinding.linkTelegramCi.setOnClickListener { openBrowser(url = TELEGRAM_CI_URL) }
        aboutBinding.linkTelegramOfficialChannel.setOnClickListener { openBrowser(url = TELEGRAM_OFFICIAL_CHANNEL_URL) }
        aboutBinding.linkTelegramChannel.setOnClickListener { openBrowser(url = TELEGRAM_CHANNEL_URL) }
        aboutBinding.linkTelegramGroup.setOnClickListener { openBrowser(url = TELEGRAM_GROUP_URL) }
        aboutBinding.linkQqGroup.setOnClickListener { openBrowser(url = QQ_GROUP_URL) }
        aboutBinding.linkQqChannel.setOnClickListener { openBrowser(url = QQ_CHANNEL_URL) }
        aboutBinding.linkFollowMe.setOnClickListener {
            openBrowser(url = COOLAPK_PROFILE_URL, packageName = COOLAPK_PACKAGE_NAME, name = getString(R.string.app_coolapk))
        }
        aboutBinding.linkSupportMe.setOnClickListener { openBrowser(url = AFDIAN_URL) }
        aboutBinding.linkBetterandroid.setOnClickListener { openBrowser(url = BETTERANDROID_URL) }
        aboutBinding.linkYukihook.setOnClickListener { openBrowser(url = YUKIHOOK_URL) }
        aboutBinding.linkKavaref.setOnClickListener { openBrowser(url = KAVAREF_URL) }
    }

    /**
     * 展开或收起卡片内的设置或联系方式分组
     * @param root 执行过渡动画的页面容器
     * @param content 分组的子条目容器
     * @param arrow 分组右侧的箭头
     */
    private fun toggleExpandableGroup(root: ViewGroup, content: View, arrow: View) {
        // 默认的 AutoTransition 会先淡出再变形最后淡入，这里改为同时进行
        // 面板自身只做淡入淡出，其隐藏时保留的是旧位置，参与位移会从旧位置飘过来
        TransitionManager.beginDelayedTransition(root, TransitionSet().apply {
            duration = 200
            ordering = TransitionSet.ORDERING_TOGETHER
            addTransition(Fade())
            addTransition(ChangeBounds().excludeTarget(content, true).excludeChildren(content, true))
        })
        content.isVisible = content.isVisible.not()
        arrow.animate { rotation(if (content.isVisible) 90f else 0f) }
    }

    /** 刷新模块状态 */
    private fun refreshModuleStatus() {
        val isActive = YukiHook.Status.isModuleActive
        val isWarning = isActive && isModuleValied.not()
        homeBinding.mainLinStatus.setCardBackgroundColor(
            resources.getColorCompat(when {
                isWarning -> R.color.colorStatusWarningContainer
                isActive -> R.color.colorStatusActiveContainer
                else -> R.color.colorStatusInactiveContainer
            }, null)
        )
        homeBinding.mainImgStatus.setImageResource(
            when {
                isWarning -> R.drawable.ic_status_warn
                isActive -> R.drawable.ic_status_success
                else -> R.drawable.ic_status_error
            }
        )
        homeBinding.mainTextStatus.text = when {
            isWarning -> getString(R.string.module_not_fully_activated)
            isActive -> getString(R.string.module_is_activated)
            else -> getString(R.string.module_not_activated)
        }
        homeBinding.mainTextApiWay.isVisible = isActive
        homeBinding.mainTextApiWay.text = "Activated by ${YukiHook.Status.Executor.name} API ${YukiHook.Status.Executor.apiVersion}"
    }

    /**
     * 当模块激活后才能执行相应功能
     * @param callback 激活后回调
     */
    private inline fun whenActivated(callback: () -> Unit) {
        if (YukiHook.Status.isModuleActive) callback() else toast(getString(R.string.module_not_activated_notice))
    }

    private fun checkModuleStatus() {
        // 刷新模块状态
        refreshModuleStatus()
        // 检查模块激活状态
        FrameworkTool.checkingActivated(context = this) { isValied ->
            isModuleValied = isValied
            refreshModuleStatus()
            refreshEntryCounts()
        }
    }

    /** 刷新主页入口卡片上的数量，模块未完全激活时无法获取，显示未激活 */
    private fun refreshEntryCounts() {
        if (isModuleValied.not()) {
            historyStatus = null
            homeBinding.errorsRecordCountText.text = getString(R.string.module_not_activated)
            homeBinding.mutedErrorAppsCountText.text = getString(R.string.module_not_activated)
            return
        }
        refreshHistoryCount()
    }

    private fun refreshHistoryCount() {
        val requestId = ++historyCountRequestId
        FrameworkTool.fetchAppErrorCount(context = this) { result ->
            if (isDestroyed || !isModuleValied || requestId != historyCountRequestId) return@fetchAppErrorCount
            historyStatus = result.status
            val count = result.value
            homeBinding.errorsRecordCountText.text = when {
                count != null -> resources.getQuantityString(R.plurals.main_entry_record_count, count, count)
                result.status == ReportStorageResult.Status.BUSY -> getString(R.string.history_optimizing)
                else -> getString(result.status.storageStatusMessageRes())
            }
            if (result.status == ReportStorageResult.Status.BUSY)
                homeBinding.mutedErrorAppsCountText.text = getString(R.string.history_optimizing)
            else refreshMutedAppsCount()
        }
    }

    private fun refreshMutedAppsCount() {
        if (historyStatus == ReportStorageResult.Status.BUSY) return
        FrameworkTool.fetchMutedErrorAppsCount(context = this) { result ->
            if (isDestroyed || !isModuleValied || historyStatus == ReportStorageResult.Status.BUSY) return@fetchMutedErrorAppsCount
            val count = result.value
            homeBinding.mutedErrorAppsCountText.text = when {
                count != null -> resources.getQuantityString(R.plurals.main_entry_muted_count, count, count)
                result.status == ReportStorageResult.Status.BUSY -> getString(R.string.history_optimizing)
                else -> getString(result.status.storageStatusMessageRes())
            }
        }
    }

    /** 刷新主页应用配置模板卡片上的全局配置 */
    private fun refreshTemplateSummary() {
        val type = when {
            AppErrorConfigData.isAppShowingType(AppErrorConfigType.DIALOG) -> R.string.show_errors_dialog
            AppErrorConfigData.isAppShowingType(AppErrorConfigType.NOTIFY) -> R.string.show_errors_notify
            AppErrorConfigData.isAppShowingType(AppErrorConfigType.TOAST) -> R.string.show_errors_toast
            else -> R.string.show_nothing
        }
        val count = AppErrorConfigData.customizedAppsCount
        homeBinding.appsConfigTemplateSummaryText.text =
            if (count == 0) getString(type)
            else resources.getQuantityString(R.plurals.main_entry_template_summary, count, getString(type), count)
    }
}