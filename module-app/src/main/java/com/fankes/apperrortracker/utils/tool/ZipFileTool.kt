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
 * This file is created by fankes on 2022/5/13.
 */
@file:Suppress("unused")

package com.fankes.apperrortracker.utils.tool

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 处理压缩文件
 */
object ZipFileTool {

    private const val BUFF_SIZE = 2048

    /**
     * 压缩整个文件夹中的所有文件 - 生成指定名称的 Zip 压缩包
     * @param filePath 文件所在目录
     * @param zipPath 压缩后 Zip 文件名称
     * @param isDirFlag Zip 文件中第一层是否包含一级目录 - true 包含 false 没有
     * @param checkActive 在读取每个条目前检查导出是否仍在运行
     */
    fun zipMultiFile(filePath: String, zipPath: String, isDirFlag: Boolean = false, checkActive: () -> Unit = {}) {
        val directory = File(filePath)
        val files = checkNotNull(directory.listFiles()) { "Cannot read export directory $filePath" }
        ZipOutputStream(FileOutputStream(zipPath).buffered()).use { output ->
            val entryPath = if (isDirFlag) directory.name + File.separator else ""
            files.forEach { zipEntry(output, it, entryPath, checkActive) }
        }
    }

    /**
     * 解压文件
     * @param unZipPath 解压后的目录
     * @param zipPath 压缩文件目录
     */
    fun unZipFile(unZipPath: String, zipPath: String) {
        runCatching {
            unZipFileByInput(unZipPath, FileInputStream(zipPath))
        }
    }

    /** @base code */
    private fun zipEntry(output: ZipOutputStream, file: File, entryPath: String, checkActive: () -> Unit) {
        checkActive()
        if (file.isDirectory) {
            val files = file.listFiles() ?: emptyArray()
            for (child in files) zipEntry(output, child, entryPath + file.name + File.separator, checkActive)
        } else {
            output.putNextEntry(ZipEntry(entryPath + file.name))
            file.inputStream().use { it.copyTo(output) }
            output.closeEntry()
        }
    }

    /**
     * 解压文件
     * @param unZipPath 解压后的目录
     * @param zips 压缩文件流
     */
    private fun unZipFileByInput(unZipPath: String, zips: FileInputStream) {
        val path = createSeparator(unZipPath)
        var bos: BufferedOutputStream? = null
        var zis: ZipInputStream? = null
        try {
            var filename: String
            zis = ZipInputStream(BufferedInputStream(zips))
            var ze: ZipEntry
            val buffer = ByteArray(BUFF_SIZE)
            var count: Int
            while (zis.nextEntry.also { ze = it } != null) {
                filename = ze.name
                createSubFolders(filename, path)
                if (ze.isDirectory) {
                    val fmd = File(path + filename)
                    fmd.mkdirs()
                    continue
                }
                bos = BufferedOutputStream(FileOutputStream(path + filename))
                while (zis.read(buffer).also { count = it } != -1) bos.write(buffer, 0, count)
                bos.flush()
                bos.close()
            }
        } catch (_: IOException) {
        } finally {
            runCatching {
                if (zis != null) {
                    zis.closeEntry()
                    zis.close()
                }
                bos?.close()
            }
        }
    }

    /** @base code */
    private fun createSubFolders(filename: String, path: String) {
        val subFolders = filename.split("/").toTypedArray()
        if (subFolders.size <= 1) return
        var pathNow = path
        for (i in 0 until subFolders.size - 1) {
            pathNow = pathNow + subFolders[i] + "/"
            val fmd = File(pathNow)
            if (fmd.exists()) continue
            fmd.mkdirs()
        }
    }

    /** @base code */
    private fun createSeparator(path: String): String {
        val dir = File(path)
        if (!dir.exists()) dir.mkdirs()
        return if (path.endsWith("/")) path else "$path/"
    }
}