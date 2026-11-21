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

import android.content.Context
import android.provider.Settings
import com.fankes.apperrortracker.bean.AppErrorReportBean
import com.fankes.apperrortracker.utils.factory.appCpuAbiOf
import com.fankes.apperrortracker.utils.factory.appVersionCodeOf
import com.fankes.apperrortracker.utils.factory.appVersionNameOf
import com.fankes.apperrortracker.utils.factory.toEntityOrNull
import com.fankes.apperrortracker.utils.factory.toJsonOrNull
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.highcapable.yukihookapi.hook.log.YLog
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs

/**
 *  [AppErrorReportBean] 存储控制类
 */
@Suppress("StaticFieldLeak")
object AppErrorRecordData {

    /** 异常记录数据文件目录路径 */
    private const val FOLDER_PATH = "/data/system/app_error_tracker/error_reports/"

    /** 旧版异常记录数据文件目录路径 */
    private const val OLD_FOLDER_PATH = "/data/misc/app_errors_records/"

    /** 当前实例 */
    private var context: Context? = null

    /**
     * 获取当前异常记录数据目录
     * @return [File]
     */
    private val errorReportsDataFolder by lazy { File(FOLDER_PATH) }

    /**
     * 获取当前全部异常记录数据文件
     * @return [List]<[File]>
     */
    private val errorReportsDataFiles get() = errorReportsDataFolder.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()

    /**
     * 添加后的报告及其是否为新记录
     */
    data class AddResult(val report: AppErrorReportBean, val isNew: Boolean)

    /** 已记录的全部 APP 异常信息数组 */
    var allData = CopyOnWriteArrayList<AppErrorReportBean>()

    /**
     * 初始化存储控制类
     * @param context 实例
     */
    @Synchronized
    fun init(context: Context) {
        this.context = context
        migrateOldDataDirectory()
        initializeDataDirectory()
        allData = readAllDataFromFiles()
    }

    /** 将旧版异常记录数据目录迁移到新目录 - 新目录已存在时不处理 */
    private fun migrateOldDataDirectory() {
        val oldFolder = File(OLD_FOLDER_PATH)
        if (oldFolder.isDirectory.not() || errorReportsDataFolder.exists()) return
        runCatching {
            errorReportsDataFolder.parentFile?.mkdirs()
            if (oldFolder.renameTo(errorReportsDataFolder).not()) {
                oldFolder.copyRecursively(errorReportsDataFolder)
                oldFolder.deleteRecursively()
            }
            YLog.info("Migrated error reports from \"$OLD_FOLDER_PATH\" to \"$FOLDER_PATH\"")
        }.onFailure { YLog.error("Can't migrate error reports from \"$OLD_FOLDER_PATH\" to \"$FOLDER_PATH\"", it) }
    }

    /** 初始化异常记录数据目录 */
    private fun initializeDataDirectory() {
        runCatching {
            errorReportsDataFolder.also { if (it.exists().not() || it.isFile) it.apply { delete(); mkdirs() } }
        }.onFailure {
            YLog.error("Can't create directory \"$FOLDER_PATH\", there will be problems with the error reports function", it)
        }
    }

    /**
     * 获取旧版异常记录数据并自动转换到新版
     * @return [ArrayList]<[AppErrorReportBean]> or null
     */
    private fun copyOldDataFromResolverString() = context?.let {
        val keyName = "app_errors_data"
        runCatching {
            Settings.Secure.getString(it.contentResolver, keyName)
                ?.toEntityOrNull<List<AppErrorReportBean>>()
                ?.let { list -> CopyOnWriteArrayList(list) }
                ?.onEach { e ->
                    e.cpuAbi = it.appCpuAbiOf(e.packageName)
                    e.versionName = it.appVersionNameOf(e.packageName).ifBlank { "unknown" }
                    e.versionCode = it.appVersionCodeOf(e.packageName)
                    e.toJsonOrNull()?.also { json -> File(errorReportsDataFolder.absolutePath, e.jsonFileName).writeText(json) }
                }.let { result ->
                    if (result != null) {
                        Settings.Secure.putString(it.contentResolver, keyName, "")
                        result
                    } else null
                }
        }.getOrNull()
    }

    /**
     * 从文件获取全部异常记录数据
     * @return [ArrayList]<[AppErrorReportBean]>
     */
    private fun readAllDataFromFiles() = copyOldDataFromResolverString() ?: CopyOnWriteArrayList<AppErrorReportBean>().apply {
        errorReportsDataFiles.takeIf { it.isNotEmpty() }?.forEach { it.readText().toEntityOrNull<AppErrorReportBean>()?.let { e -> add(e) } }
    }

