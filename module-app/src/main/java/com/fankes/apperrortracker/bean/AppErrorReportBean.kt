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
import com.fankes.apperrortracker.data.enum.AppErrorType
import com.fankes.apperrortracker.data.enum.ReportShareField
import com.fankes.apperrortracker.data.report.ReportIndexSchema
import com.fankes.apperrortracker.utils.factory.JSON
import com.fankes.apperrortracker.utils.factory.appCpuAbiOf
import com.fankes.apperrortracker.utils.factory.appMinSdkOf
import com.fankes.apperrortracker.utils.factory.appTargetSdkOf
import com.fankes.apperrortracker.utils.factory.appVersionCodeOf
import com.fankes.apperrortracker.utils.factory.appVersionNameOf
import com.fankes.apperrortracker.utils.factory.difference
import com.fankes.apperrortracker.utils.factory.toFileTime
import com.fankes.apperrortracker.utils.factory.toUtcTime
import com.highcapable.betterandroid.system.extension.utils.AndroidVersion
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import java.io.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.serialization.Serializable as KSerializable

/**
 * 应用异常报告，公共信息与三种异常的专属信息分别保存
 * @param type 异常类型
 * @param jvmError JVM 异常信息
 * @param nativeError 原生层异常信息
 * @param anrError 应用无响应信息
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
    var timestamp: Long = -1L,
    var processUid: Int = -1,
    var processName: String = "",
    var isForeground: Boolean? = null,
    var errorActivity: String = "",
    var type: AppErrorType = AppErrorType.JVM,
    var jvmError: JvmErrorInfo = JvmErrorInfo(),
    var nativeError: NativeErrorInfo = NativeErrorInfo(),
    var anrError: AnrErrorInfo = AnrErrorInfo()
) : Serializable {

    companion object {

        /** 摘要中异常信息的最大长度 */
        private const val SUMMARY_MESSAGE_MAX_LENGTH = 256

        /** 读取新旧 JSON 报告，旧版扁平格式只在内存中转换 */
        fun fromJson(content: String): AppErrorReportBean {
            val element = JSON.parseToJsonElement(content).jsonObject
            return if ("type" in element) JSON.decodeFromJsonElement<AppErrorReportBean>(element)
            else JSON.decodeFromJsonElement<LegacyAppErrorReportBean>(element).toAppErrorReport()
        }

        /**
         * 从 [ApplicationErrorReport.CrashInfo] 克隆
         * @param context 当前实例
         * @param pid APP 进程 ID
         * @param userId APP 用户 ID
         * @param packageName APP 包名
         * @param crashInfo [ApplicationErrorReport.CrashInfo]
         * @return [AppErrorReportBean]
         */
        fun cloneError(context: Context, pid: Int, userId: Int, packageName: String?, crashInfo: ApplicationErrorReport.CrashInfo?) =
            (if (crashInfo?.exceptionClassName?.lowercase() == "native crash") AppErrorType.NATIVE else AppErrorType.JVM).let { type ->
                AppErrorReportBean(
                    pid = pid,
                    userId = userId,
                    cpuAbi = packageName?.let { context.appCpuAbiOf(it) } ?: "",
                    packageName = packageName ?: "unknown",
                    versionName = packageName?.let { context.appVersionNameOf(it).ifBlank { "unknown" } } ?: "",
                    versionCode = packageName?.let { context.appVersionCodeOf(it) } ?: -1L,
                    targetSdk = packageName?.let { context.appTargetSdkOf(it) } ?: -1,
                    minSdk = packageName?.let { context.appMinSdkOf(it) } ?: -1,
                    type = type,
                    jvmError = if (type == AppErrorType.JVM) JvmErrorInfo(
                        exceptionClassName = crashInfo?.exceptionClassName ?: "unknown",
                        exceptionMessage = crashInfo?.exceptionMessage ?: "unknown",
                        throwFileName = crashInfo?.throwFileName ?: "unknown",
                        throwClassName = crashInfo?.throwClassName ?: "unknown",
                        throwMethodName = crashInfo?.throwMethodName ?: "unknown",
                        throwLineNumber = crashInfo?.throwLineNumber ?: -1,
                        stackTrace = crashInfo?.stackTrace?.trim() ?: "unknown"
                    ) else JvmErrorInfo(),
                    nativeError = if (type == AppErrorType.NATIVE) NativeErrorInfo(
                        exceptionMessage = crashInfo?.stackTrace.let {
                            if (it?.contains("Abort message: '") == true)
                                it.substringAfter("Abort message: '").substringBefore("'")
                            else crashInfo?.exceptionMessage ?: "unknown"
                        },
                        stackTrace = crashInfo?.stackTrace?.trim() ?: "unknown"
                    ) else NativeErrorInfo(),
                    timestamp = System.currentTimeMillis()
                )
            }

        /**
         * 从系统提供的应用无响应原因和诊断信息创建报告，真实堆栈可另行写入 [stackTrace]
         * @param context 当前实例
         * @param pid APP 进程 ID
         * @param userId APP 用户 ID
         * @param packageName APP 包名
         * @param reason 应用无响应原因
         * @param diagnostics 系统诊断信息
         * @return [AppErrorReportBean]
         */
        fun cloneAnr(context: Context, pid: Int, userId: Int, packageName: String?, reason: String, diagnostics: String) =
            AppErrorReportBean(
                pid = pid,
                userId = userId,
                cpuAbi = packageName?.let { context.appCpuAbiOf(it) } ?: "",
                packageName = packageName ?: "unknown",
                versionName = packageName?.let { context.appVersionNameOf(it).ifBlank { "unknown" } } ?: "",
                versionCode = packageName?.let { context.appVersionCodeOf(it) } ?: -1L,
                targetSdk = packageName?.let { context.appTargetSdkOf(it) } ?: -1,
                minSdk = packageName?.let { context.appMinSdkOf(it) } ?: -1,
                timestamp = System.currentTimeMillis(),
                type = AppErrorType.ANR,
                anrError = AnrErrorInfo(reason.trim(), diagnostics.trim())
            )
    }

    /**
     * JVM 异常堆栈、抛出位置及系统报告与日志的关联信息
     */
    @KSerializable
    data class JvmErrorInfo(
        var exceptionClassName: String = "",
        var exceptionMessage: String = "",
        var throwFileName: String = "",
        var throwClassName: String = "",
        var throwMethodName: String = "",
        var throwLineNumber: Int = -1,
        var stackTrace: String = "",
        var isSystemReported: Boolean = true,
        var processStartId: String = "",
        var crashLogTimestamp: Long = -1L,
        var crashLogThreadId: Int = -1
    ) : Serializable

    /**
     * 原生层异常信息与 tombstone 内容
     */
    @KSerializable
    data class NativeErrorInfo(
        var exceptionMessage: String = "",
        var stackTrace: String = ""
    ) : Serializable

    /**
     * 应用无响应原因、系统诊断及可取得的真实线程堆栈
     */
    @KSerializable
    data class AnrErrorInfo(
        var reason: String = "",
        var diagnostics: String = "",
        var stackTrace: String = ""
    ) : Serializable

    /**
     * 应用异常报告摘要，不包含堆栈和完整诊断，字段在数据库中平铺
     */
    data class SummaryBean(
        @ColumnInfo(name = ReportIndexSchema.FILE_NAME) var fileName: String = "",
        @ColumnInfo(name = ReportIndexSchema.PACKAGE_NAME) var packageName: String = "",
        @ColumnInfo(name = ReportIndexSchema.USER_ID) var userId: Int = -1,
        @ColumnInfo(name = ReportIndexSchema.VERSION_NAME) var versionName: String = "",
        @ColumnInfo(name = ReportIndexSchema.VERSION_CODE) var versionCode: Long = -1L,
        @ColumnInfo(name = ReportIndexSchema.TYPE) var type: AppErrorType = AppErrorType.JVM,
        var jvmExceptionClassName: String = "",
        var jvmExceptionMessage: String = "",
        var nativeExceptionMessage: String = "",
        var throwLocation: String = "",
        @ColumnInfo(name = ReportIndexSchema.FINGERPRINT) var fingerprint: String = "",
        @ColumnInfo(name = ReportIndexSchema.TIMESTAMP) var timestamp: Long = -1L,
        @ColumnInfo(name = ReportIndexSchema.IS_FOREGROUND) var isForeground: Boolean? = null,
        var anrReason: String = ""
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
     * 获取崩溃指纹 - 指纹相同的报告视为同一个问题
     *
     * JVM 异常使用异常类名和抛出位置，原生层异常使用异常信息和第一层调用栈，忽略内存地址
     * ANR 使用原因，忽略原因中的数字、内存地址和窗口标识，不将诊断中的 PID 或时间用于聚合
     * @return [String]
     */
    val fingerprint get() = when (type) {
        AppErrorType.ANR -> "$packageName|anr|$anrIssueReason"
        AppErrorType.NATIVE -> "$packageName|native|${nativeError.exceptionMessage.replace("0x[0-9a-fA-F]+".toRegex(), "0x")}|$nativeTopFrame"
        AppErrorType.JVM -> jvmError.run { "$packageName|$exceptionClassName|$throwClassName|$throwMethodName|$throwLineNumber" }
    }

    /**
     * 获取异常抛出位置，ANR 不使用崩溃抛出位置
     * @return [String]
     */
    val throwLocation get() = when (type) {
        AppErrorType.ANR -> ""
        AppErrorType.NATIVE -> nativeTopFrame
        AppErrorType.JVM -> jvmError.run { "$throwClassName.$throwMethodName:$throwLineNumber" }
    }

    /**
     * 转换为平铺摘要，异常信息过长时截断，不修改原始报告
     * @return [SummaryBean]
     */
    fun toSummary() = SummaryBean(
        fileName = jsonFileName,
        packageName = packageName,
        userId = userId,
        versionName = versionName,
        versionCode = versionCode,
        type = type,
        jvmExceptionClassName = jvmError.exceptionClassName,
        jvmExceptionMessage = jvmError.exceptionMessage.take(SUMMARY_MESSAGE_MAX_LENGTH),
        nativeExceptionMessage = nativeError.exceptionMessage.take(SUMMARY_MESSAGE_MAX_LENGTH),
        throwLocation = throwLocation,
        fingerprint = fingerprint,
        timestamp = timestamp,
        isForeground = isForeground,
        anrReason = anrError.reason.take(SUMMARY_MESSAGE_MAX_LENGTH)
    )

    /** 获取当前异常类型的真实堆栈 */
    val stackTrace get() = when (type) {
        AppErrorType.JVM -> jvmError.stackTrace
        AppErrorType.NATIVE -> nativeError.stackTrace
        AppErrorType.ANR -> anrError.stackTrace
    }

    /** 获取详情、复制和手动打印使用的正文，ANR 在诊断信息后追加真实堆栈 */
    val diagnosticContent get() = if (type == AppErrorType.ANR)
        listOf(anrError.diagnostics, stackTrace).filter { it.isNotBlank() }.joinToString("\n\n")
    else stackTrace

    /**
     * 获取生成的 Json 文件名
     * @return [String]
     */
    val jsonFileName get() = "${packageName}_${pid}_$timestamp.json"

    /**
     * 获取 APP 版本信息与版本号
     * @return [String]
     */
    val versionBrand get() = if (versionName.isBlank()) "unknown" else "$versionName ($versionCode)"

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

    /**
     * 获取原生层异常的第一层调用栈
     * @return [String]
     */
    private val nativeTopFrame get() = "#00\\s+pc\\s+[0-9a-fA-F]+\\s+(.+)".toRegex().find(stackTrace)?.groupValues?.get(1)?.trim() ?: ""

    /**
     * 获取 ANR 异常的原因，忽略原因中的数字、内存地址和窗口标识，不将诊断中的 PID 或时间用于聚合
     * @return [String]
     */
    private val anrIssueReason get() = anrError.reason.replace("0x[0-9a-fA-F]+".toRegex(), "0x")
        .replace("\\b[0-9a-fA-F]{6,}\\b".toRegex(), "#")
        .replace("[0-9]+(?:\\.[0-9]+)?".toRegex(), "#")
        .replace("\\s+".toRegex(), " ").trim()

    private fun diagnosticSections() = if (type == AppErrorType.ANR) buildList {
        add("ANR Reason" to anrError.reason)
        add("ANR Diagnostics" to anrError.diagnostics)
        if (stackTrace.isNotBlank()) add("Stack Trace" to stackTrace)
    } else listOf("Stack Trace" to stackTrace)

    /** 不显示应用包名时，进程名称、活动类名和诊断正文中匹配到的包名也会被隐藏 */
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
            add("Error Type" to type.explicitName)
            add("Record Time" to utcTime)
        }
        val sections = diagnosticSections().map { (name, content) ->
            name to if (showPackageName || packageName.isBlank()) content else content.replace(packageName, "***")
        }
        if (!useMarkdown) return fields.joinToString("\n") { (name, value) -> "[$name]: $value" } +
            sections.joinToString("") { (name, content) -> "\n[$name]:\n$content" }
        return fields.joinToString("\n") { (name, value) -> "- **$name**: ${value.escapeMarkdown()}" } +
            sections.joinToString("") { (name, content) ->
                // 诊断正文可能包含反引号，围栏必须比内容中的连续反引号更长
                val fence = "`".repeat(maxOf(3, ("`+".toRegex().findAll(content).maxOfOrNull { it.value.length } ?: 0) + 1))
                "\n- **$name**:\n\n$fence\n$content\n$fence"
            }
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