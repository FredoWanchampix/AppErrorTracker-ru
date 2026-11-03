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
 * This file is created by fankes on 2022/5/7.
 */
@file:Suppress("ConstPropertyName")

package com.fankes.apperrortracker.hook.entity

import android.app.ApplicationErrorReport
import android.app.Dialog
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Message
import android.os.SystemClock
import android.os.UserHandle
import android.util.ArrayMap
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppErrorReportBean
import com.fankes.apperrortracker.bean.AppInfoBean
import com.fankes.apperrortracker.bean.ErrorDisplayBean
import com.fankes.apperrortracker.bean.MutedAppBean
import com.fankes.apperrortracker.bean.enum.AppFiltersType
import com.fankes.apperrortracker.data.AppErrorConfigData
import com.fankes.apperrortracker.data.AppErrorRecordData
import com.fankes.apperrortracker.data.ConfigData
import com.fankes.apperrortracker.data.DebugLogRecordData
import com.fankes.apperrortracker.data.enum.AppErrorConfigType
import com.fankes.apperrortracker.hook.entity.FrameworkHooker.AppErrorDialog_DataClass
import com.fankes.apperrortracker.hook.entity.FrameworkHooker.ProcessRecordClass
import com.fankes.apperrortracker.ui.activity.error.ErrorDisplayActivity
import com.fankes.apperrortracker.ui.activity.error.ErrorReportDetailActivity
import com.fankes.apperrortracker.utils.factory.appIconOf
import com.fankes.apperrortracker.utils.factory.appNameOf
import com.fankes.apperrortracker.utils.factory.isAppCanOpened
import com.fankes.apperrortracker.utils.factory.isSystemAppOf
import com.fankes.apperrortracker.utils.factory.openApp
import com.fankes.apperrortracker.utils.factory.pushNotify
import com.fankes.apperrortracker.utils.factory.toArrayList
import com.fankes.apperrortracker.utils.factory.toast
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.fankes.apperrortracker.wrapper.BuildConfigWrapper
import com.highcapable.betterandroid.system.extension.component.clipboardManager
import com.highcapable.betterandroid.system.extension.component.copy
import com.highcapable.betterandroid.system.extension.component.getInstalledPackagesOrNull
import com.highcapable.betterandroid.system.extension.component.getPackageInfoOrNull
import com.highcapable.betterandroid.system.extension.utils.AndroidVersion
import com.highcapable.betterandroid.ui.component.notification.factory.NotificationAction
import com.highcapable.betterandroid.ui.component.notification.factory.notificationManager
import com.highcapable.betterandroid.ui.extension.component.base.getDrawableCompat
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.lazyClass
import com.highcapable.yukihookapi.extension.kavaref.lazyClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import java.io.ByteArrayOutputStream
import java.util.Collections

object FrameworkHooker : YukiBaseHooker() {

    private const val APP_ERROR_TRACKER_CHANNEL_ID = "APP_ERROR_TRACKER"
    private const val APP_ERROR_TRACKER_NOTIFY_ID = 1000

    /** 复制模块自身异常堆栈的广播动作 */
    private const val ACTION_COPY_SELF_CRASH = "${BuildConfigWrapper.APPLICATION_ID}.action.COPY_SELF_CRASH"

    /** 普通错误通知的操作 */
    private const val ACTION_REOPEN_APP = "${BuildConfigWrapper.APPLICATION_ID}.action.REOPEN_APP"
    private const val ACTION_MUTE_UNTIL_UNLOCK = "${BuildConfigWrapper.APPLICATION_ID}.action.MUTE_UNTIL_UNLOCK"
    private const val ACTION_MUTE_UNTIL_RESTART = "${BuildConfigWrapper.APPLICATION_ID}.action.MUTE_UNTIL_RESTART"

    /** 通知操作携带的应用、用户和通知标识 */
    private const val EXTRA_PACKAGE_NAME = "package_name"
    private const val EXTRA_USER_ID = "user_id"
    private const val EXTRA_NOTIFICATION_TAG = "notification_tag"

    /** 最近一次模块自身崩溃的用户和堆栈 */
    @Volatile
    private var selfCrash: Pair<Int, String>? = null

