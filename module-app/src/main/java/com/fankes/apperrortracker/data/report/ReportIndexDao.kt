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
@file:Suppress("AndroidUnresolvedRoomSqlReference")

package com.fankes.apperrortracker.data.report

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RewriteQueriesToDropUnusedColumns
import com.fankes.apperrortracker.bean.AppErrorReportBean
import com.fankes.apperrortracker.bean.ReportFiltersBean
import com.fankes.apperrortracker.bean.ReportHistoryBean

/**
 * 报告索引的查询和写入
 */
@Dao
interface ReportIndexDao {

    private companion object {
        const val REPORTS_WITH_APP_METADATA = "FROM ${ReportIndexSchema.REPORTS_TABLE} r LEFT JOIN ${ReportIndexSchema.APP_METADATA_TABLE} a " +
            "ON a.${ReportIndexSchema.PACKAGE_NAME} = r.${ReportIndexSchema.PACKAGE_NAME} " +
            "AND a.${ReportIndexSchema.USER_ID} = r.${ReportIndexSchema.USER_ID}"
        const val APP_FILTER = """
            (:name = '' OR instr(a.${ReportIndexSchema.SEARCH_PACKAGE}, :name) > 0 OR instr(a.${ReportIndexSchema.SEARCH_LABEL}, :name) > 0)
              AND (:type = -1 OR a.${ReportIndexSchema.SYSTEM_APP} = :type)
        """
        const val UNKNOWN_VERSION = """
            (r.${ReportIndexSchema.VERSION_NAME} = '' OR LOWER(r.${ReportIndexSchema.VERSION_NAME}) = 'unknown'
                OR r.${ReportIndexSchema.VERSION_CODE} < 0)
        """
        const val HISTORY_FILTER = """
            $APP_FILTER
              AND (:start IS NULL OR r.${ReportIndexSchema.TIMESTAMP} >= :start)
              AND (:end IS NULL OR r.${ReportIndexSchema.TIMESTAMP} < :end)
              AND (:appPackage IS NULL OR (r.${ReportIndexSchema.PACKAGE_NAME} = :appPackage
                AND (NOT :usersActive OR r.${ReportIndexSchema.USER_ID} IN (:appUsers))))
              AND (NOT :versionsActive
                OR (:versionUnknown AND $UNKNOWN_VERSION)
                OR (NOT $UNKNOWN_VERSION AND r.${ReportIndexSchema.VERSION_NAME} || ':' || r.${ReportIndexSchema.VERSION_CODE} IN (:versionKeys)))
              AND (:keyword = '' OR instr(r.${ReportIndexSchema.SEARCH_SUMMARY}, :keyword) > 0)
              AND (:typeMask = 0 OR (:typeMask & CASE r.${ReportIndexSchema.TYPE} WHEN 'JVM' THEN 1 WHEN 'NATIVE' THEN 2 WHEN 'ANR' THEN 4 ELSE 0 END) != 0)
              AND (:stateMask = 0
                OR ((:stateMask & 1) != 0 AND r.${ReportIndexSchema.IS_FOREGROUND} = 1)
                OR ((:stateMask & 2) != 0 AND r.${ReportIndexSchema.IS_FOREGROUND} = 0))
        """
        const val REPORT_FILTER = "$HISTORY_FILTER AND (:fingerprint IS NULL OR r.${ReportIndexSchema.FINGERPRINT} = :fingerprint)"
        const val MATCHING_REPORTS = "$REPORTS_WITH_APP_METADATA WHERE $REPORT_FILTER"
        const val MATCHING_GROUP_MEMBERS = """
            $REPORTS_WITH_APP_METADATA WHERE r.${ReportIndexSchema.FINGERPRINT} = :fingerprint AND $HISTORY_FILTER
        """
        const val REPORTS_BEFORE_ANCHOR = """
            ((:descending AND (r.${ReportIndexSchema.TIMESTAMP} > :time
                OR (r.${ReportIndexSchema.TIMESTAMP} = :time AND r.${ReportIndexSchema.FILE_NAME} > :file)))
              OR (NOT :descending AND (r.${ReportIndexSchema.TIMESTAMP} < :time
                OR (r.${ReportIndexSchema.TIMESTAMP} = :time AND r.${ReportIndexSchema.FILE_NAME} < :file))))
        """
        const val OCCURRENCES_BEFORE_ANCHOR = """
            ((:descending AND ${ReportIndexSchema.MEMBER_COUNT} > :memberCount)
              OR (NOT :descending AND ${ReportIndexSchema.MEMBER_COUNT} < :memberCount)
              OR (${ReportIndexSchema.MEMBER_COUNT} = :memberCount AND $REPORTS_BEFORE_ANCHOR))
        """
        const val TIMESTAMP_ORDER = """
            CASE WHEN :descending THEN ${ReportIndexSchema.TIMESTAMP} END DESC,
            CASE WHEN NOT :descending THEN ${ReportIndexSchema.TIMESTAMP} END ASC,
            CASE WHEN :descending THEN ${ReportIndexSchema.FILE_NAME} END DESC,
            CASE WHEN NOT :descending THEN ${ReportIndexSchema.FILE_NAME} END ASC
        """
        const val OCCURRENCE_ORDER = """
            CASE WHEN :descending THEN ${ReportIndexSchema.MEMBER_COUNT} END DESC,
            CASE WHEN NOT :descending THEN ${ReportIndexSchema.MEMBER_COUNT} END ASC,
            $TIMESTAMP_ORDER
        """
        const val HISTORY_ORDER = """
            CASE WHEN :occurrences AND :descending THEN ${ReportIndexSchema.MEMBER_COUNT} END DESC,
            CASE WHEN :occurrences AND NOT :descending THEN ${ReportIndexSchema.MEMBER_COUNT} END ASC,
            $TIMESTAMP_ORDER
        """
        const val REPORTS_WITH_COUNTS = """
            WITH matching AS (SELECT r.* $REPORTS_WITH_APP_METADATA WHERE $HISTORY_FILTER),
            groups AS (
                SELECT ${ReportIndexSchema.FINGERPRINT}, COUNT(*) AS ${ReportIndexSchema.MEMBER_COUNT}
                FROM matching GROUP BY ${ReportIndexSchema.FINGERPRINT}
            )
        """
        const val MATCHING_REPORTS_WITH_COUNTS = """
            FROM matching r JOIN groups g ON r.${ReportIndexSchema.FINGERPRINT} = g.${ReportIndexSchema.FINGERPRINT}
        """
        const val NEWEST_REPORT_FIRST = "${ReportIndexSchema.TIMESTAMP} DESC, ${ReportIndexSchema.FILE_NAME} DESC"
        const val NEWEST_MATCHING_REPORT_FIRST = "r.${ReportIndexSchema.TIMESTAMP} DESC, r.${ReportIndexSchema.FILE_NAME} DESC"
        const val GROUP_HEADS = """
            WITH groups AS (
                SELECT r.${ReportIndexSchema.FINGERPRINT}, COUNT(*) AS ${ReportIndexSchema.MEMBER_COUNT}
                $MATCHING_REPORTS
                GROUP BY r.${ReportIndexSchema.FINGERPRINT}
            ),
            heads AS (
                SELECT (
                    SELECT r.${ReportIndexSchema.FILE_NAME}
                    $REPORTS_WITH_APP_METADATA
                    WHERE r.${ReportIndexSchema.FINGERPRINT} = g.${ReportIndexSchema.FINGERPRINT} AND $REPORT_FILTER
                    ORDER BY $NEWEST_MATCHING_REPORT_FIRST LIMIT 1
                ) AS headFileName, g.${ReportIndexSchema.MEMBER_COUNT}
                FROM groups g
            )
        """
    }

