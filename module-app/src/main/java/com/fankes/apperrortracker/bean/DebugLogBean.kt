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
 * This file is created by fankes on 2026/10/27.
 */
package com.fankes.apperrortracker.bean

import com.google.gson.annotations.SerializedName
import com.highcapable.yukihookapi.hook.log.data.YLogData
import java.io.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 调试日志 bean
 * @param timestamp 时间戳
 * @param tag 标签
 * @param priority 优先级
 * @param packageName 包名
 * @param userId 用户 ID
 * @param msg 消息内容
 * @param stackTrace 异常堆栈 - 没有时为空
 */
data class DebugLogBean(
    @SerializedName("timestamp")
    var timestamp: Long,
    @SerializedName("tag")
    var tag: String,
    @SerializedName("priority")
    var priority: String,
    @SerializedName("packageName")
    var packageName: String,
    @SerializedName("userId")
    var userId: Int,
    @SerializedName("msg")
    var msg: String,
    @SerializedName("stackTrace")
    var stackTrace: String
) : Serializable {

    companion object {

        /**
         * 从 [YLogData] 创建
         * @param data [YLogData] 实例
         * @return [DebugLogBean]
         */
        fun clone(data: YLogData) = DebugLogBean(
            timestamp = data.timestamp,
            tag = data.tag,
            priority = data.priority,
            packageName = data.packageName,
            userId = data.userId,
            msg = data.msg,
            stackTrace = data.throwable?.stackTraceToString()?.trim() ?: ""
        )
    }

    /**
     * 获取导出用的完整日志内容
     * @return [String]
     */
    fun contents(): String {
        val head = "${SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS", Locale.ROOT).format(Date(timestamp))} ------ "
        return "$head$this\n" + if (stackTrace.isNotBlank()) "$head$stackTrace\n" else ""
    }

    override fun toString() = "[$tag][$priority]" +
        (if (packageName.isNotBlank()) "[$packageName]" else "") +
        (if (userId != 0) "[$userId]" else "") + " $msg"
}