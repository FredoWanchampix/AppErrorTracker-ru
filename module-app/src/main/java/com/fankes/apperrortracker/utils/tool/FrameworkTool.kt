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
 * This file is created by fankes on 2022/5/12.
 */
package com.fankes.apperrortracker.utils.tool

import android.content.Context
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppErrorReportBean
import com.fankes.apperrortracker.bean.AppFiltersBean
import com.fankes.apperrortracker.bean.AppInfoBean
import com.fankes.apperrortracker.bean.DebugLogBean
import com.fankes.apperrortracker.bean.MutedAppBean
import com.fankes.apperrortracker.utils.factory.currentUserId
import com.fankes.apperrortracker.utils.factory.execShell
import com.fankes.apperrortracker.utils.factory.isRootAccess
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.tool.FrameworkTool.fetchAppErrorReportsDetail
import com.highcapable.betterandroid.ui.extension.component.launch
import com.highcapable.betterandroid.ui.extension.component.requireLifecycleOwner
import com.highcapable.yukihookapi.hook.factory.systemDataChannel
import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.hook.param.PackageParam
import com.highcapable.yukihookapi.hook.xposed.channel.data.ChannelData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds

/**
 * 系统框架控制工具
 */
object FrameworkTool {

    private const val CALL_REFRESH_HOST_PREFS_DATA = "call_refresh_host_prefs_data"
    private const val CALL_APP_ERROR_REPORTS_DATA_GET = "call_app_error_reports_data_get"
    private const val CALL_APP_ERROR_REPORTS_CHANGED = "call_app_error_reports_changed"
    private const val CALL_APP_ERROR_REPORTS_COUNT_GET = "call_app_error_reports_count_get"
    private const val CALL_MUTED_ERRORS_APPS_COUNT_GET = "call_muted_errors_apps_count_get"
    private const val CALL_MUTED_ERRORS_APP_DATA_GET = "call_muted_app_error_reports_data_get"
    private const val CALL_APP_ERROR_REPORTS_DATA_CLEAR = "call_app_error_reports_data_clear"
    private const val CALL_DEBUG_LOG_DATA_CLEAR = "call_debug_log_data_clear"
    private const val CALL_UNMUTE_ALL_ERRORS_APPS_DATA = "call_unmute_all_errors_apps_data"
    private const val CALL_APP_ERROR_REPORTS_DATA_REMOVE_RESULT = "call_app_error_reports_data_remove_result"
    private const val CALL_APP_ERROR_REPORTS_DATA_CLEAR_RESULT = "call_app_error_reports_data_clear_result"
    private const val CALL_DEBUG_LOG_DATA_CLEAR_RESULT = "call_debug_log_data_clear_result"
    private const val CALL_MUTED_ERRORS_IF_UNLOCK_RESULT = "call_muted_errors_if_unlock_result"
    private const val CALL_MUTED_ERRORS_IF_RESTART_RESULT = "call_muted_errors_if_restart_result"
    private const val CALL_UNMUTE_ERRORS_APP_DATA_RESULT = "call_unmute_errors_app_data_result"
    private const val CALL_UNMUTE_ALL_ERRORS_APPS_DATA_RESULT = "call_unmute_all_errors_apps_data_result"

