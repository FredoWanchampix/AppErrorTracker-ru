/*
 * AppErrorsTracking - Added more features to app's crash dialog, fixed custom rom deleted dialog, the best experience to Android developer.
 * Copyright (C) 2017 Fankes Studio(qzmmcn@163.com)
 * https://github.com/KitsunePie/AppErrorsTracking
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
 * This file is created by fankes on 2022/5/7.
 */
package com.fankes.apperrorstracking.ui.activity.base

import android.app.ActivityManager
import android.content.Intent
import android.os.Bundle
import androidx.viewbinding.ViewBinding
import com.fankes.apperrorstracking.utils.factory.toast
import com.highcapable.betterandroid.ui.component.activity.AppBindingActivity
import com.highcapable.betterandroid.ui.extension.component.base.DisplayDensity

abstract class BaseActivity<VB : ViewBinding> : AppBindingActivity<VB>(), DisplayDensity {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 装载子类
        onCreate()
    }

    /** 回调 [onCreate] 方法 */
    abstract fun onCreate()

    /**
     * 在旧版的 Android 系统中使用了 activity-alias 标签从启动器启动 Activity 会造成其组件名称 (完整类名) 为代理名称
     *
     * 为了获取真实的顶层 Activity 组件名称 (完整类名) - 如果名称不正确将自动执行一次结束并重新打开当前 Activity
     */
    fun checkingTopComponentName() {
        /** 当前顶层的 Activity 组件名称 (完整类名) */
        val topComponentName = runCatching {
            @Suppress("DEPRECATION")
            (getSystemService(ACTIVITY_SERVICE) as? ActivityManager?)
                ?.getRunningTasks(9999)?.firstOrNull()?.topActivity?.className ?: ""
        }.getOrNull() ?: ""
        if (topComponentName.isNotBlank() && topComponentName != javaClass.name) {
            finish()
            startActivity(Intent(this, javaClass))
        }
    }

    /**
     * 弹出提示并退出
     * @param name 名称
     */
    fun toastAndFinish(name: String) {
        toast(msg = "Invalid $name, exit")
        finish()
    }
}