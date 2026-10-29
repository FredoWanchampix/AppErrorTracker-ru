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
 * This file is created by fankes on 2026/10/29.
 */
package com.fankes.apperrortracker.utils.tool

import android.content.Context
import android.graphics.drawable.Drawable
import android.util.LruCache
import android.widget.ImageView
import com.fankes.apperrortracker.utils.factory.appIconOf
import java.util.concurrent.Executors

/**
 * APP 图标异步加载器
 *
 * 加载图标需要访问系统的包管理服务，在列表绑定时同步加载会造成滑动卡顿，这里放到后台线程加载并缓存
 * @param context 当前实例
 */
class AppIconLoader(private val context: Context) {

    companion object {

        /** 缓存的最大数量 */
        private const val CACHE_SIZE = 200
    }

    /** 图标缓存 - 只在主线程读写 */
    private val cache = LruCache<String, Drawable>(CACHE_SIZE)

    /** 加载图标的线程池 */
    private val executor = Executors.newFixedThreadPool(2)

    /**
     * 为控件设置 APP 图标
     *
     * 缓存中没有时先清空图标，加载完成后再设置
     * @param imageView 图标控件
     * @param packageName APP 包名
     */
    fun load(imageView: ImageView, packageName: String) {
        imageView.tag = packageName
        val cached = cache[packageName]
        imageView.setImageDrawable(cached)
        if (cached == null) executor.execute {
            val icon = context.appIconOf(packageName)
            imageView.post {
                cache.put(packageName, icon)
                if (imageView.tag == packageName) imageView.setImageDrawable(icon)
            }
        }
    }

    /** 停止后台加载，在界面销毁时调用 */
    fun release() = executor.shutdownNow()
}