    /**
     * 添加异常记录，关联同次异常的系统报告与日志补记
     * @param bean [AppErrorReportBean] 实例
     * @return [AddResult]
     */
    @Synchronized
    fun add(bean: AppErrorReportBean): AddResult {
        if (bean.crashLogTimestamp >= 0) allData.firstOrNull {
            it.processUid == bean.processUid && it.pid == bean.pid &&
                it.crashLogTimestamp == bean.crashLogTimestamp && it.crashLogThreadId == bean.crashLogThreadId
        }?.let { return AddResult(it, isNew = false) }
        val candidates = if (bean.processUid >= 0 && !bean.isNativeCrash) allData.indices.filter { index ->
            val existing = allData[index]
            val oppositeSource = if (bean.isSystemReported) !existing.isSystemReported
            else existing.isSystemReported && existing.crashLogTimestamp < 0
            oppositeSource && existing.processUid == bean.processUid && existing.pid == bean.pid &&
                existing.userId == bean.userId && existing.packageName == bean.packageName &&
                sameProcess(existing, bean) && sameStack(existing, bean)
        } else emptyList()
        // 系统报告没有原日志的线程 ID，多条相同堆栈无法确定是哪一次，不能任取一条合并
        val index = candidates.singleOrNull() ?: -1
        if (index >= 0) {
            val previous = allData[index]
            val merged = if (bean.isSystemReported) bean.copy(
                stackTrace = previous.stackTrace,
                timestamp = previous.timestamp,
                crashLogTimestamp = previous.crashLogTimestamp,
                crashLogThreadId = previous.crashLogThreadId,
                processStartId = bean.processStartId.ifBlank { previous.processStartId },
                processName = bean.processName.ifBlank { previous.processName }
            ) else previous.copy(
                stackTrace = bean.stackTrace,
                crashLogTimestamp = bean.crashLogTimestamp,
                crashLogThreadId = bean.crashLogThreadId,
                processStartId = previous.processStartId.ifBlank { bean.processStartId },
                processName = previous.processName.ifBlank { bean.processName }
            )
            allData[index] = merged
            save(merged)
            FrameworkTool.Host.notifyAppErrorReportsChanged()
            return AddResult(merged, isNew = false)
        }
        // 同一进程可能在同一毫秒内有多个线程逃逸，文件名不能相互覆盖
        while (allData.any { it.jsonFileName == bean.jsonFileName }) bean.timestamp++
        allData.add(0, bean)
        save(bean)
        FrameworkTool.Host.notifyAppErrorReportsChanged()
        return AddResult(bean, isNew = true)
    }

    private fun sameProcess(first: AppErrorReportBean, second: AppErrorReportBean) =
        if (first.processStartId.isNotBlank() && second.processStartId.isNotBlank()) first.processStartId == second.processStartId
        // 日志到达时进程可能已经退出，无法再读取 /proc；只关联紧邻系统报告的日志
        else abs(first.timestamp - second.timestamp) <= 5000

    private fun sameStack(first: AppErrorReportBean, second: AppErrorReportBean): Boolean {
        val system = (if (first.isSystemReported) first.stackTrace else second.stackTrace).trimEnd()
        val log = (if (first.isSystemReported) second.stackTrace else first.stackTrace).trimEnd()
        if (system == log) return true
        // CrashInfo 会截去长堆栈的中段，保留它实际报告的前后内容进行关联
        val truncation = "\\n\\[TRUNCATED (\\d+) CHARS]\\n".toRegex().find(system) ?: return false
        return log.length == system.length - truncation.value.length + truncation.groupValues[1].toInt() &&
            log.startsWith(system.substring(0, truncation.range.first)) && log.endsWith(system.substring(truncation.range.last + 1))
    }

    private fun save(bean: AppErrorReportBean) {
        bean.toJsonOrNull()?.runCatching { File(errorReportsDataFolder.absolutePath, bean.jsonFileName).writeText(this) }
            ?.onFailure { YLog.error("Cannot save error report ${bean.jsonFileName}", it) }
    }

    /**
     * 移除指定的异常记录数据
     * @param fileNames 要移除的异常记录数据文件名 - [AppErrorReportBean.jsonFileName]
     */
    @Synchronized
    fun remove(fileNames: Collection<String>) {
        val isChanged = allData.removeAll { it.jsonFileName in fileNames }
        fileNames.forEach { runCatching { File(errorReportsDataFolder.absolutePath, it).delete() } }
        if (isChanged) FrameworkTool.Host.notifyAppErrorReportsChanged()
    }

    /**
     * 校验当前报告范围后清空历史
     * @param expectedFileNamesDigest 已选报告文件名的摘要
     */
    @Synchronized
    fun clearAll(expectedFileNamesDigest: String): Boolean {
        if (FrameworkTool.reportFileNamesDigest(allData.map { it.jsonFileName }) != expectedFileNamesDigest) return false
        allData.clear()
        runCatching { errorReportsDataFolder.deleteRecursively() }
        initializeDataDirectory()
        FrameworkTool.Host.notifyAppErrorReportsChanged()
        return true
    }
}