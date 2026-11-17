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
package com.fankes.apperrortracker.ui.transition

import android.animation.ValueAnimator
import android.transition.Transition
import android.view.View
import androidx.core.transition.addListener
import com.google.android.material.transition.platform.MaterialContainerTransform
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.resolver.AndroidHiddenApiBypassResolver
import java.lang.ref.WeakReference

/**
 * 反转 Material 正在运行的进入动画，不接管其绘制、时长和缓动
 */
class ContainerTransformReverser(transform: MaterialContainerTransform, onReversed: () -> Unit) {

    companion object {

        private var sourceView: WeakReference<View>? = null

        /** 保存来源的弱引用，反转结束时恢复其可见性 */
        fun captureSource(view: View) {
            sourceView = WeakReference(view)
        }

        /** 恢复来源，不保留页面实例 */
        fun restoreSource() {
            sourceView?.get()?.alpha = 1f
            sourceView = null
        }

        private val animatorField = Transition::class.resolve()
            .processor(AndroidHiddenApiBypassResolver())
            .firstField { name = "mCurrentAnimators" }
    }

    private var runningTransition: Transition? = null
    private var onReversed: (() -> Unit)? = onReversed
    private var reversing = false

    init {
        transform.addListener(
            // 系统会克隆 Transition，监听器传入的才是实际运行实例
            onStart = { runningTransition = it },
            onEnd = {
                runningTransition = null
                if (reversing) {
                    val callback = this.onReversed
                    this.onReversed = null
                    callback?.invoke()
                }
            }
        )
    }

    /** 存在运行中的进入动画时，从当前位置反向播放；否则交给正常返回转场 */
    fun reverse(): Boolean {
        if (reversing) return true
        val transition = runningTransition ?: return false
        val animators = animatorField.copy().of(transition).get<List<*>>() ?: return false
        val animator = animators.filterIsInstance<ValueAnimator>().singleOrNull { it.isRunning } ?: return false
        reversing = true
        animator.reverse()
        return true
    }

    /** 页面销毁后不再执行关闭回调 */
    fun release() {
        onReversed = null
        runningTransition = null
    }
}