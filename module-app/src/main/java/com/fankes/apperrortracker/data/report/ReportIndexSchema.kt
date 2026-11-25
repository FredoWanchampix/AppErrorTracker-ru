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

/**
 * SQL 查询与 Room 映射共用的报告索引名称
 */
object ReportIndexSchema {

    const val REPORTS_TABLE = "reports"
    const val APP_METADATA_TABLE = "report_apps"
    const val COMPLETION_TABLE = "completion"

    const val FILE_NAME = "fileName"
    const val PACKAGE_NAME = "packageName"
    const val USER_ID = "userId"
    const val VERSION_NAME = "versionName"
    const val VERSION_CODE = "versionCode"
    const val IS_NATIVE_CRASH = "isNativeCrash"
    const val IS_FOREGROUND = "isForeground"
    const val FINGERPRINT = "fingerprint"
    const val TIMESTAMP = "timestamp"
    const val PID = "pid"
    const val PROCESS_UID = "processUid"
    const val PROCESS_START_ID = "processStartId"
    const val IS_SYSTEM_REPORTED = "isSystemReported"
    const val CRASH_LOG_TIMESTAMP = "crashLogTimestamp"
    const val CRASH_LOG_THREAD_ID = "crashLogThreadId"

    const val SEARCH_SUMMARY = "searchSummary"
    const val SEARCH_PACKAGE = "searchPackage"
    const val SEARCH_LABEL = "searchLabel"
    const val SYSTEM_APP = "systemApp"

    const val COMPLETION_ID = "id"
    const val COMPLETE = "complete"

    const val MEMBER_COUNT = "memberCount"
}