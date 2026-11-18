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
@file:Suppress("DEPRECATION", "RestrictedApi", "InflateParams", "PrivateResource")

package com.fankes.apperrortracker.ui.dialog

import android.app.ActivityManager
import android.app.Dialog
import android.app.KeyguardManager
import android.content.Context
import android.content.res.Resources
import android.os.Handler
import android.os.PowerManager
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
import androidx.appcompat.widget.AppCompatTextView
import androidx.appcompat.widget.ButtonBarLayout
import androidx.appcompat.widget.DialogTitle
import androidx.constraintlayout.utils.widget.ImageFilterView
import androidx.core.content.getSystemService
import androidx.core.view.doOnAttach
import androidx.core.view.doOnDetach
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import com.fankes.apperrortracker.R
import com.fankes.apperrortracker.bean.ErrorDisplayBean
import com.fankes.apperrortracker.databinding.DiaErrorDisplayBinding
import com.fankes.apperrortracker.ui.widget.ItemLinearLayout
import com.google.android.material.dialog.InsetDialogOnTouchListener
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.dialog.MaterialDialogs
import com.google.android.material.shape.MaterialShapeDrawable
import com.highcapable.betterandroid.system.extension.utils.AndroidVersion
import com.highcapable.betterandroid.ui.extension.component.base.getColorCompat
import com.highcapable.betterandroid.ui.extension.component.base.toPx
import com.highcapable.betterandroid.ui.extension.view.ViewLayoutParams
import com.highcapable.betterandroid.ui.extension.view.inflateOrNull
import com.highcapable.betterandroid.ui.extension.view.layoutInflater
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.toClass
import com.highcapable.yukihookapi.hook.log.YLog
import java.util.concurrent.atomic.AtomicLong
import android.R as Android_R
import androidx.appcompat.R as AppCompat_R
import com.google.android.material.R as Material_R

/**
 * 在 system_server UI 线程显示异常弹窗
 * @param hostClassLoader 宿主类加载器
 */
class ErrorDisplayDialog(hostClassLoader: ClassLoader) {

    companion object {

        /** 防止误操作的延迟时间，单位毫秒 */
        private const val PREVENT_ACCIDENTAL_DELAY = 1000L

        /** 检查目标用户和屏幕是否仍能显示系统弹窗 */
        fun canShow(context: Context, userId: Int): Boolean {
            val currentUser = ActivityManager::class.resolve().firstMethod {
                name = "getCurrentUser"
                emptyParameters()
            }.invoke<Int>()
            return currentUser == userId && context.getSystemService<PowerManager>()?.isInteractive == true &&
                context.getSystemService<KeyguardManager>()?.isKeyguardLocked != true
        }
    }

    private val handler by lazy {
        Handler(checkNotNull("com.android.server.UiThread".toClass(hostClassLoader)
            .resolve()
            .firstMethod {
                name = "getHandler"
                emptyParameters()
            }.invoke<Handler>()).looper)
    }

    private val context by lazy {
        "android.app.ActivityThread".toClass().resolve().let { resolver ->
            val thread = checkNotNull(resolver.firstMethod {
                name = "currentActivityThread"
                emptyParameters()
            }.invoke())
            checkNotNull(thread.asResolver().firstMethod {
                name = "getSystemUiContext"
                emptyParameters()
            }.invoke<Context>())
        }
    }

    private val requestId = AtomicLong()
    private var dialog: Dialog? = null

    /**
     * 异常弹窗的操作
     */
    enum class Action { APP_INFO, CLOSE, REOPEN, REPORT, MUTE_UNTIL_UNLOCK, MUTE_UNTIL_RESTART }