    private val AppErrorsClass by lazyClass("com.android.server.am.AppErrors")
    private val AppErrorDialogClass by lazyClass("com.android.server.am.AppErrorDialog")
    private val AppErrorDialog_DataClass by lazyClass($$"com.android.server.am.AppErrorDialog$Data")
    private val ProcessRecordClass by lazyClass("com.android.server.am.ProcessRecord")
    private val WindowProcessControllerClass by lazyClass("com.android.server.wm.WindowProcessController")
    private val ActivityManagerServiceClass by lazyClassOrNull("com.android.server.am.ActivityManagerService")
    private val ActivityTaskManagerService_LocalServiceClass by lazyClassOrNull($$"com.android.server.wm.ActivityTaskManagerService$LocalService")

    private val PackageListClass by lazyClassOrNull(
        VariousClass(
            $$"com.android.server.am.ProcessRecord$PackageList",
            "com.android.server.am.PackageList"
        )
    )
    private val ErrorDialogControllerClass by lazyClassOrNull(
        VariousClass(
            $$"com.android.server.am.ProcessRecord$ErrorDialogController",
            "com.android.server.am.ErrorDialogController"
        )
    )

    /** 已忽略错误的 APP 数组 - 直到重新解锁 */
    private var mutedErrorsIfUnlockApps = mutableSetOf<String>()

    /** 已忽略错误的 APP 数组 - 直到重新启动 */
    private var mutedErrorsIfRestartApps = mutableSetOf<String>()

    /** 崩溃时处于前台的进程 pid 数组 */
    private val foregroundCrashPids = Collections.synchronizedSet(mutableSetOf<Int>())

    /**
     * APP 进程异常数据定义类
     * @param proc [ProcessRecordClass] 实例
     * @param resultData [AppErrorDialog_DataClass] 实例 - 默认空
     */
    private class AppErrorProcessData(proc: Any?, resultData: Any? = null) {

        /**
         * 获取当前包列表实例
         * @return [Any] or null
         */
        private val pkgList by lazy {
            ProcessRecordClass.resolve().optional(silent = true)
                .firstMethodOrNull {
                    name = "getPkgList"
                    emptyParameters()
                }?.of(proc)?.invoke()
                ?: ProcessRecordClass.resolve().optional(silent = true)
                    .firstFieldOrNull {
                        name { it.endsWith("pkgList", true) }
                    }?.of(proc)?.get()
        }

        /**
         * 获取当前包列表数组大小
         * @return [Int]
         */
        private val pkgListSize by lazy {
            PackageListClass?.resolve()?.optional(silent = true)
                ?.firstMethodOrNull {
                    name = "size"
                    emptyParameters()
                }?.of(pkgList)?.invoke()
                ?: ProcessRecordClass.resolve().optional(silent = true)
                    .firstFieldOrNull { name = "pkgList" }
                    ?.of(proc)?.get<ArrayMap<*, *>>()?.size ?: -1
        }

        /**
         * 获取当前 pid 信息
         * @return [Int]
         */
        val pid by lazy {
            ProcessRecordClass.resolve().optional()
                .firstFieldOrNull {
                    name { it == "mPid" || it == "pid" }
                    superclass()
                }?.of(proc)?.get<Int>() ?: 0
        }

        /**
         * 获取当前用户 ID 信息
         * @return [Int]
         */
        val userId by lazy {
            ProcessRecordClass.resolve().optional()
                .firstFieldOrNull {
                    name = "userId"
                    superclass()
                }
                ?.of(proc)?.get<Int>() ?: 0
        }

        /**
         * 获取当前 APP 信息
         * @return [ApplicationInfo] or null
         */
        val appInfo by lazy {
            ProcessRecordClass.resolve().optional()
                .firstFieldOrNull {
                    name = "info"
                    superclass()
                }
                ?.of(proc)?.get<ApplicationInfo>()
        }

        /**
         * 获取当前进程名称
         * @return [String]
         */
        val processName by lazy {
            ProcessRecordClass.resolve().optional()
                .firstFieldOrNull {
                    name = "processName"
                    superclass()
                }
                ?.of(proc)?.get<String>() ?: ""
        }

