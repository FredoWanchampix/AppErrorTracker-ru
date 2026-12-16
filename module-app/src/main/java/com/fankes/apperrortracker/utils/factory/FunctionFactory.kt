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
 * This file is created by fankes on 2022/5/7.
 */
@file:Suppress("unused", "NotificationPermission", "DEPRECATION")

package com.fankes.apperrortracker.utils.factory

import android.app.Activity
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.View
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.net.toUri
import androidx.recyclerview.widget.RecyclerView
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.wrapper.BuildConfigWrapper
import com.google.android.material.snackbar.Snackbar
import com.highcapable.betterandroid.system.extension.component.Intent
import com.highcapable.betterandroid.system.extension.component.clipboardManager
import com.highcapable.betterandroid.system.extension.component.copy
import com.highcapable.betterandroid.system.extension.component.firstPrimaryClipItemOrNull
import com.highcapable.betterandroid.system.extension.component.getPackageInfoOrNull
import com.highcapable.betterandroid.system.extension.component.hasLaunchActivity
import com.highcapable.betterandroid.system.extension.component.isComponentEnabled
import com.highcapable.betterandroid.system.extension.component.primaryCpuAbi
import com.highcapable.betterandroid.system.extension.component.versionCodeCompat
import com.highcapable.betterandroid.ui.component.adapter.recycler.cosmetic.RecyclerCosmetic
import com.highcapable.betterandroid.ui.component.notification.factory.NotificationChannel
import com.highcapable.betterandroid.ui.component.notification.factory.createNotification
import com.highcapable.betterandroid.ui.component.notification.type.NotificationImportance
import com.highcapable.betterandroid.ui.extension.view.toast
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.hook.log.YLog
import com.topjohnwu.superuser.Shell
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.WeakHashMap

/**
 * 当前进程所属用户 ID
 *
 * `UserHandle.getUserId` 为隐藏 API，按其实现使用每个用户 100000 个 UID 的范围计算
 */
val currentUserId get() = Process.myUid() / 100000

/**
 * 为指定用户创建包查询上下文
 * @param userId 用户 ID
 * @return [Context] 指定用户的上下文
 */
fun Context.forUser(userId: Int): Context {
    // Android 7–10 没有 createContextAsUser，使用各版本都有的隐藏 API
    val user = UserHandle::class.resolve().optional().firstMethodOrNull {
        name = "of"
        parameters(Int::class)
    }?.invoke<UserHandle>(userId) ?: error("Cannot create user handle for user $userId")
    return Context::class.resolve().optional().firstMethodOrNull {
        name = "createPackageContextAsUser"
        parameters(String::class, Int::class, UserHandle::class)
    }?.of(this)?.invoke<Context>(packageName, 0, user) ?: error("Cannot create context for user $userId")
}

/**
 * 系统深色模式是否开启
 * @return [Boolean] 是否开启
 */
val Context.isSystemInDarkMode get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

/**
 * 系统深色模式是否没开启
 * @return [Boolean] 是否开启
 */
inline val Context.isNotSystemInDarkMode get() = !isSystemInDarkMode

/**
 * 得到 APP 名称
 * @param packageName APP 包名 - 默认为当前 APP
 * @param applicationInfo 已查询的应用信息 - 默认按包名查询
 * @return [String] 无法获取时返回 ""
 */
fun Context.appNameOf(
    packageName: String = getPackageName(),
    applicationInfo: ApplicationInfo? = packageManager.getPackageInfoOrNull(packageName)?.applicationInfo
) = applicationInfo?.loadLabel(packageManager)?.toString() ?: ""

/**
 * 得到 APP 版本信息与版本号
 * @param packageName APP 包名 - 默认为当前 APP
 * @return [String] 无法获取时返回 ""
 */
fun Context.appVersionBrandOf(packageName: String = getPackageName()) =
    if (appVersionNameOf(packageName).isNotBlank()) "${appVersionNameOf(packageName)} (${appVersionCodeOf(packageName)})" else ""

/**
 * 得到 APP 版本名称
 * @param packageName APP 包名 - 默认为当前 APP
 * @return [String] 无法获取时返回 ""
 */