    /**
     * 应用与用户组合键
     */
    data class AppKey(val packageName: String, val userId: Int)

    /**
     * 分组后的代表报告和聚合信息
     */
    data class Group(
        @Embedded val report: AppErrorReportBean.SummaryBean,
        @ColumnInfo(name = ReportIndexSchema.MEMBER_COUNT) val memberCount: Int,
        val firstVersionName: String,
        val firstVersionCode: Long,
        val lastVersionName: String,
        val lastVersionCode: Long
    )

    /**
     * 单条报告及其在完整筛选范围内的出现次数，不改变报告的聚合状态
     */
    data class CountedReport(
        @Embedded val report: AppErrorReportBean.SummaryBean,
        val sortCount: Int
    )

    /** 索引是否完成并与 JSON 同步 */
    @Query("SELECT ${ReportIndexSchema.COMPLETE} FROM ${ReportIndexSchema.COMPLETION_TABLE} WHERE ${ReportIndexSchema.COMPLETION_ID} = 0")
    fun isComplete(): Boolean?

    /** 设置完成标记 */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun setCompletion(completion: ReportIndexDatabase.Completion)

    /** 报告总数 */
    @Query("SELECT COUNT(*) FROM ${ReportIndexSchema.REPORTS_TABLE}")
    fun count(): Int