    /** 提交展示请求，回调携带其有效性检查，供宿主线程执行前复查 */
    @Synchronized
    fun show(
        display: ErrorDisplayBean,
        resources: Resources,
        useMaterial3: Boolean,
        preventMisoperation: Boolean,
        isAllowed: () -> Boolean,
        onFailure: (() -> Boolean) -> Unit,
        onAction: (Action, () -> Boolean) -> Unit
    ) {
        val id = requestId.incrementAndGet()
        fun isCurrent() = requestId.get() == id && isAllowed()
        val scheduled = handler.post {
            if (!isCurrent()) return@post
            runCatching {
                dismissWindow()
                if (!canShow(context, display.userId)) return@post
                val windowDialog = createDialog(display, resources, useMaterial3, preventMisoperation) { action ->
                    runCatching {
                        if (dialog?.isShowing != true || !isCurrent()) return@runCatching
                        val allowed = canShow(context, display.userId)
                        dismissWindow()
                        if (allowed && action != Action.CLOSE) onAction(action, ::isCurrent)
                    }.onFailure { YLog.error("Cannot run crash dialog action", it) }
                }
                windowDialog.setOnDismissListener {
                    if (dialog === windowDialog) dialog = null
                }
                if (!isCurrent() || !canShow(context, display.userId)) return@post
                dialog = windowDialog
                windowDialog.show()
                if (!isCurrent()) dismissWindow()
            }.onFailure {
                dismissWindow()
                YLog.error("Cannot show system crash dialog", it)
                if (isCurrent()) onFailure(::isCurrent)
            }
        }
        if (!scheduled && isCurrent()) {
            YLog.error("Cannot enqueue system crash dialog")
            onFailure(::isCurrent)
        }
    }

    /** 作废待处理的展示和操作，并在窗口所属线程关闭弹窗 */
    @Synchronized
    fun dismiss() {
        requestId.incrementAndGet()
        handler.removeCallbacksAndMessages(null)
        handler.post { dismissWindow() }
    }

    private fun dismissWindow() {
        val active = dialog ?: return
        dialog = null
        runCatching { active.dismiss() }.onFailure { YLog.error("Cannot dismiss system crash dialog", it) }
    }

    private fun createDialog(
        display: ErrorDisplayBean,
        resources: Resources,
        useMaterial3: Boolean,
        preventMisoperation: Boolean,
        onAction: (Action) -> Unit
    ): Dialog {
        val style = if (useMaterial3) R.style.Theme_AppErrorTracker_SystemErrorDialog_Material3 else R.style.Theme_AppErrorTracker_SystemErrorDialog
        val theme = resources.newTheme().apply { applyStyle(style, true) }
        val displayContext = object : ContextThemeWrapper(context, theme) {
            override fun getResources() = resources
            override fun getAssets() = resources.assets
            override fun getClassLoader() = classOf<DiaErrorDisplayBinding>().classLoader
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
            setTitle(display.title)
            val panel = inflater(this.context).inflateOrNull(
                if (useMaterial3) Material_R.layout.m3_alert_dialog else Material_R.layout.mtrl_alert_dialog
            ) ?: error("Cannot inflate system error dialog layout.")
            panel.findViewById<TextView>(Material_R.id.alertTitle).text = display.title
            panel.findViewById<ViewGroup>(Material_R.id.contentPanel).isVisible = false
            panel.findViewById<ViewGroup>(Material_R.id.buttonPanel).isVisible = false
            panel.findViewById<View>(Android_R.id.icon).isVisible = false
            val binding = DiaErrorDisplayBinding.inflate(inflater(displayContext))
            binding.bind(display, useMaterial3, onAction)
            if (preventMisoperation) binding.preventAccidentalClicks()
            panel.findViewById<ViewGroup>(Material_R.id.custom).addView(binding.root)
            setContentView(panel, ViewLayoutParams(widthMatchParent = true))
            val background = checkNotNull(material.background)
            if (background is MaterialShapeDrawable) {
                if (!useMaterial3) background.setCornerSize(15f.toPx(displayContext))
                background.elevation = window.decorView.elevation
            }
            val insets = MaterialDialogs.getDialogBackgroundInsets(
                this.context,
                AppCompat_R.attr.alertDialogStyle,
                Material_R.style.MaterialAlertDialog_MaterialComponents
            )
            window.setBackgroundDrawable(MaterialDialogs.insetDrawable(background, insets))
            window.decorView.setOnTouchListener(InsetDialogOnTouchListener(this, insets))
            setCanceledOnTouchOutside(true)
        }
    }

