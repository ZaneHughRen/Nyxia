package dev.nyxia.app.view.apps

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import cbfg.rvadapter.RVHolder
import cbfg.rvadapter.RVHolderFactory
import dev.nyxia.app.R
import dev.nyxia.app.bean.AppInfo
import dev.nyxia.app.databinding.ItemAppBinding
import dev.nyxia.app.view.base.NyxiaMotion
import dev.nyxia.app.view.base.SquircleIconDrawable
import dev.nyxia.app.view.base.animationsEnabled

class AppsAdapter(
    private val isFrozen: ((AppInfo) -> Boolean)? = null
) : RVHolderFactory() {

    companion object {
        private const val TAG = "AppsAdapter"
        private const val MAX_ICON_SIZE = 144
        private val DEFAULT_ICON_COLOR = Color.parseColor("#CCCCCC")
    }

    override fun createViewHolder(parent: ViewGroup?, viewType: Int, item: Any): RVHolder<out Any> {
        return try {
            AppsVH(inflate(R.layout.item_app, parent), isFrozen)
        } catch (e: Exception) {
            Log.e(TAG, "Error creating ViewHolder: ${e.message}")
            FallbackAppsVH(inflate(R.layout.item_app, parent))
        }
    }

    class AppsVH(itemView: View, private val isFrozen: ((AppInfo) -> Boolean)?) :
        RVHolder<AppInfo>(itemView) {
        val binding = ItemAppBinding.bind(itemView)

        private var boundIcon: Drawable? = null
        private var boundPackage: String? = null
        private var boundItem: AppInfo? = null
        private var boundFrozen: Boolean? = null

        init {
            try {
                binding.icon.scaleType = ImageView.ScaleType.CENTER_CROP
                attachPressFeedback()
                itemView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {
                        // Cached holders reattach without a new bind; bring the badge up to date.
                        boundItem?.let { refreshFrozen(it) }
                    }

                    override fun onViewDetachedFromWindow(v: View) {
                        v.animate().cancel()
                        v.scaleX = 1f
                        v.scaleY = 1f
                    }
                })
            } catch (e: Exception) {
                Log.e(TAG, "Error initializing ViewHolder: ${e.message}")
            }
        }

        override fun setContent(item: AppInfo, isSelected: Boolean, payload: Any?) {
            try {
                // A recycled or rebound holder must never keep drag lift, pressed scale or alpha.
                itemView.animate().cancel()
                itemView.alpha = 1f
                itemView.scaleX = 1f
                itemView.scaleY = 1f
                itemView.translationZ = 0f
                boundItem = item

                if (boundPackage != item.packageName || boundIcon !== item.icon) {
                    setIconSafely(item.icon, item.packageName)
                    boundIcon = item.icon
                    boundPackage = item.packageName
                }

                val name = item.name ?: binding.name.context.getString(R.string.unknown_app)
                binding.name.text = name
                binding.cornerLabel.visibility = if (item.isXpModule) View.VISIBLE else View.INVISIBLE

                val frozen = frozenState(item)
                if (frozen != boundFrozen) applyFrozen(frozen)
                bindContentDescription(name, frozen)
            } catch (e: Exception) {
                Log.e(TAG, "Error setting content for ${item.packageName}: ${e.message}")
                setSafeDefaults()
            }
        }

        /** Updates only the freeze badge; returns whether anything changed. */
        fun refreshFrozen(item: AppInfo): Boolean {
            return try {
                val frozen = frozenState(item)
                if (frozen == boundFrozen) return false
                applyFrozen(frozen)
                val name = item.name ?: binding.name.context.getString(R.string.unknown_app)
                bindContentDescription(name, frozen)
                true
            } catch (e: Exception) {
                Log.e(TAG, "Error refreshing frozen state for ${item.packageName}: ${e.message}")
                false
            }
        }

        private fun bindContentDescription(name: String, frozen: Boolean) {
            binding.root.contentDescription = if (frozen) {
                binding.root.context.getString(R.string.apps_sheet_frozen) + ", " + name
            } else {
                name
            }
        }

        internal fun frozenState(item: AppInfo): Boolean = try {
            isFrozen?.invoke(item) == true
        } catch (e: Exception) {
            false
        }

        private fun applyFrozen(frozen: Boolean) {
            boundFrozen = frozen
            binding.iconBadge.visibility = if (frozen) View.VISIBLE else View.GONE
        }

        private fun attachPressFeedback() {
            itemView.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> if (v.context.animationsEnabled()) {
                        v.animate().cancel()
                        v.animate().scaleX(0.94f).scaleY(0.94f)
                            .setDuration(90L).setInterpolator(NyxiaMotion.settle).start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (v.context.animationsEnabled()) {
                        v.animate().cancel()
                        v.animate().scaleX(1f).scaleY(1f)
                            .setDuration(220L).setInterpolator(NyxiaMotion.rebound).start()
                    } else {
                        v.scaleX = 1f
                        v.scaleY = 1f
                    }
                }
                false
            }
        }

        private fun setIconSafely(icon: Drawable?, packageName: String) {
            try {
                if (icon != null) {
                    val optimizedIcon = optimizeIcon(icon)
                    val roundedIcon = if (optimizedIcon is SquircleIconDrawable) optimizedIcon
                        else SquircleIconDrawable(optimizedIcon)
                    binding.icon.setImageDrawable(roundedIcon)
                } else {
                    val fallback = SquircleIconDrawable(createDefaultIcon())
                    binding.icon.setImageDrawable(fallback)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to set icon for $packageName: ${e.message}")
                binding.icon.setImageDrawable(SquircleIconDrawable(createDefaultIcon()))
            }
        }

        private fun optimizeIcon(icon: Drawable): Drawable {
            return try {
                if (icon is BitmapDrawable) {
                    val bitmap = icon.bitmap
                    if (bitmap.width > MAX_ICON_SIZE || bitmap.height > MAX_ICON_SIZE) {
                        val scaledBitmap = Bitmap.createScaledBitmap(
                            bitmap, MAX_ICON_SIZE, MAX_ICON_SIZE, true
                        )
                        BitmapDrawable(itemView.resources, scaledBitmap)
                    } else {
                        icon
                    }
                } else {
                    icon
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error optimizing icon: ${e.message}")
                icon
            }
        }

        private fun createDefaultIcon(): Drawable {
            return try {
                ColorDrawable(DEFAULT_ICON_COLOR)
            } catch (e: Exception) {
                Log.w(TAG, "Error creating default icon: ${e.message}")
                ColorDrawable(Color.GRAY)
            }
        }

        private fun setSafeDefaults() {
            try {
                boundIcon = null
                boundPackage = null
                binding.icon.setImageDrawable(SquircleIconDrawable(createDefaultIcon()))
                binding.name.text = binding.name.context.getString(R.string.unknown_app)
                binding.cornerLabel.visibility = View.INVISIBLE
                applyFrozen(false)
            } catch (e: Exception) {
                Log.e(TAG, "Error setting safe defaults: ${e.message}")
            }
        }
    }

    class FallbackAppsVH(itemView: View) : RVHolder<AppInfo>(itemView) {
        val binding = ItemAppBinding.bind(itemView)

        override fun setContent(item: AppInfo, isSelected: Boolean, payload: Any?) {
            try {
                binding.icon.setImageDrawable(SquircleIconDrawable(ColorDrawable(DEFAULT_ICON_COLOR)))
                binding.name.text = item.name ?: binding.name.context.getString(R.string.unknown_app)
                binding.cornerLabel.visibility = View.INVISIBLE
                binding.iconBadge.visibility = View.GONE
                binding.root.contentDescription = binding.name.text
            } catch (e: Exception) {
                Log.e(TAG, "Error in fallback ViewHolder: ${e.message}")
            }
        }
    }
}