    /** 保存新建或合并后的报告摘要 */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putReports(rows: List<ReportIndexRow>)

    /** 报告是否仍在索引中 */
    @Query("SELECT EXISTS(SELECT 1 FROM ${ReportIndexSchema.REPORTS_TABLE} WHERE ${ReportIndexSchema.FILE_NAME} = :name)")
    fun contains(name: String): Boolean

    /** 只返回仍在索引中的报告名 */
    @Query("SELECT ${ReportIndexSchema.FILE_NAME} FROM ${ReportIndexSchema.REPORTS_TABLE} WHERE ${ReportIndexSchema.FILE_NAME} IN (:names)")
    fun existingNames(names: List<String>): List<String>

    /** 获取指定进程最新的报告文件名 */
    @Query("""
        SELECT ${ReportIndexSchema.FILE_NAME} FROM ${ReportIndexSchema.REPORTS_TABLE}
        WHERE ${ReportIndexSchema.PID} = :pid
        ORDER BY $NEWEST_REPORT_FIRST LIMIT 1
    """)
    fun findLatestReportFileName(pid: Int): String?

    /** 查找已记录的同一条崩溃日志 */
    @Query("""
        SELECT ${ReportIndexSchema.FILE_NAME} FROM ${ReportIndexSchema.REPORTS_TABLE}
        WHERE ${ReportIndexSchema.PROCESS_UID} = :uid AND ${ReportIndexSchema.PID} = :pid
          AND ${ReportIndexSchema.TYPE} = 'JVM'
          AND ${ReportIndexSchema.CRASH_LOG_TIMESTAMP} = :logTime AND ${ReportIndexSchema.CRASH_LOG_THREAD_ID} = :tid
        ORDER BY $NEWEST_REPORT_FIRST LIMIT 1
    """)
    fun findLogReportFileName(uid: Int, pid: Int, logTime: Long, tid: Int): String?

    /** 分批查找可能属于同一次异常的另一来源报告 */
    @Query("""
        SELECT ${ReportIndexSchema.FILE_NAME} FROM ${ReportIndexSchema.REPORTS_TABLE}
        WHERE ${ReportIndexSchema.PROCESS_UID} = :uid AND ${ReportIndexSchema.PID} = :pid
          AND ${ReportIndexSchema.USER_ID} = :user AND ${ReportIndexSchema.PACKAGE_NAME} = :pkg
          AND ${ReportIndexSchema.IS_SYSTEM_REPORTED} != :system AND (:system OR ${ReportIndexSchema.CRASH_LOG_TIMESTAMP} < 0)
          AND ${ReportIndexSchema.TYPE} = 'JVM'
          AND CASE
              WHEN ${ReportIndexSchema.PROCESS_START_ID} != '' AND :start != '' THEN ${ReportIndexSchema.PROCESS_START_ID} = :start
              ELSE ${ReportIndexSchema.TIMESTAMP} BETWEEN :earliest AND :latest
          END
        ORDER BY $NEWEST_REPORT_FIRST LIMIT :limit OFFSET :offset
    """)
    fun mergeCandidates(
        uid: Int, pid: Int, user: Int,
        pkg: String, system: Boolean,
        start: String, earliest: Long, latest: Long, limit: Int, offset: Int
    ): List<String>

