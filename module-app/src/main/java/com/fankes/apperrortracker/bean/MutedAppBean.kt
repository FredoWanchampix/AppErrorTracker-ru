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
 * This file is created by fankes on 2022/6/3.
 */
package com.fankes.apperrortracker.bean

import java.io.Serializable

/**
 * 已忽略异常的应用 bean
 * @param type 类型
 * @param packageName 包名
 * @param userId 发生异常的 Android 用户 ID
 * @param expiresAt 限时忽略的到期时间，使用 elapsedRealtime
 */
data class MutedAppBean(
    val type: MuteType,
    val packageName: String,
    val userId: Int = 0,
    val expiresAt: Long = 0L
) : Serializable {

    /**
     * 已忽略的异常类型
     */
    enum class MuteType { UNTIL_UNLOCKS, UNTIL_REBOOTS, TIMED }
}