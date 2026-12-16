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
 * This file is created by fankes on 2023/1/17.
 */
package com.fankes.apperrortracker.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteQueryBuilder
import com.fankes.apperrortracker.bean.AppErrorReportBean
import com.fankes.apperrortracker.bean.AppInfoBean
import com.fankes.apperrortracker.bean.ReportFiltersBean
import com.fankes.apperrortracker.bean.ReportHistoryBean
import com.fankes.apperrortracker.bean.ReportStorageResult
import com.fankes.apperrortracker.bean.enum.AppFiltersType
import com.fankes.apperrortracker.data.enum.AppErrorType
import com.fankes.apperrortracker.data.report.ReportIndexDatabase
import com.fankes.apperrortracker.data.report.ReportIndexRow
import com.fankes.apperrortracker.data.report.ReportIndexSchema
import com.fankes.apperrortracker.utils.factory.toJson
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.highcapable.betterandroid.system.extension.component.registerReceiver
import com.highcapable.yukihookapi.hook.log.YLog
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 *  [AppErrorReportBean] 存储控制类
 */
@Suppress("StaticFieldLeak")
object AppErrorRecordData {

    private const val INDEX_BATCH_SIZE = 256
    private const val PENDING_CRASH_REPORT_LIMIT = 64
    private const val RECORDING_PAUSE_BYTES = 512L * 1024 * 1024
    private const val RECORDING_RESUME_BYTES = 768L * 1024 * 1024

    /**
     * 添加后的报告及其是否为新记录，空间不足而跳过录入时报告为空
     */
    data class AddResult(val report: AppErrorReportBean?, val isNew: Boolean)

    private val reportStorageFolder = File("/data/system/app_error_tracker")
    private val errorReportsDataFolder = File(reportStorageFolder, "error_reports")
    private val reportIndexFile = File(reportStorageFolder, "report_index.db")
    private val legacyReportsFolder = File("/data/misc/app_errors_records")
    private val reportFileNamePattern = "[^/]+_-?[0-9]+_-?[0-9]+\\.json".toRegex()

    private val lifecycleLock = Any()
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    // 热重载可换类加载器，宿主内同一路径的工作线程须等上一代关库后才接触文件
    private val storageWorker = Executors.newSingleThreadExecutor { run ->
        Thread({ synchronized(reportIndexFile.path.intern()) { run.run() } }, "AppErrorTracker-reports").apply { isDaemon = true }
    }

    // Room 关库会等待异步刷新结束，使用独立执行器并在关库后结束线程，避免旧类加载器被保留
    private val indexWorker = Executors.newFixedThreadPool(4) { run ->
        Thread(run, "AppErrorTracker-index").apply { isDaemon = true }
    }

    private var isStarted = false
    private var pendingCrashReports = 0
    private var isSystemStorageLow = false
    private var storageContext: Context? = null
    private var onStorageReady: (() -> Unit)? = null
    private var isInitializationDeferred = false

    private var storageReceiver: BroadcastReceiver? = null

    @Volatile
    private var isReleased = false

    @Volatile
    private var status = ReportStorageResult.Status.BUSY

    private var database: ReportIndexDatabase? = null
    private var revision = UUID.randomUUID().toString()
    private var isAppMetadataDirty = true
    private val dao get() = checkNotNull(database).reports()

    private val exportCancellationSignals = mutableMapOf<String, CancellationSignal>()
    private val cancelledExportRequests = LinkedHashMap<String, Long>()

    /** 历史索引是否完整可用，与录入暂停状态无关 */
    val isReady get() = currentStatus == ReportStorageResult.Status.READY

    /** 当前宿主状态，不启动查询或等待磁盘 */
    val currentStatus get() = if (isReleased) ReportStorageResult.Status.BUSY else status

    /** 最近一次空间检查的录入暂停状态，不读取磁盘 */
    @Volatile
    var isRecordingPaused = false
        private set

    /** 索引可用或因空间不足跳过录入时，仍可处理异常提醒 */
    val canHandleReports get() = !isReleased && (isReady || isRecordingPaused)

    /** 实测报告目录所在文件系统的可用空间，可从主线程或 IPC 调用，恢复后重试延迟的初始化 */
    fun refreshRecordingPaused() = synchronized(lifecycleLock) {
        // 首次启动尚无报告目录时，使用最近的现有父目录，不为检查空间创建文件
        val directory = generateSequence(reportStorageFolder) { it.parentFile }.first { it.exists() }
        val availableBytes = StatFs(directory.path).availableBytes
        val wasPaused = isRecordingPaused
        isRecordingPaused = when {
            isSystemStorageLow || availableBytes <= RECORDING_PAUSE_BYTES -> true
            availableBytes >= RECORDING_RESUME_BYTES -> false
            else -> isRecordingPaused
        }
        if (!isReleased) {
            if (!isRecordingPaused && isInitializationDeferred) startInitialization()
            if (wasPaused != isRecordingPaused) mainHandler.post {
                if (!isReleased) FrameworkTool.Host.notifyAppErrorReportsChanged()
            }
        }
        isRecordingPaused
    }