    private val CALL_APP_ERROR_REPORT_DATA_GET = ChannelData<Int>("call_app_error_report_data_get")
    private val CALL_APP_ERROR_REPORTS_DETAIL_GET = ChannelData<ArrayList<String>>("call_app_error_reports_detail_get")
    private val CALL_DEBUG_LOG_DATA_GET = ChannelData<Int>("call_debug_log_data_get")
    private val CALL_OPEN_SPECIFY_APP = ChannelData<Pair<String, Int>>("call_open_specify_app")
    private val CALL_APP_LIST_DATA_GET = ChannelData<AppFiltersBean>("call_app_info_list_data_get")
    private val CALL_APP_ERROR_REPORTS_DATA_REMOVE = ChannelData<ArrayList<String>>("call_app_error_reports_data_remove")
    private val CALL_APP_LIST_DATA_GET_RESULT = ChannelData<ArrayList<AppInfoBean>>("call_app_info_list_data_get_result")
    private val CALL_APP_ERROR_REPORT_DATA_GET_RESULT = ChannelData<AppErrorReportBean>("call_app_error_report_data_get_result")
    private val CALL_APP_ERROR_REPORTS_DATA_GET_RESULT = ChannelData<ArrayList<AppErrorReportBean.SummaryBean>>("call_app_error_reports_data_get_result")
    private val CALL_APP_ERROR_REPORTS_DETAIL_GET_RESULT = ChannelData<ArrayList<AppErrorReportBean>>("call_app_error_reports_detail_get_result")
    private val CALL_APP_ERROR_REPORTS_COUNT_GET_RESULT = ChannelData<Int>("call_app_error_reports_count_get_result")
    private val CALL_MUTED_ERRORS_APPS_COUNT_GET_RESULT = ChannelData<Int>("call_muted_errors_apps_count_get_result")
    private val CALL_MUTED_ERRORS_APP_DATA_GET_RESULT = ChannelData<ArrayList<MutedAppBean>>("call_muted_app_error_reports_data_get_result")
    private val CALL_DEBUG_LOG_DATA_GET_RESULT = ChannelData<ArrayList<DebugLogBean>>("call_debug_log_data_get_result")
    private val CALL_UNMUTE_ERRORS_APP_DATA = ChannelData<MutedAppBean>("call_unmute_errors_app_data")
    private val CALL_MUTED_ERRORS_IF_UNLOCK = ChannelData<Pair<String, Int>>("call_muted_errors_if_unlock")
    private val CALL_MUTED_ERRORS_IF_RESTART = ChannelData<Pair<String, Int>>("call_muted_errors_if_restart")

    private val CALL_APP_INFOS_GET = ChannelData<Pair<String, ArrayList<Pair<String, Int>>>>("call_app_infos_get")
    private val CALL_APP_INFOS_RESULT = ChannelData<Pair<String, ArrayList<AppInfoBean>>>("call_app_infos_result")
    private val CALL_APP_ICON_GET = ChannelData<Pair<String, Pair<String, Int>>>("call_app_icon_get")
    private val CALL_APP_ICON_RESULT = ChannelData<Pair<String, ByteArray?>>("call_app_icon_result")

    private const val REQUEST_TIMEOUT_MS = 10000L
    private const val CALL_MUTED_APPS_CHANGED = "call_muted_apps_changed"

    /** 通过请求 ID 区分并发请求 */
    private val appInfoCallbacks = mutableMapOf<String, (ArrayList<AppInfoBean>) -> Unit>()

    private val appIconCallbacks = mutableMapOf<String, (ByteArray?) -> Unit>()
    private val mutedAppsVersion = MutableStateFlow(0L)
    private val reportsVersion = MutableStateFlow(0L)
    private val requestLocks = mutableMapOf<String, Mutex>()

    /** 当前模块进程收到的异常记录变更次数 */
    val appErrorReportsVersion = reportsVersion.asStateFlow()

    /** 当前模块进程收到的限时忽略变更次数 */
    val mutedErrorAppsVersion = mutedAppsVersion.asStateFlow()

    private fun <T> request(
        context: Context,
        name: String,
        result: (T?) -> Unit,
        onFinish: () -> Unit = {},
        isConcurrent: Boolean = false,
        send: ((T) -> Unit) -> Unit
    ) {
        context.requireLifecycleOwner().launch {
            var receive: ((T) -> Unit)?
            suspend fun awaitResult() = suspendCancellableCoroutine { continuation ->
                receive = { if (continuation.isActive) continuation.resume(it) }
                send { receive?.invoke(it) }
            }
            val data = try {
                withTimeoutOrNull(REQUEST_TIMEOUT_MS.milliseconds) {
                    if (isConcurrent) awaitResult()
                    else requestLocks.getOrPut(name) { Mutex() }.withLock { awaitResult() }
                }
            } finally {
                receive = null
                onFinish()
            }
            if (data == null) YLog.error("Framework request timed out: $name")
            result(data)
        }
    }

    /**
     * 宿主注册监听
     */
    object Host {

