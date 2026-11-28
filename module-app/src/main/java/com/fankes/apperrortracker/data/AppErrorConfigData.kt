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
 * This file is created by fankes on 2023/1/20.
 */
package com.fankes.apperrortracker.data

import com.fankes.apperrortracker.data.enum.AppErrorConfigType
import com.highcapable.yukihookapi.hook.xposed.preference.data.PreferenceData

/**
 * 应用配置模版存储控制类
 */
object AppErrorConfigData {

    /** 显示错误对话框键值名称 */
    private const val SHOW_ERRORS_DIALOG_APPS = "_show_errors_dialog_apps"

    /** 推送错误通知键值名称 */
    private const val SHOW_ERRORS_NOTIFY_APPS = "_show_errors_notify_apps"

    /** 显示错误 Toast 键值名称 */
    private const val SHOW_ERRORS_TOAST_APPS = "_show_errors_toast_apps"

    /** 什么也不显示键值名称 */
    private const val SHOW_ERRORS_NOTHING_APPS = "_show_errors_nothing_apps"

    /** 全局错误显示类型 */
    private val GLOBAL_SHOW_ERRORS_TYPE = PreferenceData("_global_show_errors_type", AppErrorConfigType.DIALOG.ordinal)

    /** 显示错误对话框的 APP 标识集合 */
    private var showDialogApps = HashSet<String>()

    /** 推送错误通知的 APP 标识集合 */
    private var showNotifyApps = HashSet<String>()

    /** 显示错误 Toast 的 APP 标识集合 */
    private var showToastApps = HashSet<String>()

    /** 什么也不显示的 APP 标识集合 */
    private var showNothingApps = HashSet<String>()

    /** 单独配置过显示类型的 APP 数量，不包含跟随全局配置的 APP */
    val customizedAppsCount get() = showDialogApps.size + showNotifyApps.size + showToastApps.size + showNothingApps.size

    /** 刷新存储控制类 */
    fun refresh() {
        showDialogApps = ConfigData.getStringSet(SHOW_ERRORS_DIALOG_APPS).toHashSet()
        showNotifyApps = ConfigData.getStringSet(SHOW_ERRORS_NOTIFY_APPS).toHashSet()
        showToastApps = ConfigData.getStringSet(SHOW_ERRORS_TOAST_APPS).toHashSet()
        showNothingApps = ConfigData.getStringSet(SHOW_ERRORS_NOTHING_APPS).toHashSet()
    }

    /**
     * 获取当前 APP 显示错误的类型是否为 [type]
     * @param type 当前类型
     * @param packageName 当前 APP 包名 - 不填为全局配置
     * @param userId 所属用户 ID
     * @return [Boolean]
     */
    fun isAppShowingType(type: AppErrorConfigType, packageName: String = "", userId: Int = 0): Boolean {
        if (packageName.isBlank()) return ConfigData.getInt(GLOBAL_SHOW_ERRORS_TYPE) == type.ordinal
        val key = appKey(packageName, userId)
        return when (type) {
            AppErrorConfigType.GLOBAL ->
                showDialogApps.contains(key).not() &&
                    showNotifyApps.contains(key).not() &&
                    showToastApps.contains(key).not() &&
                    showNothingApps.contains(key).not()
            AppErrorConfigType.DIALOG -> showDialogApps.contains(key)
            AppErrorConfigType.NOTIFY -> showNotifyApps.contains(key)
            AppErrorConfigType.TOAST -> showToastApps.contains(key)
            AppErrorConfigType.NOTHING -> showNothingApps.contains(key)
        }
    }

    /**
     * 写入当前 APP 显示错误的类型
     * @param type 当前类型
     * @param packageName 当前 APP 包名 - 不填为全局配置
     * @param userId 所属用户 ID
     * @throws IllegalStateException 如果 [packageName] 为空 [type] 为 [AppErrorConfigType.GLOBAL]
     */
    fun putAppShowingType(type: AppErrorConfigType, packageName: String = "", userId: Int = 0) {
        if (packageName.isBlank() && type == AppErrorConfigType.GLOBAL)
            error("You can't still specify the \"follow global config\" type when saving the global config")
        if (packageName.isNotBlank()) putAppsShowingType(type, listOf(packageName to userId))
        else ConfigData.putInt(GLOBAL_SHOW_ERRORS_TYPE, type.ordinal)
    }

    /**
     * 批量写入 APP 显示错误的类型 - 只会保存一次
     * @param type 当前类型
     * @param apps APP 包名与用户 ID 的集合
     */
    fun putAppsShowingType(type: AppErrorConfigType, apps: Collection<Pair<String, Int>>) {
        apps.forEach { (packageName, userId) ->
            val key = appKey(packageName, userId)
            showDialogApps.remove(key)
            showNotifyApps.remove(key)
            showToastApps.remove(key)
            showNothingApps.remove(key)
            when (type) {
                AppErrorConfigType.GLOBAL -> {}
                AppErrorConfigType.DIALOG -> showDialogApps.add(key)
                AppErrorConfigType.NOTIFY -> showNotifyApps.add(key)
                AppErrorConfigType.TOAST -> showToastApps.add(key)
                AppErrorConfigType.NOTHING -> showNothingApps.add(key)
            }
        }
        ConfigData.putStringSet(SHOW_ERRORS_DIALOG_APPS, showDialogApps)
        ConfigData.putStringSet(SHOW_ERRORS_NOTIFY_APPS, showNotifyApps)
        ConfigData.putStringSet(SHOW_ERRORS_TOAST_APPS, showToastApps)
        ConfigData.putStringSet(SHOW_ERRORS_NOTHING_APPS, showNothingApps)
    }

    // 用户 0 保留原包名键，其他用户独立存储，不继承主用户的单独配置
    private fun appKey(packageName: String, userId: Int) = if (userId == 0) packageName else "$userId:$packageName"
}