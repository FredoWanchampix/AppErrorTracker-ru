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
 * This file is created by fankes on 2022/10/1.
 */
@file:Suppress("MemberVisibilityCanBePrivate")

package com.fankes.apperrortracker.data

import android.content.Context
import com.highcapable.betterandroid.system.extension.utils.AndroidVersion
import com.highcapable.yukihookapi.hook.factory.preferences
import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.hook.param.PackageParam
import com.highcapable.yukihookapi.hook.xposed.preference.data.PreferenceData

/**
 * 全局配置存储控制类
 */
object ConfigData {

    /** 显示开发者提示 */
    val SHOW_DEVELOPER_NOTICE = PreferenceData("_show_developer_notice", true)

    /** 全局设置不提醒时显示确认提示 */
    val SHOW_GLOBAL_NO_ALERT_CONFIRM = PreferenceData("_show_global_no_alert_confirm", true)

    /** 启动时展示项目推广 */
    val SHOW_PROJECT_PROMOTION = PreferenceData("_show_project_promotion", true)

    /** 启用 Material 3 风格的错误对话框 */
    val ENABLE_MATERIAL3_STYLE_APP_ERRORS_DIALOG = PreferenceData("_enable_material3_style_dialog", AndroidVersion.isAtLeast(AndroidVersion.S))

    /** 仅对前台应用显示错误对话框 */
    val ENABLE_ONLY_SHOW_ERRORS_IN_FRONT = PreferenceData("_enable_only_show_errors_in_front", false)

    /** 仅对应用主进程显示错误对话框 */
    val ENABLE_ONLY_SHOW_ERRORS_IN_MAIN = PreferenceData("_enable_only_show_errors_in_main", false)

    /** 自动忽略高频异常的应用 */
    val ENABLE_AUTO_MUTE_CRASH_FLOODS = PreferenceData("_enable_auto_mute_crash_floods", false)

    /** 允许 ANR 进程持续挂起 */
    val ALLOW_ANR_PROCESS_HANG = PreferenceData("_allow_anr_process_hang", false)

    /** 记录应用未上报的异常 */
    val ENABLE_RECORD_UNREPORTED_ERRORS = PreferenceData("_enable_record_unreported_errors", false)

    /** 自动打印异常堆栈到控制台 */
    val ENABLE_AUTO_PRINT_ERROR_STACK_TO_LOGCAT = PreferenceData("_enable_auto_print_error_stack_to_logcat", false)

    /** 错误对话框始终显示“重新打开”选项 */
    val ENABLE_ALWAYS_SHOWS_REOPEN_APP_OPTIONS = PreferenceData("_enable_always_shows_reopen_app_options", false)

    /** 启用对话框防误触 */
    val ENABLE_PREVENT_MISOPERATION_FOR_DIALOG = PreferenceData("_enable_prevent_misoperation_for_dialog", false)

    /** 使用 Markdown 处理导出和分享的错误报告 */
    val USE_MARKDOWN_REPORT = PreferenceData("_use_markdown_report", false)

    /** 异常堆栈始终使用深色背景 */
    val ALWAYS_USE_DARK_STACK_TRACE = PreferenceData("_always_use_dark_stack_trace", false)

    /** 异常堆栈内容自动换行 */
    val ENABLE_AUTO_WRAP_ERROR_STACK_TRACE = PreferenceData("_enable_auto_wrap_error_stack_trace", false)

    /** 分享和导出报告时默认包含设备品牌 */
    val REPORT_INCLUDE_DEVICE_BRAND = PreferenceData("_report_include_device_brand", true)

    /** 分享和导出报告时默认包含设备型号 */
    val REPORT_INCLUDE_DEVICE_MODEL = PreferenceData("_report_include_device_model", true)

    /** 分享和导出报告时默认包含系统构建 ID */
    val REPORT_INCLUDE_SYSTEM_BUILD_ID = PreferenceData("_report_include_system_build_id", true)

    /** 分享和导出报告时默认包含应用包名 */
    val REPORT_INCLUDE_PACKAGE_NAME = PreferenceData("_report_include_package_name", true)

    /** 异常历史的排序依据 */
    val HISTORY_SORT = PreferenceData("_history_sort", 0)

    /** 异常历史是否倒序排列 */
    val HISTORY_SORT_DESCENDING = PreferenceData("_history_sort_descending", true)