        /** [PackageParam] 实例 */
        private var instance: PackageParam? = null

        /**
         * 注册监听
         * @param instance 实例
         * @param initiate 实例方法体
         * @return [Host]
         */
        fun with(instance: PackageParam, initiate: Host.() -> Unit) = apply { this.instance = instance }.apply(initiate)

        /**
         * 通知系统框架刷新存储的数据
         * @param callback 回调
         */
        fun onRefreshFrameworkPrefsData(callback: () -> Unit) = instance?.dataChannel?.wait(CALL_REFRESH_HOST_PREFS_DATA) { callback() }

        /**
         * 监听使用系统框架打开 APP
         * @param result 回调包名和用户 ID
         */
        fun onOpenAppUsedFramework(result: (Pair<String, Int>) -> Unit) = instance?.dataChannel?.wait(CALL_OPEN_SPECIFY_APP) { result(it) }

        /**
         * 监听发送指定 APP 异常信息
         * @param result 回调数据
         */
        fun onPushAppErrorReportData(result: (Int) -> AppErrorReportBean) {
            instance?.dataChannel?.with { wait(CALL_APP_ERROR_REPORT_DATA_GET) { put(CALL_APP_ERROR_REPORT_DATA_GET_RESULT, result(it)) } }
        }

        /** 通知模块异常记录已经变更 */
        fun notifyAppErrorReportsChanged() = instance?.dataChannel?.put(CALL_APP_ERROR_REPORTS_CHANGED)

        /** 通知模块限时忽略已经变更 */
        fun notifyMutedAppsChanged() = instance?.dataChannel?.put(CALL_MUTED_APPS_CHANGED)

        /**
         * 监听发送 APP 异常信息摘要数组
         * @param result 回调数据
         */
        fun onPushAppErrorReportsData(result: () -> ArrayList<AppErrorReportBean.SummaryBean>) {
            instance?.dataChannel?.with { wait(CALL_APP_ERROR_REPORTS_DATA_GET) { put(CALL_APP_ERROR_REPORTS_DATA_GET_RESULT, result()) } }
        }

        /**
         * 监听发送指定的 APP 异常信息数组
         * @param result 回调要获取的异常信息文件名，回调数据
         */
        fun onPushAppErrorReportsDetailData(result: (ArrayList<String>) -> ArrayList<AppErrorReportBean>) {
            instance?.dataChannel?.with { wait(CALL_APP_ERROR_REPORTS_DETAIL_GET) { put(CALL_APP_ERROR_REPORTS_DETAIL_GET_RESULT, result(it)) } }
        }

        /**
         * 监听发送 APP 异常信息数量
         * @param result 回调数据
         */
        fun onPushAppErrorCount(result: () -> Int) {
            instance?.dataChannel?.with { wait(CALL_APP_ERROR_REPORTS_COUNT_GET) { put(CALL_APP_ERROR_REPORTS_COUNT_GET_RESULT, result()) } }
        }

        /**
         * 监听移除指定 APP 异常信息
         * @param result 回调要移除的异常信息文件名
         */
        fun onRemoveAppErrorReportsData(result: (ArrayList<String>) -> Unit) {
            instance?.dataChannel?.with {
                wait(CALL_APP_ERROR_REPORTS_DATA_REMOVE) {
                    result(it)
                    put(CALL_APP_ERROR_REPORTS_DATA_REMOVE_RESULT)
                }
            }
        }

        /**
         * 监听清空 APP 异常信息数组
         * @param callback 回调
         */
        fun onClearAppErrorReportsData(callback: () -> Unit) {
            instance?.dataChannel?.with {
                wait(CALL_APP_ERROR_REPORTS_DATA_CLEAR) {
                    callback()
                    put(CALL_APP_ERROR_REPORTS_DATA_CLEAR_RESULT)
                }
            }
        }

        /**
         * 监听忽略 APP 的错误直到设备重新解锁
         * @param result 回调包名和用户 ID
         */
        fun onMutedErrorsIfUnlock(result: (Pair<String, Int>) -> Unit) {
            instance?.dataChannel?.with {
                wait(CALL_MUTED_ERRORS_IF_UNLOCK) {
                    result(it)
                    put(CALL_MUTED_ERRORS_IF_UNLOCK_RESULT)
                }
            }
        }

