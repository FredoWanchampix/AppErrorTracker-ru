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
 * This file is created by fankes on 2023/9/19.
 */
@file:Suppress("MemberVisibilityCanBePrivate")

package com.fankes.apperrortracker.const

import com.fankes.apperrortracker.generated.ModuleAppProperties
import com.fankes.apperrortracker.wrapper.BuildConfigWrapper

/**
 * 包名常量定义类
 */
object PackageName {

    /** 系统 */
    const val SYSTEM = "system"
}

/**
 * MIME 类型常量定义类
 */
object MimeType {

    /**
     * 日志文件
     *
     * 使用 text/plain 或 application/octet-stream 时，部分定制 ROM 的系统文件选择器会给文件名追加 .txt 或 .bin 扩展名，
     * 这里使用系统无法识别的类型，让文件名保持不变
     */
    const val LOG = "application/x-apperrortracker-log"

    /** Markdown 报告文件，使用自定义类型保持文件扩展名不变 */
    const val MD = "application/x-apperrortracker-md"
}

/**
 * 模块版本常量定义类
 */
object ModuleVersion {

    /** 当前 GitHub 提交的 ID (CI 自动构建) */
    const val GITHUB_COMMIT_ID = ModuleAppProperties.GITHUB_CI_COMMIT_ID

    /** 当前版本名称后缀 */
    val suffix = GITHUB_COMMIT_ID.let { if (it.isNotBlank()) "-$it" else "" }

    /** 版本名称 */
    val NAME = BuildConfigWrapper.VERSION_NAME.removeSuffix(suffix)

    /** 版本号 */
    const val CODE = BuildConfigWrapper.VERSION_CODE

    /** 是否为 CI 自动构建版本 */
    val isCiMode = GITHUB_COMMIT_ID.isNotBlank()

    override fun toString() = "$NAME$suffix ($CODE)"
}