    /** 动态监听系统存储状态，空间充足时后台检查索引，只有完整索引才发布 Ready */
    fun init(context: Context, onReady: () -> Unit) = synchronized(lifecycleLock) {
        if (isStarted || isReleased) return@synchronized
        isStarted = true
        mainHandler.post { if (currentStatus == ReportStorageResult.Status.BUSY) FrameworkTool.Host.notifyAppErrorReportsChanged() }
        runCatching {
            @Suppress("DEPRECATION")
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_DEVICE_STORAGE_LOW)
                addAction(Intent.ACTION_DEVICE_STORAGE_OK)
            }
            storageReceiver = context.registerReceiver(filter) { _, intent ->
                synchronized(lifecycleLock) {
                    if (isReleased) return@registerReceiver
                    @Suppress("DEPRECATION")
                    isSystemStorageLow = when (intent.action) {
                        Intent.ACTION_DEVICE_STORAGE_LOW -> true
                        Intent.ACTION_DEVICE_STORAGE_OK -> false
                        else -> return@registerReceiver
                    }
                    runCatching {
                        refreshRecordingPaused()
                    }.onFailure { YLog.error("Cannot refresh error recording storage state", it) }
                }
            }
            storageContext = context
            onStorageReady = onReady
            @Suppress("DEPRECATION")
            isSystemStorageLow = context.registerReceiver(null, filter)?.action == Intent.ACTION_DEVICE_STORAGE_LOW
            refreshRecordingPaused()
            startInitialization()
        }.onFailure { failStorage(it) }
    }

    /** 停止接收新任务，后台关闭旧实例的索引 */
    fun release() {
        val exports = synchronized(lifecycleLock) {
            if (isReleased) return
            isReleased = true
            storageReceiver?.let { receiver ->
                runCatching { storageContext?.unregisterReceiver(receiver) }
                    .onFailure { YLog.error("Cannot unregister report storage receiver", it) }
            }
            storageReceiver = null
            storageContext = null
            onStorageReady = null
            isInitializationDeferred = false
            storageWorker.execute {
                runCatching(::closeReportIndex)
                    .also { indexWorker.shutdown() }
                    .onFailure { YLog.error("Cannot close report index", it) }
            }
            storageWorker.shutdown()
            cancelledExportRequests.clear()
            exportCancellationSignals.values.toList().also { exportCancellationSignals.clear() }
        }
        exports.forEach(CancellationSignal::cancel)
    }

    /** 每次请求检查空间，只在 Ready 时读写历史，删除完成后再次检查是否恢复 */
    fun <T> request(action: () -> T, reply: (ReportStorageResult<T>) -> Unit) {
        synchronized(lifecycleLock) {
            if (!isReleased) {
                val refreshed = runCatching { refreshRecordingPaused() }.onFailure {
                    YLog.error("Cannot handle error history request", it)
                }
                if (refreshed.isFailure) {
                    reply(ReportStorageResult(unavailableStatus(ReportStorageResult.Status.FAILED)))
                    return
                }
            }
            if (isReady) {
                storageWorker.execute {
                    runCatching {
                        refreshRecordingPaused()
                        if (!isReady) ReportStorageResult<T>(unavailableStatus())
                        else ReportStorageResult(ReportStorageResult.Status.READY, action().also { refreshRecordingPaused() })
                    }.fold(
                        onSuccess = reply,
                        onFailure = {
                            if (!isReleased) YLog.error("Cannot handle error history request", it)
                            reply(ReportStorageResult(unavailableStatus(ReportStorageResult.Status.FAILED)))
                        }
                    )
                }
                return
            }
        }
        reply(ReportStorageResult(unavailableStatus()))
    }

    /** 就绪后录入报告，空间不足时仍回调空报告的 AddResult，不回放跳过或初始化期间的异常 */
    fun record(bean: AppErrorReportBean, onRecorded: (AddResult?) -> Unit) = synchronized(lifecycleLock) {
        if (!canHandleReports) return@synchronized false
        if (isRecordingPaused) runCatching { refreshRecordingPaused() }
            .onFailure { YLog.error("Cannot refresh error recording storage state", it) }
        if (isRecordingPaused) {
            mainHandler.post {
                runCatching { if (!isReleased) onRecorded(AddResult(null, isNew = false)) }
                    .onFailure { YLog.error("Cannot handle recorded error report", it) }
            }
            return@synchronized true
        }
        if (pendingCrashReports >= PENDING_CRASH_REPORT_LIMIT) return@synchronized false
        pendingCrashReports++
        storageWorker.execute {
            val recorded = runCatching {
                if (isReleased) null
                else if (refreshRecordingPaused()) AddResult(null, isNew = false)
                else if (isReady) add(bean) else null
            }.onFailure {
                if (!isReleased) YLog.error("Cannot save error report", it)
            }.getOrNull()
            synchronized(lifecycleLock) { pendingCrashReports-- }
            mainHandler.post {
                runCatching { if (!isReleased) onRecorded(recorded) }
                    .onFailure { YLog.error("Cannot handle recorded error report", it) }
            }
        }
        true
    }

    /** 按当前 PID 获取最近的报告 */
    fun readLatestReport(pid: Int) =
        dao.findLatestReportFileName(pid)?.let { readReportFile(File(errorReportsDataFolder, it)) } ?: AppErrorReportBean()

    /** 按文件名读取完整报告，已删除的文件不会出现在结果中 */
    fun readReportDetails(fileNames: List<String>) = fileNames.distinct().mapNotNullTo(arrayListOf()) {
        if (reportFileNamePattern.matches(it) && dao.contains(it)) readReportFile(File(errorReportsDataFolder, it)) else null
    }

    /** 获取报告总数 */
    fun countReports() = dao.count()

    /** 过滤已删除的选择项，不读取堆栈 */
    fun findExistingFileNames(fileNames: List<String>) =
        fileNames.distinct().chunked(INDEX_BATCH_SIZE).flatMapTo(arrayListOf(), dao::existingNames)

    /** 只删除仍在索引中的文件 */
    fun remove(fileNames: List<String>) {
        val existing = findExistingFileNames(fileNames)
        if (existing.isEmpty()) return
        updateReportFilesAndIndex({ existing.forEach(::deleteReportFile) }, { existing.chunked(INDEX_BATCH_SIZE).forEach(dao::remove) })
    }

    /** 仅在所选文件覆盖当前全部报告时清空历史 */
    fun clearAll(expectedFileNamesDigest: String): Boolean {
        fun names() = sequence {
            var after = ""
            while (true) {
                val page = dao.readReportFileNames(after, INDEX_BATCH_SIZE)
                yieldAll(page)
                if (page.size < INDEX_BATCH_SIZE) break
                after = page.last()
            }
        }
        if (FrameworkTool.reportFileNamesDigest(names()) != expectedFileNamesDigest) return false
        updateReportFilesAndIndex({ names().forEach(::deleteReportFile) }) {
            dao.clear()
            dao.clearAppMetadata()
        }
        isAppMetadataDirty = true
        return true
    }

    /** 读取完整匹配范围中的一页，版本改变时不混用前后两次查询的数据 */
    fun readHistoryPage(request: ReportHistoryBean.Request, appInfo: (String, Int) -> AppInfoBean): ReportHistoryBean.Page? {
        if (request.revision != null && request.revision != revision) return null
        val query = request.query
        val name = query.filters.name.foldForSearch()
        val type = query.filters.type.appType()
        val conditions = query.conditions
        val versionKeys = conditions.versions.filterNot { it.isUnknown }.map { "${it.name}:${it.code}" }
        val versionUnknown = conditions.versions.any { it.isUnknown }
        val keyword = conditions.keyword.foldForSearch()
        val typeMask = conditions.types.fold(0) { mask, type -> mask or type.filterMask() }
        val stateMask = conditions.states.fold(0) { mask, state -> mask or state.filterMask() }
        if (name.isNotEmpty() || type != -1) refreshAppMetadata(appInfo)
        val fingerprint = query.fingerprint
        val occurrences = query.sort == ReportHistoryBean.Sort.OCCURRENCES
        val start = query.timeRange.start
        val end = query.timeRange.end
        val allReports = dao.count()
        val total = when {
            query.grouped -> dao.countGroups(
                name, type, fingerprint, start, end,
                appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
                versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
                keyword = keyword, typeMask = typeMask, stateMask = stateMask
            )
            fingerprint != null -> dao.countGroupMembers(
                name, type, fingerprint, start, end,
                appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
                versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
                keyword = keyword, typeMask = typeMask, stateMask = stateMask
            )
            name.isEmpty() && type == -1 && start == null && end == null && !conditions.isFiltering -> allReports
            else -> dao.countMatching(
                name, type, start, end,
                appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
                versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
                keyword = keyword, typeMask = typeMask, stateMask = stateMask
            )
        }
        val anchorReport = if (query.grouped) request.anchorFingerprint?.let {
            dao.findLatestMatching(
                name, type, it, start, end,
                appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
                versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
                keyword = keyword, typeMask = typeMask, stateMask = stateMask
            )
        }
        else request.anchorFile?.let {
            dao.findMatching(
                name, type, fingerprint, it, start, end,
                appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
                versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
                keyword = keyword, typeMask = typeMask, stateMask = stateMask
            )
        } ?: request.anchorFingerprint?.takeIf { request.anchorTimestamp == null }?.let {
            dao.findLatestMatching(
                name, type, it, start, end,
                appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
                versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
                keyword = keyword, typeMask = typeMask, stateMask = stateMask
            )
        }
        // 报告或整个问题被删除后仍按原排序键定位，不能跳到其他位置
        val anchorTime = anchorReport?.summary?.timestamp ?: request.anchorTimestamp
        val anchorFile = anchorReport?.summary?.fileName ?: request.anchorFile
        val anchorCount = if (!occurrences) 0 else anchorReport?.summary?.fingerprint?.let {
            dao.countGroupMembers(
                name, type, it, start, end,
                appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
                versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
                keyword = keyword, typeMask = typeMask, stateMask = stateMask
            )
        } ?: request.anchorMemberCount ?: 0
        val anchor = if (total > 0 && anchorTime != null && anchorFile != null) when {
            query.grouped -> dao.findGroupPosition(
                name, type, fingerprint, anchorTime, anchorFile, start, end,
                appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
                versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
                keyword = keyword, typeMask = typeMask, stateMask = stateMask, occurrences = occurrences, descending = query.descending, memberCount = anchorCount
            )
            fingerprint != null -> dao.findGroupMemberPosition(
                name, type, fingerprint, anchorTime, anchorFile, start, end,
                appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
                versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
                keyword = keyword, typeMask = typeMask, stateMask = stateMask, descending = query.descending
            )
            occurrences -> dao.findReportOccurrencePosition(
                name, type, anchorTime, anchorFile, anchorCount, start, end,
                appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
                versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
                keyword = keyword, typeMask = typeMask, stateMask = stateMask, descending = query.descending
            )
            else -> dao.findReportPosition(
                name, type, anchorTime, anchorFile, start, end,
                appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
                versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
                keyword = keyword, typeMask = typeMask, stateMask = stateMask, descending = query.descending
            )
        }.coerceAtMost(total - 1) else -1
        val offset = if (anchor >= 0) (anchor - ReportHistoryBean.PAGE_SIZE / 4).coerceAtLeast(0) else request.offset.coerceIn(0, total)
        val limit = request.limit.coerceIn(1, ReportHistoryBean.PAGE_SIZE)
        val labels = hashMapOf<Pair<String, Int>, String>()
        fun label(report: AppErrorReportBean.SummaryBean) = labels.getOrPut(report.packageName to report.userId) {
            appInfo(report.packageName, report.userId).name
        }
        val rows = when {
            query.grouped -> dao.readGroupPage(
                name, type, fingerprint, limit, offset, start, end,
                appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
                versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
                keyword = keyword, typeMask = typeMask, stateMask = stateMask, occurrences = occurrences, descending = query.descending
            ).mapTo(arrayListOf()) {
                ReportHistoryBean.Row(
                    report = it.report,
                    memberCount = it.memberCount,
                    firstVersion = versionLabel(it.firstVersionName, it.firstVersionCode),
                    lastVersion = versionLabel(it.lastVersionName, it.lastVersionCode),
                    appName = label(it.report),
                    sortCount = if (occurrences) it.memberCount else 0
                )
            }
            fingerprint != null -> {
                val reports = if (query.descending) dao.readGroupMemberPage(
                    name, type, fingerprint, limit, offset, start, end,
                    appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
                    versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
                    keyword = keyword, typeMask = typeMask, stateMask = stateMask
                ) else dao.readGroupMemberPageAscending(
                    name, type, fingerprint, limit, offset, start, end,
                    appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
                    versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
                    keyword = keyword, typeMask = typeMask, stateMask = stateMask
                )
                reports.mapTo(arrayListOf()) {
                    ReportHistoryBean.Row(it.summary, appName = label(it.summary), sortCount = if (occurrences) total else 0)
                }
            }
            occurrences -> dao.readReportOccurrencePage(
                name, type, limit, offset, start, end,
                appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
                versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
                keyword = keyword, typeMask = typeMask, stateMask = stateMask, descending = query.descending
            ).mapTo(arrayListOf()) { ReportHistoryBean.Row(it.report, appName = label(it.report), sortCount = it.sortCount) }
            else -> {
                val reports = if (query.descending) dao.readReportPage(
                    name, type, limit, offset, start, end,
                    appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
                    versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
                    keyword = keyword, typeMask = typeMask, stateMask = stateMask
                ) else dao.readReportPageAscending(
                    name, type, limit, offset, start, end,
                    appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
                    versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
                    keyword = keyword, typeMask = typeMask, stateMask = stateMask
                )
                reports.mapTo(arrayListOf()) { ReportHistoryBean.Row(it.summary, appName = label(it.summary)) }
            }
        }
        return ReportHistoryBean.Page(rows, total, allReports, offset, revision, anchorPosition = anchor)
    }

    /** 刷新应用元数据后读取一页历史应用候选，保留原始名称和当前安装状态 */
    fun readAppCandidates(request: ReportHistoryBean.AppCandidatesRequest,
        appInfo: (String, Int) -> AppInfoBean): ReportHistoryBean.AppCandidatesPage {
        refreshAppMetadata(appInfo)
        val exactMatch = if (request.name.isEmpty()) null
        else dao.findAppCandidate(request.name, request.type.appType())?.let { appInfo(it.packageName, it.userId) }
        if (request.resolveOnly || exactMatch != null)
            return ReportHistoryBean.AppCandidatesPage(arrayListOf(), hasMore = false, exactMatch = exactMatch)
        val size = request.limit.coerceIn(1, ReportHistoryBean.APP_CANDIDATES_PAGE_SIZE)
        val keys = dao.readAppCandidates(
            request.name.foldForSearch(), request.type.appType(), request.afterPackageName, request.afterUserId, size + 1
        )
        val apps = keys.take(size).mapTo(arrayListOf()) { appInfo(it.packageName, it.userId) }
        return ReportHistoryBean.AppCandidatesPage(apps, hasMore = keys.size > size)
    }

    /** 读取指定包名在完整历史中涉及的用户对应的应用 */
    fun readReportAppUsers(request: ReportHistoryBean.AppUsersRequest, appInfo: (String, Int) -> AppInfoBean) =
        dao.readAppUsers(request.packageName).map { appInfo(request.packageName, it) }

    /** 读取指定应用及可选用户的完整历史版本候选，不叠加其他条件 */
    fun readReportVersions(request: ReportHistoryBean.VersionsRequest) =
        ReportHistoryBean.VersionsPage(ArrayList(dao.readVersions(request.packageName, request.userIds.isNotEmpty(), request.userIds.toList())))

    /** 读取选择范围，分页只返回文件名和所需指纹 */
    fun readSelectionScope(request: ReportHistoryBean.ScopeRequest, appInfo: (String, Int) -> AppInfoBean): ReportHistoryBean.Scope? {
        if (request.revision != null && request.revision != revision) return null
        val query = request.query
        val name = query.filters.name.foldForSearch()
        val type = query.filters.type.appType()
        val conditions = query.conditions
        val versionKeys = conditions.versions.filterNot { it.isUnknown }.map { "${it.name}:${it.code}" }
        val versionUnknown = conditions.versions.any { it.isUnknown }
        val keyword = conditions.keyword.foldForSearch()
        val typeMask = conditions.types.fold(0) { mask, type -> mask or type.filterMask() }
        val stateMask = conditions.states.fold(0) { mask, state -> mask or state.filterMask() }
        if (name.isNotEmpty() || type != -1) refreshAppMetadata(appInfo)
        val keys = dao.readSelectionKeys(
            name, type, query.fingerprint, query.grouped, ReportHistoryBean.SELECTION_PAGE_SIZE + 1, request.after,
            query.timeRange.start, query.timeRange.end,
            appPackage = conditions.app?.packageName, usersActive = conditions.userIds.isNotEmpty(), appUsers = conditions.userIds.toList(),
            versionsActive = conditions.versions.isNotEmpty(), versionUnknown = versionUnknown, versionKeys = versionKeys,
            keyword = keyword, typeMask = typeMask, stateMask = stateMask
        )
        val page = keys.take(ReportHistoryBean.SELECTION_PAGE_SIZE)
        return ReportHistoryBean.Scope(page, revision, if (keys.size > ReportHistoryBean.SELECTION_PAGE_SIZE) page.last().fileName else null)
    }

    /** 失效应用筛选元数据，下一次查询从系统刷新 */
    fun invalidateAppMetadata() = synchronized(lifecycleLock) {
        if (isReady) storageWorker.execute {
            isAppMetadataDirty = true
            notifyReportsChanged()
        }
    }

    /** 按请求 ID 查询一批导出文件，可取消排队及正在运行的 SQLite 读取 */
    fun readReportsForExport(id: String, names: List<String>, reply: (ReportStorageResult<List<AppErrorReportBean>>) -> Unit) {
        val signal = synchronized(lifecycleLock) {
            if (forgetCancelledExport(id)) return
            if (!isReady) null
            else CancellationSignal().also { token ->
                exportCancellationSignals[id] = token
                storageWorker.execute {
                    val result = if (token.isCanceled || !isReady) ReportStorageResult(unavailableStatus())
                    else runCatching { ReportStorageResult(ReportStorageResult.Status.READY, readExportBatch(names, token)) }.getOrElse {
                        if (!token.isCanceled && !isReleased) YLog.error("Cannot read export reports", it)
                        ReportStorageResult(unavailableStatus(ReportStorageResult.Status.FAILED))
                    }
                    val deliver = synchronized(lifecycleLock) {
                        exportCancellationSignals.remove(id) === token && !token.isCanceled && !isReleased
                    }
                    if (deliver) reply(result)
                }
            }
        }
        if (signal == null) reply(ReportStorageResult(unavailableStatus()))
    }

    /** 中止指定的导出查询，不影响其他历史读写 */
    fun cancelExport(id: String) {
        val signal = synchronized(lifecycleLock) {
            if (isReleased) return
            exportCancellationSignals.remove(id) ?: run {
                // 两条广播可能反序抵达，只短暂保留尚未注册的取消请求
                forgetCancelledExport(id)
                if (cancelledExportRequests.size >= 128) cancelledExportRequests.remove(cancelledExportRequests.keys.first())
                cancelledExportRequests[id] = SystemClock.elapsedRealtime()
                null
            }
        }
        signal?.cancel()
    }

    private fun startInitialization() {
        val context = checkNotNull(storageContext)
        val onReady = checkNotNull(onStorageReady)
        isInitializationDeferred = false
        storageWorker.execute {
            runCatching {
                if (!initializeReportStorage(context)) {
                    closeReportIndex()
                    synchronized(lifecycleLock) {
                        if (!isReleased) {
                            isInitializationDeferred = true
                            refreshRecordingPaused()
                        }
                    }
                    return@runCatching
                }
                checkActive()
                synchronized(lifecycleLock) publish@{
                    if (isReleased) return@publish
                    status = ReportStorageResult.Status.READY
                    onStorageReady = null
                    mainHandler.post {
                        if (isReady) {
                            runCatching(onReady).onFailure { YLog.error("Cannot start supplemental crash collection", it) }
                            FrameworkTool.Host.notifyAppErrorReportsChanged()
                        }
                    }
                }
            }.onFailure {
                if (!isReleased) failStorage(it)
                else YLog.info("Cancelled report index initialization during module disposal")
            }
        }
    }

    private fun initializeReportStorage(context: Context): Boolean {
        checkActive()
        if (refreshRecordingPaused()) {
            if (!errorReportsDataFolder.isDirectory || !reportIndexFile.isFile) return false
            if (legacyReportsFolder.exists() && listReportFiles(legacyReportsFolder).any()) return false
            return openReportIndex(context, listReportFiles(errorReportsDataFolder).count(), migrated = false)
        }
        check(errorReportsDataFolder.isDirectory || errorReportsDataFolder.mkdirs()) {
            "Cannot create directory $errorReportsDataFolder"
        }
        val migrated = migrateOldDataDirectory() ?: return false
        val fileCount = listReportFiles(errorReportsDataFolder).count()
        checkActive()
        return openReportIndex(context, fileCount, migrated)
    }

    private fun unavailableStatus(default: ReportStorageResult.Status = ReportStorageResult.Status.BUSY) = when {
        isReleased -> ReportStorageResult.Status.BUSY
        status == ReportStorageResult.Status.FAILED -> ReportStorageResult.Status.FAILED
        else -> default
    }

    private fun checkActive() = check(!isReleased) { "Report storage was released" }

    private fun listReportFiles(directory: File) = checkNotNull(directory.list()) { "Cannot list reports in $directory" }.asSequence()
        .filter(reportFileNamePattern::matches).map { File(directory, it) }.filter(File::isFile)

    private fun readReportFile(file: File) = AppErrorReportBean.fromJson(file.readText())
        .also { require(it.jsonFileName == file.name) { "Error report ID does not match its filename: $file" } }

    private fun readReportForInitialization(file: File) = runCatching { readReportFile(file) }.getOrElse {
        if (it !is IllegalArgumentException) throw it
        checkActive()
        var target = File(file.parentFile, "${file.name}.invalid")
        while (target.exists()) target = File(file.parentFile, "${file.name}.${UUID.randomUUID()}.invalid")
        // 保留损坏原件，改名后不再参与迁移和索引重建
        Os.rename(file.path, target.path)
        syncDirectory(checkNotNull(file.parentFile))
        YLog.warn("Invalid error report moved to $target", it)
        null
    }

    private fun migrateOldDataDirectory(): Boolean? {
        if (refreshRecordingPaused()) return null
        if (!legacyReportsFolder.exists()) return false
        var migrated = false
        check(legacyReportsFolder.isDirectory) { "Cannot open legacy error report directory $legacyReportsFolder" }
        listReportFiles(legacyReportsFolder).forEach { source ->
            checkActive()
            if (refreshRecordingPaused()) return null
            val report = readReportForInitialization(source) ?: return@forEach
            var target = File(errorReportsDataFolder, report.jsonFileName)
            // 将同名但不同的报告分别保留，搬迁中断重试时复用已写入的副本
            while (target.exists()) {
                checkActive()
                val existing = readReportForInitialization(target)
                if (existing == null || existing == report) break
                report.timestamp++
                target = File(errorReportsDataFolder, report.jsonFileName)
            }
            if (!target.exists()) saveReportFile(report)
            check(readReportFile(target) == report) { "Cannot verify migrated report $target" }
            syncDirectory(errorReportsDataFolder)
            check(source.delete()) { "Cannot remove migrated report $source" }
            migrated = true
        }
        syncDirectory(legacyReportsFolder)
        // 未识别的文件留在原目录
        if (legacyReportsFolder.list()?.isEmpty() == true) runCatching {
            if (!legacyReportsFolder.delete()) YLog.warn("Cannot remove empty legacy report directory")
        }.onFailure { YLog.warn("Cannot remove empty legacy report directory", it) }
        return migrated
    }

    private fun buildReportIndex(context: Context, allowDestructiveMigration: Boolean = true): ReportIndexDatabase {
        // SQLite 用数据库名拼接锁文件路径，保留短名并将数据库打开路径适配到报告目录
        val hostContext = object : ContextWrapper(context) {
            override fun getCacheDir() = reportStorageFolder
            override fun getDatabasePath(name: String) = if (name == reportIndexFile.name) reportIndexFile else super.getDatabasePath(name)

            override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?) =
                openOrCreateDatabase(name, mode, factory, null)

            // Android 8.0 及更早版本通过此入口打开数据库，不经过包装上下文的 getDatabasePath
            override fun openOrCreateDatabase(
                name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?, errorHandler: DatabaseErrorHandler?
            ) = super.openOrCreateDatabase(getDatabasePath(name).path, mode, factory, errorHandler)
        }
        val builder = Room.databaseBuilder<ReportIndexDatabase>(hostContext, reportIndexFile.name)
            .setQueryExecutor(indexWorker)
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
        if (allowDestructiveMigration) builder.fallbackToDestructiveMigration(true)
        return builder.build()
    }

    private fun openReportIndex(context: Context, fileCount: Int, migrated: Boolean): Boolean {
        val paused = refreshRecordingPaused()
        if (!migrated && reportIndexFile.isFile) {
            database = buildReportIndex(context, allowDestructiveMigration = !paused)
            val usable = runCatching { dao.isComplete() == true && dao.count() == fileCount }.getOrElse {
                // 同版本索引的结构变化会被 Room 身份校验拒绝，和损坏索引一样从 JSON 重建
                val schemaMismatch = it is IllegalStateException && it.message?.startsWith("Room cannot verify the data integrity.") == true
                val migrationRequired = paused && it is IllegalStateException &&
                    it.message?.let { message -> message.startsWith("A migration from ") && message.contains("was required but not found.") } == true
                if (it !is SQLiteDatabaseCorruptException && !schemaMismatch && !migrationRequired) throw it
                YLog.warn("Cannot reuse report index", it)
                false
            }
            if (usable) return true
            closeReportIndex()
        }
        checkActive()
        if (refreshRecordingPaused()) return false
        YLog.info("Discarding an incomplete or mismatched report index")
        SQLiteDatabase.deleteDatabase(reportIndexFile)
        check(listOf("", "-journal", "-wal", "-shm").none { File(reportIndexFile.path + it).exists() }) {
            "Cannot discard incomplete report index"
        }
        database = buildReportIndex(context)
        if (fileCount > 0) YLog.info("Rebuilding report index from $fileCount report files")
        var invalidFileCount = 0
        listReportFiles(errorReportsDataFolder).chunked(INDEX_BATCH_SIZE).forEach { files ->
            checkActive()
            if (refreshRecordingPaused()) return false
            val rows = files.mapNotNull { readReportForInitialization(it)?.let(ReportIndexRow::fromReport) }
            invalidFileCount += files.size - rows.size
            dao.putReports(rows)
        }
        checkActive()
        if (refreshRecordingPaused()) return false
        val validFileCount = fileCount - invalidFileCount
        check(dao.count() == validFileCount && listReportFiles(errorReportsDataFolder).count() == validFileCount) {
            "Report files changed while the index was being built"
        }
        dao.setCompletion(ReportIndexDatabase.Completion(complete = true))
        if (fileCount > 0) YLog.info("Built report index for $validFileCount reports")
        return true
    }

    private fun closeReportIndex() {
        database?.close()
        database = null
    }

    private fun failStorage(error: Throwable) {
        status = ReportStorageResult.Status.FAILED
        YLog.error("Error report storage is unavailable", error)
        FrameworkTool.Host.notifyAppErrorReportsChanged()
    }

    private fun saveReportFile(bean: AppErrorReportBean) {
        val target = File(errorReportsDataFolder, bean.jsonFileName)
        check(reportFileNamePattern.matches(bean.jsonFileName)) { "Invalid error report filename" }
        val temporary = File(errorReportsDataFolder, ".report.tmp")
        FileOutputStream(temporary).use {
            it.write(bean.toJson().encodeToByteArray())
            it.fd.sync()
        }
        Os.rename(temporary.path, target.path)
    }

    private fun syncDirectory(directory: File) {
        val fd = Os.open(directory.path, OsConstants.O_RDONLY, 0)
        try {
            Os.fsync(fd)
        } finally {
            Os.close(fd)
        }
    }

    private fun updateReportFilesAndIndex(files: () -> Unit, index: () -> Unit) {
        // JSON 和 SQLite 无法一起提交，改动原件前先持久化未完成标记
        checkActive()
        runCatching {
            dao.setCompletion(ReportIndexDatabase.Completion(complete = false))
            files()
            syncDirectory(errorReportsDataFolder)
            checkNotNull(database).runInTransaction(Callable {
                index()
                dao.setCompletion(ReportIndexDatabase.Completion(complete = true))
            })
        }.onFailure { if (!isReleased) failStorage(it) }.getOrThrow()
        notifyReportsChanged()
    }

    private fun notifyReportsChanged() {
        revision = UUID.randomUUID().toString()
        if (!isReleased) FrameworkTool.Host.notifyAppErrorReportsChanged()
    }

    private fun add(bean: AppErrorReportBean): AddResult {
        if (bean.type == AppErrorType.JVM && bean.jvmError.crashLogTimestamp >= 0)
            dao.findLogReportFileName(bean.processUid, bean.pid, bean.jvmError.crashLogTimestamp, bean.jvmError.crashLogThreadId)
                ?.let { return AddResult(readReportFile(File(errorReportsDataFolder, it)), isNew = false) }
        val previous = if (bean.processUid >= 0 && bean.type == AppErrorType.JVM) findMatchingReport(bean) else null
        if (previous != null) {
            val merged = if (bean.jvmError.isSystemReported) bean.copy(
                jvmError = bean.jvmError.copy(
                    stackTrace = previous.jvmError.stackTrace,
                    crashLogTimestamp = previous.jvmError.crashLogTimestamp,
                    crashLogThreadId = previous.jvmError.crashLogThreadId,
                    processStartId = bean.jvmError.processStartId.ifBlank { previous.jvmError.processStartId }
                ),
                timestamp = previous.timestamp,
                processName = bean.processName.ifBlank { previous.processName },
                isForeground = bean.isForeground ?: previous.isForeground,
                errorActivity = bean.errorActivity.ifBlank { previous.errorActivity }
            ) else previous.copy(
                jvmError = previous.jvmError.copy(
                    stackTrace = bean.jvmError.stackTrace,
                    crashLogTimestamp = bean.jvmError.crashLogTimestamp,
                    crashLogThreadId = bean.jvmError.crashLogThreadId,
                    processStartId = previous.jvmError.processStartId.ifBlank { bean.jvmError.processStartId }
                ),
                processName = previous.processName.ifBlank { bean.processName },
                isForeground = previous.isForeground ?: bean.isForeground,
                errorActivity = previous.errorActivity.ifBlank { bean.errorActivity }
            )
            if (refreshRecordingPaused()) return AddResult(null, isNew = false)
            updateReportFilesAndIndex({ saveReportFile(merged) }, { dao.putReports(listOf(ReportIndexRow.fromReport(merged))) })
            return AddResult(merged, isNew = false)
        }
        // 同一进程可能在同一毫秒内有多个线程逃逸，文件名不能相互覆盖
        while (File(errorReportsDataFolder, bean.jsonFileName).exists()) bean.timestamp++
        if (refreshRecordingPaused()) return AddResult(null, isNew = false)
        updateReportFilesAndIndex({ saveReportFile(bean) }, {
            dao.putReports(listOf(ReportIndexRow.fromReport(bean)))
            isAppMetadataDirty = true
        })
        return AddResult(bean, isNew = true)
    }

    private fun findMatchingReport(bean: AppErrorReportBean): AppErrorReportBean? {
        var match: AppErrorReportBean? = null
        var offset = 0
        while (true) {
            val candidates = dao.mergeCandidates(
                bean.processUid, bean.pid, bean.userId, bean.packageName, bean.jvmError.isSystemReported, bean.jvmError.processStartId,
                bean.timestamp - 5000, bean.timestamp + 5000, INDEX_BATCH_SIZE, offset
            )
            for (name in candidates) {
                val candidate = readReportFile(File(errorReportsDataFolder, name))
                if (!sameStack(candidate, bean)) continue
                // 多条相同堆栈无法确定是哪一次异常，不能任取一条合并
                if (match != null) return null
                match = candidate
            }
            if (candidates.size < INDEX_BATCH_SIZE) break
            offset += candidates.size
        }
        return match
    }

    private fun sameStack(first: AppErrorReportBean, second: AppErrorReportBean): Boolean {
        val system = (if (first.jvmError.isSystemReported) first.jvmError.stackTrace else second.jvmError.stackTrace).trimEnd()
        val log = (if (first.jvmError.isSystemReported) second.jvmError.stackTrace else first.jvmError.stackTrace).trimEnd()
        if (system == log) return true
        // CrashInfo 会截去长堆栈的中段，保留它实际报告的前后内容进行关联
        val truncation = "\\n\\[TRUNCATED (\\d+) CHARS]\\n".toRegex().find(system) ?: return false
        return log.length == system.length - truncation.value.length + truncation.groupValues[1].toInt() &&
            log.startsWith(system.substring(0, truncation.range.first)) && log.endsWith(system.substring(truncation.range.last + 1))
    }

    private fun deleteReportFile(name: String) {
        checkActive()
        val file = File(errorReportsDataFolder, name)
        check(file.delete() || !file.exists()) { "Cannot delete error report $name" }
    }

    private fun AppFiltersType.appType() = when (this) {
        AppFiltersType.ALL -> -1
        AppFiltersType.USER -> 0
        AppFiltersType.SYSTEM -> 1
    }

    private fun refreshAppMetadata(appInfo: (String, Int) -> AppInfoBean) {
        if (!isAppMetadataDirty) return
        var lastPackageName = ""
        var lastUserId = Int.MIN_VALUE
        while (true) {
            checkActive()
            val keys = dao.readAppKeys(lastPackageName, lastUserId, INDEX_BATCH_SIZE)
            dao.putAppMetadata(keys.map { [name, userId] ->
                val info = appInfo(name, userId)
                ReportIndexDatabase.AppMetadata(name, userId, name.foldForSearch(), info.name.foldForSearch(), info.isSystemApp)
            })
            if (keys.size < INDEX_BATCH_SIZE) break
            val last = keys.last()
            lastPackageName = last.packageName
            lastUserId = last.userId
        }
        isAppMetadataDirty = false
    }

    private fun AppErrorType.filterMask() = when (this) {
        AppErrorType.JVM -> 1
        AppErrorType.NATIVE -> 2
        AppErrorType.ANR -> 4
    }

    private fun ReportFiltersBean.State.filterMask() = when (this) {
        ReportFiltersBean.State.FOREGROUND -> 1
        ReportFiltersBean.State.BACKGROUND -> 2
    }

    private fun String.foldForSearch() = map { it.uppercaseChar().lowercaseChar() }.joinToString("")

    private fun versionLabel(name: String, code: Long) = if (name.isBlank()) "unknown" else "$name ($code)"

    private fun forgetCancelledExport(id: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        cancelledExportRequests.values.removeAll { now - it > 30_000 }
        return cancelledExportRequests.remove(id) != null
    }

    private fun readExportBatch(names: List<String>, signal: CancellationSignal): List<AppErrorReportBean> {
        require(names.size <= ReportHistoryBean.EXPORT_BATCH_SIZE) { "Too many reports in one export batch" }
        val validNames = names.distinct().filter(reportFileNamePattern::matches)
        if (validNames.isEmpty()) return emptyList()
        signal.throwIfCanceled()
        // Room 生成的 DAO 不接收取消信号，通过 Room 的查询接口传给原生 SQLite
        val query = SupportSQLiteQueryBuilder.builder(ReportIndexSchema.REPORTS_TABLE)
            .columns(arrayOf(ReportIndexSchema.FILE_NAME))
            .selection("${ReportIndexSchema.FILE_NAME} IN (${validNames.joinToString { "?" }})", validNames.toTypedArray())
            .create()
        val existing = checkNotNull(database).query(query, signal).use { cursor ->
            buildSet {
                while (cursor.moveToNext()) {
                    signal.throwIfCanceled()
                    add(cursor.getString(0))
                }
            }
        }
        return validNames.mapNotNull { name ->
            signal.throwIfCanceled()
            if (name in existing) readReportFile(File(errorReportsDataFolder, name)).also { signal.throwIfCanceled() } else null
        }
    }
}