fun Context.appVersionNameOf(packageName: String = getPackageName()) = packageManager.getPackageInfoOrNull(packageName)?.versionName ?: ""

/**
 * 得到 APP 版本号
 * @param packageName APP 包名 - 默认为当前 APP
 * @return [Long] 无法获取时返回 -1
 */
fun Context.appVersionCodeOf(packageName: String = getPackageName()) = packageManager.getPackageInfoOrNull(packageName)?.versionCodeCompat ?: -1L

/**
 * 得到 APP 目标 SDK 版本
 * @param packageName APP 包名 - 默认为当前 APP
 * @return [Int] 无法获取时返回 -1
 */
fun Context.appTargetSdkOf(packageName: String = getPackageName()) = packageManager.getPackageInfoOrNull(packageName)?.applicationInfo?.targetSdkVersion ?: -1

/**
 * 得到 APP 最低 SDK 版本
 * @param packageName APP 包名 - 默认为当前 APP
 * @return [Int] 无法获取时返回 -1
 */
fun Context.appMinSdkOf(packageName: String = getPackageName()) = packageManager.getPackageInfoOrNull(packageName)?.applicationInfo?.minSdkVersion ?: -1

/**
 * 获取 APP CPU ABI 名称
 * @param packageName APP 包名 - 默认为当前 APP
 * @return [String] 无法获取时返回 ""
 */
fun Context.appCpuAbiOf(packageName: String = getPackageName()) = packageManager.getPackageInfoOrNull(packageName)?.applicationInfo?.primaryCpuAbi ?: ""

/**
 * 得到 APP 图标
 * @param packageName APP 包名 - 默认为当前 APP
 * @param isReturnNullIfNotFound 无法获取时是否返回 null - 默认否
 * @return [Drawable] 无法获取时根据开关返回 null 或系统默认的应用图标
 */
fun Context.appIconOf(packageName: String = getPackageName(), isReturnNullIfNotFound: Boolean = false) =
    packageManager.getPackageInfoOrNull(packageName)?.applicationInfo?.loadIcon(packageManager)
        ?: (if (isReturnNullIfNotFound) null else packageManager.defaultActivityIcon)

/**
 * 判断 APP 是否为系统应用
 * @param packageName APP 包名
 * @param applicationInfo 已查询的应用信息 - 默认按包名查询
 * @return [Boolean] 无法获取 (例如已被卸载) 时返回 false
 */
fun Context.isSystemAppOf(
    packageName: String,
    applicationInfo: ApplicationInfo? = packageManager.getPackageInfoOrNull(packageName)?.applicationInfo
) = ((applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM) != 0

/**
 * 保留离场条目最近一次有效间距，同时保留原装饰器的绘制行为
 * @return 使用原布局管理器并包装间距装饰器的 [RecyclerCosmetic]
 */
fun <LM : RecyclerView.LayoutManager, D : RecyclerView.ItemDecoration> RecyclerCosmetic<LM, D>.preserveItemOffsets(): RecyclerCosmetic<LM, RecyclerView.ItemDecoration> {
    val decoration = itemDecoration
    // FIXME: BetterAndroid 1.1.6 的间距装饰在移除动画中遇到 NO_POSITION 时丢失行间距
    // Workaround: 保留离场条目最近一次有效间距；升级到修复此缺陷的下个版本并验证后移除包装
    return RecyclerCosmetic.from(layoutManager, object : RecyclerView.ItemDecoration() {

        private val offsets = WeakHashMap<View, Rect>()

        override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
            if (parent.getChildAdapterPosition(view) == RecyclerView.NO_POSITION)
                offsets[view]?.let(outRect::set)
            else {
                decoration.getItemOffsets(outRect, view, parent, state)
                offsets.getOrPut(view) { Rect() }.set(outRect)
            }
        }

        override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) = decoration.onDraw(canvas, parent, state)

        override fun onDrawOver(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) = decoration.onDrawOver(canvas, parent, state)
    })
}

/**
 * [List]<[T]> 转换为 [ArrayList]<[T]>
 * @return [ArrayList]<[T]>
 */
