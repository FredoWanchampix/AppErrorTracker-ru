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
package com.fankes.apperrortracker.data.report

import androidx.room.TypeConverter
import com.fankes.apperrortracker.data.enum.AppErrorType

/**
 * 报告类型与索引存储名称之间的转换
 */
class ReportTypeConverter {

    /** 将报告类型保存为枚举名称 */
    @TypeConverter
    fun toName(type: AppErrorType) = type.name

    /** 从枚举名称还原报告类型 */
    @TypeConverter
    fun fromName(name: String) = AppErrorType.valueOf(name)
}