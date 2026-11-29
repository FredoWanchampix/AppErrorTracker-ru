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
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.os.UserManager
import android.util.ArrayMap
import android.util.Log
import android.view.Display
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppErrorReportBean
import com.fankes.apperrortracker.bean.AppInfoBean
import com.fankes.apperrortracker.bean.AppUserBean
import com.fankes.apperrortracker.bean.ErrorDisplayBean
import com.fankes.apperrortracker.bean.MutedAppBean
import com.fankes.apperrortracker.bean.enum.AppFiltersType
import com.fankes.apperrortracker.data.AppErrorConfigData
import com.fankes.apperrortracker.data.AppErrorRecordData
import com.fankes.apperrortracker.data.ConfigData
import com.fankes.apperrortracker.data.DebugLogRecordData
import com.fankes.apperrortracker.data.enum.AppErrorConfigType
import com.fankes.apperrortracker.ui.activity.error.ErrorReportDetailActivity
import com.fankes.apperrortracker.ui.activity.error.MutedAppsActivity
import com.fankes.apperrortracker.ui.dialog.ErrorDisplayDialog
import com.fankes.apperrortracker.utils.factory.appIconOf
import com.fankes.apperrortracker.utils.factory.appNameOf
import com.fankes.apperrortracker.utils.factory.forUser
import com.fankes.apperrortracker.utils.factory.isAppCanOpened
import com.fankes.apperrortracker.utils.factory.isSystemAppOf
import com.fankes.apperrortracker.utils.factory.openApp
import com.fankes.apperrortracker.utils.factory.openSelfSetting
import com.fankes.apperrortracker.utils.factory.pushNotify
import com.fankes.apperrortracker.utils.factory.timedMuteText
import com.fankes.apperrortracker.utils.factory.toast
import com.fankes.apperrortracker.utils.tool.CrashFloodTracker
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.fankes.apperrortracker.utils.tool.UnreportedErrorRecorder
import com.fankes.apperrortracker.wrapper.BuildConfigWrapper
import com.highcapable.betterandroid.system.extension.component.clipboardManager
import com.highcapable.betterandroid.system.extension.component.copy
import com.highcapable.betterandroid.system.extension.component.getInstalledPackagesOrNull
import com.highcapable.betterandroid.system.extension.component.getPackageInfoOrNull
import com.highcapable.betterandroid.ui.component.notification.factory.NotificationAction
import com.highcapable.betterandroid.ui.component.notification.factory.notificationManager
import com.highcapable.betterandroid.ui.extension.component.base.getDrawableCompat
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.lazyClass
import com.highcapable.yukihookapi.extension.kavaref.lazyClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import java.io.ByteArrayOutputStream
import java.util.Collections
import java.util.WeakHashMap

object FrameworkHooker : YukiBaseHooker() {

    private const val APP_ERROR_TRACKER_CHANNEL_ID = "APP_ERROR_TRACKER"
    private const val APP_ERROR_TRACKER_NOTIFY_ID = 1000
    private const val APP_ERROR_FORCE_QUIT = 1

    /** 复制模块自身异常堆栈的广播动作 */
    private const val ACTION_COPY_SELF_CRASH = "${BuildConfigWrapper.APPLICATION_ID}.action.COPY_SELF_CRASH"

    /** 普通错误通知的操作 */
    private const val ACTION_REOPEN_APP = "${BuildConfigWrapper.APPLICATION_ID}.action.REOPEN_APP"
    private const val ACTION_MUTE_TIMED = "${BuildConfigWrapper.APPLICATION_ID}.action.MUTE_TIMED"
    private const val ACTION_MUTE_UNTIL_UNLOCK = "${BuildConfigWrapper.APPLICATION_ID}.action.MUTE_UNTIL_UNLOCK"
    private const val ACTION_MUTE_UNTIL_RESTART = "${BuildConfigWrapper.APPLICATION_ID}.action.MUTE_UNTIL_RESTART"

    /** 通知操作携带的应用、用户和通知标识 */
    private const val EXTRA_PACKAGE_NAME = "package_name"
    private const val EXTRA_USER_ID = "user_id"
    private const val EXTRA_NOTIFICATION_TAG = "notification_tag"

    /**
     * APP 进程异常数据定义类
     * @param proc [ProcessRecordClass] 实例
     * @param activityManager 系统 ActivityManagerService 实例，用于旧系统的活动锁
     */
    private class AppErrorProcessData(proc: Any, activityManager: Any?) {

        /**
         * 获取当前包列表数组大小
         * @return [Int]
         */
        private val pkgListSize = run {
            val pkgList = ProcessRecordClass.resolve().optional(silent = true)
                .firstMethodOrNull {
                    name = "getPkgList"
                    emptyParameters()
                }?.of(proc)?.invoke()
                ?: ProcessRecordClass.resolve().optional(silent = true)
                    .firstFieldOrNull {
                        name { it.endsWith("pkgList", true) }
                    }?.of(proc)?.get()
            if (pkgList == null) return@run -1
            if (pkgList is ArrayMap<*, *>) pkgList.size
            else PackageListClass?.resolve()?.optional(silent = true)
                ?.firstMethodOrNull {
                    name = "size"
                    emptyParameters()
                }?.of(pkgList)?.invoke<Int>() ?: -1
        }

        /**
         * 获取当前 pid 信息
         * @return [Int]
         */
        val pid = run {
            ProcessRecordClass.resolve().optional()
                .firstFieldOrNull {
                    name { it == "mPid" || it == "pid" }
                    superclass()
                }?.of(proc)?.get<Int>() ?: 0
        }

        /** 当前进程 UID，隔离进程的 UID 与 ApplicationInfo 不同 */
        val uid = ProcessRecordClass.resolve().optional().firstFieldOrNull {
            name = "uid"
            superclass()
        }?.of(proc)?.get<Int>() ?: -1

