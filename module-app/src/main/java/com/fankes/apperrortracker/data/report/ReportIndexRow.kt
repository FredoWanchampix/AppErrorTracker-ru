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
 * This file is created by fankes on 2026/11/22.
 */
package com.fankes.apperrortracker.data.report

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import com.fankes.apperrortracker.bean.AppErrorReportBean

/**
 * 报告摘要与定位同一次崩溃所需的索引字段
 */
@Entity(
    tableName = ReportIndexSchema.REPORTS_TABLE,
    primaryKeys = [ReportIndexSchema.FILE_NAME],
    indices = [
        Index(value = [ReportIndexSchema.TIMESTAMP, ReportIndexSchema.FILE_NAME]),
        Index(value = [ReportIndexSchema.FINGERPRINT, ReportIndexSchema.TIMESTAMP, ReportIndexSchema.FILE_NAME]),
        Index(value = [ReportIndexSchema.PID, ReportIndexSchema.TIMESTAMP, ReportIndexSchema.FILE_NAME]),
        Index(
            value = [
                ReportIndexSchema.PROCESS_UID,
                ReportIndexSchema.PID,
                ReportIndexSchema.CRASH_LOG_TIMESTAMP,
                ReportIndexSchema.CRASH_LOG_THREAD_ID
            ]
        ),
        Index(value = [ReportIndexSchema.PACKAGE_NAME, ReportIndexSchema.USER_ID])
    ]
)
data class ReportIndexRow(
    @Embedded val summary: AppErrorReportBean.SummaryBean,
    @ColumnInfo(name = ReportIndexSchema.PID) val pid: Int,
    @ColumnInfo(name = ReportIndexSchema.PROCESS_UID) val processUid: Int,
    @ColumnInfo(name = ReportIndexSchema.PROCESS_START_ID) val processStartId: String,
    @ColumnInfo(name = ReportIndexSchema.IS_SYSTEM_REPORTED) val isSystemReported: Boolean,
    @ColumnInfo(name = ReportIndexSchema.CRASH_LOG_TIMESTAMP) val crashLogTimestamp: Long,
    @ColumnInfo(name = ReportIndexSchema.CRASH_LOG_THREAD_ID) val crashLogThreadId: Int,
    @ColumnInfo(name = ReportIndexSchema.SEARCH_SUMMARY) val searchSummary: String = buildSearchSummary(summary)
) {

    companion object {

        /**
         * 从原始报告提取可重建索引数据
         * @param report 原始报告
         * @return [ReportIndexRow]
         */
        fun fromReport(report: AppErrorReportBean) = report.toSummary().let { summary ->
            ReportIndexRow(
                summary = summary,
                pid = report.pid,
                processUid = report.processUid,
                processStartId = report.jvmError.processStartId,
                isSystemReported = report.jvmError.isSystemReported,
                crashLogTimestamp = report.jvmError.crashLogTimestamp,
                crashLogThreadId = report.jvmError.crashLogThreadId,
                searchSummary = buildSearchSummary(
                    summary, report.jvmError.throwFileName, report.jvmError.exceptionMessage,
                    report.nativeError.exceptionMessage, report.anrError.reason
                )
            )
        }

        private fun buildSearchSummary(summary: AppErrorReportBean.SummaryBean, vararg extra: String) =
            (listOf(
                summary.jvmExceptionClassName, summary.jvmExceptionMessage, summary.nativeExceptionMessage,
                summary.throwLocation, summary.anrReason, summary.type.name
            ) + extra).joinToString("\n").map { it.uppercaseChar().lowercaseChar() }.joinToString("")
    }
}