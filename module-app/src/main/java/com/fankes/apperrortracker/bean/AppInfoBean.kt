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
 * This file is created by fankes on 2022/6/8.
 */
package com.fankes.apperrortracker.bean

import java.io.Serializable

/**
 * 应用信息 bean
 * @param name APP 名称
 * @param packageName APP 包名
 * @param userId 所属用户 ID
 * @param isInstalled 当前是否已安装
 * @param isSystemApp 是否系统应用
 * @param firstInstallTime 首次安装时间，单位为 Unix 毫秒，未提供时为 0
 * @param lastUpdateTime 最后更新时间，单位为 Unix 毫秒，未提供时为 0
 */
data class AppInfoBean(
    var name: String,
    var packageName: String,
    var userId: Int = 0,
    var isInstalled: Boolean = false,
    var isSystemApp: Boolean = false,
    var firstInstallTime: Long = 0,
    var lastUpdateTime: Long = 0
) : Serializable