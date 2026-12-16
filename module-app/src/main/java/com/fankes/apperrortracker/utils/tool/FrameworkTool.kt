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
import android.content.res.Resources
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.AppErrorReportBean
import com.fankes.apperrortracker.bean.AppFiltersBean
import com.fankes.apperrortracker.bean.AppInfoBean
import com.fankes.apperrortracker.bean.AppUserBean
import com.fankes.apperrortracker.bean.DebugLogBean
import com.fankes.apperrortracker.bean.MutedAppBean
import com.fankes.apperrortracker.bean.ReportFiltersBean
import com.fankes.apperrortracker.bean.ReportHistoryBean
import com.fankes.apperrortracker.bean.ReportStorageResult
import com.fankes.apperrortracker.data.AppErrorRecordData
import com.fankes.apperrortracker.utils.factory.currentUserId
import com.fankes.apperrortracker.utils.factory.execShell
import com.fankes.apperrortracker.utils.factory.isRootAccess
import com.fankes.apperrortracker.utils.factory.showDialog
import com.highcapable.betterandroid.ui.extension.component.launch
import com.highcapable.betterandroid.ui.extension.component.requireLifecycleOwner
import com.highcapable.yukihookapi.hook.factory.systemDataChannel
import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.hook.param.PackageParam
import com.highcapable.yukihookapi.hook.xposed.channel.data.ChannelData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.Serializable
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds

/**
 * 系统框架控制工具
 */
object FrameworkTool {

    private const val CALL_REFRESH_HOST_PREFS_DATA = "call_refresh_host_prefs_data"
    private const val CALL_APP_ERROR_REPORTS_CHANGED = "call_app_error_reports_changed"
    private const val CALL_MUTED_APPS_CHANGED = "call_muted_apps_changed"
    private const val CALL_APP_USERS_GET = "call_app_users_get"
    private const val CALL_REPORT_RECORDING_PAUSED_GET = "report_recording_paused_get"
    private const val CALL_DEBUG_LOG_DATA_CLEAR = "call_debug_log_data_clear"

    private val CALL_DEBUG_LOG_DATA_CLEAR_RESULT = ChannelData<Boolean>("call_debug_log_data_clear_result")
    private val CALL_DEBUG_LOG_DATA_GET = ChannelData<Int>("call_debug_log_data_get")
    private val CALL_APP_LIST_DATA_GET = ChannelData<AppFiltersBean>("call_app_info_list_data_get")
    private val CALL_APP_LIST_DATA_GET_RESULT = ChannelData<ArrayList<AppInfoBean>>("call_app_info_list_data_get_result")
    private val CALL_APP_USERS_RESULT = ChannelData<ArrayList<AppUserBean>>("call_app_users_result")
    private val CALL_APP_SETTINGS_OPEN = ChannelData<Pair<String, Int>>("call_app_settings_open")
    private val CALL_APP_SETTINGS_OPEN_RESULT = ChannelData<Boolean>("call_app_settings_open_result")
    private val CALL_REPORT_RECORDING_PAUSED_RESULT = ChannelData<Boolean>("report_recording_paused_result")
    private val CALL_DEBUG_LOG_DATA_GET_RESULT = ChannelData<ArrayList<DebugLogBean>>("call_debug_log_data_get_result")

    private val CALL_APP_INFOS_GET = ChannelData<Pair<String, ArrayList<Pair<String, Int>>>>("call_app_infos_get")
    private val CALL_APP_INFOS_RESULT = ChannelData<Pair<String, ArrayList<AppInfoBean>>>("call_app_infos_result")
    private val CALL_APP_ICON_GET = ChannelData<Pair<String, Pair<String, Int>>>("call_app_icon_get")
    private val CALL_APP_ICON_RESULT = ChannelData<Pair<String, ByteArray?>>("call_app_icon_result")

    private val CALL_APP_ERROR_REPORT_HISTORY_REQUEST = ChannelData<Pair<String, Any>>("report_history_request")
    private val CALL_APP_ERROR_REPORT_HISTORY_RESULT = ChannelData<ArrayList<Any>>("report_history_response")
    private val CALL_APP_ERROR_REPORT_HISTORY_EXPORT_CANCEL = ChannelData<String>("cancel_history_export")

