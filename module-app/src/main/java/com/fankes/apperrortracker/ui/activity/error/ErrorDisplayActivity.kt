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
 * This file is created by fankes on 2022/6/1.
 */
package com.fankes.apperrortracker.ui.activity.error

import android.content.Context
import androidx.core.view.isVisible
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.ErrorDisplayBean
import com.fankes.apperrortracker.data.ConfigData
import com.fankes.apperrortracker.databinding.ActivityErrorDisplayBinding
import com.fankes.apperrortracker.databinding.DiaErrorDisplayBinding
import com.fankes.apperrortracker.ui.activity.base.BaseActivity
import com.fankes.apperrortracker.utils.factory.navigate
import com.fankes.apperrortracker.utils.factory.openSelfSetting
import com.fankes.apperrortracker.utils.factory.showDialog
import com.fankes.apperrortracker.utils.factory.toast
import com.fankes.apperrortracker.utils.tool.FrameworkTool
import com.highcapable.betterandroid.system.extension.component.getSerializableExtraCompat
import com.highcapable.betterandroid.system.extension.utils.AndroidVersion
import com.highcapable.betterandroid.ui.extension.component.base.getColorCompat

class ErrorDisplayActivity : BaseActivity<ActivityErrorDisplayBinding>() {

    companion object {

        /** 当前实例 - 单例运行 */
        private var instance: ErrorDisplayActivity? = null

        /** [ErrorDisplayBean] 传值 */
        private const val EXTRA_ERROR_DISPLAY = "error_display_extra"

        /**
         * 启动 [ErrorDisplayActivity]
         * @param context 实例
         * @param errorDisplay 应用异常信息显示
         */
        fun start(context: Context, errorDisplay: ErrorDisplayBean) =
            context.navigate<ErrorDisplayActivity>(isOutSide = true) { putExtra(EXTRA_ERROR_DISPLAY, errorDisplay) }
    }

    override fun onCreate() {
        instance?.finish()
        instance = this
        val errorDisplay = runCatching { intent?.getSerializableExtraCompat<ErrorDisplayBean>(EXTRA_ERROR_DISPLAY) }.getOrNull()
            ?: return toastAndFinish(name = "ErrorDisplay")
        // 设置 Material 3 动态颜色主题
        if (ConfigData.isEnableMaterial3StyleAppErrorsDialog) setTheme(R.style.Theme_AppErrorTracker_Translucent_Material3)
        // 显示对话框
        showDialog<DiaErrorDisplayBinding>(
            isDisableMaterial3 = ConfigData.isEnableMaterial3StyleAppErrorsDialog.not(),
            isPreventMisoperation = ConfigData.isEnablePreventMisoperation
        ) {
            title = errorDisplay.title
            if (ConfigData.isEnableMaterial3StyleAppErrorsDialog && AndroidVersion.isAtLeast(AndroidVersion.S))
                arrayOf(
                    binding.appInfoIcon, binding.closeAppIcon,
                    binding.reopenAppIcon, binding.errorDetailIcon,
                    binding.mutedIfUnlockIcon, binding.mutedIfRestartIcon
                ).forEach { it.setColorFilter(resources.getColorCompat(android.R.color.system_accent1_600)) }
            binding.processNameText.isVisible = errorDisplay.packageName != errorDisplay.processName
            binding.appInfoItem.isVisible = errorDisplay.isShowAppInfoButton
            binding.closeAppItem.isVisible = errorDisplay.isShowReopenButton.not() && errorDisplay.isShowCloseAppButton
            binding.reopenAppItem.isVisible = errorDisplay.isShowReopenButton
            binding.processNameText.text = getString(R.string.crash_process, errorDisplay.processName)
            binding.appInfoItem.setOnClickListener {
                cancel()
                openSelfSetting(errorDisplay.packageName)
            }
            binding.closeAppItem.setOnClickListener { cancel() }
            binding.reopenAppItem.setOnClickListener {
                FrameworkTool.openAppUsedFramework(context, errorDisplay.packageName, errorDisplay.userId)
                cancel()
            }
            binding.errorDetailItem.setOnClickListener {
                FrameworkTool.fetchAppErrorReportData(context, errorDisplay.pid) { appErrorReport ->
                    if (appErrorReport == null || isDestroyed) return@fetchAppErrorReportData
                    ErrorReportDetailActivity.start(context, appErrorReport)
                    cancel()
                }
            }
            binding.mutedIfUnlockItem.setOnClickListener {
                FrameworkTool.mutedErrorsIfUnlock(context, errorDisplay.packageName) { success ->
                    if (!success || isDestroyed) return@mutedErrorsIfUnlock
                    toast(getString(R.string.mute_if_unlock_tip, errorDisplay.appName))
                    cancel()
                }
            }
            binding.mutedIfRestartItem.setOnClickListener {
                FrameworkTool.mutedErrorsIfRestart(context, errorDisplay.packageName) { success ->
                    if (!success || isDestroyed) return@mutedErrorsIfRestart
                    toast(getString(R.string.mute_if_restart_tip, errorDisplay.appName))
                    cancel()
                }
            }
            onCancel { finish() }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }
}