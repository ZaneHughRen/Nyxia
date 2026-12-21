package dev.nyxia.app.view.base

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.NestedScrollingParent3
import androidx.core.view.NestedScrollingParentHelper
import androidx.core.view.ViewCompat

/** A collapsed/expanded header that consumes vertical scroll before the content underneath. */
interface StickyHeaderHost {
    /** Returns the scroll delta consumed for this gesture, same sign as [dy]. */
    fun consumeStickyScroll(dy: Int, target: View): Int
    fun onStickyScrollStopped()
}

/**
 * ConstraintLayout that lets a large header collapse and expand with nested scrolling, so the
 * header and the scrolling content move together at gesture speed before the list scrolls.
 */
class StickyHeaderLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ConstraintLayout(context, attrs, defStyleAttr), NestedScrollingParent3 {

    private val parentHelper = NestedScrollingParentHelper(this)

    var stickyHost: StickyHeaderHost? = null

    override fun onStartNestedScroll(child: View, target: View, axes: Int, type: Int): Boolean =
        stickyHost != null && (axes and ViewCompat.SCROLL_AXIS_VERTICAL) != 0

    override fun onNestedScrollAccepted(child: View, target: View, axes: Int, type: Int) {
        parentHelper.onNestedScrollAccepted(child, target, axes, type)
    }

    override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray, type: Int) {
        if (dy == 0) return
        val host = stickyHost ?: return
        consumed[1] = host.consumeStickyScroll(dy, target)
    }

    override fun onNestedScroll(
        target: View, dxConsumed: Int, dyConsumed: Int,
        dxUnconsumed: Int, dyUnconsumed: Int, type: Int
    ) = Unit

    override fun onNestedScroll(
        target: View, dxConsumed: Int, dyConsumed: Int,
        dxUnconsumed: Int, dyUnconsumed: Int, type: Int, consumed: IntArray
    ) = Unit

    override fun onStopNestedScroll(target: View, type: Int) {
        parentHelper.onStopNestedScroll(target, type)
        // A fling can start before the touch scroll ends. Settle only after both finish.
        if (parentHelper.nestedScrollAxes and ViewCompat.SCROLL_AXIS_VERTICAL == 0) {
            stickyHost?.onStickyScrollStopped()
        }
    }

    override fun onNestedFling(target: View, velocityX: Float, velocityY: Float, consumed: Boolean): Boolean = false

    override fun onNestedPreFling(target: View, velocityX: Float, velocityY: Float): Boolean = false

    override fun getNestedScrollAxes(): Int = parentHelper.nestedScrollAxes

    override fun onStartNestedScroll(child: View, target: View, axes: Int): Boolean =
        onStartNestedScroll(child, target, axes, ViewCompat.TYPE_TOUCH)

    override fun onNestedScrollAccepted(child: View, target: View, axes: Int) =
        onNestedScrollAccepted(child, target, axes, ViewCompat.TYPE_TOUCH)

    override fun onStopNestedScroll(target: View) = onStopNestedScroll(target, ViewCompat.TYPE_TOUCH)

    override fun onNestedScroll(
        target: View, dxConsumed: Int, dyConsumed: Int, dxUnconsumed: Int, dyUnconsumed: Int
    ) = Unit

    override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray) =
        onNestedPreScroll(target, dx, dy, consumed, ViewCompat.TYPE_TOUCH)
}