fun <T> List<T>.toArrayList() = toMutableList() as ArrayList<T>

/**
 * 计算与当前时间戳相差的友好时间
 * @param now 刚刚
 * @param second 秒前
 * @param minute 分钟前
 * @param hour 小时前
 * @param day 天前
 * @param month 月前
 * @param year 年前
 * @return [String] 友好时间
 */
fun Long.difference(now: String, second: String, minute: String, hour: String, day: String, month: String, year: String) =
    ((System.currentTimeMillis() - this) / 1000).toInt().let { diff ->
        when (diff) {
            in 0..10 -> now
            in 11..20 -> "10 $second"
            in 21..30 -> "20 $second"
            in 31..40 -> "30 $second"
            in 41..50 -> "40 $second"
            in 51..59 -> "50 $second"
            in 60..3599 -> "${(diff / 60).coerceAtLeast(1)} $minute"
            in 3600..86399 -> "${diff / 3600} $hour"
            in 86400..2591999 -> "${diff / 86400} $day"
            in 2592000..31103999 -> "${diff / 2592000} $month"
            else -> "${diff / 31104000} $year"
        }
    }

/**
 * [Long] 转换为 UTC 时间
 * @return [String]
 */
fun Long.toUtcTime() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS", Locale.ROOT).format(Date(this)) ?: ""

/**
 * [Long] 转换为用于文件名的时间
 *
 * 不包含 ":" 等字符，部分定制 ROM 的系统文件选择器不允许文件名包含这些字符
 * @return [String]
 */
fun Long.toFileTime() = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss-SSS", Locale.ROOT).format(Date(this)) ?: ""

/**
 * 弹出 [Toast]
 * @param msg 提示内容
 */
fun Context.toast(msg: String) {
    // 系统进程中调用此方法的线程可能没有 Looper (例如 Binder 线程)，直接创建 Toast 会失败，需要切换到主线程
    Handler(Looper.getMainLooper()).post {
        runCatching {
            toast(msg, allowBackground = true)
        }.onFailure { YLog.warn(msg = msg, e = it) }
    }
}

/**
 * 弹出 [Snackbar]
 * @param msg 提示内容
 * @param actionText 按钮文本 - 不写默认取消按钮
 * @param callback 按钮事件回调
 */
fun Context.snake(msg: String, actionText: String = "", callback: () -> Unit = {}) =
    Snackbar.make((this as Activity).findViewById(android.R.id.content), msg, Snackbar.LENGTH_LONG).apply {
        // 有底栏时显示在底栏上方，避免挡住底栏
        findViewById<View>(R.id.main_bottom_nav)?.let { anchorView = it }
        if (actionText.isBlank()) return@apply
        setAction(actionText) { callback() }
    }.show()

/**
 * 推送通知
 * @param channelId 渠道 Id
 * @param channelName 渠道名称
 * @param title 标题
 * @param content 内容
 * @param icon 图标
 * @param largeIcon 大图标
 * @param color 颜色
 * @param intent 点击事件 - 默认无
 * @param bigText 展开内容 - 默认不设置
 * @param notificationId 通知 Id - 默认随机生成
 * @param actions 通知操作按钮 - 默认无
 * @param notificationTag 通知标签 - 默认空
 * @param timeoutAfter 通知自动关闭的等待时间，单位毫秒
 * @param onlyAlertOnce 更新已有通知时不再次提醒
 * @param notificationResources 通知构建所用资源，默认使用当前上下文的资源
 */
