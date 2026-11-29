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
 * This file is created by fankes on 2026/11/25.
 */
package com.fankes.apperrortracker.bean

import java.io.Serializable

/**
 * 历史报告的应用、用户、版本、摘要关键词、异常类型和前后台筛选条件
 * @param userIds 限定应用所属用户，空集合表示不限定用户
 */
data class ReportFiltersBean(
    val app: AppInfoBean? = null,
    val versions: Set<Version> = emptySet(),
    val keyword: String = "",
    val types: Set<Type> = emptySet(),
    val states: Set<State> = emptySet(),
    val userIds: Set<Int> = emptySet()
) : Serializable {

    /**
     * 版本名称与版本号组成的完整版本标识
     */
    data class Version(val name: String = "", val code: Long = -1L) : Serializable {

        /** 未取得名称或版本号的报告归入同一个未知版本 */
        val isUnknown get() = name.isEmpty() || name.equals("unknown", ignoreCase = true) || code < 0

        /** 已知版本的展示文字，未知版本由界面提供本地化名称 */
        val label get() = if (isUnknown) "" else "$name ($code)"
    }

    /**
     * 可筛选的异常类型
     */
    enum class Type { JVM, NATIVE }

    /**
     * 可筛选的崩溃时进程前后台状态
     */
    enum class State { FOREGROUND, BACKGROUND }

    /** 是否指定了额外的历史筛选条件 */
    val isFiltering get() = app != null || versions.isNotEmpty() || keyword.isNotEmpty() || types.isNotEmpty() || states.isNotEmpty()
}