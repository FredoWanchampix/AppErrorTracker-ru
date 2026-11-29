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

import android.app.ActivityManager
import android.app.ApplicationErrorReport
import android.content.Context
import android.os.Process
import com.fankes.apperrortracker.bean.AppErrorReportBean
import com.fankes.apperrortracker.data.ConfigData
import com.fankes.apperrortracker.hook.entity.FrameworkHooker
import com.fankes.apperrortracker.utils.factory.forUser
import com.fankes.apperrortracker.wrapper.BuildConfigWrapper
import com.highcapable.betterandroid.system.extension.component.getPackageInfoOrNull
import com.highcapable.betterandroid.system.extension.utils.AndroidVersion
import com.highcapable.yukihookapi.hook.log.YLog
import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * 从系统崩溃日志补记线程逃逸异常
 * @param context 系统 Application 上下文
 */
class UnreportedErrorRecorder(private val context: Context) {

    private companion object {
        const val MAX_PENDING_ERRORS = 64
        const val MAX_STACK_LENGTH = 256 * 1024
    }

    private data class PendingError(
        val pid: Int,
        val uid: Int,
        val tid: Int,
        val timestamp: Long,
        val processStartId: String,
        var text: String,
        var flush: ScheduledFuture<*>? = null
    )

    private val lock = Any()
    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private val pending = mutableMapOf<String, PendingError>()
    private val bootId by lazy { File("/proc/sys/kernel/random/boot_id").readText().trim() }
    private var destroyReader: (() -> Unit)? = null
    private var retry: ScheduledFuture<*>? = null
    private var released = false

    @Volatile
    private var enabled = false

    @Volatile
    private var generation = 0

    private var cursor = 0L

    /** 应用修改配置后启停采集，关闭时不回放旧日志 */
    fun refresh() {
        synchronized(lock) {
            if (released) return
            val value = AndroidVersion.isAtLeast(AndroidVersion.O) && ConfigData.isEnableRecordUnreportedErrors
            if (enabled == value) return
            enabled = value
            generation++
            retry?.cancel(false)
            retry = null
            pending.values.forEach { it.flush?.cancel(false) }
            pending.clear()
            destroyReader?.invoke()
            destroyReader = null
            if (enabled) {
                cursor = System.currentTimeMillis() * 1000000
                startReader(generation)
            }
        }
    }

    /** 热重载卸载时停止子进程、读线程和等待中的任务 */
    fun release() {
        synchronized(lock) {
            if (released) return
            enabled = false
            generation++
            released = true
            retry?.cancel(false)
            pending.values.forEach { it.flush?.cancel(false) }
            pending.clear()
            destroyReader?.invoke()
            destroyReader = null
            scheduler.shutdown()
        }
    }

    /** 获取进程本次启动的标识；进程已经退出时返回空字符串 */
    fun processStartId(pid: Int): String {
        // 读取日志与进程退出并发发生，/proc 可能在打开或读取时消失
        return runCatching {
            val stat = File("/proc/$pid/stat").readText()
            val start = stat.substring(stat.lastIndexOf(')') + 2).split(' ')[19]
            "$bootId:$start"
        }.getOrDefault("")
    }

