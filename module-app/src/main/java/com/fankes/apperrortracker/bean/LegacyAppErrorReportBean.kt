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
 * This file is created by fankes on 2026/11/29.
 */
package com.fankes.apperrortracker.bean

import com.fankes.apperrortracker.data.enum.AppErrorType
import kotlinx.serialization.Serializable

/**
 * 旧版扁平 JSON 报告，仅用于读取历史数据
 */
@Serializable
data class LegacyAppErrorReportBean(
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
    var timestamp: Long = -1L
) {

    /**
     * 将旧版报告转换为按异常类型拆分的报告，不改写历史文件
     * @return [AppErrorReportBean]
     */
    fun toAppErrorReport() = AppErrorReportBean(
        pid = pid,
        userId = userId,
        cpuAbi = cpuAbi,
        packageName = packageName,
        versionName = versionName,
        versionCode = versionCode,
        targetSdk = targetSdk,
        minSdk = minSdk,
        timestamp = timestamp,
        type = if (isNativeCrash) AppErrorType.NATIVE else AppErrorType.JVM,
        jvmError = if (!isNativeCrash)
            AppErrorReportBean.JvmErrorInfo(
                exceptionClassName = exceptionClassName,
                exceptionMessage = exceptionMessage,
                throwFileName = throwFileName,
                throwClassName = throwClassName,
                throwMethodName = throwMethodName,
                throwLineNumber = throwLineNumber,
                stackTrace = stackTrace
            )
        else AppErrorReportBean.JvmErrorInfo(),
        nativeError = if (isNativeCrash)
            AppErrorReportBean.NativeErrorInfo(exceptionMessage, stackTrace)
        else AppErrorReportBean.NativeErrorInfo()
    )
}