    /** 按文件名顺序获取报告 ID，用于校验全量操作范围 */
    @Query("""
        SELECT ${ReportIndexSchema.FILE_NAME} FROM ${ReportIndexSchema.REPORTS_TABLE}
        WHERE ${ReportIndexSchema.FILE_NAME} > :after
        ORDER BY ${ReportIndexSchema.FILE_NAME} LIMIT :limit
    """)
    fun readReportFileNames(after: String, limit: Int): List<String>

    /** 删除指定索引项 */
    @Query("DELETE FROM ${ReportIndexSchema.REPORTS_TABLE} WHERE ${ReportIndexSchema.FILE_NAME} IN (:names)")
    fun remove(names: List<String>)

    /** 清空报告索引 */
    @Query("DELETE FROM ${ReportIndexSchema.REPORTS_TABLE}")
    fun clear()

    /** 索引内涉及的应用，用于刷新筛选元数据 */
    @Query("""
        SELECT DISTINCT ${ReportIndexSchema.PACKAGE_NAME}, ${ReportIndexSchema.USER_ID} FROM ${ReportIndexSchema.REPORTS_TABLE}
        WHERE ${ReportIndexSchema.PACKAGE_NAME} > :pkg OR (${ReportIndexSchema.PACKAGE_NAME} = :pkg AND ${ReportIndexSchema.USER_ID} > :user)
        ORDER BY ${ReportIndexSchema.PACKAGE_NAME}, ${ReportIndexSchema.USER_ID} LIMIT :limit
    """)
    fun readAppKeys(pkg: String, user: Int, limit: Int): List<AppKey>

    /** 按完整包名读取历史应用，同包名多用户时取最近崩溃的应用 */
    @Query("""
        SELECT r.${ReportIndexSchema.PACKAGE_NAME}, r.${ReportIndexSchema.USER_ID}
        $REPORTS_WITH_APP_METADATA
        WHERE r.${ReportIndexSchema.PACKAGE_NAME} = :pkg AND (:type = -1 OR a.${ReportIndexSchema.SYSTEM_APP} = :type)
        GROUP BY r.${ReportIndexSchema.PACKAGE_NAME}, r.${ReportIndexSchema.USER_ID}
        ORDER BY MAX(r.${ReportIndexSchema.TIMESTAMP}) DESC, r.${ReportIndexSchema.USER_ID} LIMIT 1
    """)
    fun findAppCandidate(pkg: String, type: Int): AppKey?

    /** 按应用最近一次崩溃时间读取候选，以包名和用户定位下一页 */
    @Query("""
        WITH candidates AS (
            SELECT r.${ReportIndexSchema.PACKAGE_NAME}, r.${ReportIndexSchema.USER_ID},
                MAX(r.${ReportIndexSchema.TIMESTAMP}) AS ${ReportIndexSchema.TIMESTAMP}
            $REPORTS_WITH_APP_METADATA
            WHERE $APP_FILTER
            GROUP BY r.${ReportIndexSchema.PACKAGE_NAME}, r.${ReportIndexSchema.USER_ID}
        ),
        anchor AS (
            SELECT ${ReportIndexSchema.TIMESTAMP} FROM candidates
            WHERE ${ReportIndexSchema.PACKAGE_NAME} = :pkg AND ${ReportIndexSchema.USER_ID} = :user
        )
        SELECT ${ReportIndexSchema.PACKAGE_NAME}, ${ReportIndexSchema.USER_ID} FROM candidates
        WHERE :pkg = '' OR ${ReportIndexSchema.TIMESTAMP} < (SELECT ${ReportIndexSchema.TIMESTAMP} FROM anchor)
            OR (${ReportIndexSchema.TIMESTAMP} = (SELECT ${ReportIndexSchema.TIMESTAMP} FROM anchor)
                AND (${ReportIndexSchema.PACKAGE_NAME} > :pkg
                    OR (${ReportIndexSchema.PACKAGE_NAME} = :pkg AND ${ReportIndexSchema.USER_ID} > :user)))
        ORDER BY ${ReportIndexSchema.TIMESTAMP} DESC, ${ReportIndexSchema.PACKAGE_NAME}, ${ReportIndexSchema.USER_ID} LIMIT :limit
    """)
    fun readAppCandidates(name: String, type: Int, pkg: String, user: Int, limit: Int): List<AppKey>

