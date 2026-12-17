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
 * This file is created by fankes on 2026/11/23.
 */
package com.fankes.apperrortracker.data.enum

import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.data.ConfigData
import com.highcapable.yukihookapi.hook.xposed.preference.data.PreferenceData

/**
 * 分享和导出报告时可选择包含的信息
 * @param titleRes 信息名称资源 ID
 * @param preference 默认包含状态的配置
 */
enum class ReportShareField(val titleRes: Int, val preference: PreferenceData<Boolean>) {
    /** 设备品牌 */
    DEVICE_BRAND(R.string.stack_trace_share_device_brand, ConfigData.REPORT_INCLUDE_DEVICE_BRAND),

    /** 设备型号 */
    DEVICE_MODEL(R.string.stack_trace_share_device_model, ConfigData.REPORT_INCLUDE_DEVICE_MODEL),

    /** 系统构建 ID */
    SYSTEM_BUILD_ID(R.string.stack_trace_share_system_build_id, ConfigData.REPORT_INCLUDE_SYSTEM_BUILD_ID),

    /** 应用包名，同时控制进程名、异常 Activity 和堆栈中匹配到的包名 */
    PACKAGE_NAME(R.string.stack_trace_share_package_name, ConfigData.REPORT_INCLUDE_PACKAGE_NAME)
}