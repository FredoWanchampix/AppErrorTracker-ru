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
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import androidx.core.graphics.drawable.toDrawable
import androidx.recyclerview.widget.RecyclerView
import com.fankes.apperrortracker.utils.factory.currentUserId
import com.highcapable.betterandroid.ui.extension.graphics.decodeToBitmapOrNull
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

/**
 * APP 图标异步加载器
 *
 * 图标由系统框架按需读取，模块只负责解码、缓存和绑定，不查询其他应用的包信息
 * @param context 当前实例
 */
class AppIconLoader(private val context: Context) {

    companion object {

        /** 缓存的最大数量 */
        private const val CACHE_SIZE = 200

        /** 同时加载的最大数量 */
        private const val MAX_LOADING = 2
    }

    private data class PendingIcon(val view: WeakReference<ImageView>, val onLoaded: () -> Unit)

    private val defaultIcon by lazy { context.packageManager.defaultActivityIcon }

    private val cache = LruCache<Pair<String, Int>, Drawable>(CACHE_SIZE)
    private val pending = mutableMapOf<Pair<String, Int>, MutableList<PendingIcon>>()
    private val drawableCallbacks = mutableMapOf<Pair<String, Int>, MutableList<(Drawable) -> Unit>>()
    private val queue = ArrayDeque<Pair<String, Int>>()
    private val deferredIcons = mutableMapOf<Pair<String, Int>, Drawable?>()
    private val executor = Executors.newFixedThreadPool(MAX_LOADING)
    private val handler = Handler(Looper.getMainLooper())
    private var loading = 0
    private var released = false
    private var paused = false
    private var scrolling = false
    private var fastScrolling = false

    /**
     * 为控件设置 APP 图标，相同应用的并发请求共用一次加载
     * @param imageView 图标控件
     * @param packageName APP 包名
     * @param userId 用户 ID - 默认当前模块所属用户
     * @param onLoaded 图标或默认图标完成绑定后回调
     */
    fun load(imageView: ImageView, packageName: String, userId: Int = currentUserId, onLoaded: () -> Unit = {}) {
        if (released) return
        val key = packageName to userId
        imageView.tag = key
        val cached = cache[key]
        imageView.setImageDrawable(cached ?: defaultIcon)
        if (cached != null) {
            onLoaded()
            return
        }
        val request = PendingIcon(WeakReference(imageView), onLoaded)
        pending[key]?.let {
            it.add(request)
            return
        }
        pending[key] = mutableListOf(request)
        queue.addLast(key)
        loadNext()
    }

    /**
     * 读取供文本标签等内容使用的图标，共用控件加载的缓存与请求
     * @param packageName APP 包名
     * @param userId 用户 ID - 默认当前模块所属用户
     * @param onLoaded 先返回缓存或默认图标，未命中缓存时在读取完成后再次回调
     */
    fun load(packageName: String, userId: Int = currentUserId, onLoaded: (Drawable) -> Unit) {
        if (released) return
        val key = packageName to userId
        val cached = cache[key]
        onLoaded(cached ?: defaultIcon)
        if (cached != null) return
        drawableCallbacks.getOrPut(key) { mutableListOf() }.add(onLoaded)
        if (key in pending) return
        pending[key] = mutableListOf()
        queue.addLast(key)
        loadNext()
    }

    /**
     * 按列表滚动状态暂停加载，停止滚动后恢复
     * @param recyclerView 目标列表
     */
    fun bindScrollState(recyclerView: RecyclerView) {
        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                scrolling = newState != RecyclerView.SCROLL_STATE_IDLE
                setPaused(scrolling || fastScrolling)
            }
        })
    }

    /**
     * 更新快速滚动条拖动状态，与普通滚动共同控制加载
     * @param isDragging 是否仍按住滑块
     */
    fun setFastScrolling(isDragging: Boolean) {
        fastScrolling = isDragging
        setPaused(scrolling || fastScrolling)
    }

    private fun setPaused(isPaused: Boolean) {
        if (released || paused == isPaused) return
        paused = isPaused
        if (paused) return
        pending.entries.removeAll { (key, references) ->
            references.removeAll { reference ->
                val view = reference.view.get()
                view == null || view.tag != key
            }
            references.isEmpty() && drawableCallbacks[key].isNullOrEmpty()
        }
        deferredIcons.forEach { (key, icon) -> bindIcon(key, icon) }
        deferredIcons.clear()
        queue.removeAll { it !in pending }
        loadNext()
    }

    private fun bindIcon(key: Pair<String, Int>, icon: Drawable?) {
        pending.remove(key)?.forEach { reference ->
            reference.view.get()?.takeIf { it.tag == key }?.let {
                it.setImageDrawable(icon ?: defaultIcon)
                reference.onLoaded()
            }
        }
        drawableCallbacks.remove(key)?.forEach { it(icon ?: defaultIcon) }
    }

    private fun loadNext() {
        while (!released && !paused && loading < MAX_LOADING && queue.isNotEmpty()) {
            val key = queue.removeFirst()
            val references = pending[key] ?: continue
            references.removeAll { it.view.get()?.tag != key }
            if (references.isEmpty() && drawableCallbacks[key].isNullOrEmpty()) {
                pending.remove(key)
                continue
            }
            loading++
            FrameworkTool.fetchAppIcon(context, key.first, key.second) { bytes ->
                if (released) return@fetchAppIcon
                executor.execute {
                    val icon = if (bytes == null || bytes.isEmpty()) null
                    else bytes.decodeToBitmapOrNull(0, bytes.size)?.toDrawable(context.resources)
                    handler.post {
                        if (released) return@post
                        loading--
                        if (icon != null) cache.put(key, icon)
                        if (paused) deferredIcons[key] = icon
                        else bindIcon(key, icon)
                        loadNext()
                    }
                }
            }
        }
    }

    /** 停止后台解码并释放等待中的控件，在界面销毁时调用 */
    fun release() {
        released = true
        queue.clear()
        pending.clear()
        drawableCallbacks.clear()
        deferredIcons.clear()
        cache.evictAll()
        executor.shutdownNow()
    }
}