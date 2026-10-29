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
import com.highcapable.yukihookapi.hook.log.YLog
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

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

    /** 已记录的全部 APP 异常信息数组 */
    var allData = CopyOnWriteArrayList<AppErrorReportBean>()

    /**
     * 初始化存储控制类
     * @param context 实例
     */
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
     * 添加新的异常记录数据
     * @param bean [AppErrorReportBean] 实例
     */
    fun add(bean: AppErrorReportBean) {
        allData.add(0, bean)
        bean.toJsonOrNull()?.runCatching { File(errorReportsDataFolder.absolutePath, bean.jsonFileName).writeText(this) }
    }

    /**
     * 移除指定的异常记录数据
     * @param fileNames 要移除的异常记录数据文件名 - [AppErrorReportBean.jsonFileName]
     */
    fun remove(fileNames: Collection<String>) {
        allData.removeAll { it.jsonFileName in fileNames }
        fileNames.forEach { runCatching { File(errorReportsDataFolder.absolutePath, it).delete() } }
    }

    /** 清除全部异常记录数据 */
    fun clearAll() {
        allData.clear()
        runCatching { errorReportsDataFolder.deleteRecursively() }
        initializeDataDirectory()
    }
}