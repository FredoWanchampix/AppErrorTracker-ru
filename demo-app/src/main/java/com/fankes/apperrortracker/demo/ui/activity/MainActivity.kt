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
 * This file is created by fankes on 2022/5/10.
 */
@file:Suppress("SetTextI18n")

package com.fankes.apperrortracker.demo.ui.activity

import android.os.SystemClock
import com.fankes.apperrortracker.demo.R
import com.fankes.apperrortracker.demo.databinding.ActivityMainBinding
import com.fankes.apperrortracker.demo.databinding.ActivitySeparateProcessBinding
import com.fankes.apperrortracker.demo.generated.DemoAppProperties
import com.fankes.apperrortracker.demo.native.Channel
import com.fankes.apperrortracker.demo.service.BackgroundService
import com.fankes.apperrortracker.demo.ui.activity.base.BaseActivity
import com.highcapable.betterandroid.system.extension.component.startService
import com.highcapable.betterandroid.ui.extension.component.startActivity
import kotlin.concurrent.thread

class MainActivity : BaseActivity<ActivityMainBinding>() {

    override fun onCreate() {
        DemoAppProperties.GITHUB_CI_COMMIT_ID.takeIf(String::isNotBlank)?.also {
            binding.titleText.text = "${getString(R.string.app_name)} ($it)"
        }; binding.titleBackIcon.setOnClickListener { finish() }
        binding.throwRuntimeButton.setOnClickListener { Channel.throwRuntimeException() }
        binding.throwIllegalStateButton.setOnClickListener { Channel.throwIllegalStateException() }
        binding.throwNullPointerButton.setOnClickListener { Channel.throwNullPointerException() }
        binding.throwExceptionButton.setOnClickListener { Channel.throwException() }
        binding.throwNativeErrorButton.setOnClickListener { Channel.throwNativeException() }
        binding.throwMultiProcessErrorButton.setOnClickListener { startActivity<SeparateProcessActivity>() }
        binding.throwBackgroundProcessErrorButton.setOnClickListener { startService<BackgroundService>() }
    }

    class SeparateProcessActivity : BaseActivity<ActivitySeparateProcessBinding>() {

        override fun onCreate() {
            thread {
                SystemClock.sleep(600)
                error("Throw in separate-process")
            }
        }
    }
}