    private const val REQUEST_TIMEOUT_MS = 10000L
    private const val CLEAR_REPORTS_TIMEOUT_MS = 120000L

    private data class HistoryAction(
        val type: Type,
        val names: ArrayList<String> = arrayListOf(),
        val digest: String = "",
        val compressedNames: ByteArray? = null
    ) : Serializable {

        enum class Type { COUNT, DETAIL, EXISTING, REMOVE, CLEAR }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false

            other as HistoryAction

            if (type != other.type) return false
            if (names != other.names) return false
            if (digest != other.digest) return false
            if (!compressedNames.contentEquals(other.compressedNames)) return false

            return true
        }

        override fun hashCode(): Int {
            var result = type.hashCode()
            result = 31 * result + names.hashCode()
            result = 31 * result + digest.hashCode()
            result = 31 * result + (compressedNames?.contentHashCode() ?: 0)
            return result
        }
    }

    private data class ExportBatch(val names: ArrayList<String>) : Serializable

    private data class MuteAction(val type: Type, val app: MutedAppBean? = null) : Serializable {
        enum class Type { LIST, COUNT, MUTE, UNMUTE, CLEAR }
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

        /** 通知模块异常记录或索引状态已变更 */
        fun notifyAppErrorReportsChanged() {
            runCatching { instance?.dataChannel?.put(CALL_APP_ERROR_REPORTS_CHANGED) }
                .onFailure { YLog.error("Cannot notify error history changes", it) }
        }

        /** 通知模块限时忽略已经变更 */
        fun notifyMutedAppsChanged() {
            runCatching { instance?.dataChannel?.put(CALL_MUTED_APPS_CHANGED) }
                .onFailure { YLog.error("Cannot notify muted apps changes", it) }
        }

        /** 监听异常历史与忽略请求，历史未就绪时仅拒绝历史请求 */
        fun onReportHistoryRequest(
            appInfo: (String, Int) -> AppInfoBean,
            mutedApps: () -> List<MutedAppBean>,
            mutedCount: () -> Int,
            mute: (MutedAppBean) -> Unit,
            unmute: (MutedAppBean) -> Unit,
            unmuteAll: () -> Unit
        ) {
            instance?.dataChannel?.with {
                wait(CALL_REPORT_RECORDING_PAUSED_GET) {
                    put(CALL_REPORT_RECORDING_PAUSED_RESULT, AppErrorRecordData.refreshRecordingPaused())
                }
                wait(CALL_APP_ERROR_REPORT_HISTORY_EXPORT_CANCEL, result = AppErrorRecordData::cancelExport)
                wait(CALL_APP_ERROR_REPORT_HISTORY_REQUEST) { [id, payload] ->
                    fun reply(result: ReportStorageResult<List<Any>?>) {
                        runCatching {
                            val status = if (result.status == ReportStorageResult.Status.READY && result.value == null)
                                ReportStorageResult.Status.CHANGED else result.status
                            // 正文是顶层列表元素，由 DataChannel 拆分，而不是嵌进一个结果对象
                            put(CALL_APP_ERROR_REPORT_HISTORY_RESULT, arrayListOf<Any>(id, status).apply { result.value?.let(::addAll) })
                        }.onFailure { YLog.error("Cannot send error history result for $id", it) }
                    }
                    when (payload) {
                        is ExportBatch -> AppErrorRecordData.readReportsForExport(id, payload.names, ::reply)
                        is MuteAction -> reply(handleMutedAppsRequest(payload, mutedApps, mutedCount, mute, unmute, unmuteAll))
                        else -> AppErrorRecordData.request({ handleReportHistoryRequest(payload, appInfo) }, ::reply)
                    }
                }
            }
        }

        /**
         * 监听发送已安装 APP 列表数组
         * @param scope 宿主查询作用域，卸载模块时取消
         * @param result 回调数据，查询失败时为 null
         */
        fun onPushAppListData(scope: CoroutineScope, result: suspend (AppFiltersBean) -> ArrayList<AppInfoBean>?) {
            instance?.dataChannel?.with {
                wait(CALL_APP_LIST_DATA_GET) { filters ->
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                val apps = result(filters)
                                ensureActive()
                                apps?.let { put(CALL_APP_LIST_DATA_GET_RESULT, it) }
                            }
                        }.onFailure {
                            if (it is CancellationException) throw it
                            YLog.error("Cannot deliver installed apps query", it)
                        }
                    }
                }
            }
        }

        /**
         * 监听系统用户列表查询
         * @param result 系统用户列表，查询失败时为 null
         */
        fun onPushAppUsers(result: () -> ArrayList<AppUserBean>?) {
            instance?.dataChannel?.with {
                wait(CALL_APP_USERS_GET) {
                    val users = runCatching(result).onFailure { YLog.error("Cannot query system users", it) }.getOrNull()
                    users?.let { put(CALL_APP_USERS_RESULT, it) }
                }
            }
        }

        /**
         * 监听按包名和用户打开应用设置
         * @param open 回调包名和用户 ID，返回是否启动成功
         */
        fun onOpenAppSettings(open: (String, Int) -> Boolean) {
            instance?.dataChannel?.with {
                wait(CALL_APP_SETTINGS_OPEN) { [packageName, userId] ->
                    put(CALL_APP_SETTINGS_OPEN_RESULT, open(packageName, userId))
                }
            }
        }

        /**
         * 监听按包名和用户查询当前应用信息
         * @param scope 宿主查询作用域，卸载模块时取消
         * @param result 查询结果
         */
        fun onPushAppInfos(scope: CoroutineScope, result: suspend (ArrayList<Pair<String, Int>>) -> ArrayList<AppInfoBean>) {
            instance?.dataChannel?.with {
                wait(CALL_APP_INFOS_GET) { [requestId, apps] ->
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                val infos = runCatching { result(apps) }.getOrElse {
                                    if (it is CancellationException) throw it
                                    YLog.error("Cannot query app information", it)
                                    arrayListOf()
                                }
                                ensureActive()
                                put(CALL_APP_INFOS_RESULT, requestId to infos)
                            }
                        }.onFailure {
                            if (it is CancellationException) throw it
                            YLog.error("Cannot deliver app information query for $requestId", it)
                        }
                    }
                }
            }
        }

        /**
         * 监听按需获取应用图标，图标在后台读取并转换为 PNG
         * @param scope 宿主查询作用域，卸载模块时取消
         * @param result 查询结果
         */
        fun onPushAppIcon(scope: CoroutineScope, result: suspend (Pair<String, Int>) -> ByteArray?) {
            instance?.dataChannel?.with {
                wait(CALL_APP_ICON_GET) { [requestId, app] ->
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                val bytes = runCatching { result(app) }.getOrElse {
                                    if (it is CancellationException) throw it
                                    YLog.error("Cannot load app icon for ${app.first} --user ${app.second}", it)
                                    null
                                }
                                ensureActive()
                                put(CALL_APP_ICON_RESULT, requestId to bytes)
                            }
                        }.onFailure {
                            if (it is CancellationException) throw it
                            YLog.error("Cannot deliver app icon query for $requestId", it)
                        }
                    }
                }
            }
        }

        /**
         * 监听发送调试日志数组
         * @param scope 宿主查询作用域，卸载模块时取消
         * @param result 回调要获取的最大条数，读取失败时返回 null
         */
        fun onPushDebugLogData(scope: CoroutineScope, result: suspend (Int) -> ArrayList<DebugLogBean>?) {
            instance?.dataChannel?.with {
                wait(CALL_DEBUG_LOG_DATA_GET) { limit ->
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                val logs = result(limit)
                                ensureActive()
                                logs?.let { put(CALL_DEBUG_LOG_DATA_GET_RESULT, it) }
                            }
                        }.onFailure {
                            if (it is CancellationException) throw it
                            YLog.error("Cannot deliver debug logs", it)
                        }
                    }
                }
            }
        }

        /**
         * 监听清空调试日志
         * @param callback 回调清除是否成功
         */
        fun onClearDebugLogData(callback: () -> Boolean) {
            instance?.dataChannel?.with {
                wait(CALL_DEBUG_LOG_DATA_CLEAR) {
                    val cleared = runCatching(callback).onFailure { YLog.error("Cannot clear debug logs", it) }.getOrDefault(false)
                    put(CALL_DEBUG_LOG_DATA_CLEAR_RESULT, cleared)
                }
            }
        }

        private fun handleMutedAppsRequest(
            action: MuteAction,
            mutedApps: () -> List<MutedAppBean>,
            mutedCount: () -> Int,
            mute: (MutedAppBean) -> Unit,
            unmute: (MutedAppBean) -> Unit,
            unmuteAll: () -> Unit
        ) = runCatching {
            val value = when (action.type) {
                MuteAction.Type.LIST -> mutedApps()
                MuteAction.Type.COUNT -> listOf(mutedCount())
                MuteAction.Type.MUTE -> {
                    mute(checkNotNull(action.app))
                    emptyList()
                }
                MuteAction.Type.UNMUTE -> {
                    unmute(checkNotNull(action.app))
                    emptyList()
                }
                MuteAction.Type.CLEAR -> {
                    unmuteAll()
                    emptyList()
                }
            }
            ReportStorageResult(ReportStorageResult.Status.READY, value)
        }.getOrElse {
            YLog.error("Cannot handle muted apps request", it)
            ReportStorageResult(ReportStorageResult.Status.FAILED)
        }

        private fun handleReportHistoryRequest(payload: Any, appInfo: (String, Int) -> AppInfoBean): List<Any>? = when (payload) {
            is Int -> listOf(AppErrorRecordData.readLatestReport(payload))
            is ReportHistoryBean.Request -> AppErrorRecordData.readHistoryPage(payload, appInfo)?.let {
                listOf(it.copy(rows = arrayListOf())) + it.rows
            }
            is ReportHistoryBean.AppCandidatesRequest -> listOf(AppErrorRecordData.readAppCandidates(payload, appInfo))
            is ReportHistoryBean.AppUsersRequest -> AppErrorRecordData.readReportAppUsers(payload, appInfo)
            is ReportHistoryBean.VersionsRequest -> AppErrorRecordData.readReportVersions(payload).versions
            is ReportHistoryBean.ScopeRequest -> AppErrorRecordData.readSelectionScope(payload, appInfo)?.let {
                listOf(ReportHistoryBean.ScopeHeader(it.revision, it.nextKey), encodeScope(it.keys))
            }
            is HistoryAction -> when (payload.type) {
                HistoryAction.Type.COUNT -> listOf(AppErrorRecordData.countReports())
                HistoryAction.Type.DETAIL -> AppErrorRecordData.readReportDetails(payload.names)
                HistoryAction.Type.EXISTING -> {
                    val names = decodeNames(payload.compressedNames)
                    listOf(encodeNames(AppErrorRecordData.findExistingFileNames(names)))
                }
                HistoryAction.Type.REMOVE -> {
                    AppErrorRecordData.remove(decodeNames(payload.compressedNames))
                    emptyList()
                }
                HistoryAction.Type.CLEAR -> listOf(AppErrorRecordData.clearAll(payload.digest))
            }
            else -> error("Unknown error history request")
        }
    }

    /** 通过请求 ID 区分并发请求 */
    private val appInfoCallbacks = mutableMapOf<String, (ArrayList<AppInfoBean>) -> Unit>()
    private val appIconCallbacks = mutableMapOf<String, (ByteArray?) -> Unit>()
    private val historyCallbacks = mutableMapOf<String, (ArrayList<Any>) -> Unit>()
    private val requestLocks = mutableMapOf<String, Mutex>()
    private var appUsers = emptyList<AppUserBean>()

    private val reportsVersion = MutableStateFlow(0L)
    private val mutedAppsVersion = MutableStateFlow(0L)

    /** 当前模块进程收到的异常记录变更次数 */
    val appErrorReportsVersion = reportsVersion.asStateFlow()

    /** 当前模块进程收到的限时忽略变更次数 */
    val mutedErrorAppsVersion = mutedAppsVersion.asStateFlow()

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
            context.systemDataChannel().checkVersionMatch(result = receive)
        }

    /**
     * 通知系统框架刷新存储的数据
     * @param context 实例
     */
    fun refreshFrameworkPrefsData(context: Context) = context.systemDataChannel().put(CALL_REFRESH_HOST_PREFS_DATA)

    /**
     * 在模块进程中监听记录变更，只保存版本，不持有页面
     * @param context 实例
     */
    fun observeAppErrorReportsChanges(context: Context) {
        context.applicationContext.systemDataChannel().with {
            wait(CALL_APP_ERROR_REPORTS_CHANGED) { reportsVersion.value++ }
            wait(CALL_APP_ERROR_REPORT_HISTORY_RESULT) { response ->
                (response.firstOrNull() as? String)?.let { historyCallbacks.remove(it)?.invoke(response) }
            }
        }
    }

    /** 获取指定进程最近的异常报告 */
    fun fetchAppErrorReportData(context: Context, pid: Int, result: (ReportStorageResult<AppErrorReportBean>) -> Unit) =
        requestHistory(context, pid, { it.single() as AppErrorReportBean }, result)

    /** 获取完整匹配范围的一页和总数 */
    fun fetchAppErrorReportsData(context: Context, page: ReportHistoryBean.Request,
        result: (ReportStorageResult<ReportHistoryBean.Page>) -> Unit) =
        requestHistory(context, page, {
            (it.first() as ReportHistoryBean.Page).copy(rows = ArrayList(it.filterIsInstance<ReportHistoryBean.Row>()))
        }, result)

    /** 获取匹配的历史应用候选及是否还有下一页 */
    fun fetchReportAppCandidates(context: Context, request: ReportHistoryBean.AppCandidatesRequest,
        callback: (ReportStorageResult<ReportHistoryBean.AppCandidatesPage>) -> Unit) =
        requestHistory(context, request, { it.single() as ReportHistoryBean.AppCandidatesPage }, callback)

    /** 获取指定包名在完整历史中涉及的用户对应的应用 */
    fun fetchReportAppUsers(context: Context, request: ReportHistoryBean.AppUsersRequest,
        callback: (ReportStorageResult<List<AppInfoBean>>) -> Unit) =
        requestHistory(context, request, { it.filterIsInstance<AppInfoBean>() }, callback)

    /** 获取明确包名及可选用户的完整历史版本候选，不受其他筛选条件影响 */
    fun fetchReportVersions(context: Context, request: ReportHistoryBean.VersionsRequest,
        callback: (ReportStorageResult<ReportHistoryBean.VersionsPage>) -> Unit) =
        requestHistory(context, request, { ReportHistoryBean.VersionsPage(ArrayList(it.filterIsInstance<ReportFiltersBean.Version>())) }, callback)

    /** 分批获取完整范围的选择标识 */
    fun fetchReportSelectionScope(context: Context, scope: ReportHistoryBean.ScopeRequest,
        result: (ReportStorageResult<ReportHistoryBean.Scope>) -> Unit) = requestHistory(context, scope, {
        withContext(Dispatchers.Default) {
            val header = it.first() as ReportHistoryBean.ScopeHeader
            ReportHistoryBean.Scope(decodeScope(it[1] as ByteArray), header.revision, header.nextKey)
        }
    }, result)

    /** 按文件名分批获取完整报告 */
    fun fetchAppErrorReportsDetail(context: Context, fileNames: List<String>, result: (ReportStorageResult<List<AppErrorReportBean>>) -> Unit) =
        requestHistory(
            context, HistoryAction(HistoryAction.Type.DETAIL, ArrayList(fileNames)), { it.filterIsInstance<AppErrorReportBean>() }, result
        )

    /** 读取一批导出原件，取消调用协程时中止宿主查询 */
    suspend fun fetchExportReports(context: Context, fileNames: List<String>) = withContext(Dispatchers.Main.immediate) {
        awaitHistoryResponse(context, ExportBatch(ArrayList(fileNames)), REQUEST_TIMEOUT_MS) { it.filterIsInstance<AppErrorReportBean>() }
    }

    /**
     * 获取报告记录是否因低存储暂停，不依赖历史索引状态
     * @param context 实例
     * @param result 暂停状态，超时为 null
     */
    fun fetchReportRecordingPaused(context: Context, result: (Boolean?) -> Unit) =
        request(context, CALL_REPORT_RECORDING_PAUSED_RESULT.key, result) { receive ->
            context.systemDataChannel().with {
                wait(CALL_REPORT_RECORDING_PAUSED_RESULT, result = receive)
                put(CALL_REPORT_RECORDING_PAUSED_GET)
            }
        }

    /** 获取异常记录总数，不传输正文 */
    fun fetchAppErrorCount(context: Context, result: (ReportStorageResult<Int>) -> Unit) =
        requestHistory(context, HistoryAction(HistoryAction.Type.COUNT), { it.single() as Int }, result)

    /** 查找尚未被删除的文件名，不读取正文 */
    fun fetchExistingReportNames(context: Context, names: List<String>, result: (ReportStorageResult<List<String>>) -> Unit) =
        requestHistory(context, HistoryAction(HistoryAction.Type.EXISTING, compressedNames = encodeNames(names)),
            { decodeNames(it.single() as ByteArray) }, result)

    /** 分批移除指定文件；收到 Busy 或失败即停止 */
    fun removeAppErrorReportsData(context: Context, fileNames: List<String>, callback: (ReportStorageResult<Unit>) -> Unit) {
        fun remove(offset: Int) {
            if (offset >= fileNames.size) return callback(ReportStorageResult(ReportStorageResult.Status.READY, Unit))
            val end = (offset + ReportHistoryBean.FILE_NAME_BATCH_SIZE).coerceAtMost(fileNames.size)
            val action = HistoryAction(HistoryAction.Type.REMOVE, compressedNames = encodeNames(fileNames.subList(offset, end)))
            requestHistory(context, action, {}) {
                if (it.status == ReportStorageResult.Status.READY) remove(end) else callback(it)
            }
        }
        remove(0)
    }

    /** 全量校验未通过时，仍只删除已确认的文件 */
    fun clearAppErrorReportsData(context: Context, fileNames: List<String>, callback: (ReportStorageResult<Boolean>) -> Unit) {
        val action = HistoryAction(HistoryAction.Type.CLEAR, digest = reportFileNamesDigest(fileNames))
        requestHistory(context, action, { it.single() as Boolean }, CLEAR_REPORTS_TIMEOUT_MS) {
            when {
                it.status != ReportStorageResult.Status.READY -> callback(ReportStorageResult(it.status))
                it.value == true -> callback(ReportStorageResult(it.status, true))
                else -> removeAppErrorReportsData(context, fileNames) { removed ->
                    callback(ReportStorageResult(removed.status, false))
                }
            }
        }
    }

    /** 在模块进程中监听限时忽略变更 */
    fun observeMutedAppsChanges(context: Context) {
        context.applicationContext.systemDataChannel().wait(CALL_MUTED_APPS_CHANGED) { mutedAppsVersion.value++ }
    }

    /** 获取已忽略异常的应用 */
    fun fetchMutedErrorAppsData(context: Context, result: (ReportStorageResult<List<MutedAppBean>>) -> Unit) =
        requestHistory(context, MuteAction(MuteAction.Type.LIST), { it.filterIsInstance<MutedAppBean>() }, result)

    /** 获取已忽略异常的应用数量 */
    fun fetchMutedErrorAppsCount(context: Context, result: (ReportStorageResult<Int>) -> Unit) =
        requestHistory(context, MuteAction(MuteAction.Type.COUNT), { it.single() as Int }, result)

    /** 忽略指定用户下应用的异常提醒，由宿主计算期限并显示操作反馈 */
    fun muteErrorApp(context: Context, app: MutedAppBean, callback: (ReportStorageResult<Unit>) -> Unit) =
        requestHistory(context, MuteAction(MuteAction.Type.MUTE, app), {}, callback)

    /** 取消指定应用的异常忽略 */
    fun unmuteErrorApp(context: Context, mutedErrorApp: MutedAppBean, callback: (ReportStorageResult<Unit>) -> Unit) =
        requestHistory(context, MuteAction(MuteAction.Type.UNMUTE, mutedErrorApp), {}, callback)

    /** 取消全部异常忽略 */
    fun unmuteAllErrorApps(context: Context, callback: (ReportStorageResult<Unit>) -> Unit) =
        requestHistory(context, MuteAction(MuteAction.Type.CLEAR), {}, callback)

    /**
     * 获取已安装 APP 列表数组
     * @param context 实例
     * @param appFilters 过滤条件
     * @param result 回调数据，查询失败或超时时为 null
     */
    fun fetchAppListData(context: Context, appFilters: AppFiltersBean, result: (ArrayList<AppInfoBean>?) -> Unit) =
        request(context, CALL_APP_LIST_DATA_GET_RESULT.key, result) { receive ->
            context.systemDataChannel().with {
                wait(CALL_APP_LIST_DATA_GET_RESULT, result = receive)
                put(CALL_APP_LIST_DATA_GET, appFilters.copy(userId = currentUserId))
            }
        }

    /**
     * 获取系统用户列表与名称
     * @param context 实例
     * @param result 回调数据，查询失败或超时时为 null
     */
    fun fetchAppUsers(context: Context, result: (ArrayList<AppUserBean>?) -> Unit) =
        request(context, CALL_APP_USERS_RESULT.key, { users ->
            if (users != null) appUsers = users.toList()
            result(users)
        }) { receive ->
            context.systemDataChannel().with {
                wait(CALL_APP_USERS_RESULT, result = receive)
                put(CALL_APP_USERS_GET)
            }
        }

    /**
     * 通过系统宿主为指定用户打开应用设置
     * @param context 实例
     * @param packageName APP 包名
     * @param userId 用户 ID
     * @param result 回调启动结果，超时或失败时为 false
     */
    fun openAppSettings(context: Context, packageName: String, userId: Int, result: (Boolean) -> Unit) =
        request(context, CALL_APP_SETTINGS_OPEN_RESULT.key, { result(it == true) }) { receive ->
            context.systemDataChannel().with {
                wait(CALL_APP_SETTINGS_OPEN_RESULT, result = receive)
                put(CALL_APP_SETTINGS_OPEN, packageName to userId)
            }
        }

    /**
     * 获取用户显示名称，仅系统列表内重名时追加用户 ID，名称缺失或用户已删除时显示本地化的用户编号
     * @param context 实例
     * @param userId 用户 ID
     * @param users 完整系统用户列表，默认使用最近一次系统查询结果
     * @param resources 模块资源，默认使用当前实例的资源
     */
    fun appUserName(context: Context, userId: Int, users: List<AppUserBean> = appUsers, resources: Resources = context.resources): String {
        val name = users.firstOrNull { it.id == userId }?.name?.takeIf { it.isNotBlank() }
            ?: return resources.getString(R.string.user_id, userId.toString())
        return if (users.any { it.id != userId && it.name == name }) "$name · $userId" else name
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
                context.systemDataChannel().with {
                    wait(CALL_APP_INFOS_RESULT) { [id, data] -> appInfoCallbacks.remove(id)?.invoke(data) }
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
            val channel = context.systemDataChannel()
            channel.wait(CALL_APP_ICON_RESULT) { [id, data] -> appIconCallbacks.remove(id)?.invoke(data) }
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
     * @param result 回调数据 - 按时间从旧到新排序，读取失败或 10 秒无响应时为 null
     */
    fun fetchDebugLogData(context: Context, limit: Int, result: (ArrayList<DebugLogBean>?) -> Unit) =
        request(context, CALL_DEBUG_LOG_DATA_GET_RESULT.key, result) { receive ->
            context.systemDataChannel().with {
                wait(CALL_DEBUG_LOG_DATA_GET_RESULT, result = receive)
                put(CALL_DEBUG_LOG_DATA_GET, limit)
            }
        }

    /**
     * 清空调试日志
     * @param context 实例
     * @param callback 是否清除成功，失败或超时为 false
     */
    fun clearDebugLogData(context: Context, callback: (Boolean) -> Unit) =
        request(context, CALL_DEBUG_LOG_DATA_CLEAR_RESULT.key, { callback(it == true) }) { receive ->
            context.systemDataChannel().with {
                wait(CALL_DEBUG_LOG_DATA_CLEAR_RESULT, result = receive)
                put(CALL_DEBUG_LOG_DATA_CLEAR)
            }
        }

    /**
     * 计算报告文件名的摘要，文件名顺序不影响校验
     * @param fileNames 报告文件名
     */
    fun reportFileNamesDigest(fileNames: List<String>) = reportFileNamesDigest(fileNames.sorted().asSequence())

    /** 按已排序的文件名顺序计算范围摘要，无需拼接完整字符串 */
    fun reportFileNamesDigest(sortedNames: Sequence<String>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        sortedNames.forEach { digest.update("${it.length}:$it".encodeToByteArray()) }
        return digest.digest().toHexString()
    }

    private fun <T> request(
        context: Context,
        name: String,
        result: (T?) -> Unit,
        onFinish: () -> Unit = {},
        isConcurrent: Boolean = false,
        timeoutMs: Long = REQUEST_TIMEOUT_MS,
        send: ((T) -> Unit) -> Unit
    ) {
        context.requireLifecycleOwner().launch {
            var receive: ((T) -> Unit)?
            suspend fun awaitResult() = suspendCancellableCoroutine { continuation ->
                receive = { if (continuation.isActive) continuation.resume(it) }
                send { receive?.invoke(it) }
            }
            val data = try {
                withTimeoutOrNull(timeoutMs.milliseconds) {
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

    private fun <T> requestHistory(
        context: Context,
        payload: Any,
        decode: suspend (List<Any>) -> T,
        result: (ReportStorageResult<T>) -> Unit
    ) = requestHistory(context, payload, decode, REQUEST_TIMEOUT_MS, result)

    private fun <T> requestHistory(
        context: Context,
        payload: Any,
        decode: suspend (List<Any>) -> T,
        timeoutMs: Long,
        result: (ReportStorageResult<T>) -> Unit
    ) {
        context.requireLifecycleOwner().launch { result(awaitHistoryResponse(context, payload, timeoutMs, decode)) }
    }

    private suspend fun <T> awaitHistoryResponse(
        context: Context,
        payload: Any,
        timeoutMs: Long,
        decode: suspend (List<Any>) -> T
    ): ReportStorageResult<T> {
        val id = UUID.randomUUID().toString()
        val channel = context.systemDataChannel()
        var awaitingReply = false
        val response = try {
            withTimeoutOrNull(timeoutMs.milliseconds) {
                suspendCancellableCoroutine { continuation ->
                    historyCallbacks[id] = { reply ->
                        awaitingReply = false
                        continuation.resume(reply)
                    }
                    awaitingReply = true
                    channel.put(CALL_APP_ERROR_REPORT_HISTORY_REQUEST, id to payload)
                }
            }
        } finally {
            historyCallbacks.remove(id)
            if (awaitingReply && payload is ExportBatch) channel.put(CALL_APP_ERROR_REPORT_HISTORY_EXPORT_CANCEL, id)
        }
        if (response == null) YLog.error("Framework request timed out: ${CALL_APP_ERROR_REPORT_HISTORY_RESULT.key}")
        val status = response?.getOrNull(1) as? ReportStorageResult.Status ?: ReportStorageResult.Status.TIMEOUT
        return if (status != ReportStorageResult.Status.READY) ReportStorageResult(status)
        else runCatching { ReportStorageResult(status, decode(response.orEmpty().drop(2))) }.getOrElse {
            if (it is CancellationException) throw it
            YLog.error("Cannot decode error history response", it)
            ReportStorageResult(ReportStorageResult.Status.FAILED)
        }
    }

    // 全选会传输大量重复包名和指纹，先压缩单批标识，避免每行序列化和传输重复字段
    private fun encodeScope(keys: List<ReportHistoryBean.Key>): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(GZIPOutputStream(bytes)).use { output ->
            output.writeInt(keys.size)
            keys.forEach { key ->
                output.writeUTF(key.fileName)
                output.writeUTF(key.fingerprint)
            }
        }
        return bytes.toByteArray()
    }

    private fun decodeScope(bytes: ByteArray) = DataInputStream(GZIPInputStream(bytes.inputStream())).use { input ->
        List(input.readInt().also { require(it in 0..ReportHistoryBean.SELECTION_PAGE_SIZE) }) {
            ReportHistoryBean.Key(input.readUTF(), input.readUTF())
        }
    }

    private fun encodeNames(names: List<String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(GZIPOutputStream(bytes)).use { output ->
            output.writeInt(names.size)
            names.forEach(output::writeUTF)
        }
        return bytes.toByteArray()
    }

    private fun decodeNames(bytes: ByteArray?) = DataInputStream(GZIPInputStream(checkNotNull(bytes).inputStream())).use { input ->
        List(input.readInt().also { require(it in 0..ReportHistoryBean.FILE_NAME_BATCH_SIZE) }) { input.readUTF() }
    }
}