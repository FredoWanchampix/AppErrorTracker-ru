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
 * This file is created by fankes on 2026/11/29.
 */
package com.fankes.apperrortracker.ui.dialog

import android.content.Context
import android.content.res.Resources
import android.os.Handler
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import androidx.appcompat.widget.AppCompatTextView
import androidx.constraintlayout.utils.widget.ImageFilterView
import androidx.core.view.doOnAttach
import androidx.core.view.doOnDetach
import androidx.core.view.isVisible
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.data.ConfigData
import com.fankes.apperrortracker.databinding.DiaAnrDisplayBinding
import com.fankes.apperrortracker.ui.dialog.base.BaseSystemDialog
import com.fankes.apperrortracker.ui.widget.ItemLinearLayout
import com.fankes.apperrortracker.utils.factory.timedMuteText
import com.fankes.apperrortracker.utils.tool.CrashFloodTracker
import com.highcapable.betterandroid.system.extension.utils.AndroidVersion
import com.highcapable.betterandroid.ui.extension.component.base.getColorCompat
import com.highcapable.kavaref.extension.classOf
import android.R as Android_R

/**
 * 在 system_server UI 线程显示无响应弹窗
 */
class AnrDisplayDialog(
    override val hostClassLoader: ClassLoader,
    override val userId: Int,
    override val systemContext: Context,
    override val callbackHandler: Handler,
    override val title: String,
    override val resources: Resources
) : BaseSystemDialog<DiaAnrDisplayBinding>(
        hostClassLoader, userId, systemContext, callbackHandler, title, resources,
        useMaterial3 = ConfigData.isEnableMaterial3StyleAppErrorsDialog
    ) {

    private companion object {
        const val PREVENT_ACCIDENTAL_DELAY = 500L
    }

    private val preventMisoperation = ConfigData.isEnablePreventMisoperation
    private var preventingClicks = false

    /**
     * 无响应弹窗的处理操作
     */
    enum class Action { WAIT, CLOSE, REPORT, MUTE_TIMED }

    /** 更新当前报告的可查看状态，保存失败或空间不足时保持入口半透明禁用 */
    fun updateReportAvailable(isReportAvailable: Boolean) = updateContent { content ->
        content.errorDetailItem.apply {
            isEnabled = isReportAvailable
            isClickable = isReportAvailable && !preventingClicks
            alpha = if (isReportAvailable) 1f else 0.5f
        }
    }

    /**
     * 展示等待、关闭应用、错误报告和限时忽略，取消窗口时默认等待
     * @param onAction 用户操作及限时忽略的 elapsedRealtime 截止时间，其他操作的截止时间为 0
     */
    fun show(
        packageName: String,
        processName: String,
        isReportAvailable: Boolean,
        isAllowed: () -> Boolean,
        onFailure: () -> Unit,
        onAction: (Action, Long) -> Unit
    ) = showDialog(
        cancelAction = Action.WAIT to 0L,
        isAllowed = isAllowed,
        onFailure = onFailure,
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
            arrayOf(binding.waitIcon, binding.closeAppIcon, binding.errorDetailIcon, binding.mutedTimedIcon)
                .forEach { it.setColorFilter(color) }
        }
        binding.processNameText.isVisible = packageName != processName
        binding.processNameText.text = displayContext.getString(R.string.crash_process, processName)
        binding.waitItem.setOnClickListener { handleAction(Action.WAIT) }
        binding.closeAppItem.setOnClickListener { handleAction(Action.CLOSE) }
        binding.errorDetailItem.apply {
            setOnClickListener { if (isEnabled) handleAction(Action.REPORT) }
            isEnabled = isReportAvailable
            isClickable = isReportAvailable
            alpha = if (isReportAvailable) 1f else 0.5f
        }
        binding.mutedTimedItem.setOnClickListener {
            uiHandler?.removeCallbacks(refreshMuteTime)
            refreshMuteTime.run()
            dispatchAction(Action.MUTE_TIMED to muteExpiresAt)
        }
        preventingClicks = false
        if (preventMisoperation) preventAccidentalClicks()
    }

    private fun preventAccidentalClicks() {
        val items = arrayOf(binding.waitItem, binding.closeAppItem, binding.errorDetailItem, binding.mutedTimedItem)
        // 只暂停按钮点击，不拦截滚动或改变窗口的取消行为
        preventingClicks = true
        items.forEach { it.isClickable = false }
        binding.root.doOnAttach { view ->
            val restoreClicks = Runnable {
                preventingClicks = false
                items.forEach { it.isClickable = it.isEnabled }
            }
            uiHandler?.postDelayed(restoreClicks, PREVENT_ACCIDENTAL_DELAY)
            view.doOnDetach { uiHandler?.removeCallbacks(restoreClicks) }
        }
    }

    override fun createView(name: String, context: Context, attrs: AttributeSet): View? = when (name) {
        classOf<AppCompatTextView>().name -> AppCompatTextView(context, attrs)
        classOf<ImageFilterView>().name -> ImageFilterView(context, attrs)
        classOf<ItemLinearLayout>().name -> ItemLinearLayout(context, attrs)
        else -> null
    }
}