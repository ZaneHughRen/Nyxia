package dev.nyxia.app.view.main

import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import dev.nyxia.app.view.apps.AppsFragment

/**
 * Pages are keyed by space id instead of position, so inserting, deleting or reordering spaces
 * keeps each page bound to its own space and restored fragments stay attached to the same id.
 */
class ViewPagerAdapter(appCompatActivity: AppCompatActivity) : FragmentStateAdapter(appCompatActivity) {

    private var spaceIds: List<Int> = emptyList()

    fun replaceData(ids: List<Int>) {
        spaceIds = ids.toList()
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = spaceIds.size

    override fun createFragment(position: Int): Fragment = AppsFragment.newInstance(spaceIds[position])

    override fun getItemId(position: Int): Long = spaceIds[position].toLong()

    override fun containsItem(itemId: Long): Boolean = spaceIds.any { it.toLong() == itemId }
}