    /** 读取指定包名在完整历史中涉及的用户，不叠加其他筛选条件 */
    @Query("""
        SELECT DISTINCT ${ReportIndexSchema.USER_ID} FROM ${ReportIndexSchema.REPORTS_TABLE}
        WHERE ${ReportIndexSchema.PACKAGE_NAME} = :pkg ORDER BY ${ReportIndexSchema.USER_ID}
    """)
    fun readAppUsers(pkg: String): List<Int>

    /** 按包名和可选用户读取完整历史版本，未知版本合并为一个候选 */
    @Query("""
        SELECT DISTINCT
            CASE WHEN $UNKNOWN_VERSION THEN '' ELSE r.${ReportIndexSchema.VERSION_NAME} END AS name,
            CASE WHEN $UNKNOWN_VERSION THEN -1 ELSE r.${ReportIndexSchema.VERSION_CODE} END AS code
        FROM ${ReportIndexSchema.REPORTS_TABLE} r
        WHERE r.${ReportIndexSchema.PACKAGE_NAME} = :pkg AND (NOT :usersActive OR r.${ReportIndexSchema.USER_ID} IN (:users))
        ORDER BY code DESC, name
    """)
    fun readVersions(pkg: String, usersActive: Boolean, users: List<Int>): List<ReportFiltersBean.Version>

    /** 清理不再使用的应用元数据 */
    @Query("DELETE FROM ${ReportIndexSchema.APP_METADATA_TABLE}")
    fun clearAppMetadata()

    /** 写入当前系统提供的应用元数据 */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putAppMetadata(apps: List<ReportIndexDatabase.AppMetadata>)

    /** 获取匹配的报告数，versionKeys 使用版本名称加冒号和十进制版本号的完整键 */
    @Query("SELECT COUNT(*) $REPORTS_WITH_APP_METADATA WHERE $HISTORY_FILTER")
    fun countMatching(
        name: String, type: Int, start: Long? = null, end: Long? = null,
        appPackage: String? = null, usersActive: Boolean = false, appUsers: List<Int> = emptyList(),
        versionsActive: Boolean = false, versionUnknown: Boolean = false, versionKeys: List<String> = emptyList(),
        keyword: String = "", typeMask: Int = 0, stateMask: Int = 0
    ): Int

    /** 读取普通报告的一页 */
    @Query("SELECT r.* $REPORTS_WITH_APP_METADATA WHERE $HISTORY_FILTER ORDER BY $NEWEST_MATCHING_REPORT_FIRST LIMIT :limit OFFSET :offset")
    fun readReportPage(
        name: String, type: Int, limit: Int, offset: Int, start: Long? = null, end: Long? = null,
        appPackage: String? = null, usersActive: Boolean = false, appUsers: List<Int> = emptyList(),
        versionsActive: Boolean = false, versionUnknown: Boolean = false, versionKeys: List<String> = emptyList(),
        keyword: String = "", typeMask: Int = 0, stateMask: Int = 0
    ): List<ReportIndexRow>

    /** 按时间升序读取普通报告的一页 */
    @Query("SELECT r.* $REPORTS_WITH_APP_METADATA WHERE $HISTORY_FILTER ORDER BY r.${ReportIndexSchema.TIMESTAMP}, r.${ReportIndexSchema.FILE_NAME} LIMIT :limit OFFSET :offset")
    fun readReportPageAscending(
        name: String, type: Int, limit: Int, offset: Int, start: Long? = null, end: Long? = null,
        appPackage: String? = null, usersActive: Boolean = false, appUsers: List<Int> = emptyList(),
        versionsActive: Boolean = false, versionUnknown: Boolean = false, versionKeys: List<String> = emptyList(),
        keyword: String = "", typeMask: Int = 0, stateMask: Int = 0
    ): List<ReportIndexRow>

