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
 * This file is created by fankes on 2022/6/4.
 */
package com.fankes.apperrortracker.bean

import com.fankes.apperrortracker.bean.enum.AppFiltersType
import java.io.Serializable

/**
 * 应用过滤条件 bean
 * @param name 名称或包名
 * @param type 过滤条件类型
 * @param userId 查询的用户 ID
 * @param allUsers 是否查询所有用户
 */
data class AppFiltersBean(
    var name: String = "",
    var type: AppFiltersType = AppFiltersType.USER,
    var userId: Int = 0,
    var allUsers: Boolean = false
) : Serializable