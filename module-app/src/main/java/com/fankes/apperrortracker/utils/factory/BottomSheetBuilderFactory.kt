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
 * This file is created by fankes on 2026/11/25.
 */
@file:Suppress("unused")

package com.fankes.apperrortracker.utils.factory

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.core.view.marginBottom
import androidx.core.view.marginLeft
import androidx.core.view.marginRight
import androidx.core.view.marginTop
import androidx.core.view.updateLayoutParams
import androidx.core.view.updateMarginsRelative
import androidx.viewbinding.ViewBinding
import com.fankes.apperrortracker.databinding.BaseBottomSheetBinding
import com.google.android.material.R
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.highcapable.betterandroid.ui.extension.binding.ViewBinding
import com.highcapable.betterandroid.ui.extension.component.DefaultLifecycleObserver
import com.highcapable.betterandroid.ui.extension.component.OnBackPressedCallback
import com.highcapable.betterandroid.ui.extension.component.base.toPx
import com.highcapable.betterandroid.ui.extension.component.lifecycleOwner
import com.highcapable.betterandroid.ui.extension.insets.factory.handleOnWindowInsetsChanged
import com.highcapable.betterandroid.ui.extension.insets.factory.removeWindowInsetsListener
import com.highcapable.betterandroid.ui.extension.insets.factory.setInsetsPadding
import com.highcapable.betterandroid.ui.extension.view.animate
import com.highcapable.betterandroid.ui.extension.view.firstChild
import com.highcapable.betterandroid.ui.extension.view.parent
import com.highcapable.betterandroid.ui.extension.view.tooltipTextCompat
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.YukiHook

/**
 * 构造带固定滚动内容区的底部面板
 * @param initiate 面板方法体
 */
inline fun <reified VB : ViewBinding> Context.showBottomSheet(initiate: BottomSheetBuilder<VB>.() -> Unit) =
    BottomSheetBuilder(this, classOf<VB>()).apply(initiate).apply { show() }

/**
 * 底部面板构造器，标题与两个操作按钮固定在滚动内容上方
 * @param context 当前实例
 * @param bindingClass 内容布局的绑定类型
 */
class BottomSheetBuilder<VB : ViewBinding>(val context: Context, bindingClass: Class<VB>) {

    private companion object {
        const val ANIMATION_DURATION_MS = 250L
        const val HORIZONTAL_MARGIN_RATIO = 0.04f
    }

    private val sheet = object : BottomSheetDialog(context) {

        override fun cancel() = close(cancelled = true)

        /** 在离场结束后分发取消监听并关闭窗口 */
        fun finishCancel() = super.cancel()
    }

    private val owner = context.lifecycleOwner
    private val baseBinding = BaseBottomSheetBinding.inflate(sheet.layoutInflater)

    private var onShow: (() -> Unit)? = null
    private var onCancel: (() -> Unit)? = null
    private var onDismiss: (() -> Unit)? = null
    private var onClosing: (() -> Unit)? = null
    private var onHeightChanged: ((Int) -> Unit)? = null

    private var isCancelable = true
    private var isClosed = false
    private var isClosing = false
    private var isCancelled = false
    private var dimAmount = 0f
    private var lastHeight = -1