    /** 先统计完整筛选范围内的指纹次数，再按次数、时间和文件名读取独立报告 */
    @RewriteQueriesToDropUnusedColumns
    @Query("""
        $REPORTS_WITH_COUNTS
        SELECT r.*, g.${ReportIndexSchema.MEMBER_COUNT} AS sortCount
        $MATCHING_REPORTS_WITH_COUNTS
        ORDER BY $OCCURRENCE_ORDER LIMIT :limit OFFSET :offset
    """)
    fun readReportOccurrencePage(
        name: String, type: Int, limit: Int, offset: Int, start: Long? = null, end: Long? = null,
        appPackage: String? = null, usersActive: Boolean = false, appUsers: List<Int> = emptyList(),
        versionsActive: Boolean = false, versionUnknown: Boolean = false, versionKeys: List<String> = emptyList(),
        keyword: String = "", typeMask: Int = 0, stateMask: Int = 0, descending: Boolean = true
    ): List<CountedReport>

    /** 按同一组筛选后次数、时间和文件名计算独立报告锚点的位置 */
    @Query("""
        $REPORTS_WITH_COUNTS
        SELECT COUNT(*) $MATCHING_REPORTS_WITH_COUNTS
        WHERE $OCCURRENCES_BEFORE_ANCHOR
    """)
    fun findReportOccurrencePosition(
        name: String, type: Int, time: Long, file: String, memberCount: Int, start: Long? = null, end: Long? = null,
        appPackage: String? = null, usersActive: Boolean = false, appUsers: List<Int> = emptyList(),
        versionsActive: Boolean = false, versionUnknown: Boolean = false, versionKeys: List<String> = emptyList(),
        keyword: String = "", typeMask: Int = 0, stateMask: Int = 0, descending: Boolean = true
    ): Int

    /** 获取匹配的问题成员数 */
    @Query("SELECT COUNT(*) $MATCHING_GROUP_MEMBERS")
    fun countGroupMembers(
        name: String, type: Int, fingerprint: String, start: Long? = null, end: Long? = null,
        appPackage: String? = null, usersActive: Boolean = false, appUsers: List<Int> = emptyList(),
        versionsActive: Boolean = false, versionUnknown: Boolean = false, versionKeys: List<String> = emptyList(),
        keyword: String = "", typeMask: Int = 0, stateMask: Int = 0
    ): Int

    /** 通过指纹索引读取问题成员的一页 */
    @Query("SELECT r.* $MATCHING_GROUP_MEMBERS ORDER BY $NEWEST_MATCHING_REPORT_FIRST LIMIT :limit OFFSET :offset")
    fun readGroupMemberPage(
        name: String, type: Int, fingerprint: String, limit: Int, offset: Int, start: Long? = null, end: Long? = null,
        appPackage: String? = null, usersActive: Boolean = false, appUsers: List<Int> = emptyList(),
        versionsActive: Boolean = false, versionUnknown: Boolean = false, versionKeys: List<String> = emptyList(),
        keyword: String = "", typeMask: Int = 0, stateMask: Int = 0
    ): List<ReportIndexRow>

    /** 按时间升序读取问题成员的一页 */
    @Query("SELECT r.* $MATCHING_GROUP_MEMBERS ORDER BY r.${ReportIndexSchema.TIMESTAMP}, r.${ReportIndexSchema.FILE_NAME} LIMIT :limit OFFSET :offset")
    fun readGroupMemberPageAscending(
        name: String, type: Int, fingerprint: String, limit: Int, offset: Int, start: Long? = null, end: Long? = null,
        appPackage: String? = null, usersActive: Boolean = false, appUsers: List<Int> = emptyList(),
        versionsActive: Boolean = false, versionUnknown: Boolean = false, versionKeys: List<String> = emptyList(),
        keyword: String = "", typeMask: Int = 0, stateMask: Int = 0
    ): List<ReportIndexRow>

    /** 在当前范围内按文件名定位普通报告 */
    @Query("SELECT r.* $MATCHING_REPORTS AND r.${ReportIndexSchema.FILE_NAME} = :fileName LIMIT 1")
    fun findMatching(
        name: String, type: Int, fingerprint: String?, fileName: String, start: Long? = null, end: Long? = null,
        appPackage: String? = null, usersActive: Boolean = false, appUsers: List<Int> = emptyList(),
        versionsActive: Boolean = false, versionUnknown: Boolean = false, versionKeys: List<String> = emptyList(),
        keyword: String = "", typeMask: Int = 0, stateMask: Int = 0
    ): ReportIndexRow?