@Suppress("MissingPermission")
fun Context.pushNotify(
    channelId: String,
    channelName: String,
    title: String,
    content: String,
    icon: IconCompat,
    largeIcon: Bitmap? = null,
    color: Int,
    intent: Intent? = null,
    bigText: String? = null,
    notificationId: Int = (0..999).random(),
    actions: List<NotificationCompat.Action> = emptyList(),
    notificationTag: String = "",
    timeoutAfter: Long? = null,
    onlyAlertOnce: Boolean = false,
    notificationResources: Resources = resources
) {
    // Android 8.0 及更早版本的 AndroidX 大图标缩放需要模块资源，保留宿主的通知身份与用户
    val notificationContext = object : ContextWrapper(this) {
        override fun getResources() = notificationResources
        override fun getAssets() = notificationResources.assets
    }
    notificationContext.createNotification(
        channel = NotificationChannel(channelId, importance = NotificationImportance.HIGH) {
            name = channelName
        }
    ) {
        this.color = color
        isAutoCancel = true
        contentTitle = title
        contentText = content
        smallIcon = icon
        largeIconBitmap = largeIcon
        this.timeoutAfter = timeoutAfter
        isOnlyAlertOnce = onlyAlertOnce
        intent?.let { contentIntent = PendingIntent.getActivity(this@pushNotify, (0..999).random(), it, PendingIntent.FLAG_IMMUTABLE) }
        bigText?.let { style = NotificationCompat.BigTextStyle().bigText(it) }
        actions.forEach { addAction(it) }
    }.post(notificationId, notificationTag)
}

/**
 * 跳转到指定页面
 *
 * [T] 为指定的 [Activity]
 * @param isOutSide 是否从外部启动
 * @param options 页面启动选项
 * @param initiate [Intent] 方法体
 */
inline fun <reified T : Activity> Context.navigate(isOutSide: Boolean = false, options: Bundle? = null, initiate: Intent.() -> Unit = {}) = runCatching {
    startActivity((if (isOutSide) Intent() else Intent<T>(if (this is Service) applicationContext else this)).apply {
        flags = if (this@navigate !is Activity) Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        else Intent.FLAG_ACTIVITY_NEW_TASK
        if (isOutSide) component = ComponentName(BuildConfigWrapper.APPLICATION_ID, classOf<T>().name)
        initiate(this)
    }, options)
}.onFailure { toast(msg = "Start ${classOf<T>().name} failed") }

/**
 * 复制到剪贴板
 * @param content 要复制的文本
 * @param showSuccessToast 是否提示复制成功
 * @return [Boolean] 是否成功复制
 */
fun Context.copyToClipboard(content: String, showSuccessToast: Boolean = true) = runCatching {
    clipboardManager.run {
        copy(content)
        firstPrimaryClipItemOrNull?.text?.toString() == content
    }
}.getOrDefault(false).also { copied ->
    if (!copied) toast(getString(R.string.copy_fail))
    else if (showSuccessToast) toast(getString(R.string.copied))
}

/**
 * 跳转 APP 自身设置界面
 * @param packageName 包名
 * @param userId 所属用户 ID，跨用户启动需要宿主权限
 * @return [Boolean] 是否成功提交启动请求，无法为指定用户启动时返回 false
 */
fun Context.openSelfSetting(packageName: String = this.packageName, userId: Int = currentUserId) = runCatching {
    val intent = Intent().apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK
        action = Settings.ACTION_APPLICATION_DETAILS_SETTINGS
        data = Uri.fromParts("package", packageName, null)
    }
    if (userId != currentUserId) {
        val user = UserHandle::class.resolve().optional().firstMethodOrNull {
            name = "of"
            parameters(Int::class)
        }?.invoke<UserHandle>(userId) ?: return@runCatching false
        val method = Context::class.resolve().optional().firstMethodOrNull {
            name = "startActivityAsUser"
            parameters(Intent::class, UserHandle::class)
        } ?: return@runCatching false
        method.of(this).invoke(intent, user)
    } else startActivity(intent)
    true
}.onFailure { YLog.warn("Cannot open settings for \"$packageName\" for user $userId", it) }.getOrDefault(false).also {
    if (!it) toast(msg = "Cannot open \"$packageName\"")
}

/**
 * 启动系统浏览器
 * @param url 网址
 * @param packageName 指定包名 - 可不填
 * @param name 指定应用名称 - 可不填，启动失败提示中使用，为空时使用包名
 */
