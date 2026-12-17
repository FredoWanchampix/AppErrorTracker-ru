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

import android.app.ActivityManager
import android.app.ApplicationErrorReport
import android.app.Dialog
import android.app.PendingIntent
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.IInterface
import android.os.Looper
import android.os.Message
import android.os.Process
import android.os.SystemClock
import android.os.UserManager
import android.provider.Settings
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
import com.fankes.apperrortracker.ui.dialog.AnrDisplayDialog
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
import com.highcapable.betterandroid.system.extension.utils.AndroidVersion
import com.highcapable.betterandroid.ui.component.notification.factory.NotificationAction
import com.highcapable.betterandroid.ui.component.notification.factory.notificationManager
import com.highcapable.betterandroid.ui.extension.component.base.getDrawableCompat
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.lazyClass
import com.highcapable.yukihookapi.extension.kavaref.lazyClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.ref.WeakReference
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap
import java.util.concurrent.Executors

object FrameworkHooker : YukiBaseHooker() {

    private const val APP_ERROR_TRACKER_CHANNEL_ID = "APP_ERROR_TRACKER"
    private const val APP_ERROR_TRACKER_NOTIFY_ID = 1000
    private const val APP_ERROR_FORCE_QUIT = 1

    private const val ANR_FORCE_CLOSE = 1
    private const val ANR_WAIT = 2
    private const val ANR_NOTIFY_ID = 1
    private const val ANR_MAX_AUTOMATIC_WAITS = 3
    private const val ANR_MAX_FAILURE_WAITS = 3
    private const val ANR_RETRY_DELAY = 5_000L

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

    private const val ACTION_CLOSE_ANR = "${BuildConfigWrapper.APPLICATION_ID}.action.CLOSE_ANR"
    private const val ACTION_MUTE_ANR = "${BuildConfigWrapper.APPLICATION_ID}.action.MUTE_ANR"
    private const val EXTRA_ANR_TOKEN = "anr_token"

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