        /**
         * 获取当前 APP、进程 包名
         * @return [String]
         */
        val packageName = appInfo?.packageName ?: processName

        /**
         * 获取当前进程是否为可被启动的 APP - 非框架 APP
         * @return [Boolean]
         */
        val isActualApp = pkgListSize == 1 && appInfo != null

        /**
         * 获取当前进程是否为主进程
         * @return [Boolean]
         */
        val isMainProcess = packageName == processName

        /**
         * 获取当前进程是否有可见的 Activity
         *
         * 系统处理崩溃时会先结束该进程的 Activity，所以必须在 handleAppCrashInActivityController 中提前记录
         * @return [Boolean]
         */
        val hasVisibleActivities by lazy {
            ProcessRecordClass.resolve().optional()
                .firstFieldOrNull {
                    name = "mWindowProcessController"
                    superclass()
                }?.of(proc)?.get()?.let {
                    WindowProcessControllerClass.resolve().optional()
                        .firstMethodOrNull {
                            name = "hasVisibleActivities"
                            emptyParameters()
                        }?.of(it)?.invoke<Boolean>()
                } ?: false
        }

        /**
         * 获取当前进程是否短时内重复崩溃
         * @return [Boolean]
         */
        val isRepeatingCrash by lazy {
            resultData?.let {
                AppErrorDialog_DataClass.resolve().optional()
                    .firstFieldOrNull { name = "repeating" }
                    ?.of(it)?.get<Boolean>() == true
            } ?: false
        }
    }