        /**
         * 监听忽略 APP 的错误直到设备重新启动
         * @param result 回调包名和用户 ID
         */
        fun onMutedErrorsIfRestart(result: (Pair<String, Int>) -> Unit) {
            instance?.dataChannel?.with {
                wait(CALL_MUTED_ERRORS_IF_RESTART) {
                    result(it)
                    put(CALL_MUTED_ERRORS_IF_RESTART_RESULT)
                }
            }
        }

        /**
         * 监听发送已忽略异常的 APP 信息数组
         * @param result 回调数据
         */
        fun onPushMutedErrorAppsData(result: () -> ArrayList<MutedAppBean>) {
            instance?.dataChannel?.with { wait(CALL_MUTED_ERRORS_APP_DATA_GET) { put(CALL_MUTED_ERRORS_APP_DATA_GET_RESULT, result()) } }
        }

        /**
         * 监听发送已忽略异常的 APP 数量
         * @param result 回调数据
         */
        fun onPushMutedErrorAppsCount(result: () -> Int) {
            instance?.dataChannel?.with { wait(CALL_MUTED_ERRORS_APPS_COUNT_GET) { put(CALL_MUTED_ERRORS_APPS_COUNT_GET_RESULT, result()) } }
        }

        /**
         * 监听取消指定已忽略异常的 APP
         * @param result 回调数据
         */
        fun onUnmuteErrorApp(result: (MutedAppBean) -> Unit) {
            instance?.dataChannel?.with {
                wait(CALL_UNMUTE_ERRORS_APP_DATA) {
                    result(it)
                    put(CALL_UNMUTE_ERRORS_APP_DATA_RESULT)
                }
            }
        }

        /**
         * 监听取消全部已忽略异常的 APP
         * @param callback 回调
         */
        fun onUnmuteAllErrorApps(callback: () -> Unit) {
            instance?.dataChannel?.with {
                wait(CALL_UNMUTE_ALL_ERRORS_APPS_DATA) {
                    callback()
                    put(CALL_UNMUTE_ALL_ERRORS_APPS_DATA_RESULT)
                }
            }
        }

        /**
         * 监听发送已安装 APP 列表数组
         * @param result 回调数据
         */
        fun onPushAppListData(result: (AppFiltersBean) -> ArrayList<AppInfoBean>) {
            instance?.dataChannel?.with {
                wait(CALL_APP_LIST_DATA_GET) { filters ->
                    thread(isDaemon = true, name = "AppListQuery") {
                        val apps = try {
                            result(filters)
                        } catch (e: Exception) {
                            YLog.error("Cannot query installed apps", e)
                            arrayListOf()
                        }
                        put(CALL_APP_LIST_DATA_GET_RESULT, apps)
                    }
                }
            }
        }

        /**
         * 监听按包名和用户查询当前应用信息
         * @param result 查询结果
         */
        fun onPushAppInfos(result: (ArrayList<Pair<String, Int>>) -> ArrayList<AppInfoBean>) {
            instance?.dataChannel?.with {
                wait(CALL_APP_INFOS_GET) { (requestId, apps) ->
                    thread(isDaemon = true, name = "AppInfoQuery") {
                        val infos = try {
                            result(apps)
                        } catch (e: Exception) {
                            YLog.error("Cannot query app information", e)
                            arrayListOf()
                        }
                        put(CALL_APP_INFOS_RESULT, requestId to infos)
                    }
                }
            }
        }

        /**
         * 监听按需获取应用图标，图标在后台读取并转换为 PNG
         * @param result 查询结果
         */
        fun onPushAppIcon(result: (Pair<String, Int>) -> ByteArray?) {
            instance?.dataChannel?.with {
                wait(CALL_APP_ICON_GET) { (requestId, app) ->
                    thread(isDaemon = true, name = "AppIconQuery") {
                        val bytes = try {
                            result(app)
                        } catch (e: Exception) {
                            YLog.error("Cannot load app icon for ${app.first} --user ${app.second}", e)
                            null
                        }
                        put(CALL_APP_ICON_RESULT, requestId to bytes)
                    }
                }
            }
        }

