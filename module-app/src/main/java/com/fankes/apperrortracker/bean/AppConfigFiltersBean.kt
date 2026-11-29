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
 * This file is created by fankes on 2026/11/28.
 */
package com.fankes.apperrortracker.bean

import com.fankes.apperrortracker.bean.enum.AppFiltersType
import com.fankes.apperrortracker.data.enum.AppErrorConfigType

/**
 * 应用配置模板的过滤条件，不参与应用列表的跨进程查询
 * @param name 名称或包名子串，仅未明确选择应用时使用
 * @param type 应用类别
 * @param app 明确选择的应用，按包名和用户匹配
 * @param configTypes 独立配置类型集合，空集表示不限，任一类型匹配即可，GLOBAL 表示未设置独立配置
 */
data class AppConfigFiltersBean(
    val name: String = "",
    val type: AppFiltersType = AppFiltersType.ALL,
    val app: AppInfoBean? = null,
    val configTypes: Set<AppErrorConfigType> = emptySet()
) {

    /** 是否存在有效过滤条件 */
    val isActive get() = name.isNotBlank() || type != AppFiltersType.ALL || app != null || configTypes.isNotEmpty()

    /** 判断应用及其独立配置类型是否同时符合查询条件 */
    fun matches(candidate: AppInfoBean, candidateConfigType: AppErrorConfigType): Boolean {
        val isAppMatched = app?.let { it.packageName == candidate.packageName && it.userId == candidate.userId }
            ?: (name.isBlank() || candidate.name.contains(name, ignoreCase = true) || candidate.packageName.contains(name, ignoreCase = true))
        val isCategoryMatched = when (type) {
            AppFiltersType.USER -> !candidate.isSystemApp
            AppFiltersType.SYSTEM -> candidate.isSystemApp
            AppFiltersType.ALL -> true
        }
        return isAppMatched && isCategoryMatched && (configTypes.isEmpty() || candidateConfigType in configTypes)
    }
}