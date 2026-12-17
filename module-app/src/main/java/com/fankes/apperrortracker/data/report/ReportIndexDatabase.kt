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
 * This file is created by fankes on 2026/11/22.
 */
package com.fankes.apperrortracker.data.report

import androidx.room.ColumnInfo
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

/**
 * 仅存放可从 JSON 重建的报告索引
 */
@Database(
    entities = [ReportIndexRow::class, ReportIndexDatabase.Completion::class, ReportIndexDatabase.AppMetadata::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(ReportTypeConverter::class)
abstract class ReportIndexDatabase : RoomDatabase() {

    /**
     * 索引和报告文件处于一致状态时才写入此标记
     */
    @Entity(tableName = ReportIndexSchema.COMPLETION_TABLE)
    data class Completion(
        @PrimaryKey @ColumnInfo(name = ReportIndexSchema.COMPLETION_ID) val id: Int = 0,
        @ColumnInfo(name = ReportIndexSchema.COMPLETE) val complete: Boolean
    )

    /**
     * 筛选所用的应用名称与类型，不属于报告原件
     */
    @Entity(tableName = ReportIndexSchema.APP_METADATA_TABLE, primaryKeys = [ReportIndexSchema.PACKAGE_NAME, ReportIndexSchema.USER_ID])
    data class AppMetadata(
        @ColumnInfo(name = ReportIndexSchema.PACKAGE_NAME) val packageName: String,
        @ColumnInfo(name = ReportIndexSchema.USER_ID) val userId: Int,
        @ColumnInfo(name = ReportIndexSchema.SEARCH_PACKAGE) val searchPackage: String,
        @ColumnInfo(name = ReportIndexSchema.SEARCH_LABEL) val searchLabel: String,
        @ColumnInfo(name = ReportIndexSchema.SYSTEM_APP) val systemApp: Boolean
    )

    /** 获取报告索引查询接口 */
    abstract fun reports(): ReportIndexDao
}