    /** 在当前范围内定位指纹对应的最新报告 */
    @Query("SELECT r.* $MATCHING_REPORTS ORDER BY $NEWEST_MATCHING_REPORT_FIRST LIMIT 1")
    fun findLatestMatching(
        name: String, type: Int, fingerprint: String, start: Long? = null, end: Long? = null,
        appPackage: String? = null, usersActive: Boolean = false, appUsers: List<Int> = emptyList(),
        versionsActive: Boolean = false, versionUnknown: Boolean = false, versionKeys: List<String> = emptyList(),
        keyword: String = "", typeMask: Int = 0, stateMask: Int = 0
    ): ReportIndexRow?

    /** 计算锚点在完整查询范围内的位置 */
    @Query("SELECT COUNT(*) $REPORTS_WITH_APP_METADATA WHERE $HISTORY_FILTER AND $REPORTS_BEFORE_ANCHOR")
    fun findReportPosition(
        name: String, type: Int, time: Long, file: String, start: Long? = null, end: Long? = null,
        appPackage: String? = null, usersActive: Boolean = false, appUsers: List<Int> = emptyList(),
        versionsActive: Boolean = false, versionUnknown: Boolean = false, versionKeys: List<String> = emptyList(),
        keyword: String = "", typeMask: Int = 0, stateMask: Int = 0, descending: Boolean = true
    ): Int

    /** 计算锚点在问题成员中的位置 */
    @Query("SELECT COUNT(*) $MATCHING_GROUP_MEMBERS AND $REPORTS_BEFORE_ANCHOR")
    fun findGroupMemberPosition(
        name: String, type: Int, fingerprint: String, time: Long, file: String, start: Long? = null, end: Long? = null,
        appPackage: String? = null, usersActive: Boolean = false, appUsers: List<Int> = emptyList(),
        versionsActive: Boolean = false, versionUnknown: Boolean = false, versionKeys: List<String> = emptyList(),
        keyword: String = "", typeMask: Int = 0, stateMask: Int = 0, descending: Boolean = true
    ): Int

    /** 获取匹配的问题数 */
    @Query("SELECT COUNT(DISTINCT r.${ReportIndexSchema.FINGERPRINT}) $MATCHING_REPORTS")
    fun countGroups(
        name: String, type: Int, fingerprint: String?, start: Long? = null, end: Long? = null,
        appPackage: String? = null, usersActive: Boolean = false, appUsers: List<Int> = emptyList(),
        versionsActive: Boolean = false, versionUnknown: Boolean = false, versionKeys: List<String> = emptyList(),
        keyword: String = "", typeMask: Int = 0, stateMask: Int = 0
    ): Int

