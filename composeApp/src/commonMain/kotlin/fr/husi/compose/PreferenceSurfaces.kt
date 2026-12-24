package fr.husi.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.zhanghai.compose.preference.PreferenceDefaults

/**
 * Provides the [ListItemShapes] computed for the current row inside a [preferenceGroup] or
 * [PreferenceGroup]. Rows outside a group fall back to a single-item segmented shape.
 */
val LocalPreferenceItemShapes = staticCompositionLocalOf<ListItemShapes?> { null }

object PreferenceGroupDefaults {
    /**
     * Outer corner radius for standalone cards (such as PeerSectionCard) that visually pair with
     * segmented preference groups.
     */
    val GroupCornerRadius = 20.dp

    val groupShape: Shape
        @Composable get() = RoundedCornerShape(GroupCornerRadius)

    /** A row is brighter than the ground it sits on; see [screenContainerColor]. */
    val itemContainerColor: Color
        @Composable get() = MaterialTheme.colorScheme.surfaceBright

    /**
     * Ground that a preference list sits on, aligned with upstream [PreferenceDefaults.containerColor].
     * [ProvidePreferenceLocals] paints it.
     */
    val screenContainerColor: Color
        @Composable get() = PreferenceDefaults.containerColor()

    /** Gap that separates two rows within a segmented group. */
    val ItemSpacing: Dp = ListItemDefaults.SegmentedGap

    /** Gap between preference sections. */
    val SectionGap: Dp = PreferenceDefaults.SectionGap

    /** Arrangement for a column of segmented rows. */
    val itemArrangement: Arrangement.Vertical = Arrangement.spacedBy(ItemSpacing)
}
