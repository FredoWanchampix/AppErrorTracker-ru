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
 * This file is created by fankes on 2022/5/10.
 */
package com.fankes.apperrortracker.bean

import android.app.ApplicationErrorReport
import android.content.Context
import android.os.Build
import androidx.room.ColumnInfo
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.const.ModuleVersion
import com.fankes.apperrortracker.data.enum.ReportShareField
import com.fankes.apperrortracker.data.report.ReportIndexSchema
import com.fankes.apperrortracker.utils.factory.appCpuAbiOf
import com.fankes.apperrortracker.utils.factory.appMinSdkOf
import com.fankes.apperrortracker.utils.factory.appTargetSdkOf
import com.fankes.apperrortracker.utils.factory.appVersionCodeOf
import com.fankes.apperrortracker.utils.factory.appVersionNameOf
import com.fankes.apperrortracker.utils.factory.difference
import com.fankes.apperrortracker.utils.factory.toFileTime
import com.fankes.apperrortracker.utils.factory.toUtcTime
import com.highcapable.betterandroid.system.extension.utils.AndroidVersion
import java.io.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.serialization.Serializable as KSerializable

/**
 * 应用异常信息 bean
 * @param pid 进程 ID
 * @param userId 用户 ID
 * @param cpuAbi CPU 架构类型
 * @param packageName 包名
 * @param versionName 版本名称
 * @param versionCode 版本号
 * @param targetSdk 目标 SDK 版本
 * @param minSdk 最低 SDK 版本
 * @param isNativeCrash 是否为原生层异常
 * @param exceptionClassName 异常类名
 * @param exceptionMessage 异常信息
 * @param throwClassName 抛出异常的类名
 * @param throwFileName 抛出异常的文件名
 * @param throwMethodName 抛出异常的方法名
 * @param throwLineNumber 抛出异常的行号
 * @param stackTrace 异常堆栈
 * @param timestamp 记录时间戳
 * @param isSystemReported 是否已收到系统崩溃报告
 * @param processUid 进程 UID，用于关联崩溃日志
 * @param processStartId 启动周期和进程启动时间，用于区分复用的 PID
 * @param crashLogTimestamp 已关联的崩溃日志时间 (ns)
 * @param crashLogThreadId 崩溃日志中的线程 ID
 * @param processName 发生异常的进程名称
 * @param isForeground 崩溃进程是否有可见 Activity，null 表示未取得状态
 * @param errorActivity 崩溃时关联的 Activity 类名，空字符串表示未取得
 */
