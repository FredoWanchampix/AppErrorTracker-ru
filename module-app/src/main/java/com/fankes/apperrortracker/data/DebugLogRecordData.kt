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
package com.fankes.apperrortracker.data

import com.fankes.apperrortracker.bean.DebugLogBean
import com.fankes.apperrortracker.utils.factory.toEntityOrNull
import com.fankes.apperrortracker.utils.factory.toJson
import com.highcapable.yukihookapi.hook.log.YLog
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * [DebugLogBean] 存储控制类
 *
 * 日志每天一份文件，保存在系统框架的 /data/system 目录中
 */
object DebugLogRecordData {

    /**
     * 日志文件目录路径
     *
     * system_server 无法使用 android 包的缓存目录 (No data directory for package android)，这里改用 /data/system
     */
    private const val FOLDER_PATH = "/data/system/app_error_tracker/debug_logs/"

    /** 日志写入文件的间隔时间 */
    private const val FLUSH_INTERVAL_MS = 3000L

    /** 读写锁 */
    private val lock = Any()

    /** 日志文件目录 */
    private var folder: File? = null

    /** 定时写入日志的线程 */
    private var flushThread: Thread? = null

    /** 初始化存储控制类 */
    fun init() {
        if (folder != null) return
        folder = File(FOLDER_PATH)
        flushThread = thread(isDaemon = true, name = "DebugLogRecordData") {
            while (!Thread.currentThread().isInterrupted) {
                // 被中断时直接退出循环，不能把异常抛出到系统框架
                try {
                    Thread.sleep(FLUSH_INTERVAL_MS)
                } catch (_: InterruptedException) {
                    break
                }
                flush()
            }
        }
    }

    /**
     * 停止定时写入线程并写入剩余的日志
     *
     * 模块热重载时需要调用，否则线程会一直持有旧的模块实例
     */
    fun release() {
        flushThread?.interrupt()
        flushThread = null
        flush()
    }

    /** 将内存中的日志写入到当天的文件 */
    private fun flush() = synchronized(lock) {
        val folder = folder ?: return@synchronized
        val pending = synchronized(YLog.inMemoryData) { YLog.inMemoryData.toList().also { YLog.inMemoryData.clear() } }
        if (pending.isEmpty() || AppErrorRecordData.isRecordingPaused) return@synchronized
        runCatching {
            folder.mkdirs()
            val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
            pending.groupBy { dateFormat.format(Date(it.timestamp)) }.forEach { [date, list] ->
                File(folder, "$date.log").appendText(list.joinToString("") { DebugLogBean.clone(it).toJson() + "\n" })
            }
        }.onFailure { YLog.error("Can't write debug logs to \"${folder.absolutePath}\"", it) }
    }

    /**
     * 读取最新的日志
     *
     * 从最新的日志文件开始向前读取，凑够条数就停止
     * @param limit 最大条数
     * @return [ArrayList]<[DebugLogBean]> 按时间从旧到新排序，读取失败时为 null
     */
    fun readLatest(limit: Int): ArrayList<DebugLogBean>? {
        flush()
        return synchronized(lock) {
            runCatching {
                val folder = folder ?: return@runCatching null.also { YLog.warn("Debug log storage is not initialized") }
                val result = arrayListOf<DebugLogBean>()
                if (!folder.exists()) return@runCatching result
                val files = folder.listFiles { it.extension == "log" }
                    ?: return@runCatching null.also { YLog.warn("Cannot list debug logs in $folder") }
                files.sortedByDescending { it.name }.forEach { file ->
                    if (result.size >= limit) return@forEach
                    result.addAll(0, readLatest(file, limit - result.size))
                }
                result
            }.onFailure { YLog.error("Can't read debug logs", it) }.getOrNull()
        }
    }

    private fun readLatest(file: File, limit: Int): List<DebugLogBean> {
        val logs = ArrayList<DebugLogBean>()
        val line = ByteArrayOutputStream()
        fun readLine() {
            val bytes = line.toByteArray()
            line.reset()
            bytes.reverse()
            bytes.decodeToString().toEntityOrNull<DebugLogBean>()?.let(logs::add)
        }
        RandomAccessFile(file, "r").use { input ->
            val buffer = ByteArray(8192)
            var position = input.length()
            while (position > 0 && logs.size < limit) {
                val size = minOf(position, buffer.size.toLong()).toInt()
                position -= size
                input.seek(position)
                input.readFully(buffer, 0, size)
                for (index in size - 1 downTo 0) {
                    if (buffer[index] == '\n'.code.toByte()) {
                        if (line.size() > 0) readLine()
                        if (logs.size == limit) break
                    } else line.write(buffer[index].toInt())
                }
            }
            if (logs.size < limit && line.size() > 0) readLine()
        }
        return logs.asReversed()
    }

    /**
     * 清除全部日志和文件
     * @return 是否清除成功
     */
    fun clearAll() = synchronized(lock) {
        runCatching {
            YLog.clear()
            val folder = folder ?: return@runCatching false.also { YLog.warn("Debug log storage is not initialized") }
            folder.deleteRecursively().also { if (!it) YLog.warn("Cannot delete debug logs in $folder") }
        }.onFailure { YLog.error("Can't clear debug logs", it) }.getOrDefault(false)
    }
}