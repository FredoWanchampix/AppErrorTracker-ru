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
 * This file is created by fankes on 2026/11/18.
 */
package com.fankes.apperrortracker.utils.tool

import com.fankes.apperrortracker.bean.MutedAppBean

/**
 * 记录同一用户下各应用的高频异常和限时忽略，由宿主持锁调用
 */
class CrashFloodTracker {

    private companion object {
        const val CRASH_LIMIT = 5
        const val WINDOW_MS = 10_000L
        const val MUTE_DURATION_MS = 180_000L
    }

    private val crashes = mutableMapOf<Pair<String, Int>, ArrayDeque<Long>>()
    private val muted = mutableMapOf<Pair<String, Int>, MutedAppBean>()

    /** 记录一次异常，仅在刚达到阈值时返回新建的限时忽略 */
    fun recordCrash(packageName: String, userId: Int, now: Long): MutedAppBean? {
        val key = packageName to userId
        if (isMuted(packageName, userId, now)) return null
        val timestamps = crashes.getOrPut(key) { ArrayDeque() }
        while (timestamps.firstOrNull()?.let { now - it > WINDOW_MS } == true) timestamps.removeFirst()
        timestamps.addLast(now)
        if (timestamps.size < CRASH_LIMIT) return null
        crashes.remove(key)
        return MutedAppBean(MutedAppBean.MuteType.TIMED, packageName, userId, now + MUTE_DURATION_MS).also { muted[key] = it }
    }

    /** 判断指定应用当前是否处于限时忽略 */
    fun isMuted(packageName: String, userId: Int, now: Long) = muted[packageName to userId]?.expiresAt?.let { now < it } == true

    /** 判断列表或通知对应的同一轮忽略是否仍有效 */
    fun isActive(app: MutedAppBean, now: Long) = now < app.expiresAt && muted[app.packageName to app.userId] == app

    /** 返回当前未到期的限时忽略 */
    fun activeMutes(now: Long) = muted.values.filter { now < it.expiresAt }

    /** 清理过期的记录窗口和限时忽略，返回需要撤销通知的条目 */
    fun removeExpired(now: Long): List<MutedAppBean> {
        crashes.values.removeAll { now - it.last() > WINDOW_MS }
        val expired = muted.values.filter { now >= it.expiresAt }
        expired.forEach { unmute(it) }
        return expired
    }

    /** 返回下一次需要清理异常窗口或忽略项的时间 */
    fun nextCleanupAt() = listOfNotNull(
        crashes.values.minOfOrNull { it.last() + WINDOW_MS + 1 },
        muted.values.minOfOrNull { it.expiresAt }
    ).minOrNull()

    /** 取消这一轮限时忽略，忽略旧列表对下一轮的操作 */
    fun unmute(app: MutedAppBean) = muted.remove(app.packageName to app.userId, app)

    /** 手动忽略接管时清除该应用的计数及限时忽略 */
    fun resetApp(packageName: String, userId: Int): MutedAppBean? {
        val key = packageName to userId
        crashes.remove(key)
        return muted.remove(key)
    }

    /** 清除限时忽略和已有累计次数，返回需要撤销通知的条目 */
    fun clear() = muted.values.toList().also {
        muted.clear()
        crashes.clear()
    }
}