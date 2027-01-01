package dev.nyxia.app.view.apps

import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import android.util.Log
import android.view.View
import dev.nyxia.app.view.base.NyxiaMotion
import dev.nyxia.app.view.base.animationsEnabled

/**
 * Reorder callback for the app grid.
 *
 * [canMove] is evaluated on every gesture so a live search filter can veto reordering while
 * results are shown; [onMoveBlock] returns whether the adapter actually swapped the two items.
 */
class AppsTouchCallBack(
    private val canMove: () -> Boolean = { true },
    private val onMoveBlock: (from: Int, to: Int) -> Boolean
) : ItemTouchHelper.Callback() {

    companion object {
        private const val TAG = "AppsTouchCallBack"
    }

    override fun getMovementFlags(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder
    ): Int {
        return try {
            if (!canMove()) return makeMovementFlags(0, 0)
            makeMovementFlags(
                ItemTouchHelper.UP or ItemTouchHelper.DOWN or
                ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
                0
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error getting movement flags: ${e.message}")
            makeMovementFlags(0, 0)
        }
    }

    override fun onMove(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        target: RecyclerView.ViewHolder
    ): Boolean {
        return try {
            if (!canMove()) return false
            val fromPosition = viewHolder.bindingAdapterPosition
            val toPosition = target.bindingAdapterPosition
            if (fromPosition == RecyclerView.NO_POSITION || toPosition == RecyclerView.NO_POSITION) {
                Log.w(TAG, "Invalid positions: from=$fromPosition, to=$toPosition")
                false
            } else if (fromPosition == toPosition) {
                false
            } else {
                onMoveBlock(fromPosition, toPosition)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in onMove: ${e.message}")
            false
        }
    }

    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
    }

    override fun isLongPressDragEnabled(): Boolean {
        // Keep long-press available for popup menu interactions.
        return false
    }

    override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
        try {
            super.onSelectedChanged(viewHolder, actionState)
            if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
                val view = viewHolder?.itemView ?: return
                view.alpha = 0.86f
                if (view.context.animationsEnabled()) {
                    view.animate().cancel()
                    view.animate().scaleX(1.04f).scaleY(1.04f)
                        .setDuration(140L).setInterpolator(NyxiaMotion.settle).start()
                    view.translationZ = 6f * view.resources.displayMetrics.density
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in onSelectedChanged: ${e.message}")
        }
    }

    override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
        try {
            super.clearView(recyclerView, viewHolder)
            reset(viewHolder.itemView)
        } catch (e: Exception) {
            Log.e(TAG, "Error in clearView: ${e.message}")
        }
    }

    /** Drops any drag lift, including after an interrupted gesture or a recycled holder. */
    private fun reset(view: View) {
        view.animate().cancel()
        view.alpha = 1.0f
        view.scaleX = 1.0f
        view.scaleY = 1.0f
        view.translationZ = 0f
    }

    override fun canDropOver(
        recyclerView: RecyclerView,
        current: RecyclerView.ViewHolder,
        target: RecyclerView.ViewHolder
    ): Boolean {
        return try {
            canMove() && target.bindingAdapterPosition != RecyclerView.NO_POSITION
        } catch (e: Exception) {
            Log.e(TAG, "Error in canDropOver: ${e.message}")
            false
        }
    }
}
