package com.hailnext.app.ui.home

import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.graphics.createBitmap
import androidx.recyclerview.widget.RecyclerView
import com.hailnext.app.R
import kotlin.math.hypot

/**
 * Enables Nova-style hold-and-drag gestures on [recyclerView] to create or populate
 * Home folders while preserving quick tap-to-launch and stationary long-press menus.
 */
class HomeDragFolderHelper(
    private val recyclerView: RecyclerView,
    private val overlayContainer: FrameLayout,
    private val swipeRefreshLayout: View,
    private val canStartDrag: () -> Boolean,
    private val setPagerSwipeEnabled: (Boolean) -> Unit,
    private val currentItemAt: (Int) -> HomeItem?,
    private val onStationaryLongClick: (HomeItem) -> Unit,
    private val onDropToCreateFolder: (dragged: HomeItem, target: HomeItem) -> Unit,
    private val onDropIntoFolder: (dragged: HomeItem, folder: HomeItem.Folder) -> Unit
) : RecyclerView.OnItemTouchListener {

    private val handler = Handler(Looper.getMainLooper())
    private val density = recyclerView.resources.displayMetrics.density
    private val dragSlop = maxOf(ViewConfiguration.get(recyclerView.context).scaledTouchSlop.toFloat(), 12f * density)
    private val edgeZonePx = 48f * density
    private val scrollStepPx = (8f * density).toInt().coerceAtLeast(4)

    private var downX = 0f
    private var downY = 0f
    private var lastMoveX = 0f
    private var lastMoveY = 0f
    private var offsetX = 0f
    private var offsetY = 0f

    private var armed = false
    private var dragging = false
    private var touchedChild: View? = null
    private var touchedItem: HomeItem? = null
    private var hoveredChild: View? = null
    private var hoveredItem: HomeItem? = null
    private var floatingView: ImageView? = null
    private var dragViewSize = 0

    private val armRunnable = Runnable {
        val child = touchedChild ?: return@Runnable
        if (!child.isAttachedToWindow) return@Runnable
        armed = true
        child.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        child.animate().scaleX(1.08f).scaleY(1.08f).setDuration(80L).start()
        if (canStartDrag()) {
            recyclerView.parent?.requestDisallowInterceptTouchEvent(true)
            swipeRefreshLayout.isEnabled = false
            setPagerSwipeEnabled(false)
        }
        handler.postDelayed(stationaryMenuRunnable, STATIONARY_EXTRA_MS)
    }

    private val stationaryMenuRunnable = Runnable {
        if (armed && !dragging) {
            val target = touchedItem
            reset()
            if (target != null) onStationaryLongClick(target)
        }
    }

    private val autoScrollRunnable = object : Runnable {
        override fun run() {
            if (!dragging) return
            val h = recyclerView.height
            var dy = 0
            if (lastMoveY > h - edgeZonePx && recyclerView.canScrollVertically(1)) {
                dy = scrollStepPx
            } else if (lastMoveY < edgeZonePx && recyclerView.canScrollVertically(-1)) {
                dy = -scrollStepPx
            }
            if (dy != 0) {
                recyclerView.scrollBy(0, dy)
                updateHoveredTarget(lastMoveX, lastMoveY)
            }
            handler.postDelayed(this, 16L)
        }
    }

    override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                reset()
                if (e.pointerCount > 1) return false
                val child = rv.findChildViewUnder(e.x, e.y) ?: return false
                val pos = rv.getChildAdapterPosition(child)
                if (pos == RecyclerView.NO_POSITION) return false
                val item = currentItemAt(pos) ?: return false

                downX = e.x
                downY = e.y
                lastMoveX = e.x
                lastMoveY = e.y
                touchedChild = child
                touchedItem = item
                handler.postDelayed(armRunnable, ARM_DELAY_MS)
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                if (e.pointerCount > 1) {
                    reset()
                    return false
                }
                val dist = hypot(e.x - downX, e.y - downY)
                if (!armed) {
                    if (dist > dragSlop) reset()
                    return false
                }
                if (dragging) return true
                if (dist > dragSlop) {
                    if (!canStartDrag()) {
                        reset()
                        return false
                    }
                    handler.removeCallbacks(stationaryMenuRunnable)
                    startDragging(e.x, e.y)
                    return true
                }
                return false
            }

            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    finishDrag(commit = true)
                    return true
                }
                if (armed) {
                    val target = touchedItem
                    reset()
                    if (target != null) onStationaryLongClick(target)
                    return true
                }
                reset()
                return false
            }

            MotionEvent.ACTION_CANCEL -> {
                val wasDragging = dragging
                reset()
                return wasDragging
            }
        }
        return false
    }

    override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
        if (!dragging) return
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                lastMoveX = e.x
                lastMoveY = e.y
                updateFloatingPosition(e.x, e.y)
                updateHoveredTarget(e.x, e.y)
            }

            MotionEvent.ACTION_UP -> finishDrag(commit = true)
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_UP -> finishDrag(commit = false)
        }
    }

    override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept && !armed && !dragging) reset()
    }

    private fun startDragging(x: Float, y: Float) {
        val child = touchedChild ?: return
        val iconView = child.findViewById<ImageView>(R.id.app_icon) ?: return
        if (iconView.width <= 0 || iconView.height <= 0) return

        dragging = true
        lastMoveX = x
        lastMoveY = y

        val bmp = createBitmap(iconView.width, iconView.height)
        Canvas(bmp).also { canvas -> iconView.draw(canvas) }
        dragViewSize = iconView.width

        val rvLoc = IntArray(2)
        val rootLoc = IntArray(2)
        recyclerView.getLocationInWindow(rvLoc)
        overlayContainer.getLocationInWindow(rootLoc)
        offsetX = (rvLoc[0] - rootLoc[0]).toFloat()
        offsetY = (rvLoc[1] - rootLoc[1]).toFloat()

        val preview = ImageView(recyclerView.context).apply {
            setImageBitmap(bmp)
            layoutParams = FrameLayout.LayoutParams(dragViewSize, dragViewSize)
            scaleX = 1.18f
            scaleY = 1.18f
            alpha = 0.92f
            elevation = 14f * density
        }
        overlayContainer.addView(preview)
        floatingView = preview
        child.animate().cancel()
        child.scaleX = 1f
        child.scaleY = 1f
        child.alpha = 0.28f
        updateFloatingPosition(x, y)
        handler.postDelayed(autoScrollRunnable, 16L)
    }

    private fun updateFloatingPosition(x: Float, y: Float) {
        floatingView?.apply {
            translationX = x + offsetX - dragViewSize / 2f
            translationY = y + offsetY - dragViewSize / 2f
        }
    }

    private fun updateHoveredTarget(x: Float, y: Float) {
        val sourceId = touchedItem?.stableId
        var matchedChild: View? = null
        var matchedItem: HomeItem? = null

        for (i in 0 until recyclerView.childCount) {
            val child = recyclerView.getChildAt(i)
            if (child === touchedChild) continue
            val insetX = child.width * 0.1f
            if (x < child.left + insetX || x > child.right - insetX || y < child.top || y > child.bottom) {
                continue
            }
            val pos = recyclerView.getChildAdapterPosition(child)
            if (pos == RecyclerView.NO_POSITION) continue
            val candidate = currentItemAt(pos) ?: continue
            if (candidate.stableId == sourceId) continue
            if (touchedItem is HomeItem.Folder && candidate is HomeItem.Folder) continue
            matchedChild = child
            matchedItem = candidate
            break
        }

        if (matchedChild !== hoveredChild) {
            hoveredChild?.let { prev ->
                prev.animate().scaleX(1f).scaleY(1f).setDuration(80L).start()
                prev.setBackgroundResource(0)
            }
            matchedChild?.let { next ->
                next.setBackgroundResource(R.drawable.bg_home_folder_drop)
                next.animate().scaleX(1.10f).scaleY(1.10f).setDuration(80L).start()
                next.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            hoveredChild = matchedChild
        }
        hoveredItem = matchedItem
    }

    private fun finishDrag(commit: Boolean) {
        val dragged = touchedItem
        val target = hoveredItem
        reset()
        if (!commit || dragged == null || target == null) return
        when {
            target is HomeItem.Folder && dragged !is HomeItem.Folder -> onDropIntoFolder(dragged, target)
            dragged is HomeItem.Folder && target !is HomeItem.Folder -> onDropIntoFolder(target, dragged)
            dragged !is HomeItem.Folder && target !is HomeItem.Folder -> onDropToCreateFolder(dragged, target)
        }
    }

    fun reset() {
        handler.removeCallbacks(armRunnable)
        handler.removeCallbacks(stationaryMenuRunnable)
        handler.removeCallbacks(autoScrollRunnable)

        floatingView?.let { overlayContainer.removeView(it) }
        floatingView = null

        hoveredChild?.let { child ->
            child.animate().cancel()
            child.scaleX = 1f
            child.scaleY = 1f
            child.setBackgroundResource(0)
        }
        hoveredChild = null
        hoveredItem = null

        touchedChild?.let { child ->
            child.animate().cancel()
            child.scaleX = 1f
            child.scaleY = 1f
            child.alpha = 1f
        }
        touchedChild = null
        touchedItem = null

        if (armed || dragging) {
            swipeRefreshLayout.isEnabled = true
            setPagerSwipeEnabled(true)
            recyclerView.parent?.requestDisallowInterceptTouchEvent(false)
        }
        armed = false
        dragging = false
    }

    companion object {
        private const val ARM_DELAY_MS = 300L
        private const val STATIONARY_EXTRA_MS = 380L
    }
}
