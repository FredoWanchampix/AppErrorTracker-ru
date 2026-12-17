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
import java.util.concurrent.TimeUnit

/**
 * 历史时间条件，查询时包含起点、不包含终点
 * @param period 时间范围选项
 * @param start 已解析的起点，null 表示不限
 * @param end 已解析的终点，null 表示不限
 */
data class ReportTimeRangeBean(
    val period: Period = Period.ALL,
    val start: Long? = null,
    val end: Long? = null
) : Serializable {

    /**
     * 历史时间范围选项
     */
    enum class Period { ALL, LAST_DAY, LAST_WEEK, CUSTOM }

    /** 刷新最近时间范围的起点，分页与选择沿用解析后的条件 */
    fun resolve(now: Long = System.currentTimeMillis()) = when (period) {
        Period.ALL -> ReportTimeRangeBean()
        Period.LAST_DAY -> copy(start = now - TimeUnit.DAYS.toMillis(1), end = null)
        Period.LAST_WEEK -> copy(start = now - TimeUnit.DAYS.toMillis(7), end = null)
        Period.CUSTOM -> this
    }
}