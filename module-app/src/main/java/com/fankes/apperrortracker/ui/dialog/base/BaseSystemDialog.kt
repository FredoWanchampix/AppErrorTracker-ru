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
@file:Suppress("DEPRECATION", "RestrictedApi", "InflateParams", "PrivateResource", "PrivatePropertyName")

package com.fankes.apperrortracker.ui.dialog.base

import android.app.Dialog
import android.app.KeyguardManager
import android.content.Context
import android.content.res.Resources
import android.os.Handler
import android.os.PowerManager
import android.os.UserManager
import android.util.AttributeSet
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.widget.AlertDialogLayout
import androidx.appcompat.widget.ButtonBarLayout
import androidx.appcompat.widget.DialogTitle
import androidx.core.content.getSystemService
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.viewbinding.ViewBinding
import com.fankes.apperrortracker.R
import com.google.android.material.dialog.InsetDialogOnTouchListener
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.dialog.MaterialDialogs
import com.google.android.material.shape.MaterialShapeDrawable
import com.highcapable.betterandroid.ui.extension.binding.ViewBindingBuilder
import com.highcapable.betterandroid.ui.extension.component.base.toPx
import com.highcapable.betterandroid.ui.extension.view.ViewLayoutParams
import com.highcapable.betterandroid.ui.extension.view.inflateOrNull
import com.highcapable.betterandroid.ui.extension.view.layoutInflater
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.lazyClass
import com.highcapable.yukihookapi.hook.log.YLog
import java.util.concurrent.atomic.AtomicLong
import android.R as Android_R
import androidx.appcompat.R as AppCompat_R
import com.google.android.material.R as Material_R

/**
 * 在 system_server UI 线程创建 Material 样式的系统弹窗
 * @param hostClassLoader 宿主类加载器
 * @param userId 弹窗所属用户 ID
 * @param systemContext 系统上下文，供没有独立系统 UI 上下文的旧系统使用
 * @param callbackHandler 投递失败和操作回调的 Handler
 * @param title 窗口标题
 * @param resources 模块资源
 * @param useMaterial3 是否使用 Material 3 样式
 */