fun Context.openBrowser(url: String, packageName: String = "", name: String = "") = runCatching {
    startActivity(Intent().apply {
        if (packageName.isNotBlank()) setPackage(packageName)
        action = Intent.ACTION_VIEW
        data = url.toUri()
        // 防止顶栈一样重叠在自己的 APP 中
        flags = Intent.FLAG_ACTIVITY_NEW_TASK
    })
}.onFailure {
    if (packageName.isNotBlank()) snake(msg = getString(R.string.launch_failed, name.ifBlank { packageName }))
    else snake(msg = getString(R.string.launch_browser_failed))
}

/**
 * 当前 APP 是否可被启动
 * @param packageName 包名
 */
fun Context.isAppCanOpened(packageName: String = this.packageName) =
    runCatching { packageManager?.hasLaunchActivity(packageName) }.getOrNull() ?: false

/**
 * 启动指定 APP
 * @param packageName APP 包名 - 默认为当前 APP
 * @param userId APP 用户 ID - 默认 0
 * @return [Boolean] 是否成功提交启动请求，无法为指定用户启动时返回 false
 */
fun Context.openApp(packageName: String = getPackageName(), userId: Int = 0) = runCatching {
    val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return@runCatching false
    val user = UserHandle::class.resolve().optional().firstMethodOrNull {
        name = "of"
        parameters(Int::class)
    }?.invoke<UserHandle>(userId) ?: return@runCatching false
    val method = Context::class.resolve().optional().firstMethodOrNull {
        name = "startActivityAsUser"
        parameters(Intent::class, UserHandle::class)
    } ?: return@runCatching false
    method.of(this).invoke(intent, user)
    true
}.onFailure { YLog.warn("Cannot start \"$packageName\" for user $userId", it) }.getOrDefault(false).also {
    if (!it) toast(msg = "Cannot start \"$packageName\"${if (userId > 0) " for user $userId" else ""}")
}

/**
 * 是否有 Root 权限
 * @return [Boolean]
 */
val isRootAccess get() = runCatching {
    Shell.isAppGrantedRoot() ?: true
}.getOrNull() ?: false

/**
 * 执行命令
 * @param cmd 命令
 * @param isSu 是否使用 Root 权限执行 - 默认：是
 * @return [String] 执行结果
 */
fun execShell(cmd: String, isSu: Boolean = true) = runCatching {
    @Suppress("DEPRECATION")
    (if (isSu) Shell.su(cmd) else Shell.sh(cmd)).exec().out.let {
        if (it.isNotEmpty()) it[0].trim() else ""
    }
}.getOrNull() ?: ""

/** 根据 `elapsedRealtime` 截止时间生成限时忽略文案，传入应用名称时生成操作反馈，可指定模块资源 */
fun Context.timedMuteText(expiresAt: Long, appName: String? = null, resources: Resources = this.resources): String {
    val now = Calendar.getInstance()
    val end = (now.clone() as Calendar).apply {
        timeInMillis += (expiresAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
    }
    val isToday = now.get(Calendar.YEAR) == end.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == end.get(Calendar.DAY_OF_YEAR)
    val time = DateFormat.getTimeFormat(this).format(Date(end.timeInMillis))
    return if (appName != null)
        resources.getString(if (isToday) R.string.mute_until_today_tip else R.string.mute_until_tomorrow_tip, appName, time)
    else resources.getString(if (isToday) R.string.mute_until_today else R.string.mute_until_tomorrow, time)
}

/**
 * 隐藏或显示启动器图标
 *
 * - 你可能需要 LSPosed 的最新版本以开启高版本系统中隐藏 APP 桌面图标功能
 * @param isShow 是否显示
 */
fun Context.hideOrShowLauncherIcon(isShow: Boolean) {
    packageManager?.setComponentEnabledSetting(
        ComponentName(packageName, "${BuildConfigWrapper.APPLICATION_ID}.Home"),
        if (isShow) PackageManager.COMPONENT_ENABLED_STATE_DISABLED else PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
        PackageManager.DONT_KILL_APP
    )
}

/**
 * 获取启动器图标状态
 * @return [Boolean] 是否显示
 */
val Context.isLauncherIconShowing
    get() = packageManager?.isComponentEnabled(ComponentName(packageName, "${BuildConfigWrapper.APPLICATION_ID}.Home")) == true