    /** 配置模板的排序依据 */
    val CONFIG_SORT = PreferenceData("_config_sort", 0)

    /** 配置模板是否倒序排列 */
    val CONFIG_SORT_DESCENDING = PreferenceData("_config_sort_descending", false)

    /** 当前实例 - [Context] or [PackageParam] */
    private var instance: Any? = null

    /**
     * 初始化存储控制类
     * @param instance 实例 - 只能是 [Context] or [PackageParam]
     * @throws IllegalStateException 如果类型错误
     */
    fun init(instance: Any) {
        when (instance) {
            is Context, is PackageParam -> this.instance = instance
            else -> error("Unknown type for init ConfigData")
        }
        AppErrorConfigData.refresh()
    }

    /**
     * 读取 [Set]<[String]> 数据
     * @param key 键值名称
     * @return [Set]<[String]>
     */
    internal fun getStringSet(key: String) = when (instance) {
        is Context -> (instance as Context).preferences().getStringSet(key, setOf())
        is PackageParam -> (instance as PackageParam).preferences.getStringSet(key, setOf())
        else -> error("Unknown type for get preferences data")
    }

    /**
     * 存入 [Set]<[String]> 数据
     * @param key 键值名称
     * @param value 键值内容
     */
    internal fun putStringSet(key: String, value: Set<String>) {
        when (instance) {
            // 异步提交时会在后台线程序列化集合，传入副本避免调用方继续修改原集合导致 ConcurrentModificationException
            // 这里不能用 toSet()，空集合会得到 Kotlin 的 EmptySet，框架服务反序列化时找不到该类，整次写入会被丢弃
            is Context -> (instance as Context).preferences().edit { putStringSet(key, value.toHashSet()) }
            is PackageParam -> YLog.warn("Not support for this method")
            else -> error("Unknown type for put preferences data")
        }
    }

    /**
     * 读取 [Int] 数据
     * @param data 键值数据模板
     * @return [Int]
     */
    internal fun getInt(data: PreferenceData<Int>) = when (instance) {
        is Context -> (instance as Context).preferences().get(data)
        is PackageParam -> (instance as PackageParam).preferences.get(data)
        else -> error("Unknown type for get preferences data")
    }

    /**
     * 存入 [Int] 数据
     * @param data 键值数据模板
     * @param value 键值内容
     */
    internal fun putInt(data: PreferenceData<Int>, value: Int) {
        when (instance) {
            is Context -> (instance as Context).preferences().edit { put(data, value) }
            is PackageParam -> YLog.warn("Not support for this method")
            else -> error("Unknown type for put preferences data")
        }
    }

    /**
     * 读取 [Boolean] 数据
     * @param data 键值数据模板
     * @return [Boolean]
     */
    internal fun getBoolean(data: PreferenceData<Boolean>) = when (instance) {
        is Context -> (instance as Context).preferences().get(data)
        is PackageParam -> (instance as PackageParam).preferences.get(data)
        else -> error("Unknown type for get preferences data")
    }

    /**
     * 存入 [Boolean] 数据
     * @param data 键值数据模板
     * @param value 键值内容
     */
    internal fun putBoolean(data: PreferenceData<Boolean>, value: Boolean) {
        when (instance) {
            is Context -> (instance as Context).preferences().edit { put(data, value) }
            is PackageParam -> YLog.warn("Not support for this method")
            else -> error("Unknown type for put preferences data")
        }
    }

    /** 异常历史的排序依据 */
    var historySort
        get() = getInt(HISTORY_SORT)
        set(value) {
            putInt(HISTORY_SORT, value)
        }

    /** 异常历史是否倒序排列 */
    var isHistorySortDescending
        get() = getBoolean(HISTORY_SORT_DESCENDING)
        set(value) {
            putBoolean(HISTORY_SORT_DESCENDING, value)
        }

    /** 配置模板的排序依据 */
    var configSort
        get() = getInt(CONFIG_SORT)
        set(value) {
            putInt(CONFIG_SORT, value)
        }

    /** 配置模板是否倒序排列 */
    var isConfigSortDescending
        get() = getBoolean(CONFIG_SORT_DESCENDING)
        set(value) {
            putBoolean(CONFIG_SORT_DESCENDING, value)
        }