        /**
         * 监听发送调试日志数组
         * @param result 回调要获取的最大条数，回调数据
         */
        fun onPushDebugLogData(result: (Int) -> ArrayList<DebugLogBean>) {
            instance?.dataChannel?.with { wait(CALL_DEBUG_LOG_DATA_GET) { put(CALL_DEBUG_LOG_DATA_GET_RESULT, result(it)) } }
        }

        /**
         * 监听清空调试日志
         * @param callback 回调
         */
        fun onClearDebugLogData(callback: () -> Unit) {
            instance?.dataChannel?.with {
                wait(CALL_DEBUG_LOG_DATA_CLEAR) {
                    callback()
                    put(CALL_DEBUG_LOG_DATA_CLEAR_RESULT)
                }
            }
        }
    }

    /**
     * 重启系统
     * @param context 实例
     */
    fun restartSystem(context: Context) {
        /** 当 Root 权限获取失败时显示对话框 */
        fun showWhenAccessRootFail() =
            context.showDialog {
                title = context.getString(R.string.access_root_fail)
                msg = context.getString(R.string.access_root_fail_tip)
                confirmButton(context.getString(R.string.got_it))
            }
        context.showDialog {
            title = context.getString(R.string.notice)
            msg = context.getString(R.string.are_you_sure_restart_system)
            confirmButton {
                if (isRootAccess)
                    execShell(cmd = "reboot")
                else showWhenAccessRootFail()
            }
            neutralButton(context.getString(R.string.fast_restart)) {
                context.showDialog {
                    title = context.getString(R.string.warning)
                    msg = context.getString(R.string.fast_restart_problem)
                    confirmButton {
                        if (isRootAccess)
                            execShell(cmd = "killall zygote")
                        else showWhenAccessRootFail()
                    }
                    cancelButton()
                }
            }
            cancelButton()
        }
    }

    /**
     * 检查模块是否激活
     * @param context 实例
     * @param result 成功后回调
     */
    fun checkingActivated(context: Context, result: (Boolean) -> Unit) =
        request(context, "checkVersionMatch", { result(it == true) }) { receive ->
            context.applicationContext.systemDataChannel().checkVersionMatch(result = receive)
        }

    /**
     * 通知系统框架刷新存储的数据
     * @param context 实例
     */
    fun refreshFrameworkPrefsData(context: Context) = context.applicationContext.systemDataChannel().put(CALL_REFRESH_HOST_PREFS_DATA)

    /**
     * 使用系统框架打开 [packageName]
     * @param context 实例
     * @param packageName APP 包名
     * @param userId APP 用户 ID
     */
    fun openAppUsedFramework(context: Context, packageName: String, userId: Int) =
        context.applicationContext.systemDataChannel().put(CALL_OPEN_SPECIFY_APP, Pair(packageName, userId))

    /**
     * 在模块进程中监听记录变更，只保存版本，不持有页面
     * @param context 实例
     */
    fun observeAppErrorReportsChanges(context: Context) {
        context.applicationContext.systemDataChannel().wait(CALL_APP_ERROR_REPORTS_CHANGED) { reportsVersion.value++ }
    }

    /** 在模块进程中监听限时忽略变更 */
    fun observeMutedAppsChanges(context: Context) {
        context.applicationContext.systemDataChannel().wait(CALL_MUTED_APPS_CHANGED) { mutedAppsVersion.value++ }
    }

    /**
     * 获取指定 APP 异常信息
     * @param context 实例
     * @param pid 当前进程 ID
     * @param result 回调数据
     */
    fun fetchAppErrorReportData(context: Context, pid: Int, result: (AppErrorReportBean?) -> Unit) =
        request(context, CALL_APP_ERROR_REPORT_DATA_GET_RESULT.key, result) { receive ->
            context.applicationContext.systemDataChannel().with {
                wait(CALL_APP_ERROR_REPORT_DATA_GET_RESULT, result = receive)
                put(CALL_APP_ERROR_REPORT_DATA_GET, pid)
            }
        }

