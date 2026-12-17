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
 * This file is created by fankes on 2026/11/19.
 */
package com.fankes.apperrortracker.ui.dialog

import android.content.Context
import android.content.res.Resources
import android.os.Handler
import android.os.SystemClock
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView
import androidx.constraintlayout.utils.widget.ImageFilterView
import androidx.core.view.doOnAttach
import androidx.core.view.doOnDetach
import androidx.core.view.isVisible
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.ErrorDisplayBean
import com.fankes.apperrortracker.data.ConfigData
import com.fankes.apperrortracker.databinding.DiaErrorDisplayBinding
import com.fankes.apperrortracker.ui.dialog.base.BaseSystemDialog
import com.fankes.apperrortracker.ui.widget.ItemLinearLayout
import com.fankes.apperrortracker.utils.factory.timedMuteText
import com.fankes.apperrortracker.utils.tool.CrashFloodTracker
import com.highcapable.betterandroid.system.extension.utils.AndroidVersion
import com.highcapable.betterandroid.ui.extension.component.base.getColorCompat
import com.highcapable.kavaref.extension.classOf
import android.R as Android_R

/**
 * 在 system_server UI 线程显示异常弹窗
 */
class ErrorDisplayDialog(
    override val hostClassLoader: ClassLoader,
    override val userId: Int,
    override val systemContext: Context,
    override val callbackHandler: Handler,
    override val title: String,
    override val resources: Resources
) : BaseSystemDialog<DiaErrorDisplayBinding>(
        hostClassLoader, userId, systemContext, callbackHandler, title, resources,
        useMaterial3 = ConfigData.isEnableMaterial3StyleAppErrorsDialog
    ) {

    companion object {

        /** 防止误操作的延迟时间，单位毫秒 */
        private const val PREVENT_ACCIDENTAL_DELAY = 500L
    }

    private val preventMisoperation = ConfigData.isEnablePreventMisoperation

    /**
     * 异常弹窗的操作
     */
    enum class Action { APP_INFO, CLOSE, REOPEN, REPORT, MUTE_TIMED, MUTE_UNTIL_UNLOCK, MUTE_UNTIL_RESTART }

    /**
     * 提交展示请求，在宿主线程执行失败和操作回调
     * @param isReportAvailable 是否已保存可查看的错误报告
     * @param isActionAllowed 检查已显示弹窗是否允许响应操作
     * @param onAction 用户操作及限时忽略的 elapsedRealtime 截止时间，其他操作的截止时间为 0
     */
    fun show(
        display: ErrorDisplayBean,
        isReportAvailable: Boolean,
        isAllowed: () -> Boolean,
        isActionAllowed: () -> Boolean,
        onFailure: () -> Unit,
        onAction: (Action, Long) -> Unit
    ) = showDialog(
        closeAction = Action.CLOSE to 0L,
        isAllowed = isAllowed,
        isActionAllowed = isActionAllowed,
        onFailure = onFailure,
        onBlocked = {},
        onAction = { [action, expiresAt] -> onAction(action, expiresAt) }
    ) { dispatchAction ->
        fun handleAction(action: Action) = dispatchAction(action to 0L)
        var muteExpiresAt = 0L
        val muteText = binding.mutedTimedText
        val context = displayContext
        // 文案与点击回调共用同一期限，弹窗停留时刷新预览，避免显示已经过期的时间
        val refreshMuteTime = object : Runnable {
            override fun run() {
                muteExpiresAt = SystemClock.elapsedRealtime() + CrashFloodTracker.MUTE_DURATION_MS
                muteText.text = context.timedMuteText(muteExpiresAt)
                uiHandler?.postDelayed(this, 1_000L)
            }
        }
        binding.root.doOnAttach { refreshMuteTime.run() }
        binding.root.doOnDetach { uiHandler?.removeCallbacks(refreshMuteTime) }
        if (useMaterial3 && AndroidVersion.isAtLeast(AndroidVersion.S)) {
            val color = displayContext.getColorCompat(Android_R.color.system_accent1_600)
            arrayOf(
                binding.appInfoIcon, binding.closeAppIcon, binding.reopenAppIcon,
                binding.errorDetailIcon, binding.mutedTimedIcon, binding.mutedIfUnlockIcon, binding.mutedIfRestartIcon
            ).forEach { it.setColorFilter(color) }
        }
        binding.processNameText.isVisible = display.packageName != display.processName
        binding.processNameText.text = displayContext.getString(R.string.crash_process, display.processName)
        binding.appInfoItem.isVisible = display.isShowAppInfoButton
        binding.closeAppItem.isVisible = !display.isShowReopenButton && display.isShowCloseAppButton
        binding.reopenAppItem.isVisible = display.isShowReopenButton
        binding.appInfoItem.setOnClickListener { handleAction(Action.APP_INFO) }
        binding.closeAppItem.setOnClickListener { handleAction(Action.CLOSE) }
        binding.reopenAppItem.setOnClickListener { handleAction(Action.REOPEN) }
        binding.errorDetailItem.apply {
            setOnClickListener { if (isReportAvailable) handleAction(Action.REPORT) }
            isEnabled = isReportAvailable
            isClickable = isReportAvailable
            alpha = if (isReportAvailable) 1f else 0.5f
        }
        binding.mutedTimedItem.setOnClickListener {
            uiHandler?.removeCallbacks(refreshMuteTime)
            refreshMuteTime.run()
            dispatchAction(Action.MUTE_TIMED to muteExpiresAt)
        }
        binding.mutedIfUnlockItem.setOnClickListener { handleAction(Action.MUTE_UNTIL_UNLOCK) }
        binding.mutedIfRestartItem.setOnClickListener { handleAction(Action.MUTE_UNTIL_RESTART) }
        if (preventMisoperation) preventAccidentalClicks()
    }

    private fun preventAccidentalClicks() {
        val items = arrayOf(
            binding.appInfoItem, binding.closeAppItem, binding.reopenAppItem,
            binding.errorDetailItem, binding.mutedTimedItem, binding.mutedIfUnlockItem, binding.mutedIfRestartItem
        )
        // 只暂停按钮点击，保留滚动、系统返回及弹窗外点击
        items.forEach { it.isClickable = false }
        binding.root.doOnAttach { view ->
            val restoreClicks = Runnable { items.forEach { it.isClickable = it.isEnabled } }
            uiHandler?.postDelayed(restoreClicks, PREVENT_ACCIDENTAL_DELAY)
            view.doOnDetach { uiHandler?.removeCallbacks(restoreClicks) }
        }
    }

    override fun createView(name: String, context: Context, attrs: AttributeSet) = when (name) {
        classOf<AppCompatTextView>().name -> AppCompatTextView(context, attrs)
        classOf<ImageFilterView>().name -> ImageFilterView(context, attrs)
        classOf<ItemLinearLayout>().name -> ItemLinearLayout(context, attrs)
        else -> null
    }
}