        /** 前台使用活动所在屏幕，无可见 Activity 时使用默认屏幕，无法确认状态时不创建系统窗口 */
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
                val lock = activityLock ?: return@runCatching null
                synchronized(lock) {
                    val entries = (windowController ?: proc).asResolver().optional().firstFieldOrNull {
                        name = if (windowController != null) "mActivities" else "activities"
                        superclass()
                    }?.get<List<*>>() ?: return@synchronized null
                    if (entries.any { it == null }) null else entries.filterNotNull()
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
                    if (selected == null) return@runCatching ""
                    val resolver = selected.asResolver().optional(silent = true)
                    val component = resolver.firstFieldOrNull {
                        name { it == "mActivityComponent" || it == "realActivity" }
                        superclass()
                    }?.get<ComponentName>()
                    component?.className ?: resolver.firstFieldOrNull {
                        name = "info"
                        superclass()
                    }?.get<ActivityInfo>()?.let { it.targetActivity ?: it.name }.orEmpty()
                }
            }.onFailure { YLog.warn("Cannot resolve crash activity", it) }.getOrDefault("")
            displayId = when (isForeground) {
                false -> Display.DEFAULT_DISPLAY
                true -> runCatching {
                    val lock = activityLock ?: return@runCatching null
                    synchronized(lock) {
                        val displayAreaMethod = windowController?.asResolver()?.optional(silent = true)?.firstMethodOrNull {
                            name = "getTopActivityDisplayArea"
                            emptyParameters()
                            superclass()
                        }
                        val id = if (displayAreaMethod != null) {
                            val area = displayAreaMethod.invoke() ?: return@synchronized null
                            area.asResolver().optional().firstMethodOrNull {
                                name = "getDisplayId"
                                emptyParameters()
                                superclass()
                            }?.invoke<Int>()
                        } else {
                            // Android 7–11 没有进程顶层活动屏幕接口，只有所有活动均属于同一已知屏幕时才能确定
                            val associated = (windowController ?: proc).asResolver().optional().firstFieldOrNull {
                                name = if (windowController != null) "mActivities" else "activities"
                                superclass()
                            }?.get<List<*>>() ?: return@synchronized null
                            associated.map { activity ->
                                activityDisplayId(activity ?: return@synchronized null) ?: return@synchronized null
                            }.distinct().singleOrNull()
                        }
                        id?.takeIf { it >= 0 }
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

        private fun activityDisplayId(activity: Any): Int? {
            val resolver = activity.asResolver().optional()
            val method = resolver.optional(silent = true).firstMethodOrNull {
                name = "getDisplayId"
                emptyParameters()
                superclass()
            }
            val id = if (method != null) method.invoke<Int>()
            else {
                // Android 7 的 ActivityRecord 还没有 getDisplayId，屏幕保存在任务所属的 ActivityStack
                val task = resolver.firstFieldOrNull { name = "task" }?.get() ?: return null
                val stack = task.asResolver().optional().firstFieldOrNull { name = "stack" }?.get() ?: return null
                stack.asResolver().optional().firstFieldOrNull { name = "mDisplayId" }?.get<Int>()
            }
            return id?.takeIf { it >= 0 }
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

    /**
     * 无响应事件与对应的系统窗口、模块窗口及重试状态
     * @param process 系统进程记录
     * @param report 无响应报告
     */
    private class AnrIncident(val process: Any, val report: AppErrorReportBean) {

        /** 事件是否仍在处理 */
        @Volatile
        var active = true

        /** 系统当前持有的无响应窗口 */
        @Volatile
        var nativeDialog: Dialog? = null

        /** 当前已保存报告的文件名，未保存成功时为空 */
        var reportFileName = ""

        /** 当前模块窗口 */
        var renderer: AnrDisplayDialog? = null

        /** 正常静默策略已执行的等待次数，不包含模块展示失败重试 */
        var automaticWaits = 0

        /** 本轮是否已经执行原生等待 */
        var waited = false

        /** 当前已处理的系统展示请求，多屏窗口共用一轮 */
        var presentedRequest: AnrUiRequest? = null

        /** 当前提醒方式，限时忽略时为不提醒 */
        var showingType = AppErrorConfigType.DIALOG

        /** 当前通知的操作标识，重新发布后旧操作失效 */
        var notificationToken = 0L

        /** 展示失败后已执行的等待次数 */
        var failureWaits = 0

        /** 等待重新展示的任务 */
        var retry: Runnable? = null

        /** 是否正在等待失败重试 */
        var waitingForRetry = false

        /** 是否已发出主线程恢复探测 */
        var pingPending = false

        /** 旧系统主线程探测的当前请求 */
        var recoveryToken: AnrRecoveryToken? = null
    }

    private class AnrRecoveryToken(incident: AnrIncident, request: AnrUiRequest?, val thread: IBinder) : Binder() {
        val pid = incident.report.pid
        val uid = incident.report.processUid
        val native = WeakReference(incident.nativeDialog)
        val incident = WeakReference(incident)
        val request = WeakReference(request)
    }

    /**
     * 公共展示入口的原始请求，准备失败时保留系统数据完成有界重试
     * @param errors 系统 AppErrors 实例
     * @param service 系统 ActivityManagerService 实例
     * @param process 系统进程记录
     * @param data 系统传入的展示数据，不重建持续 ANR 的取消标识
     * @param aboveSystem 旧系统窗口层级选项
     * @param pid 请求对应的进程 ID，避免重试作用于后续进程
     */
    private class AnrUiRequest(
        val errors: Any,
        val service: Any,
        val process: Any,
        val data: Any,
        val aboveSystem: Boolean,
        val pid: Int
    ) {

        /** 请求是否仍待处理 */
        @Volatile
        var active = true

        /** 已创建的原生动作窗口，不展示原生内容 */
        @Volatile
        var nativeDialog: Dialog? = null

        /** 准备失败后已执行的等待次数 */
        var failureWaits = 0

        /** 等待重新准备的任务 */
        var retry: Runnable? = null

        /** 系统延迟控制器是否已完成本次展示决策 */
        var delayCompleted = false

        /** 系统进程锁内保存的故障包列表 */
        var packages: List<*>? = null

        /** 本次请求是否已通知系统故障监控 */
        var watchdogNotified = false
    }

    /** 最近一次模块自身崩溃的用户和堆栈 */
    @Volatile
    private var selfCrash: Pair<Int, String>? = null

    private val ActivityManagerServiceClass by lazyClass("com.android.server.am.ActivityManagerService")
    private val AppErrorsClass by lazyClass("com.android.server.am.AppErrors")
    private val AppNotRespondingDialogClass by lazyClass("com.android.server.am.AppNotRespondingDialog")
    private val MetricsLoggerClass by lazyClass("com.android.internal.logging.MetricsLogger")
    private val PackageWatchdogClass by lazyClassOrNull("com.android.server.PackageWatchdog")
    private val AppErrorDialogClass by lazyClass("com.android.server.am.AppErrorDialog")
    private val AppErrorDialog_DataClass by lazyClass($$"com.android.server.am.AppErrorDialog$Data")
    private val ProcessRecordClass by lazyClass("com.android.server.am.ProcessRecord")
    private val AppErrorResultClass by lazyClass("com.android.server.am.AppErrorResult")
    private val RemoteCallbackClass by lazyClass("android.os.RemoteCallback")
    private val RemoteCallback_OnResultListenerClass by lazyClass($$"android.os.RemoteCallback$OnResultListener")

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

    /** 主线程维护的无响应事件、诊断文件与展示准备失败次数 */
    private val anrIncidents = Collections.synchronizedMap(IdentityHashMap<Any, AnrIncident>())
    private val anrTraceFiles = IdentityHashMap<Any, File>()
    private val anrPreparationFailures = IdentityHashMap<Dialog, Int>()
    private val anrUiRequests = IdentityHashMap<Any, AnrUiRequest>()
    private val anrNotifications = mutableMapOf<Pair<String, Int>, AnrIncident>()
    private var nextAnrNotificationToken = 0L
    private var legacyAnrRecoveryAvailable = false

    private val anrTraceWorker = Executors.newSingleThreadExecutor { task -> Thread(task, "AppErrorTracker-anr-trace") }

    private val crashFloods = CrashFloodTracker()

    @Volatile
    private var isReleased = false
    private val expireCrashFloods = Runnable {
        synchronized(muteLock) { updateCrashFloods(SystemClock.elapsedRealtime()) }
    }

    private val hostMainHandler by lazy { Handler(Looper.getMainLooper()) }

    /** 独立维护无响应重试，释放时不清除其他框架任务 */
    private val anrMainHandler by lazy { Handler(Looper.getMainLooper()) }

    /** 宿主查询任务随模块卸载取消，单个查询失败不影响其他请求 */
    private val queryScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** 由 [muteLock] 保护，释放后不再创建窗口宿主 */
    @Suppress("StaticFieldLeak")
    private var errorDisplayDialog: ErrorDisplayDialog? = null

    @Suppress("StaticFieldLeak")
    private var unreportedErrorRecorder: UnreportedErrorRecorder? = null

    /** 卸载模块时停止采集、关闭窗口并停止重试 */
    fun release() {
        queryScope.cancel()
        releaseAnr()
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
                notificationResources = module.resources,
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
        val type = if (forceSilent) AppErrorConfigType.NOTHING else resolveAppShowingType(packageName, userId)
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
                val snapshot = runCatching { AppErrorProcessData(proc, activityManager) }
                    .onFailure { YLog.warn("Cannot capture crash process; keeping system handling", it) }.getOrNull() ?: return@before
                if (snapshot.handleAppErrorReport(context, arg(1).get<ApplicationErrorReport.CrashInfo?>()))
                    crashingProcesses[proc] = snapshot
            }
        }
        registerAnrHooks()
    }

    private fun resolveAppShowingType(packageName: String, userId: Int): AppErrorConfigType {
        val target = if (AppErrorConfigData.isAppShowingType(AppErrorConfigType.GLOBAL, packageName, userId)) "" else packageName
        return when {
            AppErrorConfigData.isAppShowingType(AppErrorConfigType.DIALOG, target, userId) -> AppErrorConfigType.DIALOG
            AppErrorConfigData.isAppShowingType(AppErrorConfigType.NOTIFY, target, userId) -> AppErrorConfigType.NOTIFY
            AppErrorConfigData.isAppShowingType(AppErrorConfigType.TOAST, target, userId) -> AppErrorConfigType.TOAST
            else -> AppErrorConfigType.NOTHING
        }
    }

    private fun releaseRecorder() {
        unreportedErrorRecorder?.release()
        unreportedErrorRecorder = null
    }

    private fun releaseAnr() {
        isReleased = true
        anrMainHandler.post {
            anrIncidents.values.toList().forEach { incident ->
                incident.active = false
                incident.recoveryToken = null
                cancelAnrNotification(incident)
                incident.retry?.let(anrMainHandler::removeCallbacks)
                incident.renderer?.dismiss()
                if (incident.presentedRequest === anrUiRequests[incident.process] && !incident.waited)
                    incident.waited = incident.nativeDialog?.let { sendAnrAction(it, ANR_WAIT) } == true
            }
            anrUiRequests.values.forEach { request ->
                request.active = false
                request.retry?.let(anrMainHandler::removeCallbacks)
                val incident = anrIncidents[request.process]
                if (incident == null || incident.presentedRequest !== request || !incident.waited) runCatching {
                    val sent = request.nativeDialog?.let { sendAnrAction(it, ANR_WAIT) } == true
                    if (!sent) completeAnrPreparationAction(request, close = false)
                }.onFailure { YLog.error("Cannot release common ANR request", it) }
            }
            anrUiRequests.clear()
            anrIncidents.clear()
            anrTraceFiles.clear()
            anrPreparationFailures.clear()
            anrMainHandler.removeCallbacksAndMessages(null)
        }
        anrTraceWorker.shutdown()
    }

    private fun prepareAnrUi(request: AnrUiRequest) {
        val scheduled = runCatching {
            val uiHandler = request.service.asResolver().optional().firstFieldOrNull {
                name = "mUiHandler"
                superclass()
            }?.get<Handler>() ?: return@runCatching false
            uiHandler.post {
                if (isReleased || !request.active) return@post
                val prepared = runCatching { handleShowAnrUi(request) }
                    .onFailure { YLog.error("Cannot prepare common ANR UI", it) }.getOrDefault(false)
                if (!prepared) anrMainHandler.post { handleAnrUiFailure(request) }
            }
        }.onFailure { YLog.error("Cannot schedule common ANR UI", it) }.getOrDefault(false)
        if (!scheduled) handleAnrUiFailure(request)
    }

    private fun handleShowAnrUi(request: AnrUiRequest): Boolean {
        val errors = request.errors.asResolver().optional()
        val service = request.service.asResolver().optional()
        val context = errors.firstFieldOrNull {
            name = "mContext"
            superclass()
        }?.get<Context>() ?: return false
        val process = request.process.asResolver()
        val state = process.optional(silent = true).firstFieldOrNull {
            name = "mErrorState"
            superclass()
        }?.get() ?: request.process
        val stateResolver = state.asResolver()
        val controller = stateResolver.optional(silent = true).firstMethodOrNull {
            name = "getDialogController"
            emptyParameters()
            superclass()
        }?.invoke()
        val procLock = errors.optional(silent = true).firstFieldOrNull {
            name = "mProcLock"
            superclass()
        }?.get()
        val lock = procLock ?: request.service
        var nativeToShow: Dialog? = null
        var closeProcess = false
        synchronized(lock) {
            if (isReleased || !request.active) return true
            val pid = process.optional().firstFieldOrNull {
                name { it == "mPid" || it == "pid" }
                superclass()
            }?.get<Int>() ?: return false
            if (pid != request.pid || request.pid <= 0) return true
            stateResolver.optional(silent = true).firstMethodOrNull {
                name = "setAnrData"
                parameterCount = 1
                superclass()
            }?.invoke(request.data)
            val duplicate = if (controller != null) controller.asResolver().optional().firstMethodOrNull {
                name = "hasAnrDialogs"
                emptyParameters()
                superclass()
            }?.invoke<Boolean>() ?: return false
            else {
                val dialogField = process.optional().firstFieldOrNull {
                    name = "anrDialog"
                    superclass()
                } ?: return false
                dialogField.get() != null
            }
            if (duplicate) {
                recordAnrMetric(context, -2)
                return true
            }
            val watchdog = errors.optional(silent = true).firstFieldOrNull {
                name = "mPackageWatchdog"
                superclass()
            }?.get()
            if (watchdog != null) {
                val isPersistent = process.optional().firstMethodOrNull {
                    name = "isPersistent"
                    superclass()
                }?.invoke<Boolean>()
                if (isPersistent == false) request.packages = process.optional().firstMethodOrNull {
                    name = "getPackageListWithVersionCode"
                    superclass()
                }?.invoke<List<*>>()
            }
            if (AndroidVersion.isLessThan(AndroidVersion.Q)) broadcastAnr(request.service)
            val userId = process.optional().firstFieldOrNull {
                name = "userId"
                superclass()
            }?.get<Int>() ?: return false
            val visibleUserId = errors.optional(silent = true).firstMethodOrNull {
                name = "getVisibleUserId"
                parameters(Int::class)
                superclass()
            }?.invoke<Int>(userId) ?: service.optional(silent = true).firstFieldOrNull {
                name = "mUserController"
                superclass()
            }?.get()?.asResolver()?.optional(silent = true)?.firstMethodOrNull {
                name { it == "getCurrentUserId" || it == "getCurrentUserIdLocked" }
                emptyParameters()
                superclass()
            }?.invoke<Int>() ?: userId
            val policy = service.optional(silent = true).firstFieldOrNull {
                name = "mAtmInternal"
                superclass()
            }?.get() ?: request.service
            val policyResolver = policy.asResolver()
            val canShowForUser = policyResolver.optional(silent = true).firstMethodOrNull {
                name = "canShowErrorDialogs"
                parameters(Int::class)
                superclass()
            }
            val canShow = (if (canShowForUser != null) canShowForUser.invoke<Boolean>(visibleUserId)
            else policyResolver.optional().firstMethodOrNull {
                name = "canShowErrorDialogs"
                emptyParameters()
                superclass()
            }?.invoke<Boolean>()) ?: return false
            val showBackground = if (procLock != null) {
                val getIntForUser = Settings.Secure::class.resolve().optional().firstMethodOrNull {
                    name = "getIntForUser"
                    parameters(ContentResolver::class, String::class, Int::class, Int::class)
                } ?: return false
                val value = getIntForUser.invoke<Int>(context.contentResolver, "anr_show_background", 0, visibleUserId)
                    ?: return false
                value != 0
            } else AndroidVersion.isAtLeast(AndroidVersion.N_MR1) &&
                Settings.Secure.getInt(context.contentResolver, "anr_show_background", 0) != 0
            val anrController = controller?.asResolver()?.optional(silent = true)?.firstMethodOrNull {
                name = "getAnrController"
                emptyParameters()
                superclass()
            }?.invoke()
            if (canShow || showBackground) {
                val info = process.optional().firstFieldOrNull {
                    name = "info"
                    superclass()
                }?.get<ApplicationInfo>() ?: return false
                val allowed = request.delayCompleted || anrController == null || (anrController.asResolver().optional().firstMethodOrNull {
                    name = "onAnrDelayCompleted"
                    parameters(String::class, Int::class)
                    superclass()
                }?.invoke<Boolean>(info.packageName, info.uid) ?: return false)
                request.delayCompleted = true
                if (!allowed) {
                    val setNotResponding = stateResolver.optional().firstMethodOrNull {
                        name = "setNotResponding"
                        superclass()
                    } ?: return false
                    val setReport = stateResolver.optional().firstMethodOrNull {
                        name = "setNotRespondingReport"
                        superclass()
                    } ?: return false
                    val clearDialogs = controller.asResolver().optional().firstMethodOrNull {
                        name = "clearAnrDialogs"
                        superclass()
                    } ?: return false
                    setNotResponding.invoke(false)
                    setReport.invoke(null)
                    clearDialogs.invoke()
                    anrMainHandler.post { finishAnrIncident(request.process) }
                } else {
                    // 复用系统控制器的窗口归属和屏幕选择，只拦截最后的原生展示
                    if (controller != null) {
                        val showDialogs = controller.asResolver().optional().firstMethodOrNull {
                            name = "showAnrDialogs"
                            parameterCount = 1
                            superclass()
                        } ?: return false
                        val dialogs = controller.asResolver().optional().firstFieldOrNull {
                            name = "mAnrDialogs"
                            superclass()
                        } ?: return false
                        showDialogs.invoke(request.data)
                        request.nativeDialog = dialogs.get<List<Dialog>>()?.firstOrNull()
                    } else {
                        val dialogField = process.optional().firstFieldOrNull {
                            name = "anrDialog"
                            superclass()
                        } ?: return false
                        val native = createAnrActionDialog(request, context) ?: return false
                        request.nativeDialog = native
                        dialogField.set(native)
                        nativeToShow = native
                    }
                }
            } else {
                recordAnrMetric(context, -1)
                closeProcess = true
            }
        }
        // 原生 handler、窗口展示与故障通知都不在系统进程锁内执行
        if (closeProcess) {
            if (!completeAnrPreparationAction(request, close = true)) return false
            anrMainHandler.post { finishAnrIncident(request.process) }
        } else nativeToShow?.show()
        if (!request.watchdogNotified) {
            request.watchdogNotified = true
            runCatching { notifyAnrWatchdog(request) }
                .onFailure { YLog.error("Cannot notify ANR package failure", it) }
        }
        return true
    }

    private fun createAnrActionDialog(request: AnrUiRequest, context: Context): Dialog? {
        val constructor = AppNotRespondingDialogClass.resolve().optional().firstConstructorOrNull {
            parameterCount = if (request.data is Map<*, *>) 5 else 3
        } ?: return null
        return if (request.data is Map<*, *>) constructor.createAsType(
            request.service, context, request.process, request.data["activity"], request.aboveSystem
        ) else constructor.createAsType(request.service, context, request.data)
    }

    private fun recordAnrMetric(context: Context, action: Int) {
        runCatching {
            MetricsLoggerClass.resolve().optional().firstMethodOrNull {
                name = "action"
                parameters(Context::class, Int::class, Int::class)
            }?.invoke(context, 317, action)
        }.onFailure { YLog.warn("Cannot record ANR metric", it) }
    }

    private fun broadcastAnr(service: Any) {
        runCatching {
            val resolver = service.asResolver().optional()
            val intent = Intent("android.intent.action.ANR")
            val processesReady = resolver.firstFieldOrNull {
                name = "mProcessesReady"
                superclass()
            }?.get<Boolean>() ?: return@runCatching
            if (!processesReady) intent.addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY or Intent.FLAG_RECEIVER_FOREGROUND)
            resolver.firstMethodOrNull {
                name = "broadcastIntentLocked"
                parameterCount = 16
                superclass()
            }?.invoke(null, null, intent, null, null, 0, null, null, null, -1, null, false, false, Process.myPid(), 1000, 0)
        }.onFailure { YLog.warn("Cannot broadcast ANR", it) }
    }

    private fun notifyAnrWatchdog(request: AnrUiRequest) {
        val packages = request.packages ?: return
        val watchdog = request.errors.asResolver().optional().firstFieldOrNull {
            name = "mPackageWatchdog"
            superclass()
        }?.get() ?: return
        val reason = PackageWatchdogClass?.resolve()?.optional(silent = true)?.firstFieldOrNull {
            name = "FAILURE_REASON_APP_NOT_RESPONDING"
        }?.get<Int>() ?: 4
        val method = watchdog.asResolver().optional().firstMethodOrNull {
            name { it == "notifyPackageFailure" || it == "onPackageFailure" }
            parameterCount { it == 1 || it == 2 }
            superclass()
        } ?: return
        if (method.self.parameterTypes.size == 1) method.invoke(packages) else method.invoke(packages, reason)
    }

    private fun handleAnrUiFailure(request: AnrUiRequest) {
        runCatching {
            if (isReleased || !request.active || anrUiRequests[request.process] !== request) return
            val pid = request.process.asResolver().optional().firstFieldOrNull {
                name { it == "mPid" || it == "pid" }
                superclass()
            }?.get<Int>() ?: return
            if (pid != request.pid || request.pid <= 0) return finishAnrIncident(request.process)
            val context = hostApplication ?: return
            val close = request.failureWaits >= ANR_MAX_FAILURE_WAITS
            val completed = runCatching {
                val sent = request.nativeDialog?.let { sendAnrAction(it, if (close) ANR_FORCE_CLOSE else ANR_WAIT) } == true
                sent || completeAnrPreparationAction(request, close)
            }.onFailure { YLog.error("Cannot complete common ANR failure action", it) }.getOrDefault(false)
            if (!completed) {
                YLog.error("Cannot complete common ANR failure action")
                return
            }
            context.toast(module.resources.getString(if (close) R.string.anr_dialog_failed_close else R.string.anr_dialog_failed_wait))
            request.nativeDialog = null
            if (close) {
                finishAnrIncident(request.process)
                return
            }
            request.failureWaits++
            val retry = Runnable { if (!isReleased && request.active) prepareAnrUi(request) }
            request.retry = retry
            anrMainHandler.postAtTime(retry, SystemClock.uptimeMillis() + ANR_RETRY_DELAY)
        }.onFailure { YLog.error("Cannot handle ANR failure", it) }
    }

    private fun completeAnrPreparationAction(request: AnrUiRequest, close: Boolean) = runCatching {
        // 原生窗口尚未创建时无法取得 mHandler，使用同一框架等待/结束接口完成失败处理
        val resolver = request.service.asResolver().optional()
        synchronized(request.service) {
            if (close) {
                val kill = resolver.firstMethodOrNull {
                    name = "killAppAtUsersRequest"
                    parameterCount { it == 1 || it == 2 }
                    superclass()
                } ?: return@runCatching false
                if (kill.self.parameterTypes.size == 1) kill.invoke(request.process) else kill.invoke(request.process, null)
            } else {
                val services = resolver.firstFieldOrNull {
                    name = "mServices"
                    superclass()
                }?.get() ?: return@runCatching false
                val scheduleTimeout = services.asResolver().optional().firstMethodOrNull {
                    name = "scheduleServiceTimeoutLocked"
                    superclass()
                } ?: return@runCatching false
                val procLock = resolver.optional(silent = true).firstFieldOrNull {
                    name = "mProcLock"
                    superclass()
                }?.get() ?: request.service
                synchronized(procLock) {
                    val process = request.process.asResolver().optional()
                    val state = process.optional(silent = true).firstFieldOrNull {
                        name = "mErrorState"
                        superclass()
                    }?.get()
                    val controller = (state ?: request.process).asResolver().optional(silent = true).firstMethodOrNull {
                        name = "getDialogController"
                        emptyParameters()
                        superclass()
                    }?.invoke()
                    val clearDialogs = controller?.asResolver()?.optional()?.firstMethodOrNull {
                        name = "clearAnrDialogs"
                        superclass()
                    }
                    if (controller != null && clearDialogs == null) return@runCatching false
                    val dialogField = if (controller == null) process.firstFieldOrNull {
                        name = "anrDialog"
                        superclass()
                    } ?: return@runCatching false else null
                    val reportField = if (controller == null) process.firstFieldOrNull {
                        name = "notRespondingReport"
                        superclass()
                    } ?: return@runCatching false else null
                    if (state != null) {
                        val setNotResponding = state.asResolver().optional().firstMethodOrNull {
                            name = "setNotResponding"
                            superclass()
                        } ?: return@runCatching false
                        setNotResponding.invoke(false)
                    } else {
                        val notResponding = process.firstFieldOrNull {
                            name = "notResponding"
                            superclass()
                        } ?: return@runCatching false
                        notResponding.set(false)
                    }
                    if (clearDialogs != null) clearDialogs.invoke()
                    else {
                        dialogField?.set(null)
                        reportField?.set(null)
                    }
                }
                scheduleTimeout.invoke(request.process)
            }
        }
        true
    }.onFailure { YLog.error("Cannot complete ANR preparation action", it) }.getOrDefault(false)

    private fun isAnrDialog(dialog: Dialog) = dialog.javaClass.name == AppNotRespondingDialogClass.name

    private fun recordAnrIncident(context: Context, process: Any, reason: String, diagnostics: String, activity: String): AnrIncident? {
        anrIncidents[process]?.let { return it }
        val resolver = process.asResolver().optional()
        val info = resolver.firstFieldOrNull {
            name = "info"
            superclass()
        }?.get<ApplicationInfo>() ?: return null
        val pid = resolver.firstFieldOrNull {
            name { it == "mPid" || it == "pid" }
            superclass()
        }?.get<Int>()?.takeIf { it > 0 } ?: return null
        val userId = resolver.firstFieldOrNull {
            name = "userId"
            superclass()
        }?.get<Int>() ?: return null
        val processName = resolver.firstFieldOrNull {
            name = "processName"
            superclass()
        }?.get<String>().orEmpty()
        val report = AppErrorReportBean.cloneAnr(context.forUser(userId), pid, userId, info.packageName, reason, diagnostics).apply {
            this.processName = processName
            processUid = resolver.optional().firstFieldOrNull {
                name = "uid"
                superclass()
            }?.get<Int>() ?: -1
            errorActivity = activity
            val window = resolver.optional(silent = true).firstMethodOrNull {
                name = "getWindowProcessController"
                emptyParameters()
                superclass()
            }?.invoke()
            isForeground = window?.asResolver()?.optional(silent = true)?.firstMethodOrNull {
                name = "hasVisibleActivities"
                emptyParameters()
                superclass()
            }?.invoke<Boolean>()
        }
        val incident = AnrIncident(process, report)
        anrIncidents[process] = incident
        YLog.error(
            "Application \"${report.packageName}\" is not responding" +
                (if (report.packageName != processName) " --process \"$processName\"" else "") +
                "${if (userId != 0) " --user $userId" else ""} --pid $pid"
        )
        val traceFile = anrTraceFiles.remove(process)
        if (traceFile == null) recordAnrReport(incident)
        else anrTraceWorker.execute {
            // 系统 traces 文件可能含有其他进程，只读取目标 PID 的独立段落
            runCatching { readAnrProcessTrace(traceFile, pid) }
                .onSuccess { report.anrError.stackTrace = it }
                .onFailure { YLog.error("Cannot read ANR process trace", it) }
            if (!isReleased) recordAnrReport(incident)
        }
        return incident
    }

    private fun recordAnrReport(incident: AnrIncident) = AppErrorRecordData.record(incident.report) { recorded ->
        val report = recorded?.report
        if (report != null && recorded.isNew && ConfigData.isAutoPrintErrorStackToLogcatEnabled) {
            val diagnostics = report.diagnosticContent
            // 使用能拆分长消息的重载，只写入 logcat
            if (diagnostics.isNotBlank() && diagnostics != "unknown") Log.e(YLog.Config.tag, diagnostics, null)
        }
        if (report != null) YLog.info(
            "Received ANR application data" +
                "${if (report.userId != 0) " --user ${report.userId}" else ""} --pid ${report.pid}"
        )
        anrMainHandler.post {
            if (!isReleased && incident.active && anrIncidents[incident.process] === incident) {
                incident.reportFileName = report?.jsonFileName.orEmpty()
                incident.renderer?.updateReportAvailable(incident.reportFileName.isNotBlank())
                if (incident.notificationToken != 0L) runCatching {
                    hostApplication?.forUser(incident.report.userId)?.let { showAnrNotification(it, incident, updateOnly = true) }
                }.onFailure { YLog.error("Cannot update ANR notification report", it) }
            }
        }
    }

    private fun showAnrIncident(context: Context, native: Dialog) {
        if (isReleased) return
        val process = native.asResolver().optional().firstFieldOrNull {
            name = "mProc"
            superclass()
        }?.get() ?: return handleAnrPreparationFailure(context, native)
        val request = anrUiRequests[process] ?: return
        if (!request.active || request.pid <= 0) return
        val pid = process.asResolver().optional().firstFieldOrNull {
            name { it == "mPid" || it == "pid" }
            superclass()
        }?.get<Int>() ?: return handleAnrUiFailure(request)
        if (pid != request.pid) return
        val state = process.asResolver().optional(silent = true).firstFieldOrNull {
            name = "mErrorState"
            superclass()
        }?.get() ?: process
        val stateResolver = state.asResolver().optional(silent = true)
        val current = anrIncidents[process]
        // WAIT 会清除系统窗口归属，仅当前事件绑定的窗口可以继续三轮重试。
        if (current?.nativeDialog !== native || current.presentedRequest !== request) {
            val controller = stateResolver.firstMethodOrNull {
                name = "getDialogController"
                emptyParameters()
                superclass()
            }?.invoke()
            val dialogs = controller?.asResolver()?.optional()?.firstFieldOrNull {
                name = "mAnrDialogs"
                superclass()
            }?.get<List<Dialog>>()
            val owned = if (controller != null) dialogs?.any { it === native } == true
            else process.asResolver().optional().firstFieldOrNull {
                name = "anrDialog"
                superclass()
            }?.get() === native
            if (!owned) return
        }
        val report = stateResolver.firstMethodOrNull {
            name = "getNotRespondingReport"
            emptyParameters()
            superclass()
        }?.invoke<ActivityManager.ProcessErrorStateInfo>() ?: stateResolver.firstFieldOrNull {
            name { it == "notRespondingReport" || it == "mNotRespondingReport" }
            superclass()
        }?.get<ActivityManager.ProcessErrorStateInfo>()
        // WAIT 或关闭后系统可能已清空报告，晚到的展示不能凭空创建新事件。
        val incident = anrIncidents[process] ?: report?.let {
            recordAnrIncident(context, process, it.shortMsg.orEmpty(), it.longMsg.orEmpty(), it.tag.orEmpty())
        } ?: return handleAnrUiFailure(request)
        if (!incident.active) return finishAnrIncident(process)
        when (isSameAnrProcess(incident)) {
            false -> return finishAnrIncident(process)
            null -> return
            true -> {}
        }
        val failureRetry = incident.waitingForRetry
        if (!failureRetry && incident.presentedRequest === request) return
        incident.retry?.let(anrMainHandler::removeCallbacks)
        incident.retry = null
        incident.waitingForRetry = false
        if (incident.presentedRequest !== request) incident.waited = false
        incident.presentedRequest = request
        incident.nativeDialog = native
        incident.failureWaits = maxOf(
            incident.failureWaits, anrPreparationFailures.remove(native) ?: 0,
            anrUiRequests[process]?.failureWaits ?: 0
        )
        incident.renderer?.dismiss()
        incident.renderer = null
        val userContext = context.forUser(incident.report.userId)
        val appName = userContext.appNameOf(incident.report.packageName).ifBlank { incident.report.packageName }
        val timedMuted = synchronized(muteLock) {
            crashFloods.isMuted(incident.report.packageName, incident.report.userId, SystemClock.elapsedRealtime())
        }
        incident.showingType = if (timedMuted) AppErrorConfigType.NOTHING
        else resolveAppShowingType(incident.report.packageName, incident.report.userId)
        probeAnrRecovery(incident)
        if (incident.showingType != AppErrorConfigType.DIALOG) {
            if (incident.showingType == AppErrorConfigType.NOTIFY) {
                incident.automaticWaits = 0
                showAnrNotification(userContext, incident)
                if (!waitAnrIncident(incident)) handleAnrFailure(context, incident, native)
            } else {
                cancelAnrNotification(incident)
                automaticallyWaitAnr(userContext, incident)
            }
            return
        }
        incident.automaticWaits = 0
        cancelAnrNotification(incident)
        val classLoader = hostClassLoader ?: return handleAnrFailure(context, incident, native)
        val renderer = AnrDisplayDialog(
            hostClassLoader = classLoader,
            userId = incident.report.userId,
            systemContext = systemContext,
            callbackHandler = anrMainHandler,
            title = module.resources.getString(R.string.anr_title, appName),
            resources = module.resources
        )
        incident.renderer = renderer
        renderer.show(
            packageName = incident.report.packageName,
            processName = incident.report.processName,
            isReportAvailable = incident.reportFileName.isNotBlank(),
            isAllowed = { !isReleased && incident.active && incident.nativeDialog === native && isSameAnrProcess(incident) == true },
            onFailure = { handleAnrFailure(context, incident, native) },
            onAction = { action, expiresAt ->
                when (action) {
                    AnrDisplayDialog.Action.WAIT, AnrDisplayDialog.Action.REPORT -> {
                        val fileName = incident.reportFileName
                        incident.renderer = null
                        val waiting = waitAnrIncident(incident)
                        if (action == AnrDisplayDialog.Action.REPORT && waiting && fileName.isNotBlank()) context.startActivity(
                            ErrorReportDetailActivity.intent(fileName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        probeAnrRecovery(incident)
                    }
                    AnrDisplayDialog.Action.CLOSE -> closeAnrIncident(incident)
                    AnrDisplayDialog.Action.MUTE_TIMED -> {
                        incident.renderer = null
                        addTimedManualMute(userContext, incident.report.packageName, incident.report.userId, expiresAt)
                    }
                }
            }
        )
    }

    private fun waitAnrIncident(incident: AnrIncident): Boolean {
        if (isReleased || !incident.active || anrIncidents[incident.process] !== incident || isSameAnrProcess(incident) != true) return false
        if (incident.waited) return true
        val native = incident.nativeDialog ?: return false
        if (!sendAnrAction(native, ANR_WAIT)) return false
        incident.waited = true
        return true
    }

    private fun automaticallyWaitAnr(context: Context, incident: AnrIncident) {
        val allowHang = ConfigData.isAnrProcessHangAllowed && synchronized(muteLock) {
            val now = SystemClock.elapsedRealtime()
            val report = incident.report
            crashFloods.isManuallyMuted(report.packageName, report.userId, now) ||
                !crashFloods.isMuted(report.packageName, report.userId, now)
        }
        if (allowHang) {
            // 新请求可能还在准备窗口，不能用上一轮的等待结果清除它
            val request = incident.presentedRequest ?: return
            if (!request.active || anrUiRequests[incident.process] !== request || incident.nativeDialog == null) return
        }
        if (!incident.waited) {
            if (!allowHang && incident.automaticWaits >= ANR_MAX_AUTOMATIC_WAITS) {
                if (closeAnrIncident(incident)) context.toast(module.resources.getString(
                    R.string.anr_timeout_closed, context.appNameWithUser(
                        context.appNameOf(incident.report.packageName).ifBlank { incident.report.packageName }, incident.report.userId
                    )
                ))
                return
            }
            if (!waitAnrIncident(incident)) {
                incident.nativeDialog?.let { handleAnrFailure(context, incident, it) }
                return
            }
            if (!allowHang) incident.automaticWaits++
            if (incident.showingType == AppErrorConfigType.TOAST) context.toast(module.resources.getString(
                R.string.anr_notify_title, context.appNameWithUser(
                    context.appNameOf(incident.report.packageName).ifBlank { incident.report.packageName }, incident.report.userId
                )
            ))
        }
        // 原生等待已交回系统，只释放本轮跟踪状态，不再重排模块的计数重试
        if (allowHang) return finishAnrIncident(incident.process)
        incident.retry?.let(anrMainHandler::removeCallbacks)
        incident.waitingForRetry = true
        val native = incident.nativeDialog ?: return
        val retry = Runnable {
            incident.retry = null
            if (isReleased || anrIncidents[incident.process] !== incident || !incident.waitingForRetry) return@Runnable
            runCatching {
                when (isSameAnrProcess(incident)) {
                    false -> return@runCatching finishAnrIncident(incident.process)
                    null -> return@runCatching
                    true -> {}
                }
                incident.waited = false
                showAnrIncident(context, native)
            }.onFailure {
                YLog.error("Cannot repeat automatic ANR wait", it)
                handleAnrFailure(context, incident, native)
            }
        }
        incident.retry = retry
        anrMainHandler.postAtTime(retry, SystemClock.uptimeMillis() + ANR_RETRY_DELAY)
    }

    private fun closeAnrIncident(incident: AnrIncident): Boolean {
        if (isReleased || !incident.active || anrIncidents[incident.process] !== incident) return false
        when (isSameAnrProcess(incident)) {
            false -> {
                finishAnrIncident(incident.process)
                return false
            }
            null -> return false
            true -> {}
        }
        val native = incident.nativeDialog ?: return false
        if (!sendAnrAction(native, ANR_FORCE_CLOSE)) return false
        finishAnrIncident(incident.process)
        return true
    }

    private fun cancelAnrNotification(incident: AnrIncident) {
        val report = incident.report
        val key = report.packageName to report.userId
        incident.notificationToken = 0L
        if (anrNotifications[key] !== incident) return
        anrNotifications.remove(key)
        runCatching {
            hostApplication?.forUser(report.userId)?.notificationManager?.cancel("${report.userId}:${report.packageName}", ANR_NOTIFY_ID)
        }.onFailure { YLog.warn("Cannot cancel ANR notification for user ${report.userId}", it) }
    }

    private fun showAnrNotification(context: Context, incident: AnrIncident, updateOnly: Boolean = false) {
        val report = incident.report
        val key = report.packageName to report.userId
        if (updateOnly && (anrNotifications[key] !== incident || incident.notificationToken == 0L)) return
        if (!updateOnly) {
            anrNotifications[key]?.notificationToken = 0L
            anrNotifications[key] = incident
            incident.notificationToken = ++nextAnrNotificationToken
        }
        val token = incident.notificationToken
        val tag = "${report.userId}:${report.packageName}"
        val fileName = incident.reportFileName.takeIf { it.isNotBlank() }
        fun action(action: String, title: Int, icon: Int) = NotificationAction(
            IconCompat.createWithBitmap(module.resources.getDrawableCompat(icon).toBitmap()), module.resources.getString(title),
            PendingIntent.getBroadcast(
                context, 0,
                Intent(action).setPackage(context.packageName).apply {
                    data = "apperrortracker://anr/$token".toUri()
                    putExtra(EXTRA_PACKAGE_NAME, report.packageName)
                    putExtra(EXTRA_USER_ID, report.userId)
                    putExtra(EXTRA_ANR_TOKEN, token)
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        )
        context.pushNotify(
            channelId = APP_ERROR_TRACKER_CHANNEL_ID,
            notificationResources = module.resources,
            channelName = module.resources.getString(R.string.app_name),
            title = module.resources.getString(R.string.anr_notify_title, context.appNameWithUser(
                context.appNameOf(report.packageName).ifBlank { report.packageName }, report.userId
            )),
            content = module.resources.getString(
                if (fileName == null && AppErrorRecordData.isRecordingPaused) R.string.anr_storage_paused_tip else R.string.anr_tip
            ),
            icon = IconCompat.createWithBitmap(module.resources.getDrawableCompat(R.drawable.ic_notify).toBitmap()),
            largeIcon = context.appIconOf(report.packageName)?.toBitmap(),
            color = 0xFFFF6200.toInt(),
            intent = fileName?.let { ErrorReportDetailActivity.intent(it).apply { data = "apperrortracker://anr/report/$it".toUri() } },
            notificationId = ANR_NOTIFY_ID,
            actions = listOf(
                action(ACTION_CLOSE_ANR, R.string.notify_close_now, R.drawable.ic_baseline_close),
                action(ACTION_MUTE_ANR, R.string.notify_mute_timed, R.drawable.ic_baseline_eject)
            ),
            notificationTag = tag,
            onlyAlertOnce = updateOnly
        )
    }

    private fun silenceAnrApp(packageName: String, userId: Int) {
        anrIncidents.values.filter { it.report.packageName == packageName && it.report.userId == userId }.forEach { incident ->
            runCatching {
                when (isSameAnrProcess(incident)) {
                    false -> return@runCatching finishAnrIncident(incident.process)
                    null -> return@runCatching
                    true -> {}
                }
                incident.retry?.let(anrMainHandler::removeCallbacks)
                incident.retry = null
                incident.waitingForRetry = false
                incident.renderer?.dismiss()
                incident.renderer = null
                cancelAnrNotification(incident)
                incident.showingType = AppErrorConfigType.NOTHING
                automaticallyWaitAnr((hostApplication ?: return@runCatching).forUser(userId), incident)
                if (incident.active) probeAnrRecovery(incident)
            }.onFailure { YLog.error("Cannot silence ANR reminder", it) }
        }
    }

    private fun handleAnrPreparationFailure(context: Context, native: Dialog) {
        runCatching {
            val waits = anrPreparationFailures[native] ?: 0
            if (waits >= ANR_MAX_FAILURE_WAITS) {
                if (sendAnrAction(native, ANR_FORCE_CLOSE)) {
                    anrPreparationFailures.remove(native)
                    context.toast(module.resources.getString(R.string.anr_dialog_failed_close))
                } else YLog.error("Cannot close ANR process after preparation failure")
                return
            }
            if (!sendAnrAction(native, ANR_WAIT)) {
                YLog.error("Cannot wait after ANR preparation failure")
                return
            }
            anrPreparationFailures[native] = waits + 1
            context.toast(module.resources.getString(R.string.anr_dialog_failed_wait))
            // 准备阶段失败时还没有 AnrIncident，同样执行有界的三轮等待
            anrMainHandler.postAtTime({
                if (!isReleased && anrPreparationFailures.containsKey(native)) runCatching { showAnrIncident(context, native) }
                    .onFailure {
                        YLog.error("Cannot prepare ANR dialog after waiting", it)
                        handleAnrPreparationFailure(context, native)
                    }
            }, native, SystemClock.uptimeMillis() + ANR_RETRY_DELAY)
        }.onFailure { YLog.error("Cannot handle ANR failure", it) }
    }

    private fun handleAnrFailure(context: Context, incident: AnrIncident, native: Dialog) {
        runCatching {
            if (isReleased || anrIncidents[incident.process] !== incident || incident.nativeDialog !== native) return
            when (isSameAnrProcess(incident)) {
                false -> return finishAnrIncident(incident.process)
                null -> return
                true -> {}
            }
            incident.renderer?.dismiss()
            incident.renderer = null
            if (incident.failureWaits >= ANR_MAX_FAILURE_WAITS) {
                val closed = sendAnrAction(native, ANR_FORCE_CLOSE) ||
                    (incident.presentedRequest?.let { completeAnrPreparationAction(it, close = true) } == true)
                if (closed) {
                    context.toast(module.resources.getString(R.string.anr_dialog_failed_close))
                    finishAnrIncident(incident.process)
                } else YLog.error("Cannot close ANR process after dialog failure")
                return
            }
            val waiting = waitAnrIncident(incident) ||
                (incident.presentedRequest?.let { completeAnrPreparationAction(it, close = false) } == true)
            if (!waiting) {
                YLog.error("Cannot wait after ANR dialog failure")
                return
            }
            incident.waited = true
            incident.failureWaits++
            context.toast(module.resources.getString(R.string.anr_dialog_failed_wait))
            // 非持续 ANR 的系统等待分支不会重排提示，模块失败仍需完成三轮重试
            incident.waitingForRetry = true
            probeAnrRecovery(incident)
            val retry = Runnable {
                incident.retry = null
                if (!isReleased && anrIncidents[incident.process] === incident && incident.waitingForRetry) {
                    runCatching {
                        when (isSameAnrProcess(incident)) {
                            true -> showAnrIncident(context, native)
                            false -> finishAnrIncident(incident.process)
                            null -> {}
                        }
                    }.onFailure {
                        YLog.error("Cannot retry ANR dialog", it)
                        handleAnrFailure(context, incident, native)
                    }
                }
            }
            incident.retry = retry
            anrMainHandler.postAtTime(retry, SystemClock.uptimeMillis() + ANR_RETRY_DELAY)
        }.onFailure { YLog.error("Cannot handle ANR failure", it) }
    }

    private fun readAnrProcessTrace(file: File, pid: Int): String {
        val content = StringBuilder()
        var inside = false
        file.bufferedReader().use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                if (line.startsWith("----- pid ")) {
                    if (inside) break
                    inside = line.startsWith("----- pid $pid ")
                }
                if (!inside) continue
                content.appendLine(line)
                if (line.startsWith("----- end $pid -----") || content.length >= 1_048_576) break
            }
        }
        return content.toString().trimEnd()
    }

    /** 无法读取进程身份时返回 null，不据此结束事件或执行进程操作 */
    private fun isSameAnrProcess(incident: AnrIncident) = runCatching {
        val pid = incident.process.asResolver().optional().firstFieldOrNull {
            name { it == "mPid" || it == "pid" }
            superclass()
        }?.get<Int>() ?: return@runCatching null
        pid == incident.report.pid && incident.report.pid > 0
    }.onFailure { YLog.warn("Cannot identify ANR process", it) }.getOrNull()

    private fun probeAnrRecovery(incident: AnrIncident) {
        if (incident.pingPending || isSameAnrProcess(incident) != true || incident.nativeDialog == null ||
            incident.presentedRequest !== anrUiRequests[incident.process] ||
            !incident.report.anrError.reason.contains("Input dispatching", ignoreCase = true)) return
        val thread = anrApplicationThread(incident) ?: return
        val probe = thread.asResolver().optional(silent = true).firstMethodOrNull {
            name = "schedulePing"
            parameters(RemoteCallbackClass)
            superclass()
        } ?: thread.asResolver().optional(silent = true).firstMethodOrNull {
            name = "requestDirectActions"
            parameterCount = 4
            superclass()
        } ?: return probeLegacyAnrRecovery(incident, thread)
        // 旧系统没有 schedulePing，空 Activity token 的 direct actions 请求同样在主线程回调，不执行应用操作
        val binder = (thread as? IInterface)?.asBinder() ?: return
        val token = AnrRecoveryToken(incident, incident.presentedRequest, binder)
        val listenerClass = RemoteCallback_OnResultListenerClass
        val listener = Proxy.newProxyInstance(listenerClass.classLoader, arrayOf(listenerClass)) { proxy, method, args ->
            when (method.name) {
                "onResult" -> {
                    runCatching {
                        val current = token.incident.get()
                        if (!isReleased && current != null && current.active && current.recoveryToken === token &&
                            anrIncidents[current.process] === current && anrUiRequests[current.process] === token.request.get() &&
                            current.presentedRequest === token.request.get() && current.nativeDialog === token.native.get() &&
                            isSameAnrProcess(current) == true && (anrApplicationThread(current) as? IInterface)?.asBinder() == token.thread) {
                            current.recoveryToken = null
                            current.pingPending = false
                            val native = current.nativeDialog
                            val request = anrUiRequests[current.process]
                            val service = native?.asResolver()?.optional()?.firstFieldOrNull {
                                name = "mService"
                                superclass()
                            }?.get() ?: request?.service
                            val errors = service?.asResolver()?.optional()?.firstFieldOrNull {
                                name = "mAppErrors"
                                superclass()
                            }?.get()
                            val dismiss = errors?.asResolver()?.optional(silent = true)?.firstMethodOrNull {
                                name = "handleDismissAnrDialogs"
                                superclass()
                            }
                            val completed = if (dismiss != null) {
                                dismiss.invoke(current.process)
                                true
                            } else native != null && sendAnrAction(native, ANR_WAIT)
                            if (completed) finishAnrIncident(current.process)
                            else YLog.warn("Cannot complete ANR recovery action")
                        }
                    }.onFailure { YLog.error("Cannot handle ANR recovery", it) }
                    null
                }
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.firstOrNull()
                "toString" -> "ANR recovery callback"
                else -> null
            }
        }
        runCatching {
            val constructor = RemoteCallbackClass.resolve().optional().firstConstructorOrNull {
                parameters(listenerClass, Handler::class)
            } ?: return
            val callback = constructor.create(listener, anrMainHandler)
            incident.recoveryToken = token
            incident.pingPending = true
            if (probe.self.parameterTypes.size == 1) probe.invoke(callback) else probe.invoke(null, null, null, callback)
        }.onFailure {
            incident.recoveryToken = null
            incident.pingPending = false
            YLog.error("Cannot request ANR recovery probe", it)
        }
    }

    private fun anrApplicationThread(incident: AnrIncident): Any? {
        val process = incident.process.asResolver().optional(silent = true)
        return process.firstMethodOrNull {
            name = "getThread"
            emptyParameters()
            superclass()
        }?.invoke() ?: process.firstFieldOrNull {
            name = "thread"
            superclass()
        }?.get()
    }

    private fun probeLegacyAnrRecovery(incident: AnrIncident, thread: Any) {
        if (!legacyAnrRecoveryAvailable || incident.nativeDialog == null ||
            incident.presentedRequest !== anrUiRequests[incident.process]) return
        val probe = thread.asResolver().optional(silent = true).firstMethodOrNull {
            name = "scheduleCancelVisibleBehind"
            parameters(IBinder::class)
            superclass()
        } ?: return
        val binder = (thread as? IInterface)?.asBinder() ?: return
        val token = AnrRecoveryToken(incident, anrUiRequests[incident.process], binder)
        incident.recoveryToken = token
        incident.pingPending = true
        // 旧系统对不存在的 Activity token 只在主线程回传，不执行 Activity 回调
        runCatching { probe.invoke(token) }.onFailure {
            incident.recoveryToken = null
            incident.pingPending = false
            YLog.error("Cannot request legacy ANR recovery probe", it)
        }
    }

    private fun completeLegacyAnrRecovery(token: AnrRecoveryToken) {
        val incident = token.incident.get() ?: return
        if (isReleased || !incident.active || incident.recoveryToken !== token ||
            anrIncidents[incident.process] !== incident || anrUiRequests[incident.process] !== token.request.get() ||
            incident.presentedRequest !== token.request.get() || incident.nativeDialog !== token.native.get()) return
        incident.recoveryToken = null
        incident.pingPending = false
        if (isSameAnrProcess(incident) != true || (anrApplicationThread(incident) as? IInterface)?.asBinder() != token.thread) return
        if (waitAnrIncident(incident)) finishAnrIncident(incident.process)
    }

    private fun sendAnrAction(native: Dialog, action: Int) = runCatching {
        val handler = native.asResolver().optional().firstFieldOrNull {
            name = "mHandler"
            superclass()
        }?.get<Handler>() ?: return@runCatching false
        handler.sendEmptyMessage(action)
    }.onFailure { YLog.error("Cannot execute ANR action", it) }.getOrDefault(false)

    private fun finishAnrIncident(process: Any) {
        anrUiRequests.remove(process)?.let {
            it.active = false
            it.retry?.let(anrMainHandler::removeCallbacks)
        }
        anrTraceFiles.remove(process)
        val incident = anrIncidents.remove(process) ?: return
        incident.active = false
        incident.recoveryToken = null
        cancelAnrNotification(incident)
        incident.retry?.let(anrMainHandler::removeCallbacks)
        incident.renderer?.dismiss()
        incident.nativeDialog?.let {
            anrPreparationFailures.remove(it)
            anrMainHandler.removeCallbacksAndMessages(it)
        }
    }

    private fun isManuallyMuted(packageName: String, userId: Int): Boolean {
        val app = packageName to userId
        return app in mutedErrorsIfUnlockApps || app in mutedErrorsIfRestartApps
    }

    private fun addManualMute(context: Context, packageName: String, userId: Int, untilUnlock: Boolean, appName: String) {
        synchronized(muteLock) {
            val apps = if (untilUnlock) mutedErrorsIfUnlockApps else mutedErrorsIfRestartApps
            val changed = apps.add(packageName to userId)
            crashFloods.clearCrashHistory(packageName, userId)
            if (changed) hostMainHandler.post { FrameworkTool.Host.notifyMutedAppsChanged() }
            scheduleFloodCleanup(SystemClock.elapsedRealtime())
        }
        val message = if (untilUnlock) R.string.mute_if_unlock_tip else R.string.mute_if_restart_tip
        context.toast(module.resources.getString(message, appName))
    }

    private fun muteErrorApp(app: MutedAppBean) {
        val context = (hostApplication ?: error("Host application is unavailable")).forUser(app.userId)
        synchronized(muteLock) {
            check(!isReleased) { "Host is released" }
            if (crashFloods.isMuted(app.packageName, app.userId, SystemClock.elapsedRealtime()) ||
                (app.type != MutedAppBean.MuteType.TIMED && isManuallyMuted(app.packageName, app.userId))) return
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
        anrMainHandler.post { if (!isReleased) silenceAnrApp(packageName, userId) }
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
            mutedErrorsIfUnlockApps.forEach { [packageName, userId] ->
                add(MutedAppBean(MutedAppBean.MuteType.UNTIL_UNLOCKS, packageName, userId))
            }
            mutedErrorsIfRestartApps.forEach { [packageName, userId] ->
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
                notificationResources = module.resources,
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

    private fun registerAnrHooks() {
        val showAnrUi = AppErrorsClass.resolve().optional().firstMethodOrNull {
            name = "handleShowAnrUi"
            parameters(Message::class)
            superclass()
        }
        val showDialog = Dialog::class.resolve().optional().firstMethodOrNull {
            name = "show"
            emptyParameters()
            superclass()
        }
        val dismissDialog = Dialog::class.resolve().optional().firstMethodOrNull {
            name = "dismiss"
            emptyParameters()
            superclass()
        }
        if (showAnrUi == null || showDialog == null || dismissDialog == null) {
            YLog.error("Cannot install ANR takeover: required entry or dialog method is unavailable")
            return
        }
        if (AndroidVersion.isLessThan(AndroidVersion.Q)) runCatching {
            val released = ActivityManagerServiceClass.resolve().optional(silent = true).firstMethodOrNull {
                name = "backgroundResourcesReleased"
                parameters(IBinder::class)
                superclass()
            } ?: return@runCatching
            released.hook {
                before {
                    val token = firstArg().getOrNull<AnrRecoveryToken>() ?: return@before
                    result = null
                    if (Binder.getCallingPid() != token.pid || Binder.getCallingUid() != token.uid) return@before
                    anrMainHandler.post {
                        runCatching { completeLegacyAnrRecovery(token) }
                            .onFailure { YLog.error("Cannot handle legacy ANR recovery", it) }
                    }
                }
            }
            legacyAnrRecoveryAvailable = true
        }.onFailure { YLog.error("Cannot install legacy ANR recovery probe", it) }
        ActivityManagerServiceClass.resolve().optional().method {
            name = "addErrorToDropBox"
        }.forEach { method ->
            val fileIndex = method.self.parameterTypes.indexOf(classOf<File>())
            if (fileIndex >= 0) method.hook {
                before {
                    if (firstArg().get<String>() != "anr") return@before
                    val process = arg(1).get() ?: return@before
                    val file = arg(fileIndex).get<File>() ?: return@before
                    anrMainHandler.post { if (!isReleased) anrTraceFiles[process] = file }
                }
            }
        }
        AppErrorsClass.resolve().optional().firstMethodOrNull {
            name = "generateProcessError"
            superclass()
        }?.hook {
            after {
                if (hasThrowable || arg(1).get<Int>() != ActivityManager.ProcessErrorStateInfo.NOT_RESPONDING) return@after
                val process = firstArg().get() ?: return@after
                val info = result<ActivityManager.ProcessErrorStateInfo>() ?: return@after
                val context = hostApplication ?: return@after
                val reason = info.shortMsg.orEmpty()
                val diagnostics = info.longMsg.orEmpty()
                val activity = info.tag.orEmpty()
                anrMainHandler.post {
                    runCatching {
                        if (!isReleased) {
                            val previous = anrIncidents[process]
                            if (previous != null && (!previous.waitingForRetry || isSameAnrProcess(previous) == false))
                                finishAnrIncident(process)
                            recordAnrIncident(context, process, reason, diagnostics, activity)
                        }
                    }.onFailure { YLog.error("Cannot record ANR", it) }
                }
            }
        }
        showDialog.hook {
            before {
                val native = instance<Dialog>()
                if (!isAnrDialog(native) || isReleased) return@before
                val managed = runCatching {
                    val process = native.asResolver().optional().firstFieldOrNull {
                        name = "mProc"
                        superclass()
                    }?.get() ?: return@runCatching false
                    val request = anrUiRequests[process] ?: return@runCatching false
                    val pid = process.asResolver().optional().firstFieldOrNull {
                        name { it == "mPid" || it == "pid" }
                        superclass()
                    }?.get<Int>()
                    request.active && request.pid > 0 && request.pid == pid
                }.onFailure { YLog.warn("Cannot identify ANR dialog; keeping system display", it) }.getOrDefault(false)
                if (!managed) return@before
                // 只接管已由模块接收的请求，其余窗口保留系统原展示
                result = null
                val context = hostApplication ?: native.context
                anrMainHandler.post {
                    runCatching { if (!isReleased) showAnrIncident(context, native) }
                        .onFailure {
                            YLog.error("Cannot prepare ANR dialog", it)
                            val incident = anrIncidents.values.firstOrNull { current -> current.nativeDialog === native }
                            if (incident != null) handleAnrFailure(context, incident, native)
                            else handleAnrPreparationFailure(context, native)
                        }
                }
            }
        }
        dismissDialog.hook {
            before {
                val native = instance<Dialog>()
                if (!isAnrDialog(native)) return@before
                anrMainHandler.post {
                    anrIncidents.values.filter { it.nativeDialog === native }.forEach {
                        it.renderer?.dismiss()
                        it.renderer = null
                    }
                }
            }
        }
        AppErrorsClass.resolve().optional(silent = true).firstMethodOrNull {
            name = "handleDismissAnrDialogs"
            superclass()
        }?.hook {
            before {
                val process = firstArg().get() ?: return@before
                val incident = anrIncidents[process]
                anrMainHandler.post {
                    if (incident != null && anrIncidents[process] === incident) finishAnrIncident(process)
                }
            }
        }
        ActivityManagerServiceClass.resolve().optional().method {
            name = "handleAppDiedLocked"
        }.hookAll {
            before {
                val process = firstArg().get() ?: return@before
                val incident = anrIncidents[process]
                anrMainHandler.post {
                    if (incident != null && anrIncidents[process] === incident) finishAnrIncident(process)
                }
            }
        }
        showAnrUi.hook {
            before {
                // 必要请求数据成功交给模块后才接管，解码失败时保留系统原处理
                runCatching {
                    val message = firstArg().get<Message>() ?: return@before
                    val data = message.obj ?: return@before
                    val process = if (data is Map<*, *>) data["app"]
                    else data.asResolver().optional().firstFieldOrNull {
                        name = "proc"
                        superclass()
                    }?.get()
                    if (process == null || isReleased) return@before
                    val errors = instance<Any>()
                    val service = errors.asResolver().optional().firstFieldOrNull {
                        name = "mService"
                        superclass()
                    }?.get() ?: return@before
                    val pid = process.asResolver().optional().firstFieldOrNull {
                        name { it == "mPid" || it == "pid" }
                        superclass()
                    }?.get<Int>()?.takeIf { it > 0 } ?: return@before
                    val request = AnrUiRequest(errors, service, process, data, message.arg1 != 0, pid)
                    val scheduled = anrMainHandler.post {
                        if (isReleased) return@post
                        anrUiRequests.put(process, request)?.let {
                            request.failureWaits = it.failureWaits
                            it.active = false
                            it.retry?.let(anrMainHandler::removeCallbacks)
                        }
                        runCatching {
                            anrIncidents[process]?.let { incident ->
                                incident.recoveryToken = null
                                incident.pingPending = false
                            }
                            prepareAnrUi(request)
                        }.onFailure {
                            YLog.error("Cannot start common ANR UI", it)
                            handleAnrUiFailure(request)
                        }
                    }
                    if (scheduled) result = null
                }.onFailure { YLog.error("Cannot decode common ANR request; keeping system handling", it) }
            }
        }
    }

    /** 注册生命周期 */
    private fun registerLifecycle() {
        registerAppLifecycle(throwToHostOnFailure = false) {
            @Suppress("DEPRECATION")
            registerReceiver(Intent.ACTION_CLOSE_SYSTEM_DIALOGS, exported = false) { _, _ ->
                anrMainHandler.post {
                    anrIncidents.values.toList().filter { it.renderer != null }.forEach(::closeAnrIncident)
                }
            }
            registerReceiver(ACTION_COPY_SELF_CRASH, exported = false) { context, _ ->
                val [userId, stackTrace] = selfCrash ?: return@registerReceiver
                val userContext = context.forUser(userId)
                userContext.clipboardManager.copy(stackTrace, module.resources.getString(R.string.copy_error_stack))
                context.notificationManager.cancel(APP_ERROR_TRACKER_NOTIFY_ID)
                context.toast(module.resources.getString(R.string.copied))
            }
            registerReceiver(IntentFilter().apply {
                addAction(ACTION_CLOSE_ANR)
                addAction(ACTION_MUTE_ANR)
                addDataScheme("apperrortracker")
            }, exported = false) { context, intent ->
                val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: return@registerReceiver
                val userId = intent.getIntExtra(EXTRA_USER_ID, 0)
                val token = intent.getLongExtra(EXTRA_ANR_TOKEN, 0L)
                anrMainHandler.post {
                    runCatching {
                        val incident = anrNotifications[packageName to userId] ?: return@runCatching
                        if (isReleased || !incident.active || token == 0L || incident.notificationToken != token ||
                            anrIncidents[incident.process] !== incident) return@runCatching
                        when (isSameAnrProcess(incident)) {
                            false -> return@runCatching finishAnrIncident(incident.process)
                            null -> return@runCatching
                            true -> {}
                        }
                        when (intent.action) {
                            ACTION_CLOSE_ANR -> closeAnrIncident(incident)
                            ACTION_MUTE_ANR -> addTimedManualMute(
                                context.forUser(userId), packageName, userId,
                                SystemClock.elapsedRealtime() + CrashFloodTracker.MUTE_DURATION_MS
                            )
                        }
                    }.onFailure { YLog.error("Cannot handle ANR notification action", it) }
                }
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
                        if (context.openApp(packageName, userId)) YLog.info("Opened \"$packageName\" --user $userId")
                    }
                    ACTION_MUTE_TIMED -> {
                        if (!AppErrorRecordData.canHandleReports) return@registerReceiver
                        addTimedManualMute(context, packageName, userId, SystemClock.elapsedRealtime() + CrashFloodTracker.MUTE_DURATION_MS)
                        YLog.info("Muted \"$packageName\" --user $userId for 3 minutes")
                    }
                    ACTION_MUTE_UNTIL_UNLOCK -> {
                        if (!AppErrorRecordData.canHandleReports) return@registerReceiver
                        addManualMute(
                            context, packageName, userId, untilUnlock = true,
                            context.appNameOf(packageName).ifBlank { packageName }
                        )
                        YLog.info("Muted \"$packageName\" --user $userId until unlocks")
                    }
                    ACTION_MUTE_UNTIL_RESTART -> {
                        if (!AppErrorRecordData.canHandleReports) return@registerReceiver
                        addManualMute(
                            context, packageName, userId, untilUnlock = false,
                            context.appNameOf(packageName).ifBlank { packageName }
                        )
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
            onOpenAppSettings { packageName, userId ->
                hostApplication?.openSelfSetting(packageName, userId) == true
            }
            onPushDebugLogData(queryScope) { DebugLogRecordData.readLatest(it) }
            onClearDebugLogData { DebugLogRecordData.clearAll() }
            onPushAppInfos(queryScope) { apps ->
                val context = hostApplication ?: error("Host application is unavailable")
                val contexts = apps.map { it.second }.distinct().associateWith { context.forUser(it) }
                ArrayList(apps.map { [packageName, userId] -> contexts.getValue(userId).queryAppInfo(packageName, userId) })
            }
            onPushAppIcon(queryScope) { [packageName, userId] ->
                val context = (hostApplication ?: error("Host application is unavailable")).forUser(userId)
                val icon = context.appIconOf(packageName, isReturnNullIfNotFound = true) ?: return@onPushAppIcon null
                ByteArrayOutputStream().use {
                    // 图标单独按需传输，固定像素尺寸避免原始资源过大
                    icon.toBitmap(96, 96).compress(Bitmap.CompressFormat.PNG, 100, it)
                    it.toByteArray()
                }
            }
            onPushAppUsers { queryAppUsers() }
            onPushAppListData(queryScope) { filters ->
                val host = hostApplication ?: return@onPushAppListData null
                val userIds = if (filters.allUsers) (queryAppUsers() ?: return@onPushAppListData null).map { it.id }
                else listOf(filters.userId)
                ArrayList(userIds.flatMap { userId ->
                    val context = host.forUser(userId)
                    (context.packageManager.getInstalledPackagesOrNull() ?: return@onPushAppListData null)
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
                                            AppFiltersType.SYSTEM -> result.filter {
                                                context.isSystemAppOf(it.packageName, it.applicationInfo)
                                            }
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

    private fun queryAppUsers() = runCatching {
        val host = hostApplication ?: return@runCatching null
        // getUserProfiles 仅返回关联资料，getUsers 包含独立用户，名称来自系统 UserInfo
        val manager = host.getSystemService(classOf<UserManager>()) ?: return@runCatching null
        val users = UserManager::class.resolve().optional().firstMethodOrNull {
            name = "getUsers"
            parameters(Boolean::class)
        }?.of(manager)?.invoke<List<Any>>(true) ?: return@runCatching null
        ArrayList(users.map { user ->
            val resolver = user.asResolver().optional()
            val id = resolver.firstFieldOrNull { name = "id" }?.get<Int>() ?: return@runCatching null
            AppUserBean(id = id, name = resolver.firstFieldOrNull { name = "name" }?.get<String>())
        })
    }.onFailure { YLog.warn("Cannot query Android users", it) }.getOrNull()

    private fun Context.appNameWithUser(appName: String, userId: Int): String {
        if (userId == 0) return appName
        val userName = FrameworkTool.appUserName(this, userId, queryAppUsers().orEmpty(), module.resources)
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

    private fun AppErrorProcessData.isFilteredByConfig() =
        (ConfigData.isEnableOnlyShowErrorsInFront && !hasVisibleActivities) ||
            (ConfigData.isEnableOnlyShowErrorsInMain && !isMainProcess)

    /**
     * 处理 APP 进程异常信息展示
     * @param context 当前实例
     */
    private fun AppErrorProcessData.handleShowAppErrorUi(context: Context) {
        // 模块自身崩溃由 handleAppErrorReport 统一处理（通知 + 日志），这里不展示任何 UI
        if (packageName == BuildConfigWrapper.APPLICATION_ID) return

        val userContext = context.forUser(userId)

        /** 当前 APP 名称 */
        val appName = appInfo?.let { userContext.appNameOf(it.packageName, it).ifBlank { it.packageName } } ?: packageName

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
                userContext.isAppCanOpened(packageName) && isMainProcess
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
                notificationResources = module.resources,
                channelName = module.resources.getString(R.string.app_name),
                title = errorNotifyTitle,
                content = module.resources.getString(
                    if (fileName == null && AppErrorRecordData.isRecordingPaused) R.string.app_errors_storage_paused_tip
                    else R.string.app_errors_tip
                ),
                icon = IconCompat.createWithBitmap(module.resources.getDrawableCompat(R.drawable.ic_notify).toBitmap()),
                largeIcon = userContext.appIconOf(packageName)?.toBitmap(),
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
        if (isFilteredByConfig()) return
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
        val classLoader = hostClassLoader ?: return showFailure()
        val renderer = runCatching {
            val dialog = ErrorDisplayDialog(
                hostClassLoader = classLoader,
                userId = userId,
                systemContext = systemContext,
                callbackHandler = hostMainHandler,
                title = display.title,
                resources = resources
            )
            if (!dialog.canShow(onFailure = ::showFailure)) return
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
            isActionAllowed = { !isReleased },
            onFailure = ::showFailure,
            onAction = action@{ action, expiresAt ->
                if (action != ErrorDisplayDialog.Action.REPORT && !isAllowed()) return@action
                when (action) {
                    ErrorDisplayDialog.Action.APP_INFO -> context.openSelfSetting(packageName, userId)
                    ErrorDisplayDialog.Action.REOPEN -> context.openApp(packageName, userId)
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
        val userContext = context.forUser(userId)
        val report = AppErrorReportBean.cloneError(userContext, pid, userId, appInfo?.packageName, info).apply {
            processUid = uid
            jvmError.processStartId = unreportedErrorRecorder?.processStartId(pid).orEmpty()
            isForeground = this@handleAppErrorReport.isForeground
            errorActivity = this@handleAppErrorReport.errorActivity
        }
        return handleAppErrorReport(context, report, processName = processName) { saved, type ->
            reportFileName = saved?.jsonFileName.orEmpty()
            showingType = type
            isReportHandled = true
            val appPackage = appInfo?.packageName
            if (appPackage != null && appPackage != BuildConfigWrapper.APPLICATION_ID && !isFilteredByConfig())
                isMutedByCrashFlood = recordCrashFlood(context, appPackage, userId, showingType)
            showWhenReady(context)
        }
    }
}