    /**
     * 获取 APP 异常信息摘要数组
     *
     * 摘要不包含异常堆栈，避免记录较多时通过广播传回的数据占满 Binder 缓冲区，完整内容使用 [fetchAppErrorReportsDetail] 获取
     * @param context 实例
     * @param result 回调数据
     */
    fun fetchAppErrorReportsData(context: Context, result: (ArrayList<AppErrorReportBean.SummaryBean>?) -> Unit) =
        request(context, CALL_APP_ERROR_REPORTS_DATA_GET_RESULT.key, result) { receive ->
            context.applicationContext.systemDataChannel().with {
                wait(CALL_APP_ERROR_REPORTS_DATA_GET_RESULT, result = receive)
                put(CALL_APP_ERROR_REPORTS_DATA_GET)
            }
        }

    /**
     * 获取指定的 APP 异常信息数组
     *
     * 每次传回的数据量随数量增长，数量较多时需要分批获取
     * @param context 实例
     * @param fileNames 异常信息文件名 - [AppErrorReportBean.SummaryBean.fileName]
     * @param result 回调数据 - 已被移除的异常信息不会包含在内
     */
    fun fetchAppErrorReportsDetail(context: Context, fileNames: List<String>, result: (ArrayList<AppErrorReportBean>?) -> Unit) =
        request(context, CALL_APP_ERROR_REPORTS_DETAIL_GET_RESULT.key, result) { receive ->
            context.applicationContext.systemDataChannel().with {
                wait(CALL_APP_ERROR_REPORTS_DETAIL_GET_RESULT, result = receive)
                put(CALL_APP_ERROR_REPORTS_DETAIL_GET, ArrayList(fileNames))
            }
        }

    /**
     * 获取 APP 异常信息数量
     *
     * 只传回数量，不传回记录内容
     * @param context 实例
     * @param result 回调数据
     */
    fun fetchAppErrorCount(context: Context, result: (Int?) -> Unit) =
        request(context, CALL_APP_ERROR_REPORTS_COUNT_GET_RESULT.key, result) { receive ->
            context.applicationContext.systemDataChannel().with {
                wait(CALL_APP_ERROR_REPORTS_COUNT_GET_RESULT, result = receive)
                put(CALL_APP_ERROR_REPORTS_COUNT_GET)
            }
        }

    /**
     * 移除指定 APP 异常信息
     *
     * 只传回文件名，避免把整份异常信息再传一遍
     * @param context 实例
     * @param fileNames 指定 APP 异常信息文件名 - [AppErrorReportBean.SummaryBean.fileName]
     * @param callback 是否收到宿主确认，超时为 false
     */
    fun removeAppErrorReportsData(context: Context, fileNames: List<String>, callback: (Boolean) -> Unit) =
        request(context, CALL_APP_ERROR_REPORTS_DATA_REMOVE_RESULT, { callback(it != null) }) { receive ->
            context.applicationContext.systemDataChannel().with {
                wait(CALL_APP_ERROR_REPORTS_DATA_REMOVE_RESULT) { receive(Unit) }
                put(CALL_APP_ERROR_REPORTS_DATA_REMOVE, ArrayList(fileNames))
            }
        }

    /**
     * 清空 APP 异常信息数组
     * @param context 实例
     * @param callback 是否收到宿主确认，超时为 false
     */
    fun clearAppErrorReportsData(context: Context, callback: (Boolean) -> Unit) =
        request(context, CALL_APP_ERROR_REPORTS_DATA_CLEAR_RESULT, { callback(it != null) }) { receive ->
            context.applicationContext.systemDataChannel().with {
                wait(CALL_APP_ERROR_REPORTS_DATA_CLEAR_RESULT) { receive(Unit) }
                put(CALL_APP_ERROR_REPORTS_DATA_CLEAR)
            }
        }