    /**
     * 是否显示开发者提示
     * @return [Boolean]
     */
    var isShowDeveloperNotice
        get() = getBoolean(SHOW_DEVELOPER_NOTICE)
        set(value) {
            putBoolean(SHOW_DEVELOPER_NOTICE, value)
        }

    /** 是否在全局设置不提醒时显示确认提示 */
    var isShowGlobalNoAlertConfirm
        get() = getBoolean(SHOW_GLOBAL_NO_ALERT_CONFIRM)
        set(value) {
            putBoolean(SHOW_GLOBAL_NO_ALERT_CONFIRM, value)
        }

    /**
     * 是否在启动时展示项目推广
     * @return [Boolean]
     */
    var isShowProjectPromotion
        get() = getBoolean(SHOW_PROJECT_PROMOTION)
        set(value) {
            putBoolean(SHOW_PROJECT_PROMOTION, value)
        }

    /**
     * 是否仅对前台应用显示错误对话框
     * @return [Boolean]
     */
    var isEnableOnlyShowErrorsInFront
        get() = getBoolean(ENABLE_ONLY_SHOW_ERRORS_IN_FRONT)
        set(value) {
            putBoolean(ENABLE_ONLY_SHOW_ERRORS_IN_FRONT, value)
        }

    /**
     * 是否仅对应用主进程显示错误对话框
     * @return [Boolean]
     */
    var isEnableOnlyShowErrorsInMain
        get() = getBoolean(ENABLE_ONLY_SHOW_ERRORS_IN_MAIN)
        set(value) {
            putBoolean(ENABLE_ONLY_SHOW_ERRORS_IN_MAIN, value)
        }

    /**
     * 是否自动忽略高频异常的应用
     * @return [Boolean]
     */
    var isAutoMuteCrashFloodsEnabled
        get() = getBoolean(ENABLE_AUTO_MUTE_CRASH_FLOODS)
        set(value) {
            putBoolean(ENABLE_AUTO_MUTE_CRASH_FLOODS, value)
        }

    /**
     * 是否允许主动忽略提醒的 ANR 进程持续挂起
     * @return [Boolean]
     */
    var isAnrProcessHangAllowed
        get() = getBoolean(ALLOW_ANR_PROCESS_HANG)
        set(value) {
            putBoolean(ALLOW_ANR_PROCESS_HANG, value)
        }

    /**
     * 是否记录应用未上报的异常
     * @return [Boolean]
     */
    var isEnableRecordUnreportedErrors
        get() = getBoolean(ENABLE_RECORD_UNREPORTED_ERRORS)
        set(value) {
            putBoolean(ENABLE_RECORD_UNREPORTED_ERRORS, value)
        }

    /**
     * 是否自动打印异常堆栈到控制台
     * @return [Boolean]
     */
    var isAutoPrintErrorStackToLogcatEnabled
        get() = getBoolean(ENABLE_AUTO_PRINT_ERROR_STACK_TO_LOGCAT)
        set(value) {
            putBoolean(ENABLE_AUTO_PRINT_ERROR_STACK_TO_LOGCAT, value)
        }

    /**
     * 错误对话框是否始终显示“重新打开”选项
     * @return [Boolean]
     */
    var isEnableAlwaysShowsReopenAppOptions
        get() = getBoolean(ENABLE_ALWAYS_SHOWS_REOPEN_APP_OPTIONS)
        set(value) {
            putBoolean(ENABLE_ALWAYS_SHOWS_REOPEN_APP_OPTIONS, value)
        }

    /**
     * 是否启用对话框防误触
     * @return [Boolean]
     */
    var isEnablePreventMisoperation
        get() = getBoolean(ENABLE_PREVENT_MISOPERATION_FOR_DIALOG)
        set(value) {
            putBoolean(ENABLE_PREVENT_MISOPERATION_FOR_DIALOG, value)
        }

    /**
     * 是否启用 Material 3 风格的错误对话框
     * @return [Boolean]
     */
    var isEnableMaterial3StyleAppErrorsDialog
        get() = getBoolean(ENABLE_MATERIAL3_STYLE_APP_ERRORS_DIALOG)
        set(value) {
            putBoolean(ENABLE_MATERIAL3_STYLE_APP_ERRORS_DIALOG, value)
        }
}