abstract class BaseSystemDialog<VB : ViewBinding>(
    protected open val hostClassLoader: ClassLoader,
    open val userId: Int,
    protected open val systemContext: Context,
    protected open val callbackHandler: Handler,
    protected open val title: CharSequence,
    protected open val resources: Resources,
    protected open val useMaterial3: Boolean
) {

    private val ActivityManagerClass by lazyClass("android.app.ActivityManager")
    private val ActivityThreadClass by lazyClass("android.app.ActivityThread")
    private val UiThreadClass by lazyClass("com.android.server.UiThread") { hostClassLoader }

    private val bindingBuilder by lazy { ViewBindingBuilder.fromGeneric<VB>(this) }
    private val requestId = AtomicLong()
    private var dialog: Dialog? = null
    private var baseBinding: VB? = null
    private var baseDisplayContext: Context? = null

    /** 当前窗口的布局绑定，在系统 UI 线程配置和展示窗口时可用 */
    protected val binding get() = baseBinding ?: error("The binding is only available while the dialog is being prepared or shown.")

    /** 当前窗口使用的模块主题上下文 */
    protected val displayContext
        get() = baseDisplayContext ?: error("The display context is only available while the dialog is being prepared or shown.")

    /** 系统 UI 线程的 Handler，供当前弹窗提交和撤销任务 */
    protected val uiHandler by lazy {
        runCatching {
            UiThreadClass.resolve().optional().firstMethodOrNull {
                name = "getHandler"
                emptyParameters()
            }?.invoke<Handler>()?.let { Handler(it.looper) }
        }.onFailure { YLog.error("Cannot resolve system UI handler", it) }.getOrNull()
    }

    /** 系统 UI 上下文，供弹窗使用系统窗口服务 */
    protected val systemUiContext by lazy {
        runCatching {
            val thread = ActivityThreadClass.resolve().optional().firstMethodOrNull {
                name = "currentActivityThread"
                emptyParameters()
            }?.invoke() ?: return@runCatching null
            val context = thread.asResolver().optional(silent = true).firstMethodOrNull {
                name = "getSystemUiContext"
                emptyParameters()
            }
            // 没有独立的系统 UI 上下文则沿用系统弹窗使用的系统上下文
            if (context != null) context.invoke<Context>() else systemContext
        }.onFailure { YLog.error("Cannot resolve system UI context", it) }.getOrNull()
    }

    /**
     * 检查当前用户和屏幕状态是否允许显示此弹窗，无法确认时不允许展示
     * @param onFailure 无法查询展示条件时在当前线程回调
     */
    fun canShow(onFailure: () -> Unit = {}): Boolean {
        val allowed = visibilityState()
        if (allowed == null) onFailure()
        return allowed == true
    }

    /** 是否允许使用返回键或点击窗口外取消 */
    protected open val isCancelable get() = true

    /** 直接构造子类布局中的自定义控件 */
    protected open fun createView(name: String, context: Context, attrs: AttributeSet): View? = null

    /**
     * 在系统 UI 线程替换并显示窗口，回调在 [callbackHandler] 所属线程复查请求后执行
     * @param closeAction 只关闭窗口的操作
     * @param cancelAction 用户取消窗口时执行的操作，为空时只关闭窗口
     * @param isAllowed 检查当前请求是否允许显示此弹窗
     * @param isActionAllowed 检查已显示弹窗是否允许响应操作，默认沿用展示条件
     * @param onFailure 当窗口创建或展示失败时回调
     * @param onBlocked 当用户或屏幕状态不允许展示时回调，默认按失败处理
     * @param onAction 当用户操作弹窗时回调
     * @param bindContent 在系统 UI 线程绑定窗口内容
     */
    @Synchronized
    protected fun <A : Any> showDialog(
        closeAction: A? = null,
        cancelAction: A? = null,
        isAllowed: () -> Boolean,
        isActionAllowed: () -> Boolean = isAllowed,
        onFailure: () -> Unit,
        onBlocked: () -> Unit = onFailure,
        onAction: (A) -> Unit,
        bindContent: ((A) -> Unit) -> Unit
    ) {
        val id = requestId.incrementAndGet()
        fun isCurrent() = requestId.get() == id && isAllowed()
        fun isActionCurrent() = requestId.get() == id && isActionAllowed()
        fun postCallback(callback: () -> Unit, forAction: Boolean = false) = callbackHandler.post {
            runCatching {
                val current = if (forAction) isActionCurrent() else isCurrent()
                if (current) callback()
            }.onFailure { YLog.error("Cannot handle system dialog callback", it) }
        }
        val scheduled = runCatching {
            uiHandler?.post {
                runCatching {
                    if (!isCurrent()) return@post
                    dismissWindow()
                    val context = systemUiContext
                    if (context == null) {
                        postCallback(onFailure)
                        return@post
                    }
                    val allowed = visibilityState()
                    if (allowed != true) {
                        postCallback(if (allowed == null) onFailure else onBlocked)
                        return@post
                    }
                    fun postAction(action: A, allowed: Boolean) {
                        if (action != closeAction) postCallback(forAction = true, callback = {
                            if (allowed && canShow()) onAction(action)
                            else if (cancelAction != null || !isCancelable) onBlocked()
                        })
                    }
                    val handleAction: (A) -> Unit = { action ->
                        runCatching handleAction@{
                            if (dialog?.isShowing != true || !isActionCurrent()) return@handleAction
                            val allowed = canShow()
                            // 按钮关窗后，宿主线程仍可检查并执行当前操作
                            dismissWindow()
                            postAction(action, allowed)
                        }.onFailure { YLog.error("Cannot run system dialog action", it) }
                    }
                    val windowDialog = createDialog(context) { bindContent(handleAction) }
                    if (cancelAction != null) windowDialog.setOnCancelListener {
                        runCatching {
                            if (dialog === windowDialog && isActionCurrent()) {
                                val allowed = canShow()
                                clearWindowReferences()
                                postAction(cancelAction, allowed)
                            }
                        }.onFailure { YLog.error("Cannot cancel system dialog", it) }
                    }
                    windowDialog.setOnDismissListener {
                        if (dialog === windowDialog) clearWindowReferences()
                    }
                    if (!isCurrent()) {
                        clearWindowReferences()
                        return@post
                    }
                    val stillAllowed = visibilityState()
                    if (stillAllowed != true) {
                        clearWindowReferences()
                        postCallback(if (stillAllowed == null) onFailure else onBlocked)
                        return@post
                    }
                    dialog = windowDialog
                    windowDialog.show()
                    if (!isCurrent()) dismissWindow()
                }.onFailure {
                    dismissWindow()
                    YLog.error("Cannot show system dialog", it)
                    postCallback(onFailure)
                }
            } == true
        }.onFailure { YLog.error("Cannot enqueue system dialog", it) }.getOrDefault(false)
        if (!scheduled && isCurrent()) {
            YLog.error("Cannot enqueue system dialog")
            postCallback(onFailure)
        }
    }

    /** 在系统 UI 线程更新当前仍显示的窗口内容，不重建窗口 */
    protected fun updateContent(update: (VB) -> Unit) {
        val id = requestId.get()
        val scheduled = uiHandler?.post {
            runCatching {
                if (requestId.get() == id && dialog?.isShowing == true) baseBinding?.let(update)
            }.onFailure { YLog.error("Cannot update system dialog content", it) }
        } == true
        if (!scheduled) YLog.warn("Cannot enqueue system dialog content update")
    }

    /** 作废待处理的展示和操作，并在窗口所属线程关闭弹窗 */
    @Synchronized
    fun dismiss() {
        requestId.incrementAndGet()
        val handler = uiHandler ?: return
        handler.removeCallbacksAndMessages(null)
        if (!handler.post { dismissWindow() }) YLog.warn("Cannot enqueue system dialog dismissal")
    }

    private fun visibilityState(): Boolean? {
        val allowed = runCatching {
            val context = systemUiContext ?: return@runCatching null
            val currentUser = ActivityManagerClass.resolve().optional().firstMethodOrNull {
                name = "getCurrentUser"
                emptyParameters()
            }?.invoke<Int>() ?: return@runCatching null
            val userManager = context.getSystemService<UserManager>() ?: return@runCatching null
            // 与系统崩溃弹窗一致，允许前台用户及其关联资料，不允许无关后台用户
            val profiles = UserManager::class.resolve().optional().firstMethodOrNull {
                name = "getProfileIds"
                parameters(Int::class, Boolean::class)
            }?.of(userManager)?.invoke<IntArray>(currentUser, false) ?: return@runCatching null
            val interactive = context.getSystemService<PowerManager>()?.isInteractive ?: return@runCatching null
            val locked = context.getSystemService<KeyguardManager>()?.isKeyguardLocked ?: return@runCatching null
            val reason = when {
                userId !in profiles -> "user $userId is not a profile of current user $currentUser"
                !interactive -> "screen is not interactive"
                locked -> "keyguard is locked"
                else -> null
            }
            if (reason != null) YLog.warn("Cannot show system dialog: $reason")
            reason == null
        }.getOrElse {
            YLog.warn("Cannot check system dialog visibility", it)
            return null
        }
        if (allowed == null) YLog.warn("Cannot check system dialog visibility: required system information is unavailable")
        return allowed
    }

    private fun dismissWindow() {
        val active = dialog
        clearWindowReferences()
        if (active != null) runCatching { active.dismiss() }.onFailure { YLog.error("Cannot dismiss system dialog", it) }
    }

    private fun clearWindowReferences() {
        dialog = null
        baseBinding = null
        baseDisplayContext = null
    }

    /** 使用模块资源在系统 UI 线程装配窗口，并用带主题的 inflater 创建内容 */
    private fun createDialog(uiContext: Context, bindContent: () -> Unit): Dialog {
        val style = if (useMaterial3)
            R.style.Theme_AppErrorTracker_SystemErrorDialog_Material3
        else R.style.Theme_AppErrorTracker_SystemErrorDialog
        val theme = resources.newTheme().apply { applyStyle(style, true) }
        baseDisplayContext = object : ContextThemeWrapper(uiContext, theme) {
            override fun getResources() = this@BaseSystemDialog.resources
            override fun getAssets() = this@BaseSystemDialog.resources.assets
            override fun getClassLoader() = this@BaseSystemDialog.javaClass.classLoader
        }
        val material = MaterialAlertDialogBuilder(displayContext)
        val overlay = TypedValue().apply {
            check(displayContext.theme.resolveAttribute(Material_R.attr.materialAlertDialogTheme, this, true) ||
                material.context.theme.resolveAttribute(AppCompat_R.attr.alertDialogTheme, this, true))
        }
        // ComponentDialog 要求进程主线程派发生命周期，系统 UI 线程改用平台 Dialog
        return Dialog(material.context, overlay.resourceId).apply {
            val window = checkNotNull(window)
            // TYPE_PHONE 会跨用户显示，系统警告窗口默认仅显示给所属用户
            window.setType(WindowManager.LayoutParams.TYPE_SYSTEM_ALERT)
            // WindowManager 从 android 包加载此窗口的动画，不能使用模块的动画资源
            window.setWindowAnimations(Android_R.style.Animation_Dialog)
            window.requestFeature(Window.FEATURE_NO_TITLE)
            setTitle(title)
            val panel = inflater(context).inflateOrNull(
                if (useMaterial3) Material_R.layout.m3_alert_dialog else Material_R.layout.mtrl_alert_dialog
            ) ?: error("Cannot inflate system dialog layout.")
            panel.findViewById<TextView>(Material_R.id.alertTitle).text = title
            panel.findViewById<ViewGroup>(Material_R.id.contentPanel).isVisible = false
            panel.findViewById<ViewGroup>(Material_R.id.buttonPanel).isVisible = false
            panel.findViewById<View>(Android_R.id.icon).isVisible = false
            baseBinding = bindingBuilder.inflate(inflater(displayContext))
            bindContent()
            panel.findViewById<ViewGroup>(Material_R.id.custom).addView(binding.root)
            setContentView(panel, ViewLayoutParams(widthMatchParent = true))
            val background = checkNotNull(material.background)
            if (background is MaterialShapeDrawable) {
                if (!useMaterial3) background.setCornerSize(15f.toPx(displayContext))
                background.elevation = window.decorView.elevation
            }
            val insets = MaterialDialogs.getDialogBackgroundInsets(
                context,
                AppCompat_R.attr.alertDialogStyle,
                Material_R.style.MaterialAlertDialog_MaterialComponents
            )
            window.setBackgroundDrawable(MaterialDialogs.insetDrawable(background, insets))
            window.decorView.setOnTouchListener(InsetDialogOnTouchListener(this, insets))
            setCancelable(isCancelable)
            setCanceledOnTouchOutside(isCancelable)
        }
    }

    private fun inflater(context: Context) = context.layoutInflater.cloneInContext(context).apply {
        // 直接构造模块控件，避免系统 LayoutInflater 的静态缓存持有模块类加载器
        factory2 = object : LayoutInflater.Factory2 {
            override fun onCreateView(parent: View?, name: String, context: Context, attrs: AttributeSet) = onCreateView(name, context, attrs)
            override fun onCreateView(name: String, context: Context, attrs: AttributeSet) = when (name) {
                classOf<AlertDialogLayout>().name -> AlertDialogLayout(context, attrs)
                classOf<ButtonBarLayout>().name -> ButtonBarLayout(context, attrs)
                classOf<DialogTitle>().name -> DialogTitle(context, attrs)
                classOf<NestedScrollView>().name -> NestedScrollView(context, attrs)
                else -> createView(name, context, attrs).also { view ->
                    check(view != null || '.' !in name || name.startsWith("android.")) { "Unsupported system dialog view $name" }
                }
            }
        }
    }
}