@KSerializable
data class AppErrorReportBean(
    var pid: Int = -1,
    var userId: Int = -1,
    var cpuAbi: String = "",
    var packageName: String = "",
    var versionName: String = "",
    var versionCode: Long = -1L,
    var targetSdk: Int = -1,
    var minSdk: Int = -1,
    var isNativeCrash: Boolean = false,
    var exceptionClassName: String = "",
    var exceptionMessage: String = "",
    var throwFileName: String = "",
    var throwClassName: String = "",
    var throwMethodName: String = "",
    var throwLineNumber: Int = -1,
    var stackTrace: String = "",
    var timestamp: Long = -1L,
    var isSystemReported: Boolean = true,
    var processUid: Int = -1,
    var processStartId: String = "",
    var crashLogTimestamp: Long = -1L,
    var crashLogThreadId: Int = -1,
    var processName: String = "",
    var isForeground: Boolean? = null,
    var errorActivity: String = ""
) : Serializable {

    companion object {

        /** 摘要中异常信息的最大长度 */
        private const val SUMMARY_MESSAGE_MAX_LENGTH = 256

        /**
         * 从 [ApplicationErrorReport.CrashInfo] 克隆
         * @param context 当前实例
         * @param pid APP 进程 ID
         * @param userId APP 用户 ID
         * @param packageName APP 包名
         * @param crashInfo [ApplicationErrorReport.CrashInfo]
         * @return [AppErrorReportBean]
         */
        fun clone(context: Context, pid: Int, userId: Int, packageName: String?, crashInfo: ApplicationErrorReport.CrashInfo?) =
            (crashInfo?.exceptionClassName?.lowercase() == "native crash").let { isNativeCrash ->
                AppErrorReportBean(
                    pid = pid,
                    userId = userId,
                    cpuAbi = packageName?.let { context.appCpuAbiOf(it) } ?: "",
                    packageName = packageName ?: "unknown",
                    versionName = packageName?.let { context.appVersionNameOf(it).ifBlank { "unknown" } } ?: "",
                    versionCode = packageName?.let { context.appVersionCodeOf(it) } ?: -1L,
                    targetSdk = packageName?.let { context.appTargetSdkOf(it) } ?: -1,
                    minSdk = packageName?.let { context.appMinSdkOf(it) } ?: -1,
                    isNativeCrash = isNativeCrash,
                    exceptionClassName = crashInfo?.exceptionClassName ?: "unknown",
                    exceptionMessage = if (isNativeCrash) crashInfo?.stackTrace.let {
                        if (it?.contains("Abort message: '") == true)
                            runCatching { it.split("Abort message: '")[1].split("'")[0] }.getOrNull()
                                ?: crashInfo?.exceptionMessage ?: "unknown"
                        else crashInfo?.exceptionMessage ?: "unknown"
                    } else crashInfo?.exceptionMessage ?: "unknown",
                    throwFileName = crashInfo?.throwFileName ?: "unknown",
                    throwClassName = crashInfo?.throwClassName ?: "unknown",
                    throwMethodName = crashInfo?.throwMethodName ?: "unknown",
                    throwLineNumber = crashInfo?.throwLineNumber ?: -1,
                    stackTrace = crashInfo?.stackTrace?.trim() ?: "unknown",
                    timestamp = System.currentTimeMillis()
                )
            }
    }

    /**
     * 应用异常报告摘要 bean
     *
     * 不包含异常堆栈，用于列表显示和问题聚合，完整内容需要通过 [fileName] 另外获取
     * @param fileName 异常报告文件名 - [jsonFileName]
     * @param packageName 包名
     * @param userId 用户 ID
     * @param versionName 版本名称
     * @param versionCode 版本号
     * @param isNativeCrash 是否为原生层异常
     * @param exceptionClassName 异常类名
     * @param exceptionMessage 异常信息 - 过长时已被截断
     * @param throwLocation 异常抛出位置
     * @param fingerprint 崩溃指纹
     * @param timestamp 记录时间戳
     * @param isForeground 崩溃进程是否有可见 Activity，null 表示未取得状态
     */
    data class SummaryBean(
        @ColumnInfo(name = ReportIndexSchema.FILE_NAME) var fileName: String = "",
        @ColumnInfo(name = ReportIndexSchema.PACKAGE_NAME) var packageName: String = "",
        @ColumnInfo(name = ReportIndexSchema.USER_ID) var userId: Int = -1,
        @ColumnInfo(name = ReportIndexSchema.VERSION_NAME) var versionName: String = "",
        @ColumnInfo(name = ReportIndexSchema.VERSION_CODE) var versionCode: Long = -1L,
        @ColumnInfo(name = ReportIndexSchema.IS_NATIVE_CRASH) var isNativeCrash: Boolean = false,
        var exceptionClassName: String = "",
        var exceptionMessage: String = "",
        var throwLocation: String = "",
        @ColumnInfo(name = ReportIndexSchema.FINGERPRINT) var fingerprint: String = "",
        @ColumnInfo(name = ReportIndexSchema.TIMESTAMP) var timestamp: Long = -1L,
        @ColumnInfo(name = ReportIndexSchema.IS_FOREGROUND) var isForeground: Boolean? = null
    ) : Serializable {

        /**
         * 获取 APP 版本信息与版本号
         * @return [String]
         */
        val versionBrand get() = if (versionName.isBlank()) "unknown" else "$versionName ($versionCode)"

        /**
         * 获取异常本地化经过时间
         * @param context 当前实例
         * @return [String]
         */
        fun crossTime(context: Context) = timestamp.difference(
            now = context.getString(R.string.moment_ago),
            second = context.getString(R.string.second_ago),
            minute = context.getString(R.string.minute_ago),
            hour = context.getString(R.string.hour_ago),
            day = context.getString(R.string.day_ago),
            month = context.getString(R.string.month_ago),
            year = context.getString(R.string.year_ago)
        )
    }

    /**
     * 获取当前内容是否为空
     * @return [Boolean]
     */
    val isEmpty get() = pid == -1 && userId == -1 && timestamp == -1L

    /**
     * 获取原生层异常的第一层调用栈
     * @return [String]
     */
    private val nativeTopFrame get() = "#00\\s+pc\\s+[0-9a-fA-F]+\\s+(.+)".toRegex().find(stackTrace)?.groupValues?.get(1)?.trim() ?: ""

    /**
     * 获取崩溃指纹 - 指纹相同的报告视为同一个问题
     *
     * JVM 异常使用异常类名和抛出位置，原生层异常使用异常信息和第一层调用栈，异常信息中的内存地址每次都不同，会被忽略
     * @return [String]
     */
    val fingerprint
        get() = if (isNativeCrash)
            "$packageName|native|${exceptionMessage.replace("0x[0-9a-fA-F]+".toRegex(), "0x")}|$nativeTopFrame"
        else "$packageName|$exceptionClassName|$throwClassName|$throwMethodName|$throwLineNumber"

    /**
     * 获取异常抛出位置
     * @return [String]
     */
    val throwLocation get() = if (isNativeCrash) nativeTopFrame else "$throwClassName.$throwMethodName:$throwLineNumber"

    /**
     * 转换为摘要 - 不包含异常堆栈，异常信息过长时会被截断
     * @return [SummaryBean]
     */
    fun toSummary() = SummaryBean(
        fileName = jsonFileName,
        packageName = packageName,
        userId = userId,
        versionName = versionName,
        versionCode = versionCode,
        isNativeCrash = isNativeCrash,
        exceptionClassName = exceptionClassName,
        exceptionMessage = exceptionMessage.take(SUMMARY_MESSAGE_MAX_LENGTH),
        throwLocation = throwLocation,
        fingerprint = fingerprint,
        timestamp = timestamp,
        isForeground = isForeground
    )

    /**
     * 获取生成的 Json 文件名
     * @return [String]
     */
    val jsonFileName get() = "${packageName}_${pid}_$timestamp.json"

    /**
     * 获取 APP 版本信息与版本号
     * @return [String]
     */
    val versionBrand get() = if (versionName.isBlank()) "unknown" else "$versionName($versionCode)"

    /**
     * 获取异常本地化 UTC 时间
     * @return [String]
     */
    val utcTime get() = timestamp.toUtcTime()

    /**
     * 获取用于文件名的异常时间
     * @return [String]
     */
    val fileTime get() = timestamp.toFileTime()

    /**
     * 获取异常本地化时间
     * @return [String]
     */
    val dateTime get() = SimpleDateFormat.getDateTimeInstance().format(Date(timestamp)) ?: utcTime

    /**
     * 获取异常堆栈文件模板
     * @param includedFields 本次包含的信息
     * @param useMarkdown 是否使用 Markdown 格式
     * @return [String]
     */
    fun stackOutputFileContent(includedFields: Set<ReportShareField>, useMarkdown: Boolean = false) = if (useMarkdown)
        """
            # AppErrorTracker Error Report

            Generated by [AppErrorTracker](https://github.com/KitsunePie/AppErrorTracker) $ModuleVersion
        """.trimIndent() + "\n\n${environmentInfo(includedFields, useMarkdown = true)}"
    else """
          ================================================================
              Generated by AppErrorTracker $ModuleVersion
              Project Page: https://github.com/KitsunePie/AppErrorTracker
          ================================================================
    """.trimIndent() + "\n${environmentInfo(includedFields, useMarkdown = false)}"

    /** 不显示应用包名时，进程名称、活动类名和异常堆栈中匹配到的包名也会被隐藏 */
    private fun environmentInfo(includedFields: Set<ReportShareField>, useMarkdown: Boolean): String {
        val showPackageName = ReportShareField.PACKAGE_NAME in includedFields
        val fields = buildList {
            add("Device Brand" to Build.BRAND.by(ReportShareField.DEVICE_BRAND in includedFields))
            add("Device Model" to Build.MODEL.by(ReportShareField.DEVICE_MODEL in includedFields))
            add("Display" to Build.DISPLAY.by(ReportShareField.SYSTEM_BUILD_ID in includedFields))
            add("Android Version" to AndroidVersion.name)
            add("Android API Level" to AndroidVersion.code.toString())
            add("System Locale" to Locale.getDefault().toString())
            add("Process ID" to pid.toString())
            add("Process Name" to processName.ifBlank { "unknown" }.by(showPackageName))
            isForeground?.let { add("Process State" to if (it) "Foreground" else "Background") }
            if (errorActivity.isNotBlank()) add("Activity Class" to errorActivity.by(showPackageName))
            add("User ID" to userId.toString())
            add("CPU ABI" to cpuAbi.ifBlank { "none" })
            add("Package Name" to packageName.by(showPackageName))
            add("Version Name" to versionName.ifBlank { "unknown" })
            add("Version Code" to (versionCode.takeIf { it != -1L } ?: "unknown").toString())
            add("Target SDK" to (targetSdk.takeIf { it != -1 } ?: "unknown").toString())
            add("Min SDK" to (minSdk.takeIf { it != -1 } ?: "unknown").toString())
            add("Error Type" to if (isNativeCrash) "Native" else "JVM")
            add("Record Time" to utcTime)
        }
        val stack = if (showPackageName || packageName.isBlank()) stackTrace else stackTrace.replace(packageName, "***")
        if (!useMarkdown) return fields.joinToString("\n") { (name, value) -> "[$name]: $value" } + "\n[Stack Trace]:\n$stack"
        // 堆栈可能包含反引号，围栏必须比内容中的连续反引号更长，避免代码块提前结束
        val fence = "`".repeat(maxOf(3, ("`+".toRegex().findAll(stack).maxOfOrNull { it.value.length } ?: 0) + 1))
        return fields.joinToString("\n") { (name, value) -> "- **$name**: ${value.escapeMarkdown()}" } +
            "\n- **Stack Trace**:\n\n$fence\n$stack\n$fence"
    }

    // 部分渲染器将反斜杠加圆括号识别为数学公式分隔符，圆括号保留原样
    private fun String.escapeMarkdown() = replace("""[\\`*_{}\[\]<>#+.!|~=-]""".toRegex()) { "\\${it.value}" }

    /**
     * 判断字符串是否需要显示
     * @param isDisplay 是否需要显示
     * @return [String]
     */
    private fun String.by(isDisplay: Boolean) = if (isDisplay) this else "***"
}