    private val backCallback = OnBackPressedCallback { if (isCancelable) cancel() }
    private val heightListener = View.OnLayoutChangeListener { bottomSheet, _, _, _, _, _, _, _, _ ->
        bottomSheet.doOnPreDraw { updateWidth(sheet.behavior.calculateSlideOffset()) }
        notifyHeightChanged()
    }
    private val contentListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updatePeekHeight() }
    private val lifecycleObserver = DefaultLifecycleObserver(
        onDestroy = {
            sheet.dismiss()
        }
    )
    private val dragCallback = object : BottomSheetBehavior.BottomSheetCallback() {

        override fun onStateChanged(bottomSheet: View, newState: Int) {
            baseBinding.dragHandle.isActivated = newState == BottomSheetBehavior.STATE_DRAGGING
            notifyHeightChanged()
            if (isCloseRequested && newState != BottomSheetBehavior.STATE_DRAGGING && newState != BottomSheetBehavior.STATE_SETTLING)
                close(isCancelled)
        }

        override fun onSlide(bottomSheet: View, slideOffset: Float) {
            updateWidth(slideOffset)
            // 首次定位期间面板不可见，不能提前把遮罩更新到停靠位置的亮度
            if (bottomSheet.alpha > 0f && !isClosing)
                sheet.window?.setDimAmount(dimAmount * (1f + slideOffset).coerceIn(0f, 1f))
            notifyHeightChanged()
        }
    }

    /** 内容布局绑定，只填入固定的滚动容器 */
    val binding = ViewBinding(bindingClass).inflate(sheet.layoutInflater, baseBinding.contentScroll, true)

    /** 靠近标题的操作按钮 */
    val firstAction = Action(baseBinding.firstAction)

    /** 靠近右侧边缘的操作按钮 */
    val secondAction = Action(baseBinding.secondAction)

    /** 固定滚动容器，可用于定位内容，不替换其布局 */
    val contentScroll get() = baseBinding.contentScroll

    /** 面板是否正在显示，包含入场及离场阶段 */
    val isShowing get() = sheet.isShowing

    /** 面板是否已请求关闭 */
    var isCloseRequested = false
        private set

    /** 面板标题 */
    var title: CharSequence
        get() = baseBinding.titleText.text
        set(value) {
            baseBinding.titleText.text = value
        }

    init {
        if (YukiHook.Status.isHostEnvironment) error("This bottom sheet is not allowed to created in Xposed environment")
    }

    /** 禁止通过返回、外部点击或拖动取消面板 */
    fun noCancelable() {
        isCancelable = false
        sheet.setCancelable(false)
        sheet.behavior.isDraggable = false
    }

    /** 禁止点击面板外部取消，仍允许返回或拖动取消 */
    fun noCancelableOnTouchOutside() = sheet.setCanceledOnTouchOutside(false)

    /** 设置显示监听，在窗口显示并安装入场布局后回调 */
    fun onShow(callback: () -> Unit) {
        onShow = callback
    }

    /** 设置取消监听，主动 dismiss 不触发此监听 */
    fun onCancel(callback: () -> Unit) {
        onCancel = callback
    }

    /** 设置关闭监听，所有关闭途径均触发 */
    fun onDismiss(callback: () -> Unit) {
        onDismiss = callback
    }

    /** 设置开始关闭监听，可在离场前停止内容异步任务 */
    fun onClosing(callback: () -> Unit) {
        onClosing = callback
    }

    /** 设置可见高度改变监听，单位为 px，包含拖动及离场动画 */
    fun onHeightChanged(callback: (Int) -> Unit) {
        onHeightChanged = callback
    }

    /** 取消面板，离场结束后触发取消与关闭监听 */
    fun cancel() = close(cancelled = true)

    /** 关闭面板，不触发取消监听 */
    fun dismiss() = close(cancelled = false)

    /** 显示面板，每个构造器仅显示一次 */
    fun show() {
        check(!sheet.isShowing && !isClosed) { "This bottom sheet has already been shown" }
        sheet.setContentView(baseBinding.root)
        // 键盘由滚动内容底部留白避让，不按键盘高度整体抬升面板
        baseBinding.contentScroll.handleOnWindowInsetsChanged(animated = true, requestApplyOnLayout = true) { scroll, insets ->
            // Material 的左右 margin 已避让系统栏，标题与内容只补剩余安全间距
            baseBinding.root.setInsetsPadding(insets.safeDrawing - insets.systemBars, vertical = false)
            scroll.setInsetsPadding(insets.safeDrawing, left = false, top = false, right = false)
            if (scroll.isLaidOut) updatePeekHeight()
        }
        sheet.window?.apply {
            dimAmount = attributes.dimAmount
            setDimAmount(0f)
            setWindowAnimations(0)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        }
        sheet.behavior.apply {
            addBottomSheetCallback(dragCallback)
            // 宽度随窗口比例变化，不受主题的固定最大宽度限制
            maxWidth = -1
            skipCollapsed = false
            state = BottomSheetBehavior.STATE_COLLAPSED
        }
        // OnShow 异步通知可能晚于首帧，完成入场定位前不绘制面板
        baseBinding.root.parent().alpha = 0f
        sheet.setOnShowListener {
            sheet.onBackPressedDispatcher.addCallback(sheet, backCallback)
            baseBinding.root.parent().let { bottomSheet ->
                bottomSheet.addOnLayoutChangeListener(heightListener)
                updateWidth(sheet.behavior.calculateSlideOffset())
                // 先让 Behavior 按内容计算停靠高度，再恢复满高容器以允许向上展开
                bottomSheet.updateLayoutParams { height = ViewGroup.LayoutParams.WRAP_CONTENT }
                bottomSheet.doOnPreDraw {
                    if (!isClosed && !isCloseRequested) {
                        updatePeekHeight()
                        baseBinding.contentScroll.addOnLayoutChangeListener(contentListener)
                        baseBinding.contentScroll.firstChild.addOnLayoutChangeListener(contentListener)
                        bottomSheet.updateLayoutParams { height = ViewGroup.LayoutParams.MATCH_PARENT }
                        bottomSheet.doOnPreDraw {
                            if (!isClosed && !isCloseRequested) {
                                // 保留 Behavior 的停靠位置，用位移动画控制首次滑入时长
                                bottomSheet.translationY = (bottomSheet.parent().height - bottomSheet.top).toFloat()
                                sheet.window?.setDimAmount(0f)
                                bottomSheet.alpha = 1f
                                val wasDraggable = sheet.behavior.isDraggable
                                sheet.behavior.isDraggable = false
                                bottomSheet.animate {
                                    duration = ANIMATION_DURATION_MS
                                    interpolator = AccelerateDecelerateInterpolator()
                                    translationY(0f)
                                    setUpdateListener {
                                        sheet.window?.setDimAmount(dimAmount * it.animatedFraction)
                                        notifyHeightChanged()
                                    }
                                    withEndAction { sheet.behavior.isDraggable = wasDraggable }
                                }
                                notifyHeightChanged()
                            }
                        }
                    }
                }
            }
            onShow?.invoke()
        }
        sheet.setOnCancelListener { onCancel?.invoke() }
        sheet.setOnDismissListener {
            release()
            onDismiss?.invoke()
        }
        owner?.lifecycle?.addObserver(lifecycleObserver)
        sheet.show()
    }

    private fun close(cancelled: Boolean) {
        if (isClosed || isClosing || !sheet.isShowing) return
        if (!isCloseRequested) {
            isCloseRequested = true
            isCancelled = cancelled
            onClosing?.invoke()
        }
        val behavior = sheet.behavior
        if (behavior.state == BottomSheetBehavior.STATE_HIDDEN) {
            finishClose()
            return
        }
        // 等待拖动和回弹结束，避免 Behavior 的位移与离场动画叠加
        if (behavior.state == BottomSheetBehavior.STATE_DRAGGING || behavior.state == BottomSheetBehavior.STATE_SETTLING) return
        val bottomSheet = baseBinding.root.parent()
        val parent = bottomSheet.parent()
        isClosing = true
        sheet.setCancelable(false)
        behavior.isDraggable = false
        val initialDimAmount = sheet.window?.attributes?.dimAmount ?: 0f
        bottomSheet.animate {
            duration = ANIMATION_DURATION_MS
            interpolator = AccelerateDecelerateInterpolator()
            translationY((parent.height - bottomSheet.top).toFloat())
            setUpdateListener {
                sheet.window?.setDimAmount(initialDimAmount * (1f - it.animatedFraction))
                notifyHeightChanged()
            }
            withEndAction { finishClose() }
        }
    }

    private fun finishClose() {
        if (isCancelled) sheet.finishCancel() else sheet.dismiss()
    }

    private fun updatePeekHeight() {
        if (isClosed || isCloseRequested) return
        val scroll = baseBinding.contentScroll
        val content = scroll.firstChild
        val parent = baseBinding.root.parent().parent()
        // 满高外壳用于展开，停靠高度由内容与滚动区留白决定
        // 按窗口短边限制停靠高度，避免横屏时原生宽高比公式把内容区压到标题以下
        val contentHeight = scroll.top + scroll.paddingTop + content.measuredHeight + content.marginTop + content.marginBottom + scroll.paddingBottom

        @Suppress("PrivateResource")
        val maxPeekHeight = maxOf(context.resources.getDimensionPixelSize(R.dimen.design_bottom_sheet_peek_height_min), parent.height - minOf(parent.width, parent.height) * 9 / 16)
        sheet.behavior.peekHeight = minOf(contentHeight, maxPeekHeight)
    }

    private fun updateWidth(slideOffset: Float) {
        if (isClosed || isCloseRequested) return
        val bottomSheet = baseBinding.root.parent()
        // 只使用 Behavior 定位完成后的进度，布局中的临时 top=0 不代表已展开
        // Material 用左右 margin 避让系统栏，比例留白通过实际宽度控制，避免被 Insets 覆盖
        val parentWidth = bottomSheet.parent().width
        val margin = (parentWidth * HORIZONTAL_MARGIN_RATIO * (1f - slideOffset.coerceIn(0f, 1f))).toInt()
        val width = (parentWidth - bottomSheet.marginLeft - bottomSheet.marginRight - margin * 2).coerceAtLeast(0)
        if (bottomSheet.layoutParams.width != width) bottomSheet.updateLayoutParams { this.width = width }
    }

    private fun notifyHeightChanged() {
        val bottomSheet = baseBinding.root.parent()
        val parent = bottomSheet.parent()
        val height = (parent.height - bottomSheet.top - bottomSheet.translationY).toInt().coerceIn(0, bottomSheet.height)
        // 滚动区只占面板当前可见部分，不能延伸到屏幕下方
        if (bottomSheet.alpha > 0f && !isCloseRequested) {
            val contentHeight = (height - bottomSheet.paddingTop - bottomSheet.paddingBottom).coerceAtLeast(0)
            if (baseBinding.root.layoutParams.height != contentHeight) baseBinding.root.updateLayoutParams { this.height = contentHeight }
        }
        if (height == lastHeight) return
        lastHeight = height
        onHeightChanged?.invoke(height)
    }

    private fun release() {
        if (isClosed) return
        isClosed = true
        owner?.lifecycle?.removeObserver(lifecycleObserver)
        sheet.behavior.removeBottomSheetCallback(dragCallback)
        backCallback.remove()
        firstAction.release()
        secondAction.release()
        baseBinding.root.parent().apply {
            removeOnLayoutChangeListener(heightListener)
            animate().setUpdateListener(null).cancel()
        }
        baseBinding.contentScroll.removeOnLayoutChangeListener(contentListener)
        baseBinding.contentScroll.firstChild.removeOnLayoutChangeListener(contentListener)
        baseBinding.contentScroll.removeWindowInsetsListener()
    }

    /**
     * 标题栏操作按钮，不自动关闭面板
     */
    class Action(private val view: ImageView) {

        /** 图标资源 */
        var icon = 0
            set(value) {
                field = value
                view.setImageResource(value)
            }

        /** 无障碍与长按提示文本 */
        var description: CharSequence = ""
            set(value) {
                field = value
                view.contentDescription = value
                view.tooltipTextCompat = value
            }

        /** 目标显示状态，淡出期间已禁止点击 */
        var isVisible = false
            private set

        init {
            view.isEnabled = false
            view.alpha = 0f
        }

        /** 设置相对边距，单位为 dp，支持负值 */
        fun setMargins(start: Int = 0, top: Int = 0, end: Int = 0, bottom: Int = 0) =
            view.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                updateMarginsRelative(start.toPx(view.context), top.toPx(view.context), end.toPx(view.context), bottom.toPx(view.context))
            }

        /** 设置点击回调 */
        fun onClick(callback: () -> Unit) = view.setOnClickListener { callback() }

        /** 显示或隐藏按钮，可关闭淡入淡出动画 */
        fun setVisible(visible: Boolean, animated: Boolean = true) {
            // 按目标状态去重，淡出期间重复隐藏不会重启动画
            if (isVisible == visible) return
            isVisible = visible
            view.animate().cancel()
            view.isEnabled = visible
            if (!animated || !view.parent().isLaidOut) {
                view.isVisible = visible
                view.alpha = if (visible) 1f else 0f
                return
            }
            if (visible) view.isVisible = true
            view.animate {
                duration = 200L
                alpha(if (visible) 1f else 0f)
                withEndAction { view.isVisible = visible }
            }
        }

        /** 停止按钮动画 */
        fun release() = view.animate().cancel()
    }
}