        /**
         * 获取当前用户 ID 信息
         * @return [Int]
         */
        val userId = run {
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
        val appInfo = run {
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
        val processName = run {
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

        /** 系统结束 Activity 前的可见状态，无法读取时为 null */
        val isForeground: Boolean?

        /** 崩溃进程是否有可见 Activity，未知状态不用于展示前台提醒 */
        val hasVisibleActivities: Boolean

        /** 系统清理前关联的 Activity 类名，无法确定时为空 */
        val errorActivity: String

        /** 前台使用活动所在屏幕，后台使用默认屏幕，无法确认状态时不创建系统窗口 */
        val displayId: Int?

        init {
            // 只保留现场值，不能持有会反向引用 ProcessRecord 的系统对象，否则弱引用表无法回收进程
            val windowController = ProcessRecordClass.resolve().optional(silent = true).firstFieldOrNull {
                name = "mWindowProcessController"
                superclass()
            }?.of(proc)?.get() ?: ProcessRecordClass.resolve().optional(silent = true).firstMethodOrNull {
                name = "getWindowProcessController"
                emptyParameters()
                superclass()
            }?.of(proc)?.invoke()
            val activityLock = windowController?.asResolver()?.optional(silent = true)?.firstFieldOrNull {
                name = "mAtm"
                superclass()
            }?.get()?.asResolver()?.optional(silent = true)?.firstFieldOrNull {
                name = "mGlobalLock"
                superclass()
            }?.get() ?: activityManager.takeIf { windowController == null }
            val activities = runCatching {
                val lock = checkNotNull(activityLock) { "Cannot find ActivityTaskManagerService window lock." }
                synchronized(lock) {
                    (windowController ?: proc).asResolver().optional(silent = true).firstFieldOrNull {
                        name = if (windowController != null) "mActivities" else "activities"
                        superclass()
                    }?.get<List<*>>()?.map { checkNotNull(it) { "Crash process Activity list contains a null entry" } }.also {
                        checkNotNull(it) { "Cannot find crash process Activity list." }
                    }
                }
            }.onFailure { YLog.warn("Cannot resolve crash process activities", it) }.getOrNull()
            isForeground = runCatching {
                if (windowController != null) windowController.asResolver().optional(silent = true)
                    .firstMethodOrNull {
                        name = "hasVisibleActivities"
                        emptyParameters()
                        superclass()
                    }?.invoke<Boolean>()
                else activities?.map { activityVisibility(it) }?.let { states ->
                    when {
                        true in states -> true
                        null in states -> null
                        else -> false
                    }
                }
            }.onFailure { YLog.warn("Cannot resolve crash process visibility", it) }.getOrNull()
            hasVisibleActivities = isForeground == true
            errorActivity = runCatching {
                val lock = activityLock ?: return@runCatching ""
                synchronized(lock) {
                    val candidates = activities?.filter { activity ->
                        activity.asResolver().optional(silent = true).firstFieldOrNull {
                            name = "finishing"
                            superclass()
                        }?.get<Boolean>() == false
                    }.orEmpty()
                    val visible = candidates.filter { activityVisibility(it) == true }
                    val selected = topActivity(visible.ifEmpty { candidates }, windowController != null)
                    if (selected == null) {
                        check(isForeground != true) { "Visible crash process has no resolved Activity (${activities?.size ?: -1} associated, ${candidates.size} active)" }
                        return@runCatching ""
                    }
                    val resolver = selected.asResolver().optional(silent = true)
                    val component = resolver.firstFieldOrNull {
                        name { it == "mActivityComponent" || it == "realActivity" }
                        superclass()
                    }?.get<ComponentName>()
                    component?.className ?: resolver.firstFieldOrNull {
                        name = "info"
                        superclass()
                    }?.get<ActivityInfo>()?.let { it.targetActivity ?: it.name }.orEmpty().also {
                        check(it.isNotBlank()) { "Cannot find crash Activity class name" }
                    }
                }
            }.onFailure { YLog.warn("Cannot resolve crash activity", it) }.getOrDefault("")
            displayId = when {
                uid % 100000 !in 10000 until 100000 -> null
                isForeground == false -> Display.DEFAULT_DISPLAY
                isForeground == true -> runCatching {
                    val lock = checkNotNull(activityLock) { "Cannot find crash Activity lock" }
                    synchronized(lock) {
                        val displayAreaMethod = windowController?.asResolver()?.optional(silent = true)?.firstMethodOrNull {
                            name = "getTopActivityDisplayArea"
                            emptyParameters()
                            superclass()
                        }
                        val id = if (displayAreaMethod != null) {
                            val area = checkNotNull(displayAreaMethod.invoke()) { "Crash process has no Activity display area" }
                            checkNotNull(area.asResolver().firstMethod {
                                name = "getDisplayId"
                                emptyParameters()
                                superclass()
                            }.invoke<Int>()) { "Crash Activity display area has no display ID" }
                        } else {
                            // Android 7–11 没有进程顶层活动屏幕接口，只有所有活动均属于同一已知屏幕时才能确定
                            val associated = checkNotNull((windowController ?: proc).asResolver().firstField {
                                name = if (windowController != null) "mActivities" else "activities"
                                superclass()
                            }.get<List<*>>()) { "Crash process Activity list is unavailable" }
                            check(associated.isNotEmpty()) { "Crash process has no associated Activity" }
                            associated.map { activity ->
                                activityDisplayId(checkNotNull(activity) { "Crash process Activity list contains a null entry" })
                            }.distinct().singleOrNull()
                                ?: error("Crash process Activities belong to different displays")
                        }
                        check(id >= 0) { "Crash Activity is not attached to a display: $id" }
                        id
                    }
                }.onFailure { YLog.warn("Cannot resolve crash dialog display for $processName", it) }.getOrNull()
                else -> null
            }
        }

        /** 当前进程是否短时内重复崩溃 */
        var isRepeatingCrash = false

        /** 记录入口确定的提醒方式 */
        var showingType = AppErrorConfigType.NOTHING

        /** 本次异常已被防洪拦截 */
        var isMutedByCrashFlood = false

        /** 本次异常对应的报告文件，避免通知引用同进程的其他补记记录 */
        var reportFileName = ""

        // 报告写入与系统完成崩溃处理可能以任意顺序到达主线程
        var isCrashFinalized = false
        var isReportHandled = false

        /** 两个回调均完成后才展示模块提醒 */
        fun showWhenReady(context: Context) {
            if (!isCrashFinalized || !isReportHandled || isReleased) return
            runCatching { handleShowAppErrorUi(context) }.onFailure { YLog.error("Cannot show app crash UI", it) }
        }

        private fun activityVisibility(activity: Any): Boolean? {
            val resolver = activity.asResolver().optional(silent = true)
            return resolver.firstMethodOrNull {
                name = "isVisibleRequested"
                emptyParameters()
                superclass()
            }?.invoke<Boolean>() ?: resolver.firstFieldOrNull {
                name { it == "mVisibleRequested" || it == "visible" }
                superclass()
            }?.get<Boolean>()
        }

        private fun activityDisplayId(activity: Any): Int {
            val resolver = activity.asResolver()
            val method = resolver.optional(silent = true).firstMethodOrNull {
                name = "getDisplayId"
                emptyParameters()
                superclass()
            }
            val id = if (method != null)
                checkNotNull(method.invoke<Int>()) { "Crash Activity has no display ID" }
            else {
                // Android 7 的 ActivityRecord 还没有 getDisplayId，屏幕保存在任务所属的 ActivityStack
                val task = checkNotNull(resolver.firstField { name = "task" }.get()) { "Crash Activity has no task" }
                val stack = checkNotNull(task.asResolver().firstField { name = "stack" }.get()) { "Crash Activity task has no stack" }
                checkNotNull(stack.asResolver().firstField { name = "mDisplayId" }.get<Int>()) { "Crash Activity stack has no display ID" }
            }
            check(id >= 0) { "Crash Activity is not attached to a display: $id" }
            return id
        }

        private fun topActivity(candidates: List<Any>, hasWindowController: Boolean): Any? {
            if (candidates.size <= 1) return candidates.singleOrNull()
            // 进程的 Activity 列表按关联时间追加，不代表任务栈顺序；使用窗口层级比较
            if (!hasWindowController) return null
            val attached = candidates.filter { activity ->
                activity.asResolver().optional(silent = true).firstMethodOrNull {
                    name = "getParent"
                    emptyParameters()
                    superclass()
                }?.invoke() != null
            }
            return attached.reduceOrNull { top, next ->
                val order = next.asResolver().optional(silent = true).firstMethodOrNull {
                    name = "compareTo"
                    parameterCount = 1
                    returnType = Int::class
                    superclass()
                }?.invoke<Int>(top) ?: return null
                if (order > 0) next else top
            }
        }
    }

    /** 最近一次模块自身崩溃的用户和堆栈 */
    @Volatile
    private var selfCrash: Pair<Int, String>? = null

    private val AppErrorsClass by lazyClass("com.android.server.am.AppErrors")
    private val AppErrorDialogClass by lazyClass("com.android.server.am.AppErrorDialog")
    private val AppErrorDialog_DataClass by lazyClass($$"com.android.server.am.AppErrorDialog$Data")
    private val ProcessRecordClass by lazyClass("com.android.server.am.ProcessRecord")
    private val AppErrorResultClass by lazyClass("com.android.server.am.AppErrorResult")

    private val PackageListClass by lazyClassOrNull(
        VariousClass(
            $$"com.android.server.am.ProcessRecord$PackageList",
            "com.android.server.am.PackageList"
        )
    )

    private val muteLock = Any()

    /** 已忽略错误的 APP 数组 - 直到重新解锁 */
    private val mutedErrorsIfUnlockApps = mutableSetOf<Pair<String, Int>>()

    /** 已忽略错误的 APP 数组 - 直到重新启动 */
    private val mutedErrorsIfRestartApps = mutableSetOf<Pair<String, Int>>()

    /** 系统清理进程前的崩溃快照，未进入展示流程的进程可随系统回收 */
    private val crashingProcesses = Collections.synchronizedMap(WeakHashMap<Any, AppErrorProcessData>())

    /** 仅在关联崩溃已交给模块时用一次，阻止系统重复展示错误界面 */
    private val handledCrashes = Collections.synchronizedMap(WeakHashMap<Any, Boolean>())

    private val crashFloods = CrashFloodTracker()
    private var isReleased = false
    private val expireCrashFloods = Runnable {
        synchronized(muteLock) { updateCrashFloods(SystemClock.elapsedRealtime()) }
    }

    private val hostMainHandler by lazy { Handler(Looper.getMainLooper()) }

    /** 由 [muteLock] 保护，释放后不再创建窗口宿主 */
    @Suppress("StaticFieldLeak")
    private var errorDisplayDialog: ErrorDisplayDialog? = null

    @Suppress("StaticFieldLeak")
    private var unreportedErrorRecorder: UnreportedErrorRecorder? = null

    /** 卸载模块时停止采集并移除持有采集器的引用 */
    fun release() {
        AppErrorRecordData.release()
        releaseRecorder()
        val dialog = synchronized(muteLock) {
            isReleased = true
            clearCrashFloods()
            errorDisplayDialog.also { errorDisplayDialog = null }
        }
        dialog?.dismiss()
    }

    /**
     * 系统报告与日志补记共用的异常记录、提醒方式处理入口
     * @param context 当前实例
     * @param report 异常报告
     * @param forceSilent 忽略配置模板，强制不提醒
     * @param processName 发生异常的进程名称
     * @param onRecorded 处理完成后的报告，未保存时为 null，提醒仍继续
     * @return 是否已接收本次异常
     */
    fun handleAppErrorReport(
        context: Context,
        report: AppErrorReportBean,
        forceSilent: Boolean = false,
        processName: String = report.packageName,
        onRecorded: (AppErrorReportBean?, AppErrorConfigType) -> Unit = { _, _ -> }
    ): Boolean {
        if (!AppErrorRecordData.canHandleReports) return false
        val packageName = report.packageName
        val userId = report.userId
        val pid = report.pid
        // 模块自身崩溃不记录到历史，打印完整堆栈到日志并发送通知
        if (packageName == BuildConfigWrapper.APPLICATION_ID) {
            if (forceSilent) return false
            val stackTrace = report.stackTrace.takeUnless { it == "unknown" }.orEmpty()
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
            return true
        }
        report.processName = processName
        val target = if (AppErrorConfigData.isAppShowingType(AppErrorConfigType.GLOBAL, packageName, userId)) "" else packageName
        val type = when {
            forceSilent -> AppErrorConfigType.NOTHING
            AppErrorConfigData.isAppShowingType(AppErrorConfigType.DIALOG, target, userId) -> AppErrorConfigType.DIALOG
            AppErrorConfigData.isAppShowingType(AppErrorConfigType.NOTIFY, target, userId) -> AppErrorConfigType.NOTIFY
            AppErrorConfigData.isAppShowingType(AppErrorConfigType.TOAST, target, userId) -> AppErrorConfigType.TOAST
            else -> AppErrorConfigType.NOTHING
        }
        return AppErrorRecordData.record(report) { recorded ->
            if (recorded?.isNew == true && ConfigData.isAutoPrintErrorStackToLogcatEnabled) {
                val stackTrace = checkNotNull(recorded.report).stackTrace
                // 使用能拆分长消息的重载，只写入 logcat
                if (stackTrace.isNotBlank() && stackTrace != "unknown") Log.e(YLog.Config.tag, stackTrace, null)
            }
            if (recorded?.report != null) YLog.info(
                "Received ${if (forceSilent) "supplemental" else "crash"} application data" +
                    "${if (userId != 0) " --user $userId" else ""} --pid $pid"
            )
            onRecorded(recorded?.report, type)
        }
    }

    override fun onHook() {
        // 注册生命周期
        registerLifecycle()
        AppErrorsClass.resolve().optional().apply {
            val showErrorUi = firstMethodOrNull {
                name = "handleShowAppErrorUi"
                parameters(Message::class)
            } ?: return@apply
            val makeAppCrashing = firstMethodOrNull {
                name = "makeAppCrashingLocked"
                parameters(ProcessRecordClass, String::class, String::class, String::class, AppErrorDialog_DataClass)
            } ?: return@apply
            val crashInController = firstMethodOrNull {
                name = "handleAppCrashInActivityController"
                returnType = Boolean::class
            } ?: return@apply
            val resultField = AppErrorDialog_DataClass.resolve().optional().firstFieldOrNull { name = "result" } ?: return@apply
            val repeatingField = AppErrorDialog_DataClass.resolve().optional().firstFieldOrNull { name = "repeating" } ?: return@apply
            // 部分系统构建内联了 FORCE_QUIT，字段不存在时使用系统退出清理分支对应的结果值
            val forceQuit = AppErrorDialogClass.resolve().optional(silent = true)
                .firstFieldOrNull { name = "FORCE_QUIT" }?.get<Int>() ?: APP_ERROR_FORCE_QUIT
            val setResult = AppErrorResultClass.resolve().optional().firstMethodOrNull {
                name = "set"
                parameters(Int::class)
            } ?: return@apply
            // 必要成员全部找到后才接管崩溃 UI，避免拦截后无法完成系统等待的结果
            showErrorUi.hook().before {
                val data = firstArg().get<Message>()?.obj ?: return@before
                if (handledCrashes.remove(data) != true || isReleased) return@before
                val errorResult = resultField.copy().of(data).get() ?: return@before
                setResult.copy().of(errorResult).invoke(forceQuit)
                result = null
            }
            makeAppCrashing.hook().after {
                if (hasThrowable) return@after
                val data = lastArg().get() ?: return@after
                val proc = firstArg().get() ?: return@after
                val snapshot = crashingProcesses.remove(proc) ?: return@after
                val context = hostApplication ?: firstFieldOrNull { name = "mContext" }?.of(instance)?.get<Context>() ?: return@after
                // 超出崩溃次数限制时系统直接返回 false，不再投递原生 UI 消息
                snapshot.isRepeatingCrash = result<Boolean>() == false || repeatingField.copy().of(data).get<Boolean>() == true
                handledCrashes[data] = true
                // 此回调仍在系统进程锁内，展示时只使用清理前的快照
                hostMainHandler.post {
                    snapshot.isCrashFinalized = true
                    snapshot.showWhenReady(context)
                }
            }
            crashInController.hook().before {
                if (!AppErrorRecordData.canHandleReports) return@before
                val context = hostApplication ?: firstFieldOrNull { name = "mContext" }?.of(instance)?.get<Context>() ?: return@before
                val proc = firstArg().get() ?: return@before YLog.warn("Received but got null ProcessRecord")
                // controller 可能同步结束 Activity 和清理 pid，必须在调用前保存
                val activityManager = firstFieldOrNull { name = "mService" }?.of(instance)?.get()
                val snapshot = AppErrorProcessData(proc, activityManager)
                if (snapshot.handleAppErrorReport(context, arg(1).get<ApplicationErrorReport.CrashInfo?>()))
                    crashingProcesses[proc] = snapshot
            }
        }
    }

    private fun releaseRecorder() {
        unreportedErrorRecorder?.release()
        unreportedErrorRecorder = null
    }

    private fun isManuallyMuted(packageName: String, userId: Int): Boolean {
        val app = packageName to userId
        return app in mutedErrorsIfUnlockApps || app in mutedErrorsIfRestartApps
    }

    private fun addManualMute(context: Context, packageName: String, userId: Int, untilUnlock: Boolean, appName: String) {
        synchronized(muteLock) {
            val apps = if (untilUnlock) mutedErrorsIfUnlockApps else mutedErrorsIfRestartApps
            val changed = apps.add(packageName to userId)
            val timed = crashFloods.resetApp(packageName, userId)
            if (timed != null) onTimedMutesRemoved(listOf(timed))
            else if (changed) hostMainHandler.post { FrameworkTool.Host.notifyMutedAppsChanged() }
            scheduleFloodCleanup(SystemClock.elapsedRealtime())
        }
        val message = if (untilUnlock) R.string.mute_if_unlock_tip else R.string.mute_if_restart_tip
        context.toast(module.resources.getString(message, appName))
    }

    private fun muteErrorApp(app: MutedAppBean) {
        val context = (hostApplication ?: error("Host application is unavailable")).forUser(app.userId)
        synchronized(muteLock) {
            check(!isReleased) { "Host is released" }
            if (isManuallyMuted(app.packageName, app.userId) || crashFloods.isMuted(app.packageName, app.userId, SystemClock.elapsedRealtime())) return
            when (app.type) {
                MutedAppBean.MuteType.TIMED -> addTimedManualMute(
                    context, app.packageName, app.userId, SystemClock.elapsedRealtime() + CrashFloodTracker.MUTE_DURATION_MS
                )
                MutedAppBean.MuteType.UNTIL_UNLOCKS, MutedAppBean.MuteType.UNTIL_REBOOTS -> addManualMute(
                    context, app.packageName, app.userId, app.type == MutedAppBean.MuteType.UNTIL_UNLOCKS,
                    context.appNameOf(app.packageName).ifBlank { app.packageName }
                )
            }
        }
    }

    private fun addTimedManualMute(context: Context, packageName: String, userId: Int, expiresAt: Long) {
        val muted = synchronized(muteLock) {
            val now = SystemClock.elapsedRealtime()
            if (isReleased || now >= expiresAt) return
            val previous = crashFloods.activeMutes(now).firstOrNull { it.packageName == packageName && it.userId == userId }
            val app = crashFloods.muteManually(packageName, userId, expiresAt)
            if (previous != null) onTimedMutesRemoved(listOf(previous))
            else hostMainHandler.post { FrameworkTool.Host.notifyMutedAppsChanged() }
            scheduleFloodCleanup(now)
            app
        }
        context.toast(context.timedMuteText(
            muted.expiresAt, context.appNameOf(packageName).ifBlank { packageName }, module.resources
        ))
    }

    private fun clearAutomaticCrashFloods() {
        onTimedMutesRemoved(crashFloods.clearAutomatic())
        updateCrashFloods(SystemClock.elapsedRealtime())
    }

    private fun getMutedErrorAppsData() = synchronized(muteLock) {
        val now = SystemClock.elapsedRealtime()
        updateCrashFloods(now)
        arrayListOf<MutedAppBean>().apply {
            mutedErrorsIfUnlockApps.forEach { (packageName, userId) ->
                add(MutedAppBean(MutedAppBean.MuteType.UNTIL_UNLOCKS, packageName, userId))
            }
            mutedErrorsIfRestartApps.forEach { (packageName, userId) ->
                add(MutedAppBean(MutedAppBean.MuteType.UNTIL_REBOOTS, packageName, userId))
            }
            addAll(crashFloods.activeMutes(now))
        }
    }

    private fun getMutedErrorAppsCount() = synchronized(muteLock) {
        val now = SystemClock.elapsedRealtime()
        updateCrashFloods(now)
        (mutedErrorsIfUnlockApps + mutedErrorsIfRestartApps + crashFloods.activeMutes(now).map { it.packageName to it.userId }).size
    }

    private fun unmuteErrorApp(app: MutedAppBean) {
        synchronized(muteLock) {
            val key = app.packageName to app.userId
            val removed = when (app.type) {
                MutedAppBean.MuteType.UNTIL_UNLOCKS -> mutedErrorsIfUnlockApps.remove(key)
                MutedAppBean.MuteType.UNTIL_REBOOTS -> mutedErrorsIfRestartApps.remove(key)
                MutedAppBean.MuteType.TIMED -> crashFloods.unmute(app)
            }
            if (removed) {
                if (app.type == MutedAppBean.MuteType.TIMED) onTimedMutesRemoved(listOf(app))
                else hostMainHandler.post { FrameworkTool.Host.notifyMutedAppsChanged() }
            }
            updateCrashFloods(SystemClock.elapsedRealtime())
        }
        YLog.info("Unmuted errors for \"${app.packageName}\" --user ${app.userId} --type ${app.type}")
    }

    private fun unmuteAllErrorApps() {
        synchronized(muteLock) {
            YLog.info("Unmute all errors apps --unlocks ${mutedErrorsIfUnlockApps.size} --restarts ${mutedErrorsIfRestartApps.size}")
            val changed = mutedErrorsIfUnlockApps.isNotEmpty() || mutedErrorsIfRestartApps.isNotEmpty()
            mutedErrorsIfUnlockApps.clear()
            mutedErrorsIfRestartApps.clear()
            clearCrashFloods()
            if (changed) hostMainHandler.post { FrameworkTool.Host.notifyMutedAppsChanged() }
        }
    }

    private fun scheduleFloodCleanup(now: Long) {
        hostMainHandler.removeCallbacks(expireCrashFloods)
        crashFloods.nextCleanupAt()?.let { hostMainHandler.postDelayed(expireCrashFloods, (it - now).coerceAtLeast(0L)) }
    }

    private fun updateCrashFloods(now: Long) {
        onTimedMutesRemoved(crashFloods.removeExpired(now))
        scheduleFloodCleanup(now)
    }

    private fun clearCrashFloods() {
        hostMainHandler.removeCallbacks(expireCrashFloods)
        onTimedMutesRemoved(crashFloods.clear())
    }

    private fun MutedAppBean.floodNotificationTag() = "flood:$userId:$packageName:$expiresAt"

    private fun onTimedMutesRemoved(apps: List<MutedAppBean>) {
        if (apps.isEmpty()) return
        val context = hostApplication ?: return
        hostMainHandler.post {
            apps.forEach { app ->
                runCatching { context.notificationManager.cancel(app.floodNotificationTag(), 0) }
                    .onFailure { YLog.error("Cannot cancel crash flood notification", it) }
            }
            FrameworkTool.Host.notifyMutedAppsChanged()
        }
    }

    private fun recordCrashFlood(context: Context, packageName: String, userId: Int, showingType: AppErrorConfigType): Boolean {
        val enabled = ConfigData.isAutoMuteCrashFloodsEnabled
        return synchronized(muteLock) {
            if (isReleased) return@synchronized false
            val now = SystemClock.elapsedRealtime()
            if (!enabled) {
                clearAutomaticCrashFloods()
                return@synchronized crashFloods.isMuted(packageName, userId, now)
            }
            updateCrashFloods(now)
            if (showingType == AppErrorConfigType.NOTHING || isManuallyMuted(packageName, userId)) return@synchronized false
            if (crashFloods.isMuted(packageName, userId, now)) return@synchronized true
            val muted = crashFloods.recordCrash(packageName, userId, now)
            scheduleFloodCleanup(now)
            if (muted != null) hostMainHandler.post { showCrashFloodNotification(context, muted) }
            muted != null
        }
    }

    private fun showCrashFloodNotification(context: Context, app: MutedAppBean) {
        val now = SystemClock.elapsedRealtime()
        val active = synchronized(muteLock) { !isReleased && crashFloods.isAutomaticActive(app, now) }
        if (!active) return
        FrameworkTool.Host.notifyMutedAppsChanged()
        // 与普通崩溃提醒一样，异步通知失败不得终止 system_server
        runCatching {
            val userContext = context.forUser(app.userId)
            val appName = userContext.appNameOf(app.packageName).ifBlank { app.packageName }
            val titleName = context.appNameWithUser(appName, app.userId)
            val content = module.resources.getString(R.string.crash_flood_muted_tip)
            context.notificationManager.cancel("${app.userId}:${app.packageName}", 0)
            context.pushNotify(
                channelId = APP_ERROR_TRACKER_CHANNEL_ID,
                channelName = module.resources.getString(R.string.app_name),
                title = module.resources.getString(R.string.crash_flood_muted_title, titleName),
                content = content,
                icon = IconCompat.createWithBitmap(module.resources.getDrawableCompat(R.drawable.ic_notify).toBitmap()),
                largeIcon = userContext.appIconOf(app.packageName)?.toBitmap(),
                color = 0xFFFF6200.toInt(),
                intent = MutedAppsActivity.intent().apply { data = "apperrortracker://muted/${app.floodNotificationTag()}".toUri() },
                bigText = content,
                notificationId = 0,
                notificationTag = app.floodNotificationTag(),
                timeoutAfter = (app.expiresAt - SystemClock.elapsedRealtime()).coerceAtLeast(1L)
            )
        }.onFailure { YLog.error("Cannot show crash flood notification", it) }
    }

    /** 注册生命周期 */
    private fun registerLifecycle() {
        registerAppLifecycle(throwToHostOnFailure = false) {
            registerReceiver(ACTION_COPY_SELF_CRASH, exported = false) { context, _ ->
                val (userId, stackTrace) = selfCrash ?: return@registerReceiver
                val userContext = context.forUser(userId)
                userContext.clipboardManager.copy(stackTrace, module.resources.getString(R.string.copy_error_stack))
                context.notificationManager.cancel(APP_ERROR_TRACKER_NOTIFY_ID)
                context.toast(module.resources.getString(R.string.copied))
            }
            registerReceiver(IntentFilter().apply {
                addAction(ACTION_REOPEN_APP)
                addAction(ACTION_MUTE_TIMED)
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
                    ACTION_MUTE_TIMED -> {
                        if (!AppErrorRecordData.canHandleReports) return@registerReceiver
                        addTimedManualMute(context, packageName, userId, SystemClock.elapsedRealtime() + CrashFloodTracker.MUTE_DURATION_MS)
                        YLog.info("Muted \"$packageName\" --user $userId for 3 minutes")
                    }
                    ACTION_MUTE_UNTIL_UNLOCK -> {
                        if (!AppErrorRecordData.canHandleReports) return@registerReceiver
                        addManualMute(context, packageName, userId, untilUnlock = true, context.appNameOf(packageName).ifBlank { packageName })
                        YLog.info("Muted \"$packageName\" --user $userId until unlocks")
                    }
                    ACTION_MUTE_UNTIL_RESTART -> {
                        if (!AppErrorRecordData.canHandleReports) return@registerReceiver
                        addManualMute(context, packageName, userId, untilUnlock = false, context.appNameOf(packageName).ifBlank { packageName })
                        YLog.info("Muted \"$packageName\" --user $userId until restarts")
                    }
                }
                context.notificationManager.cancel(notificationTag, 0)
            }
            // 解锁后清空已记录的忽略错误 APP
            registerReceiver(Intent.ACTION_USER_PRESENT) { _, _ ->
                synchronized(muteLock) {
                    val changed = mutedErrorsIfUnlockApps.isNotEmpty()
                    mutedErrorsIfUnlockApps.clear()
                    updateCrashFloods(SystemClock.elapsedRealtime())
                    if (changed) hostMainHandler.post { FrameworkTool.Host.notifyMutedAppsChanged() }
                }
            }
            registerReceiver(Intent.ACTION_SCREEN_ON) { _, _ ->
                synchronized(muteLock) { updateCrashFloods(SystemClock.elapsedRealtime()) }
            }
            registerReceiver(
                Intent.ACTION_SCREEN_OFF,
                @Suppress("DEPRECATION")
                Intent.ACTION_CLOSE_SYSTEM_DIALOGS,
                "android.intent.action.USER_SWITCHED",
                exported = false
            ) { _, _ ->
                synchronized(muteLock) { errorDisplayDialog }?.dismiss()
            }
            registerReceiver(IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }) { _, _ -> AppErrorRecordData.invalidateAppMetadata() }
            // 刷新模块 Resources 缓存
            registerReceiver(Intent.ACTION_LOCALE_CHANGED) { _, _ ->
                val dialog = synchronized(muteLock) { errorDisplayDialog.also { errorDisplayDialog = null } }
                dialog?.dismiss()
                module.reloadResources()
                AppErrorRecordData.invalidateAppMetadata()
            }
        }
        DebugLogRecordData.init()
        FrameworkTool.Host.with(instance = this) {
            onRefreshFrameworkPrefsData {
                // 必要的延迟防止 Sp 存储不刷新
                SystemClock.sleep(100)
                // 刷新存储类
                AppErrorConfigData.refresh()
                if (!ConfigData.isAutoMuteCrashFloodsEnabled) synchronized(muteLock) { clearAutomaticCrashFloods() }
                unreportedErrorRecorder?.refresh()
                if (preferences.isAvailable.not()) YLog.warn("Cannot refreshing config data, preferences is not available")
            }
            onReportHistoryRequest(
                appInfo = { packageName, userId ->
                    (hostApplication ?: error("Host application is unavailable")).forUser(userId).queryAppInfo(packageName, userId)
                },
                mutedApps = ::getMutedErrorAppsData,
                mutedCount = ::getMutedErrorAppsCount,
                mute = ::muteErrorApp,
                unmute = ::unmuteErrorApp,
                unmuteAll = ::unmuteAllErrorApps
            )
            onPushDebugLogData { DebugLogRecordData.readLatest(it) }
            onClearDebugLogData { DebugLogRecordData.clearAll() }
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
            onPushAppUsers { queryAppUsers() }
            onPushAppListData { filters ->
                val host = hostApplication ?: return@onPushAppListData arrayListOf()
                val userIds = if (filters.allUsers) queryAppUsers().map { it.id } else listOf(filters.userId)
                ArrayList(userIds.flatMap { userId ->
                    val context = host.forUser(userId)
                    (context.packageManager.getInstalledPackagesOrNull() ?: emptyList())
                        .filter { it.packageName.let { e -> e != "android" && e != BuildConfigWrapper.APPLICATION_ID } }
                        .let { info ->
                            arrayListOf<AppInfoBean>().apply {
                                if (info.isNotEmpty())
                                    (if (filters.name.isNotBlank()) info.filter {
                                        it.packageName.contains(filters.name) || context.appNameOf(it.packageName).contains(filters.name)
                                    } else info).let { result ->
                                        when (filters.type) {
                                            AppFiltersType.USER -> result.filter {
                                                context.isSystemAppOf(it.packageName, it.applicationInfo).not()
                                            }
                                            AppFiltersType.SYSTEM -> result.filter { context.isSystemAppOf(it.packageName, it.applicationInfo) }
                                            AppFiltersType.ALL -> result
                                        }
                                    }.sortedByDescending { it.lastUpdateTime }.forEach {
                                        add(AppInfoBean(
                                            name = context.appNameOf(it.packageName, it.applicationInfo).ifBlank { it.packageName },
                                            packageName = it.packageName,
                                            userId = userId,
                                            isInstalled = true,
                                            isSystemApp = context.isSystemAppOf(it.packageName, it.applicationInfo),
                                            firstInstallTime = it.firstInstallTime,
                                            lastUpdateTime = it.lastUpdateTime
                                        ))
                                    }
                                else YLog.warn("Fetched installed packages but got empty list")
                            }
                        }
                })
            }
        }
        withApplicationReady { context ->
            AppErrorRecordData.init(context) {
                releaseRecorder()
                unreportedErrorRecorder = UnreportedErrorRecorder(context).apply { refresh() }
            }
        }
    }

    private fun queryAppUsers(): ArrayList<AppUserBean> {
        val host = hostApplication ?: error("Host application is unavailable")
        // getUserProfiles 仅返回关联资料，getUsers 包含独立用户，名称来自系统 UserInfo
        val manager = host.getSystemService(classOf<UserManager>())
        val users = UserManager::class.resolve().firstMethod {
            name = "getUsers"
            parameters(Boolean::class)
        }.of(manager).invoke<List<Any>>(true) ?: error("Cannot query Android users")
        return ArrayList(users.map { user ->
            val resolver = user.asResolver()
            AppUserBean(
                id = resolver.firstField { name = "id" }.get<Int>() ?: error("Cannot read Android user ID"),
                name = resolver.firstField { name = "name" }.get<String>()
            )
        })
    }

    private fun Context.appNameWithUser(appName: String, userId: Int): String {
        if (userId == 0) return appName
        val userName = FrameworkTool.appUserName(this, userId, queryAppUsers(), module.resources)
        return "$appName ($userName)"
    }

    /** 查询应用当前状态 */
    private fun Context.queryAppInfo(packageName: String, userId: Int): AppInfoBean {
        val packageInfo = packageManager.getPackageInfoOrNull(packageName)
        val info = packageInfo?.applicationInfo
            ?: return AppInfoBean(name = packageName, packageName = packageName, userId = userId)
        return AppInfoBean(
            name = appNameOf(packageName, info).ifBlank { packageName },
            packageName = packageName,
            userId = userId,
            isInstalled = (info.flags and ApplicationInfo.FLAG_INSTALLED) != 0,
            isSystemApp = isSystemAppOf(packageName, info),
            firstInstallTime = packageInfo.firstInstallTime,
            lastUpdateTime = packageInfo.lastUpdateTime
        )
    }

    /**
     * 处理 APP 进程异常信息展示
     * @param context 当前实例
     */
    private fun AppErrorProcessData.handleShowAppErrorUi(context: Context) {
        // 模块自身崩溃由 handleAppErrorReport 统一处理（通知 + 日志），这里不展示任何 UI
        if (packageName == BuildConfigWrapper.APPLICATION_ID) return

        /** 当前 APP 名称 */
        val appName = appInfo?.let { context.appNameOf(it.packageName).ifBlank { it.packageName } } ?: packageName

        /** 当前 APP 名称 (包含用户名称) */
        val appNameWithUser = context.appNameWithUser(appName, userId)

        /** 崩溃标题 - 用于对话框 */
        val errorTitle = if (isRepeatingCrash)
            module.resources.getString(R.string.aerr_repeated_title, appNameWithUser)
        else module.resources.getString(R.string.aerr_title, appNameWithUser)

        /** 崩溃标题 (应用名称带引号) - 用于通知和 Toast */
        val errorNotifyTitle = if (isRepeatingCrash)
            module.resources.getString(R.string.aerr_notify_repeated_title, appNameWithUser)
        else module.resources.getString(R.string.aerr_notify_title, appNameWithUser)

        /** 重新打开选项的显示条件 - 对话框与通知保持一致 */
        val isShowReopenButton by lazy {
            isActualApp && (isRepeatingCrash.not() || ConfigData.isEnableAlwaysShowsReopenAppOptions) &&
                context.isAppCanOpened(packageName) && isMainProcess
        }

        /** 使用通知推送异常信息 */
        fun showAppErrorsWithNotify() {
            val fileName = reportFileName.takeIf { it.isNotBlank() }
            // 同一用户下，一个应用的多个进程共用一条通知
            val notificationTag = "$userId:$packageName"

            /** 每个操作绑定具体报告，避免 PendingIntent 复用时覆盖其他通知的参数 */
            fun action(action: String, title: String, icon: Int) = NotificationAction(
                IconCompat.createWithBitmap(module.resources.getDrawableCompat(icon).toBitmap()), title,
                PendingIntent.getBroadcast(
                    context, 0,
                    Intent(action).setPackage(context.packageName).apply {
                        data = "apperrortracker://report/${fileName ?: "$userId:$packageName:$pid"}".toUri()
                        putExtra(EXTRA_PACKAGE_NAME, packageName)
                        putExtra(EXTRA_USER_ID, userId)
                        putExtra(EXTRA_NOTIFICATION_TAG, notificationTag)
                    },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            val actions = buildList {
                if (isShowReopenButton)
                    add(action(ACTION_REOPEN_APP, module.resources.getString(R.string.notify_reopen), R.drawable.ic_baseline_refresh))
                else add(action(ACTION_MUTE_TIMED, module.resources.getString(R.string.notify_mute_timed), R.drawable.ic_baseline_eject))
                add(action(
                    ACTION_MUTE_UNTIL_UNLOCK, module.resources.getString(R.string.notify_mute_until_unlock), R.drawable.ic_baseline_eject
                ))
                add(action(
                    ACTION_MUTE_UNTIL_RESTART, module.resources.getString(R.string.notify_mute_until_restart), R.drawable.ic_baseline_eject
                ))
            }
            context.pushNotify(
                channelId = APP_ERROR_TRACKER_CHANNEL_ID,
                channelName = module.resources.getString(R.string.app_name),
                title = errorNotifyTitle,
                content = module.resources.getString(
                    if (fileName == null && AppErrorRecordData.isRecordingPaused) R.string.app_errors_storage_paused_tip
                    else R.string.app_errors_tip
                ),
                icon = IconCompat.createWithBitmap(module.resources.getDrawableCompat(R.drawable.ic_notify).toBitmap()),
                largeIcon = context.appIconOf(packageName)?.toBitmap(),
                color = 0xFFFF6200.toInt(),
                intent = fileName?.let { ErrorReportDetailActivity.intent(it).apply { data = it.toUri() } },
                notificationId = 0,
                actions = actions,
                notificationTag = notificationTag
            )
        }

        /** 使用 Toast 展示异常信息 */
        fun showAppErrorsWithToast() = context.toast(errorNotifyTitle)

        /** 使用对话框展示异常信息 */
        fun showAppErrorsWithDialog() = showErrorDialog(
            context, ErrorDisplayBean(
                userId = userId,
                packageName = packageName,
                processName = processName,
                appName = appName,
                title = errorTitle,
                isShowAppInfoButton = isActualApp,
                isShowReopenButton = isShowReopenButton,
                isShowCloseAppButton = isActualApp
            ), reportFileName, displayId
        )
        if (isReleased || isMutedByCrashFlood) return
        // 排队的旧提醒也不能在限时忽略生效后发出
        val muted = synchronized(muteLock) {
            val now = SystemClock.elapsedRealtime()
            isReleased || isManuallyMuted(packageName, userId) || crashFloods.isMuted(packageName, userId, now)
        }
        if (muted) return
        // 判断是否为前台进程
        if (ConfigData.isEnableOnlyShowErrorsInFront && hasVisibleActivities.not()) return
        // 判断是否为主进程
        if (isMainProcess.not() && ConfigData.isEnableOnlyShowErrorsInMain) return
        when (showingType) {
            AppErrorConfigType.DIALOG -> showAppErrorsWithDialog()
            AppErrorConfigType.NOTIFY -> showAppErrorsWithNotify()
            AppErrorConfigType.TOAST -> showAppErrorsWithToast()
            else -> {}
        }
        // 打印错误日志
        if (isActualApp) YLog.error(
            msg = "Application \"$packageName\" ${if (isRepeatingCrash) "keeps stopping" else "has stopped"}" +
                (if (packageName != processName) " --process \"$processName\"" else "") +
                "${if (userId != 0) " --user $userId" else ""} --pid $pid"
        ) else YLog.error("Process \"$processName\" ${if (isRepeatingCrash) "keeps stopping" else "has stopped"} --pid $pid")
    }

    private fun showErrorDialog(context: Context, display: ErrorDisplayBean, fileName: String, displayId: Int?) {
        val packageName = display.packageName
        val userId = display.userId
        fun isAllowed() = synchronized(muteLock) {
            !isReleased && !isManuallyMuted(packageName, userId) &&
                !crashFloods.isMuted(packageName, userId, SystemClock.elapsedRealtime())
        }
        val resources = module.resources
        fun showFailure() {
            if (isAllowed()) context.toast(resources.getString(R.string.system_dialog_creation_failed))
        }
        if (displayId != Display.DEFAULT_DISPLAY) {
            YLog.warn(
                "Cannot create system crash dialog: " +
                    "package=$packageName, user=$userId, display=$displayId, reportAvailable=${fileName.isNotBlank()}"
            )
            return showFailure()
        }
        val renderer = runCatching {
            val dialog = ErrorDisplayDialog(
                hostClassLoader = requireNotNull(hostClassLoader),
                userId = userId,
                callbackHandler = hostMainHandler,
                title = display.title,
                resources = resources
            )
            if (!dialog.canShow()) return showFailure()
            val previous = synchronized(muteLock) {
                if (isReleased) return
                errorDisplayDialog.also { errorDisplayDialog = dialog }
            }
            previous?.dismiss()
            dialog
        }.onFailure { YLog.warn("Cannot initialize system crash dialog", it) }.getOrNull() ?: return showFailure()
        renderer.show(
            display = display,
            isReportAvailable = fileName.isNotBlank(),
            isAllowed = ::isAllowed,
            onFailure = ::showFailure,
            onAction = { action, expiresAt ->
                when (action) {
                    ErrorDisplayDialog.Action.APP_INFO -> context.openSelfSetting(packageName).getOrThrow()
                    ErrorDisplayDialog.Action.REOPEN -> context.openApp(packageName, userId).getOrThrow()
                    ErrorDisplayDialog.Action.MUTE_TIMED -> addTimedManualMute(context, packageName, userId, expiresAt)
                    ErrorDisplayDialog.Action.REPORT -> context.startActivity(
                        ErrorReportDetailActivity.intent(fileName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    ErrorDisplayDialog.Action.MUTE_UNTIL_UNLOCK, ErrorDisplayDialog.Action.MUTE_UNTIL_RESTART -> {
                        val untilUnlock = action == ErrorDisplayDialog.Action.MUTE_UNTIL_UNLOCK
                        addManualMute(context, packageName, userId, untilUnlock, display.appName)
                    }
                    ErrorDisplayDialog.Action.CLOSE -> Unit
                }
            }
        )
    }

    /**
     * 处理 APP 进程异常数据
     * @param context 当前实例
     * @param info 系统错误报告数据实例
     */
    private fun AppErrorProcessData.handleAppErrorReport(context: Context, info: ApplicationErrorReport.CrashInfo?): Boolean {
        val report = AppErrorReportBean.clone(context, pid, userId, appInfo?.packageName, info).apply {
            processUid = uid
            processStartId = unreportedErrorRecorder?.processStartId(pid).orEmpty()
            isForeground = this@handleAppErrorReport.isForeground
            errorActivity = this@handleAppErrorReport.errorActivity
        }
        return handleAppErrorReport(context, report, processName = processName) { saved, type ->
            reportFileName = saved?.jsonFileName.orEmpty()
            showingType = type
            isReportHandled = true
            val appPackage = appInfo?.packageName
            if (appPackage != null && appPackage != BuildConfigWrapper.APPLICATION_ID)
                isMutedByCrashFlood = recordCrashFlood(context, appPackage, userId, showingType)
            showWhenReady(context)
        }
    }
}