    /** 注册生命周期 */
    private fun registerLifecycle() {
        registerAppLifecycle {
            registerReceiver(ACTION_COPY_SELF_CRASH, exported = false) { context, _ ->
                val (userId, stackTrace) = selfCrash ?: return@registerReceiver
                // createContextAsUser 为隐藏 API，反射调用以访问崩溃进程所属用户的剪贴板
                val user = UserHandle::class.resolve().firstMethod { name = "of" }.invoke<UserHandle>(userId)
                val userContext = Context::class.resolve().firstMethod {
                    name = "createContextAsUser"
                    parameters(UserHandle::class, Int::class)
                }.of(context).invoke<Context>(user, 0) ?: return@registerReceiver
                userContext.clipboardManager.copy(stackTrace, module.resources.getString(R.string.copy_error_stack))
                context.notificationManager.cancel(APP_ERROR_TRACKER_NOTIFY_ID)
                context.toast(module.resources.getString(R.string.copied))
            }
            registerReceiver(IntentFilter().apply {
                addAction(ACTION_REOPEN_APP)
                addAction(ACTION_MUTE_UNTIL_UNLOCK)
                addAction(ACTION_MUTE_UNTIL_RESTART)
                addDataScheme("apperrortracker")
            }, exported = false) { context, intent ->
                val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: return@registerReceiver
                val userId = intent.getIntExtra(EXTRA_USER_ID, 0)
                val notificationTag = intent.getStringExtra(EXTRA_NOTIFICATION_TAG) ?: return@registerReceiver
                when (intent.action) {
                    ACTION_REOPEN_APP -> {
                        context.openApp(packageName, userId)
                        YLog.info("Opened \"$packageName\" --user $userId")
                    }
                    ACTION_MUTE_UNTIL_UNLOCK -> {
                        mutedErrorsIfUnlockApps.add(packageName)
                        YLog.info("Muted \"$packageName\" until unlocks")
                        context.toast(module.resources.getString(R.string.mute_if_unlock_tip, context.appNameOf(packageName).ifBlank { packageName }))
                    }
                    ACTION_MUTE_UNTIL_RESTART -> {
                        mutedErrorsIfRestartApps.add(packageName)
                        YLog.info("Muted \"$packageName\" until restarts")
                        context.toast(module.resources.getString(R.string.mute_if_restart_tip, context.appNameOf(packageName).ifBlank { packageName }))
                    }
                }
                context.notificationManager.cancel(notificationTag, 0)
            }
            // 解锁后清空已记录的忽略错误 APP
            registerReceiver(Intent.ACTION_USER_PRESENT) { _, _ -> mutedErrorsIfUnlockApps.clear() }
            // 刷新模块 Resources 缓存
            registerReceiver(Intent.ACTION_LOCALE_CHANGED) { _, _ -> module.reloadResources() }
        }
        // 启动时从本地获取异常记录数据 - 热重载后也会使用已有的 Application 再次回调
        withApplicationReady { AppErrorRecordData.init(context = it) }
        DebugLogRecordData.init()
        FrameworkTool.Host.with(instance = this) {
            onRefreshFrameworkPrefsData {
                // 必要的延迟防止 Sp 存储不刷新
                SystemClock.sleep(100)
                // 刷新存储类
                AppErrorConfigData.refresh()
                if (preferences.isAvailable.not()) YLog.warn("Cannot refreshing app errors config data, preferences is not available")
            }
            onOpenAppUsedFramework {
                hostApplication?.openApp(it.first, it.second)
                YLog.info("Opened \"${it.first}\"${it.second.takeIf { e -> e > 0 }?.let { e -> " --user $e" } ?: ""}")
            }
            onPushAppErrorReportData {
                // 进程 ID 可能被复用，取同一个进程 ID 下最新的记录
                AppErrorRecordData.allData.filter { e -> e.pid == it }.maxByOrNull { e -> e.timestamp } ?: run {
                    YLog.warn("Cannot received crash application data --pid $it")
                    AppErrorReportBean()
                }
            }
            onPushAppErrorReportsData { AppErrorRecordData.allData.map { it.toSummary() }.toArrayList() }
            onPushAppErrorReportsDetailData { fileNames -> AppErrorRecordData.allData.filter { it.jsonFileName in fileNames }.toArrayList() }
            onPushAppErrorCount { AppErrorRecordData.allData.size }
            onRemoveAppErrorReportsData {
                YLog.info("Removed ${it.size} app error reports")
                AppErrorRecordData.remove(it)
            }
            onClearAppErrorReportsData {
                YLog.info("Cleared all app error reports, size ${AppErrorRecordData.allData.size}")
                AppErrorRecordData.clearAll()
            }
            onPushDebugLogData { DebugLogRecordData.readLatest(it) }
            onClearDebugLogData { DebugLogRecordData.clearAll() }
            onMutedErrorsIfUnlock {
                mutedErrorsIfUnlockApps.add(it)
                YLog.info("Muted \"$it\" until unlocks")
            }
            onMutedErrorsIfRestart {
                mutedErrorsIfRestartApps.add(it)
                YLog.info("Muted \"$it\" until restarts")
            }
            onPushMutedErrorAppsCount { (mutedErrorsIfUnlockApps + mutedErrorsIfRestartApps).size }
            onPushMutedErrorAppsData {
                arrayListOf<MutedAppBean>().apply {
                    mutedErrorsIfUnlockApps.takeIf { it.isNotEmpty() }
                        ?.forEach { add(MutedAppBean(MutedAppBean.MuteType.UNTIL_UNLOCKS, it)) }
                    mutedErrorsIfRestartApps.takeIf { it.isNotEmpty() }
                        ?.forEach { add(MutedAppBean(MutedAppBean.MuteType.UNTIL_REBOOTS, it)) }
                }
            }
            onUnmuteErrorApp {
                when (it.type) {
                    MutedAppBean.MuteType.UNTIL_UNLOCKS -> {
                        YLog.info("Unmuted if unlocks errors app \"${it.packageName}\"")
                        mutedErrorsIfUnlockApps.remove(it.packageName)
                    }
                    MutedAppBean.MuteType.UNTIL_REBOOTS -> {
                        YLog.info("Unmuted if restarts errors app \"${it.packageName}\"")
                        mutedErrorsIfRestartApps.remove(it.packageName)
                    }
                }
            }
            onUnmuteAllErrorApps {
                YLog.info("Unmute all errors apps --unlocks ${mutedErrorsIfUnlockApps.size} --restarts ${mutedErrorsIfRestartApps.size}")
                mutedErrorsIfUnlockApps.clear()
                mutedErrorsIfRestartApps.clear()
            }
            onPushAppInfos { apps ->
                val context = hostApplication ?: error("Host application is unavailable")
                val contexts = apps.map { it.second }.distinct().associateWith { context.forUser(it) }
                ArrayList(apps.map { (packageName, userId) -> contexts.getValue(userId).queryAppInfo(packageName, userId) })
            }
            onPushAppIcon { (packageName, userId) ->
                val context = (hostApplication ?: error("Host application is unavailable")).forUser(userId)
                val icon = context.appIconOf(packageName, isReturnNullIfNotFound = true) ?: return@onPushAppIcon null
                ByteArrayOutputStream().use {
                    // 图标单独按需传输，固定像素尺寸避免原始资源过大
                    icon.toBitmap(96, 96).compress(Bitmap.CompressFormat.PNG, 100, it)
                    it.toByteArray()
                }
            }
            onPushAppListData { filters ->
                hostApplication?.forUser(filters.userId)?.let { context ->
                    (context.packageManager.getInstalledPackagesOrNull() ?: emptyList())
                        .filter { it.packageName.let { e -> e != "android" && e != BuildConfigWrapper.APPLICATION_ID } }
                        .let { info ->
                            arrayListOf<AppInfoBean>().apply {
                                if (info.isNotEmpty())
                                    (if (filters.name.isNotBlank()) info.filter {
                                        it.packageName.contains(filters.name) || context.appNameOf(it.packageName).contains(filters.name)
                                    } else info).let { result ->
                                        when (filters.type) {
                                            AppFiltersType.USER -> result.filter { context.isSystemAppOf(it.packageName, it.applicationInfo).not() }
                                            AppFiltersType.SYSTEM -> result.filter { context.isSystemAppOf(it.packageName, it.applicationInfo) }
                                            AppFiltersType.ALL -> result
                                        }
                                    }.sortedByDescending { it.lastUpdateTime }.forEach {
                                        add(AppInfoBean(
                                            name = context.appNameOf(it.packageName, it.applicationInfo).ifBlank { it.packageName },
                                            packageName = it.packageName,
                                            userId = filters.userId,
                                            isInstalled = true,
                                            isSystemApp = context.isSystemAppOf(it.packageName, it.applicationInfo)
                                        ))
                                    }
                                else YLog.warn("Fetched installed packages but got empty list")
                            }
                        }
                } ?: arrayListOf()
            }
        }
    }