    /** 先筛选再取每组的最新报告、成员数和版本范围 */
    @RewriteQueriesToDropUnusedColumns
    @Query("""
        $GROUP_HEADS,
        page AS (
            SELECT r.*, h.${ReportIndexSchema.MEMBER_COUNT}
            FROM heads h JOIN ${ReportIndexSchema.REPORTS_TABLE} r ON r.${ReportIndexSchema.FILE_NAME} = h.headFileName
            ORDER BY $HISTORY_ORDER LIMIT :limit OFFSET :offset
        )
        SELECT p.*,
            (
                SELECT r.${ReportIndexSchema.VERSION_NAME} $REPORTS_WITH_APP_METADATA
                WHERE r.${ReportIndexSchema.FINGERPRINT} = p.${ReportIndexSchema.FINGERPRINT} AND $REPORT_FILTER
                ORDER BY r.${ReportIndexSchema.VERSION_CODE}, $NEWEST_MATCHING_REPORT_FIRST
                LIMIT 1
            ) AS firstVersionName,
            (
                SELECT r.${ReportIndexSchema.VERSION_CODE} $REPORTS_WITH_APP_METADATA
                WHERE r.${ReportIndexSchema.FINGERPRINT} = p.${ReportIndexSchema.FINGERPRINT} AND $REPORT_FILTER
                ORDER BY r.${ReportIndexSchema.VERSION_CODE}, $NEWEST_MATCHING_REPORT_FIRST
                LIMIT 1
            ) AS firstVersionCode,
            (
                SELECT r.${ReportIndexSchema.VERSION_NAME} $REPORTS_WITH_APP_METADATA
                WHERE r.${ReportIndexSchema.FINGERPRINT} = p.${ReportIndexSchema.FINGERPRINT} AND $REPORT_FILTER
                ORDER BY r.${ReportIndexSchema.VERSION_CODE} DESC, r.${ReportIndexSchema.TIMESTAMP}, r.${ReportIndexSchema.FILE_NAME}
                LIMIT 1
            ) AS lastVersionName,
            (
                SELECT r.${ReportIndexSchema.VERSION_CODE} $REPORTS_WITH_APP_METADATA
                WHERE r.${ReportIndexSchema.FINGERPRINT} = p.${ReportIndexSchema.FINGERPRINT} AND $REPORT_FILTER
                ORDER BY r.${ReportIndexSchema.VERSION_CODE} DESC, r.${ReportIndexSchema.TIMESTAMP}, r.${ReportIndexSchema.FILE_NAME}
                LIMIT 1
            ) AS lastVersionCode
        FROM page p ORDER BY $HISTORY_ORDER
    """)
    fun readGroupPage(
        name: String, type: Int, fingerprint: String?, limit: Int, offset: Int, start: Long? = null, end: Long? = null,
        appPackage: String? = null, usersActive: Boolean = false, appUsers: List<Int> = emptyList(),
        versionsActive: Boolean = false, versionUnknown: Boolean = false, versionKeys: List<String> = emptyList(),
        keyword: String = "", typeMask: Int = 0, stateMask: Int = 0, occurrences: Boolean = false, descending: Boolean = true
    ): List<Group>

    /** 计算分组锚点在完整查询范围内的位置 */
    @Query("""
        $GROUP_HEADS
        SELECT COUNT(*)
        FROM heads h JOIN ${ReportIndexSchema.REPORTS_TABLE} r ON r.${ReportIndexSchema.FILE_NAME} = h.headFileName
        WHERE (NOT :occurrences AND $REPORTS_BEFORE_ANCHOR)
            OR (:occurrences AND $OCCURRENCES_BEFORE_ANCHOR)
    """)
    fun findGroupPosition(
        name: String, type: Int, fingerprint: String?, time: Long, file: String, start: Long? = null, end: Long? = null,
        appPackage: String? = null, usersActive: Boolean = false, appUsers: List<Int> = emptyList(),
        versionsActive: Boolean = false, versionUnknown: Boolean = false, versionKeys: List<String> = emptyList(),
        keyword: String = "", typeMask: Int = 0, stateMask: Int = 0, occurrences: Boolean = false, descending: Boolean = true, memberCount: Int = 0
    ): Int

    /** 分批读取选择标识，不查询摘要正文或应用名称 */
    @Query("""
        SELECT r.${ReportIndexSchema.FILE_NAME},
            CASE WHEN :grouped THEN r.${ReportIndexSchema.FINGERPRINT} ELSE '' END AS ${ReportIndexSchema.FINGERPRINT}
        $MATCHING_REPORTS AND r.${ReportIndexSchema.FILE_NAME} > :after
        ORDER BY r.${ReportIndexSchema.FILE_NAME} LIMIT :limit
    """)
    fun readSelectionKeys(
        name: String,
        type: Int,
        fingerprint: String?,
        grouped: Boolean,
        limit: Int,
        after: String,
        start: Long? = null,
        end: Long? = null,
        appPackage: String? = null, usersActive: Boolean = false, appUsers: List<Int> = emptyList(),
        versionsActive: Boolean = false, versionUnknown: Boolean = false, versionKeys: List<String> = emptyList(),
        keyword: String = "", typeMask: Int = 0, stateMask: Int = 0
    ): List<ReportHistoryBean.Key>
}