    /**
     * 忽略 [packageName] 的错误直到设备重新解锁
     * @param context 实例
     * @param packageName APP 包名
     * @param userId 发生异常的 Android 用户 ID
     * @param callback 是否收到宿主确认，超时为 false
     */
    fun mutedErrorsIfUnlock(context: Context, packageName: String, userId: Int, callback: (Boolean) -> Unit) =
        request(context, CALL_MUTED_ERRORS_IF_UNLOCK_RESULT, { callback(it != null) }) { receive ->
            context.applicationContext.systemDataChannel().with {
                wait(CALL_MUTED_ERRORS_IF_UNLOCK_RESULT) { receive(Unit) }
                put(CALL_MUTED_ERRORS_IF_UNLOCK, packageName to userId)
            }
        }

    /**
     * 忽略 [packageName] 的错误直到设备重新启动
     * @param context 实例
     * @param packageName APP 包名
     * @param userId 发生异常的 Android 用户 ID
     * @param callback 是否收到宿主确认，超时为 false
     */
    fun mutedErrorsIfRestart(context: Context, packageName: String, userId: Int, callback: (Boolean) -> Unit) =
        request(context, CALL_MUTED_ERRORS_IF_RESTART_RESULT, { callback(it != null) }) { receive ->
            context.applicationContext.systemDataChannel().with {
                wait(CALL_MUTED_ERRORS_IF_RESTART_RESULT) { receive(Unit) }
                put(CALL_MUTED_ERRORS_IF_RESTART, packageName to userId)
            }
        }

    /**
     * 获取已忽略异常的 APP 信息数组
     * @param context 实例
     * @param result 回调数据
     */
    fun fetchMutedErrorAppsData(context: Context, result: (ArrayList<MutedAppBean>?) -> Unit) =
        request(context, CALL_MUTED_ERRORS_APP_DATA_GET_RESULT.key, result) { receive ->
            context.applicationContext.systemDataChannel().with {
                wait(CALL_MUTED_ERRORS_APP_DATA_GET_RESULT, result = receive)
                put(CALL_MUTED_ERRORS_APP_DATA_GET)
            }
        }

    /**
     * 取消指定已忽略异常的 APP
     * @param context 实例
     * @param mutedErrorApp 指定已忽略异常的 APP 信息
     * @param callback 是否收到宿主确认，超时为 false
     */
    fun unmuteErrorApp(context: Context, mutedErrorApp: MutedAppBean, callback: (Boolean) -> Unit) =
        request(context, CALL_UNMUTE_ERRORS_APP_DATA_RESULT, { callback(it != null) }) { receive ->
            context.applicationContext.systemDataChannel().with {
                wait(CALL_UNMUTE_ERRORS_APP_DATA_RESULT) { receive(Unit) }
                put(CALL_UNMUTE_ERRORS_APP_DATA, mutedErrorApp)
            }
        }

    /**
     * 获取已忽略异常的 APP 数量
     * @param context 实例
     * @param result 回调数据
     */
    fun fetchMutedErrorAppsCount(context: Context, result: (Int?) -> Unit) =
        request(context, CALL_MUTED_ERRORS_APPS_COUNT_GET_RESULT.key, result) { receive ->
            context.applicationContext.systemDataChannel().with {
                wait(CALL_MUTED_ERRORS_APPS_COUNT_GET_RESULT, result = receive)
                put(CALL_MUTED_ERRORS_APPS_COUNT_GET)
            }
        }

    /**
     * 取消全部已忽略异常的 APP
     * @param context 实例
     * @param callback 是否收到宿主确认，超时为 false
     */
    fun unmuteAllErrorApps(context: Context, callback: (Boolean) -> Unit) =
        request(context, CALL_UNMUTE_ALL_ERRORS_APPS_DATA_RESULT, { callback(it != null) }) { receive ->
            context.applicationContext.systemDataChannel().with {
                wait(CALL_UNMUTE_ALL_ERRORS_APPS_DATA_RESULT) { receive(Unit) }
                put(CALL_UNMUTE_ALL_ERRORS_APPS_DATA)
            }
        }

    /**
     * 获取已安装 APP 列表数组
     * @param context 实例
     * @param appFilters 过滤条件
     * @param result 回调数据
     */
    fun fetchAppListData(context: Context, appFilters: AppFiltersBean, result: (ArrayList<AppInfoBean>?) -> Unit) =
        request(context, CALL_APP_LIST_DATA_GET_RESULT.key, result) { receive ->
            context.applicationContext.systemDataChannel().with {
                wait(CALL_APP_LIST_DATA_GET_RESULT, result = receive)
                put(CALL_APP_LIST_DATA_GET, appFilters.copy(userId = currentUserId))
            }
        }

