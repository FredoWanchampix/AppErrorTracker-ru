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
package com.fankes.apperrortracker.data.enum

import androidx.annotation.Keep
import kotlinx.serialization.Serializable

/**
 * 异常报告类型，名称用于 JSON 和数据库存储
 * @param explicitName 类型展示名称
 */
@Keep
@Serializable
enum class AppErrorType(val explicitName: String) {
    /** JVM 异常 */
    JVM("JVM"),

    /** 原生层异常 */
    NATIVE("Native"),

    /** 应用无响应 */
    ANR("ANR")
}