    private fun startReader(current: Int) {
        val startCursor = cursor
        val since = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date(startCursor / 1000000))
        thread(name = "AppErrorTracker-crash-log", isDaemon = true) {
            var destroy: (() -> Unit)? = null
            runCatching {
                val process = ProcessBuilder(
                    "/system/bin/logcat", "-b", "crash", "-B", "-T", since,
                    "-s", "AndroidRuntime:E", "*:S"
                ).start()
                destroy = { process.destroy() }
                synchronized(lock) {
                    if (!isCurrent(current)) return@runCatching
                    destroyReader = destroy
                }
                thread(name = "AppErrorTracker-logcat-stderr", isDaemon = true) {
                    // Android 的 Process.destroy 会关闭另一线程正在读取的管道。
                    runCatching { process.errorStream.bufferedReader().use { it.readText() } }
                        .onSuccess { error ->
                            if (isCurrent(current) && error.isNotBlank()) YLog.error("Crash log reader: ${error.trim()}")
                        }.onFailure { error ->
                            if (isCurrent(current)) YLog.error("Cannot read logcat stderr", error)
                        }
                }
                DataInputStream(process.inputStream).use { input ->
                    while (isCurrent(current)) {
                        val prefix = ByteArray(4)
                        input.readFully(prefix)
                        val headerPrefix = ByteBuffer.wrap(prefix).order(ByteOrder.LITTLE_ENDIAN)
                        val size = headerPrefix.short.toInt() and 0xffff
                        val headerSize = headerPrefix.short.toInt() and 0xffff
                        require(headerSize in 28..128 && size in 1..5120) { "Unsupported crash log packet: $headerSize/$size" }
                        val bytes = ByteArray(headerSize - 4)
                        input.readFully(bytes)
                        val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                        val pid = header.int
                        val tid = header.int
                        val seconds = header.int.toLong() and 0xffffffffL
                        val nanos = header.int.toLong() and 0xffffffffL
                        val buffer = header.int
                        val uid = header.int
                        val timestamp = seconds * 1000000000 + nanos
                        val payload = ByteArray(size)
                        input.readFully(payload)
                        if (buffer == 4 && pid != Process.myPid() && timestamp >= startCursor)
                            receive(pid, uid, tid, timestamp, payload, current)
                        cursor = maxOf(cursor, timestamp)
                    }
                }
            }.onFailure { error ->
                if (isCurrent(current)) YLog.error("Cannot collect supplemental error logs", error)
            }
            destroy?.invoke()
            synchronized(lock) {
                if (isCurrent(current)) {
                    destroyReader = null
                    retry = scheduler.schedule({
                        synchronized(lock) { if (isCurrent(current)) startReader(current) }
                    }, 5, TimeUnit.SECONDS)
                }
            }
        }
    }

    private fun isCurrent(current: Int) = enabled && generation == current

    private fun receive(pid: Int, uid: Int, tid: Int, timestamp: Long, payload: ByteArray, current: Int) {
        val text = payload.decodeToString(1).trimEnd('\u0000')
        val separator = text.indexOf('\u0000')
        if (separator < 0 || text.substring(0, separator) != "AndroidRuntime") return
        val message = text.substring(separator + 1)
        val key = "$uid:$pid:$tid"
        var previous: PendingError? = null
        synchronized(lock) {
            if (!isCurrent(current)) return
            if (message.startsWith("FATAL EXCEPTION: ")) {
                previous = pending.remove(key)
                previous?.flush?.cancel(false)
                if (pending.size >= MAX_PENDING_ERRORS) return YLog.warn("Too many incomplete supplemental error logs")
                pending[key] = PendingError(pid, uid, tid, timestamp, processStartId(pid), message)
            } else pending[key]?.let {
                if (it.text.length < MAX_STACK_LENGTH) it.text = (it.text + "\n$message").take(MAX_STACK_LENGTH)
            }
            val item = pending[key] ?: return
            item.flush?.cancel(false)
            item.flush = scheduler.schedule({
                val error = synchronized(lock) {
                    if (isCurrent(current) && pending[key] === item) pending.remove(key) else null
                }
                error?.let { persist(it, current) }
            }, 250, TimeUnit.MILLISECONDS)
        }
        previous?.let { error -> scheduler.execute { persist(error, current) } }
    }

    private fun persist(error: PendingError, current: Int) {
        // 包查询和磁盘写入属于异步任务，失败不能越过线程边界导致 system_server 退出
        runCatching {
            if (!isCurrent(current)) return@runCatching
            val lines = error.text.lines()
            val processLine = lines.getOrNull(1) ?: return@runCatching
            val process = "^Process: (.+), PID: (\\d+)$".toRegex().matchEntire(processLine) ?: return@runCatching
            if (process.groupValues[2].toIntOrNull() != error.pid) return@runCatching
            val processName = process.groupValues[1]
            val running = (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
                .runningAppProcesses?.firstOrNull { it.pid == error.pid && it.uid == error.uid && it.processName == processName }
            val userContext = context.forUser(error.uid / 100000)
            val packages = userContext.packageManager.getPackagesForUid(error.uid)?.toList().orEmpty()
            val packageName = running?.pkgList?.singleOrNull()
                ?: packages.firstOrNull { it == processName.substringBefore(':') }
                ?: packages.singleOrNull()
                ?: return@runCatching
            if (packageName == BuildConfigWrapper.APPLICATION_ID) return@runCatching
            val packageInfo = userContext.packageManager.getPackageInfoOrNull(packageName) ?: return@runCatching
            if (running == null && packageInfo.applicationInfo?.uid != error.uid) return@runCatching
            val stack = lines.drop(2).joinToString("\n").trimEnd()
            if (stack.isBlank()) return@runCatching
            // 与 CrashInfo 一样取最深且有堆栈的 cause；省略的公共帧从外层末尾恢复
            val traceLines = stack.lines()
            val causes = traceLines.indices.filter { it == 0 || traceLines[it].startsWith("Caused by: ") }
            var inheritedFrames = emptyList<String>()
            var exception = traceLines.first()
            var frameLine = ""
            causes.forEachIndexed { index, start ->
                val end = causes.getOrNull(index + 1) ?: traceLines.size
                val frames = mutableListOf<String>()
                for (line in traceLines.subList(start + 1, end)) {
                    if (line.startsWith("\t\tat ") || line.startsWith("\tSuppressed: ")) break
                    val text = line.trim()
                    if (text.startsWith("at ")) frames.add(text)
                    else "^\\.\\.\\. (\\d+) more$".toRegex().matchEntire(text)?.let {
                        val shared = it.groupValues[1].toIntOrNull() ?: 0
                        if (shared <= inheritedFrames.size) frames.addAll(inheritedFrames.takeLast(shared))
                    }
                }
                if (frames.isNotEmpty()) {
                    exception = traceLines[start].removePrefix("Caused by: ")
                    frameLine = frames.first()
                }
                inheritedFrames = frames
            }
            val frame = "^at (.+)\\.([^.(]+)\\(([^:()]+)(?::(\\d+))?\\)$".toRegex().matchEntire(frameLine)
            val info = ApplicationErrorReport.CrashInfo().apply {
                exceptionClassName = exception.substringBefore(':')
                exceptionMessage = exception.substringAfter(": ", "")
                throwClassName = frame?.groupValues?.get(1) ?: "unknown"
                throwMethodName = frame?.groupValues?.get(2) ?: "unknown"
                throwFileName = frame?.groupValues?.get(3) ?: "unknown"
                throwLineNumber = frame?.groupValues?.get(4)?.toIntOrNull() ?: -1
                stackTrace = stack
            }
            val report = AppErrorReportBean.cloneError(userContext, error.pid, error.uid / 100000, packageName, info).apply {
                timestamp = error.timestamp / 1000000
                jvmError.isSystemReported = false
                processUid = error.uid
                jvmError.processStartId = error.processStartId
                jvmError.crashLogTimestamp = error.timestamp
                jvmError.crashLogThreadId = error.tid
            }
            synchronized(lock) {
                if (isCurrent(current)) FrameworkHooker.handleAppErrorReport(context, report, forceSilent = true, processName = processName)
            }
        }.onFailure { YLog.error("Cannot save supplemental error report", it) }
    }
}