    /**
     * 从系统框架查询当前应用信息，按批发送且不包含图标
     * @param context 实例
     * @param apps 包名和用户 ID
     * @param result 查询结果 - 超时或失败时为空，不代表应用已卸载
     */
    fun fetchAppInfos(context: Context, apps: List<Pair<String, Int>>, result: (ArrayList<AppInfoBean>) -> Unit) {
        val batches = apps.distinct().chunked(100)
        val infos = arrayListOf<AppInfoBean>()
        fun fetchBatch(index: Int) {
            if (index == batches.size) return result(infos)
            val requestId = UUID.randomUUID().toString()
            request(context, CALL_APP_INFOS_RESULT.key, { batch ->
                if (batch.isNullOrEmpty()) result(arrayListOf())
                else {
                    infos.addAll(batch)
                    fetchBatch(index + 1)
                }
            }, onFinish = { appInfoCallbacks.remove(requestId) }, isConcurrent = true) { receive ->
                appInfoCallbacks[requestId] = receive
                context.applicationContext.systemDataChannel().with {
                    wait(CALL_APP_INFOS_RESULT) { (id, data) -> appInfoCallbacks.remove(id)?.invoke(data) }
                    put(CALL_APP_INFOS_GET, requestId to ArrayList(batches[index]))
                }
            }
        }
        fetchBatch(0)
    }

    /**
     * 从系统框架按需获取应用图标
     * @param context 实例
     * @param packageName 包名
     * @param userId 用户 ID
     * @param result PNG 数据 - 图标不存在、超时或失败时为 null
     */
    fun fetchAppIcon(context: Context, packageName: String, userId: Int, result: (ByteArray?) -> Unit) {
        val requestId = UUID.randomUUID().toString()
        request(context, CALL_APP_ICON_RESULT.key, { result(it?.second) },
            onFinish = { appIconCallbacks.remove(requestId) }, isConcurrent = true) { receive ->
            appIconCallbacks[requestId] = { receive(requestId to it) }
            // Application 监听不需要在每次图标回包时同步查询前台任务
            val channel = context.applicationContext.systemDataChannel()
            channel.wait(CALL_APP_ICON_RESULT) { (id, data) -> appIconCallbacks.remove(id)?.invoke(data) }
            // 广播发送包含同步 Binder 调用，不能阻塞滑动和触摸处理
            context.requireLifecycleOwner().launch(Dispatchers.IO) {
                channel.put(CALL_APP_ICON_GET, requestId to (packageName to userId))
            }
        }
    }

    /**
     * 获取调试日志数组
     *
     * 只获取最新的指定条数，避免日志较多时通过广播传回的数据占满 Binder 缓冲区
     * @param context 实例
     * @param limit 最大条数
     * @param result 回调数据 - 按时间从旧到新排序，10 秒无响应时为 null
     */
    fun fetchDebugLogData(context: Context, limit: Int, result: (ArrayList<DebugLogBean>?) -> Unit) =
        request(context, CALL_DEBUG_LOG_DATA_GET_RESULT.key, result) { receive ->
            context.applicationContext.systemDataChannel().with {
                wait(CALL_DEBUG_LOG_DATA_GET_RESULT, result = receive)
                put(CALL_DEBUG_LOG_DATA_GET, limit)
            }
        }

    /**
     * 清空调试日志
     * @param context 实例
     * @param callback 是否收到宿主确认，超时为 false
     */
    fun clearDebugLogData(context: Context, callback: (Boolean) -> Unit) =
        request(context, CALL_DEBUG_LOG_DATA_CLEAR_RESULT, { callback(it != null) }) { receive ->
            context.applicationContext.systemDataChannel().with {
                wait(CALL_DEBUG_LOG_DATA_CLEAR_RESULT) { receive(Unit) }
                put(CALL_DEBUG_LOG_DATA_CLEAR)
            }
        }
}