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
 * This file is created by fankes on 2026/10/29.
 */
package com.fankes.apperrortracker.utils.factory

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * 创建 [Json] 实例
 *
 * 保留默认值以保证写出的数据结构完整，读取时忽略未知字段
 * @return [Json]
 */
val JSON by lazy { Json { isLenient = true; ignoreUnknownKeys = true; encodeDefaults = true } }

/**
 * 实体类转 Json 字符串
 * @return [String]
 * @throws [SerializationException] 如果不是有效的 Json 数据
 */
inline fun <reified T> T.toJson() = JSON.encodeToString(this)

/**
 * 实体类转 Json 字符串
 * @return [String] or null
 */
inline fun <reified T> T.toJsonOrNull() = runCatching { toJson() }.getOrNull()

/**
 * Json 字符串转实体类
 * @return [T] or null
 * @throws [SerializationException] 如果 Json 格式不正确
 */
inline fun <reified T> String.toEntity() = takeIf { it.isNotBlank() }?.let { JSON.decodeFromString<T>(it) }

/**
 * Json 字符串转实体类
 * @return [T] or null
 */
inline fun <reified T> String.toEntityOrNull() = runCatching { toEntity<T>() }.getOrNull()