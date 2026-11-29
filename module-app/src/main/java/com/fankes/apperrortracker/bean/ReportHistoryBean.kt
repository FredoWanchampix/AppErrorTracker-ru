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
package com.fankes.apperrortracker.bean

import com.fankes.apperrortracker.bean.enum.AppFiltersType
import java.io.Serializable

/**
 * 宿主侧历史查询条件，先筛选再聚合
 */
data class ReportHistoryBean(
    val filters: AppFiltersBean = AppFiltersBean(type = AppFiltersType.ALL),
    val grouped: Boolean = false,
    val fingerprint: String? = null,
    val timeRange: ReportTimeRangeBean = ReportTimeRangeBean(),
    val conditions: ReportFiltersBean = ReportFiltersBean(),
    val sort: Sort = Sort.DEFAULT,
    val descending: Boolean = true
) : Serializable {

    companion object {

        /** 单次读取的最大历史行数 */
        const val PAGE_SIZE = 64

        /** 单次读取的最大应用候选数 */
        const val APP_CANDIDATES_PAGE_SIZE = 32

        /** 单次传输的最大选择标识数 */
        const val SELECTION_PAGE_SIZE = 4096

        /** 批量检查和删除时单次传输的最大文件名数 */
        const val FILE_NAME_BATCH_SIZE = 1024

        /** 单次读取的最大导出报告数 */
        const val EXPORT_BATCH_SIZE = 10
    }

    /**
     * 历史排序依据，出现次数只统计当前完整筛选范围
     */
    enum class Sort {

        /** 按报告时间排序，问题组使用最新成员的时间 */
        DEFAULT,

        /** 按同一问题的出现次数排序，再按报告时间和文件名排序 */
        OCCURRENCES
    }

    /**
     * 分页请求，可用已有报告定位到所在页
     * @param anchorMemberCount 锚点消失时使用的原出现次数，对应 [Row.sortCount]
     */
    data class Request(
        val query: ReportHistoryBean,
        val offset: Int = 0,
        val revision: String? = null,
        val anchorFile: String? = null,
        val anchorFingerprint: String? = null,
        val limit: Int = PAGE_SIZE,
        val anchorTimestamp: Long? = null,
        val anchorMemberCount: Int? = null
    ) : Serializable

    /**
     * 历史分页及完整查询范围的计数
     */
    data class Page(
        val rows: ArrayList<Row>,
        val total: Int,
        val allReports: Int,
        val offset: Int,
        val revision: String,
        val anchorPosition: Int = -1
    ) : Serializable

    /**
     * 按应用与用户组合键继续读取匹配的历史应用
     * @param limit 单次读取的候选数，限制在 1 到 [APP_CANDIDATES_PAGE_SIZE] 之间
     * @param resolveOnly 仅按完整包名读取应用，不查询候选列表
     */
    data class AppCandidatesRequest(
        val name: String,
        val afterPackageName: String = "",
        val afterUserId: Int = Int.MIN_VALUE,
        val type: AppFiltersType = AppFiltersType.ALL,
        val limit: Int = APP_CANDIDATES_PAGE_SIZE,
        val resolveOnly: Boolean = false
    ) : Serializable

    /**
     * 历史应用候选、是否还有下一页及完整包名匹配的应用
     */
    data class AppCandidatesPage(
        val apps: ArrayList<AppInfoBean>,
        val hasMore: Boolean,
        val exactMatch: AppInfoBean? = null
    ) : Serializable

    /**
     * 按完整包名读取历史中存在的用户对应的应用
     */
    data class AppUsersRequest(val packageName: String) : Serializable

    /**
     * 按明确包名读取完整历史中的版本候选，userIds 为空集合时不限定用户
     */
    data class VersionsRequest(
        val packageName: String,
        val userIds: Set<Int> = emptySet()
    ) : Serializable

    /**
     * 完整历史中去重后的版本候选，不受其他筛选条件影响
     */
    data class VersionsPage(
        val versions: ArrayList<ReportFiltersBean.Version>
    ) : Serializable

    /**
     * 普通报告或问题代表，用成员数量代替完整成员列表
     * @param sortCount 次数排序时的出现次数，用于锚点消失后的定位，不表示报告已聚合
     */
    data class Row(
        val report: AppErrorReportBean.SummaryBean,
        val memberCount: Int = 0,
        val firstVersion: String = "",
        val lastVersion: String = "",
        val appName: String = "",
        val sortCount: Int = 0
    ) : Serializable

    /**
     * 选择完整查询范围时只读取标识，不发送展示摘要
     */
    data class ScopeRequest(val query: ReportHistoryBean, val revision: String?, val after: String) : Serializable

    /**
     * 选择项标识，问题指纹只在需要聚合选择时传输
     */
    data class Key(val fileName: String, val fingerprint: String = "")

    /**
     * 一批选择标识和下一批位置
     */
    data class Scope(val keys: List<Key>, val revision: String, val nextKey: String?)

    /**
     * 选择批次的响应头，与压缩标识一起传输
     */
    data class ScopeHeader(val revision: String, val nextKey: String?) : Serializable
}