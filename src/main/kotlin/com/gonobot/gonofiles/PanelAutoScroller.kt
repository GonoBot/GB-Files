package com.gonobot.gonofiles

import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File

object PanelAutoScroller {

    private val pendingTargets = mutableMapOf<Int, String>()

    /** Request panel (0 = left, 1 = right) to scroll to [file] once its list finishes loading. */
    fun requestScroll(panel: Int, file: File?) {
        if (file != null) {
            pendingTargets[panel] = file.absolutePath
        }
    }

    /** Called inside showFiles() after recycler.adapter is assigned. Returns true if it handled scrolling. */
    fun consumeAndScroll(
        panel: Int,
        recycler: RecyclerView,
        itemPaths: List<String>
    ): Boolean {
        val targetPath = pendingTargets.remove(panel) ?: return false
        val index = itemPaths.indexOf(targetPath)
        if (index < 0) return false

        recycler.post {
            val lm = recycler.layoutManager as? LinearLayoutManager
            if (lm != null) {
                val offset = (recycler.height / 3).coerceAtLeast(0)
                lm.scrollToPositionWithOffset(index, offset)
            } else {
                recycler.smoothScrollToPosition(index)
            }
        }
        return true
    }

    fun clear() {
        pendingTargets.clear()
    }
}