    /** 设置异常弹窗内容并将操作交给窗口宿主处理 */
    private fun DiaErrorDisplayBinding.bind(display: ErrorDisplayBean, useMaterial3: Boolean, onAction: (Action) -> Unit) {
        val context = root.context
        if (useMaterial3 && AndroidVersion.isAtLeast(AndroidVersion.S)) {
            val color = context.getColorCompat(Android_R.color.system_accent1_600)
            arrayOf(
                appInfoIcon, closeAppIcon, reopenAppIcon,
                errorDetailIcon, mutedIfUnlockIcon, mutedIfRestartIcon
            ).forEach { it.setColorFilter(color) }
        }
        processNameText.isVisible = display.packageName != display.processName
        processNameText.text = context.getString(R.string.crash_process, display.processName)
        appInfoItem.isVisible = display.isShowAppInfoButton
        closeAppItem.isVisible = !display.isShowReopenButton && display.isShowCloseAppButton
        reopenAppItem.isVisible = display.isShowReopenButton
        appInfoItem.setOnClickListener { onAction(Action.APP_INFO) }
        closeAppItem.setOnClickListener { onAction(Action.CLOSE) }
        reopenAppItem.setOnClickListener { onAction(Action.REOPEN) }
        errorDetailItem.setOnClickListener { onAction(Action.REPORT) }
        mutedIfUnlockItem.setOnClickListener { onAction(Action.MUTE_UNTIL_UNLOCK) }
        mutedIfRestartItem.setOnClickListener { onAction(Action.MUTE_UNTIL_RESTART) }
    }

    private fun DiaErrorDisplayBinding.preventAccidentalClicks() {
        val items = arrayOf(appInfoItem, closeAppItem, reopenAppItem, errorDetailItem, mutedIfUnlockItem, mutedIfRestartItem)
        // 只暂停按钮点击，保留滚动、系统返回及弹窗外点击
        items.forEach { it.isClickable = false }
        root.doOnAttach { view ->
            val restoreClicks = Runnable { items.forEach { it.isClickable = true } }
            handler.postDelayed(restoreClicks, PREVENT_ACCIDENTAL_DELAY)
            view.doOnDetach { handler.removeCallbacks(restoreClicks) }
        }
    }

    private fun inflater(context: Context) = context.layoutInflater.cloneInContext(context).apply {
        // 直接构造模块控件，避免系统 LayoutInflater 的静态缓存持有模块类加载器
        factory2 = object : LayoutInflater.Factory2 {
            override fun onCreateView(parent: View?, name: String, context: Context, attrs: AttributeSet) =
                onCreateView(name, context, attrs)

            override fun onCreateView(name: String, context: Context, attrs: AttributeSet): View? = when (name) {
                classOf<AlertDialogLayout>().name -> AlertDialogLayout(context, attrs)
                classOf<AppCompatTextView>().name -> AppCompatTextView(context, attrs)
                classOf<ButtonBarLayout>().name -> ButtonBarLayout(context, attrs)
                classOf<DialogTitle>().name -> DialogTitle(context, attrs)
                classOf<ImageFilterView>().name -> ImageFilterView(context, attrs)
                classOf<ItemLinearLayout>().name -> ItemLinearLayout(context, attrs)
                classOf<NestedScrollView>().name -> NestedScrollView(context, attrs)
                else -> {
                    check('.' !in name || name.startsWith("android.")) { "Unsupported crash dialog view $name" }
                    null
                }
            }
        }
    }
}