    /** 为指定用户创建包查询上下文 */
    private fun Context.forUser(userId: Int): Context {
        // createContextAsUser 为隐藏 API，宿主通过反射查询对应用户的应用
        val user = UserHandle::class.resolve().firstMethod { name = "of" }.invoke<UserHandle>(userId)
        return Context::class.resolve().firstMethod {
            name = "createContextAsUser"
            parameters(UserHandle::class, Int::class)
        }.of(this).invoke<Context>(user, 0) ?: error("Cannot create context for user $userId")
    }

    /** 查询应用当前状态 */
    private fun Context.queryAppInfo(packageName: String, userId: Int): AppInfoBean {
        val info = packageManager.getPackageInfoOrNull(packageName)?.applicationInfo
            ?: return AppInfoBean(name = packageName, packageName = packageName, userId = userId)
        return AppInfoBean(
            name = appNameOf(packageName, info).ifBlank { packageName },
            packageName = packageName,
            userId = userId,
            isInstalled = (info.flags and ApplicationInfo.FLAG_INSTALLED) != 0,
            isSystemApp = isSystemAppOf(packageName, info)
        )
    }

    /**
     * 处理 APP 进程异常信息展示
     * @param context 当前实例
     */
    private fun AppErrorProcessData.handleShowAppErrorUi(context: Context) {
        /** 崩溃时是否处于前台 - 无论是否开启都要移除记录 */
        val isForeground = foregroundCrashPids.remove(pid)

        // 模块自身崩溃由 handleAppErrorReport 统一处理（通知 + 日志），这里不展示任何 UI
        if (packageName == BuildConfigWrapper.APPLICATION_ID) return

        /** 当前 APP 名称 */
        val appName = appInfo?.let { context.appNameOf(it.packageName).ifBlank { it.packageName } } ?: packageName

        /** 当前 APP 名称 (包含用户 ID) */
        val appNameWithUserId = if (userId != 0) "$appName (${module.resources.getString(R.string.user_id, userId.toString())})" else appName

        /** 崩溃标题 - 用于对话框 */
        val errorTitle = if (isRepeatingCrash)
            module.resources.getString(R.string.aerr_repeated_title, appNameWithUserId)
        else module.resources.getString(R.string.aerr_title, appNameWithUserId)

        /** 崩溃标题 (应用名称带引号) - 用于通知和 Toast */
        val errorNotifyTitle = if (isRepeatingCrash)
            module.resources.getString(R.string.aerr_notify_repeated_title, appNameWithUserId)
        else module.resources.getString(R.string.aerr_notify_title, appNameWithUserId)

        /** 重新打开选项的显示条件 - 对话框与通知保持一致 */
        val isShowReopenButton by lazy {
            isActualApp && (isRepeatingCrash.not() || ConfigData.isEnableAlwaysShowsReopenAppOptions) &&
                context.isAppCanOpened(packageName) && isMainProcess
        }

        /** 使用通知推送异常信息 */
        fun showAppErrorsWithNotify() {
            val report = AppErrorRecordData.allData.filter {
                it.pid == pid && it.userId == userId && it.packageName == packageName
            }.maxByOrNull { it.timestamp } ?: return YLog.warn("Cannot find crash report for notification --pid $pid")
            val fileName = report.jsonFileName
            // 同一用户下，一个应用的多个进程共用一条通知
            val notificationTag = "$userId:$packageName"

            /** 每个操作绑定具体报告，避免 PendingIntent 复用时覆盖其他通知的参数 */
            fun action(action: String, title: String, icon: Int) = NotificationAction(
                IconCompat.createWithBitmap(module.resources.getDrawableCompat(icon).toBitmap()), title,
                PendingIntent.getBroadcast(
                    context, 0,
                    Intent(action).setPackage(context.packageName).apply {
                        data = "apperrortracker://report/$fileName".toUri()
                        putExtra(EXTRA_PACKAGE_NAME, packageName)
                        putExtra(EXTRA_USER_ID, userId)
                        putExtra(EXTRA_NOTIFICATION_TAG, notificationTag)
                    },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            val actions = buildList {
                if (isShowReopenButton) add(action(ACTION_REOPEN_APP, module.resources.getString(R.string.notify_reopen), R.drawable.ic_baseline_refresh))
                add(action(ACTION_MUTE_UNTIL_UNLOCK, module.resources.getString(R.string.notify_mute_until_unlock), R.drawable.ic_baseline_eject))
                add(action(ACTION_MUTE_UNTIL_RESTART, module.resources.getString(R.string.notify_mute_until_restart), R.drawable.ic_baseline_eject))
            }
            context.pushNotify(
                channelId = APP_ERROR_TRACKER_CHANNEL_ID,
                channelName = module.resources.getString(R.string.app_name),
                title = errorNotifyTitle,
                content = module.resources.getString(R.string.app_errors_tip),
                icon = IconCompat.createWithBitmap(module.resources.getDrawableCompat(R.drawable.ic_notify).toBitmap()),
                largeIcon = context.appIconOf(packageName)?.toBitmap(),
                color = 0xFFFF6200.toInt(),
                intent = ErrorReportDetailActivity.intent(fileName).apply { data = fileName.toUri() },
                notificationId = 0,
                actions = actions,
                notificationTag = notificationTag
            )
        }

        /** 使用 Toast 展示异常信息 */
        fun showAppErrorsWithToast() = context.toast(errorNotifyTitle)

        /** 使用对话框展示异常信息 */
        fun showAppErrorsWithDialog() =
            ErrorDisplayActivity.start(
                context, ErrorDisplayBean(
                    pid = pid,
                    userId = userId,
                    packageName = packageName,
                    processName = processName,
                    appName = appName,
                    title = errorTitle,
                    isShowAppInfoButton = isActualApp,
                    isShowReopenButton = isShowReopenButton,
                    isShowCloseAppButton = isActualApp
                )
            )
        // 判断是否为已忽略的 APP
        if (mutedErrorsIfUnlockApps.contains(packageName) || mutedErrorsIfRestartApps.contains(packageName)) return
        // 判断是否为前台进程
        if (ConfigData.isEnableOnlyShowErrorsInFront && isForeground.not()) return
        // 判断是否为主进程
        if (isMainProcess.not() && ConfigData.isEnableOnlyShowErrorsInMain) return
        when {
            AppErrorConfigData.isAppShowingType(AppErrorConfigType.GLOBAL, packageName) -> when {
                AppErrorConfigData.isAppShowingType(AppErrorConfigType.DIALOG) -> showAppErrorsWithDialog()
                AppErrorConfigData.isAppShowingType(AppErrorConfigType.NOTIFY) -> showAppErrorsWithNotify()
                AppErrorConfigData.isAppShowingType(AppErrorConfigType.TOAST) -> showAppErrorsWithToast()
                AppErrorConfigData.isAppShowingType(AppErrorConfigType.NOTHING) -> {}
            }
            AppErrorConfigData.isAppShowingType(AppErrorConfigType.DIALOG, packageName) -> showAppErrorsWithDialog()
            AppErrorConfigData.isAppShowingType(AppErrorConfigType.NOTIFY, packageName) -> showAppErrorsWithNotify()
            AppErrorConfigData.isAppShowingType(AppErrorConfigType.TOAST, packageName) -> showAppErrorsWithToast()
            AppErrorConfigData.isAppShowingType(AppErrorConfigType.NOTHING, packageName) -> {}
        }
        // 打印错误日志
        if (isActualApp) YLog.error(
            msg = "Application \"$packageName\" ${if (isRepeatingCrash) "keeps stopping" else "has stopped"}" +
                (if (packageName != processName) " --process \"$processName\"" else "") +
                "${if (userId != 0) " --user $userId" else ""} --pid $pid"
        ) else YLog.error("Process \"$processName\" ${if (isRepeatingCrash) "keeps stopping" else "has stopped"} --pid $pid")
    }

    /**
     * 处理 APP 进程异常数据
     * @param context 当前实例
     * @param info 系统错误报告数据实例
     */
    private fun AppErrorProcessData.handleAppErrorReport(context: Context, info: ApplicationErrorReport.CrashInfo?) {
        // 模块自身崩溃不记录到历史，打印完整堆栈到日志并发送通知
        if (packageName == BuildConfigWrapper.APPLICATION_ID) {
            val stackTrace = info?.stackTrace?.trim().orEmpty()
            YLog.error(
                ("AppErrorTracker has crashed itself --package \"$packageName\" --process \"$processName\" --user $userId --pid $pid\n" +
                    stackTrace.ifBlank { "No stack trace available" }).trim()
            )
            selfCrash = userId to stackTrace
            val copyIntent = PendingIntent.getBroadcast(
                context, APP_ERROR_TRACKER_NOTIFY_ID,
                Intent(ACTION_COPY_SELF_CRASH).setPackage(context.packageName),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            context.pushNotify(
                channelId = APP_ERROR_TRACKER_CHANNEL_ID,
                channelName = module.resources.getString(R.string.app_name),
                title = module.resources.getString(R.string.app_self_crash_title),
                content = module.resources.getString(R.string.app_self_crash_content),
                icon = IconCompat.createWithBitmap(module.resources.getDrawableCompat(R.drawable.ic_notify).toBitmap()),
                color = 0xFFFF6200.toInt(),
                bigText = stackTrace,
                notificationId = APP_ERROR_TRACKER_NOTIFY_ID,
                actions = listOf(
                    NotificationAction(
                        IconCompat.createWithBitmap(module.resources.getDrawableCompat(R.drawable.ic_copy).toBitmap()),
                        module.resources.getString(R.string.copy_error_stack),
                        copyIntent
                    )
                )
            )
            return
        }
        AppErrorRecordData.add(AppErrorReportBean.clone(context, pid, userId, appInfo?.packageName, info))
        YLog.info("Received crash application data${if (userId != 0) " --user $userId" else ""} --pid $pid")
    }

    override fun onHook() {
        // 注册生命周期
        registerLifecycle()
        // 干掉原生错误对话框 - 如果有
        ErrorDialogControllerClass?.resolve()?.optional(silent = true)?.apply {
            val hasCrashDialogs = firstMethodOrNull {
                name = "hasCrashDialogs"
                emptyParameters()
            }?.hook()?.intercept(true) != null
            if (!hasCrashDialogs)
                firstConstructorOrNull {
                    parameterCount = 1
                }?.hook()?.after {
                    firstFieldOrNull { name = "mCrashDialogs" }?.of(instance)?.set(emptyList<Any>())
                }
            firstMethodOrNull {
                name = "showCrashDialogs"
                parameterCount = 1
            }?.hook()?.intercept()
        }
        // 干掉原生错误对话框 - API 30 以下
        if (AndroidVersion.isAtMost(AndroidVersion.Q)) {
            ActivityTaskManagerService_LocalServiceClass?.resolve()?.optional()?.firstMethodOrNull {
                name = "canShowErrorDialogs"
                emptyParameters()
            }?.hook()?.intercept(false)
            ActivityManagerServiceClass?.resolve()?.optional()?.firstMethodOrNull {
                name = "canShowErrorDialogs"
                emptyParameters()
            }?.hook()?.intercept(false)
        }
        // 干掉原生错误对话框 - 如果上述方法全部失效则直接结束对话框
        AppErrorDialogClass.resolve().optional(silent = true).apply {
            firstMethodOrNull {
                name = "onCreate"
                parameters(Bundle::class)
            }?.hook()?.after { instance<Dialog>().cancel() }
            firstMethodOrNull {
                name = "onStart"
                emptyParameters()
            }?.hook()?.after { instance<Dialog>().cancel() }
        }
        // 注入自定义错误对话框
        AppErrorsClass.resolve().optional().apply {
            when {
                AndroidVersion.isGreaterThan(AndroidVersion.R) -> {
                    firstMethodOrNull {
                        name = "handleAppCrashLSPB"
                        parameterCount = 6
                    }?.hook()?.after {
                        // 如果为用户终止则不展示异常
                        if ((arg(1).get<String>() ?: "") == "user-terminated") return@after
                        /** 当前实例 */
                        val context = hostApplication ?: firstFieldOrNull { name = "mContext" }?.of(instance)?.get<Context>() ?: return@after

                        /** 当前进程信息 */
                        val proc = firstArg().get() ?: return@after YLog.warn("Received but got null ProcessRecord (Show UI failed)")

                        /** 当前错误数据 */
                        val resultData = lastArg().get()
                        // 创建 APP 进程异常数据类
                        AppErrorProcessData(proc, resultData).handleShowAppErrorUi(context)
                    }
                }
                else -> {
                    firstMethodOrNull {
                        name = "handleShowAppErrorUi"
                        parameters(Message::class)
                    }?.hook()?.after {
                        /** 当前实例 */
                        val context = hostApplication ?: firstFieldOrNull { name = "mContext" }?.of(instance)?.get<Context>() ?: return@after

                        /** 当前错误数据 */
                        val resultData = firstArg().get<Message>()?.obj

                        /** 当前进程信息 */
                        val proc = AppErrorDialog_DataClass.resolve().optional().firstFieldOrNull { name = "proc" }?.of(resultData)?.get()
                        // 创建 APP 进程异常数据类
                        AppErrorProcessData(proc, resultData).handleShowAppErrorUi(context)
                    }
                }
            }
            firstMethodOrNull {
                name = "handleAppCrashInActivityController"
                returnType = Boolean::class
            }?.hook()?.after {
                /** 当前实例 */
                val context = hostApplication ?: firstFieldOrNull { name = "mContext" }?.of(instance)?.get<Context>() ?: return@after

                /** 当前进程信息 */
                val proc = firstArg().get() ?: return@after YLog.warn("Received but got null ProcessRecord")
                // 创建 APP 进程异常数据类
                AppErrorProcessData(proc).apply {
                    // 此时还未结束崩溃进程的 Activity - 在这里记录是否处于前台
                    if (hasVisibleActivities) foregroundCrashPids.add(pid) else foregroundCrashPids.remove(pid)
                    handleAppErrorReport(context, arg(1).get<ApplicationErrorReport.CrashInfo?>())
                }
            }
        }
    }
}