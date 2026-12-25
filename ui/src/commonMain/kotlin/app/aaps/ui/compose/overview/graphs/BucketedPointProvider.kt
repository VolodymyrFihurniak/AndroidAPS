package app.aaps.ui.compose.overview.graphs

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.aaps.core.interfaces.overview.graph.BgDataPoint
import app.aaps.core.interfaces.overview.graph.BgRange
import com.patrykandpatrick.vico.compose.cartesian.data.LineCartesianLayerModel
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.component.ShapeComponent
import com.patrykandpatrick.vico.compose.common.data.ExtraStore

/**
 * PointProvider for BUCKETED BG data - colors points by range (LOW/IN_RANGE/HIGH).
 *
 * autoISF build: the range is the shape too: a dot in range, a triangle that points up over it, and one that points down
 * under it. With the colours alone a low and an in range point look the same to one man in twelve.
 * Uses lookup map keyed by x-value to find the original BgDataPoint.
 */
@Immutable
class BucketedPointProvider(
    private val dataLookup: Map<Double, BgDataPoint>,
    lowColor: Color,
    inRangeColor: Color,
    highColor: Color,
    /** autoISF build: in line mode only a low reading gets a dot, the line itself shows the rest */
    private val lowOnly: Boolean = false
) : LineCartesianLayer.PointProvider {

    // Pre-build point components for efficiency
    private val lowPoint = createFilledPoint(lowColor, PointsDown, OUT_OF_RANGE_SIZE)
    private val inRangePoint = createFilledPoint(inRangeColor)
    private val highPoint = createFilledPoint(highColor, PointsUp, OUT_OF_RANGE_SIZE)

    private fun createFilledPoint(color: Color, shape: Shape = CircleShape, size: Dp = IN_RANGE_SIZE) = LineCartesianLayer.Point(
        component = ShapeComponent(
            fill = Fill(color),
            shape = shape
        ),
        size = size
    )

    override fun getPoint(
        entry: LineCartesianLayerModel.Entry,
        extraStore: ExtraStore
    ): LineCartesianLayer.Point? {
        val dataPoint = dataLookup[entry.x] ?: return if (lowOnly) null else inRangePoint // fallback
        if (lowOnly) return if (dataPoint.range == BgRange.LOW) lowPoint else null

        return when (dataPoint.range) {
            BgRange.LOW      -> lowPoint
            BgRange.IN_RANGE -> inRangePoint
            BgRange.HIGH     -> highPoint
        }
    }

    override fun getLargestPoint(extraStore: ExtraStore): LineCartesianLayer.Point = inRangePoint
}

private val IN_RANGE_SIZE = 6.dp

/** A triangle has half of the area of a dot of the same size, so it is a little larger */
private val OUT_OF_RANGE_SIZE = 8.dp

internal val PointsUp: Shape = GenericShape { size, _ ->
    moveTo(size.width / 2, 0f)
    lineTo(size.width, size.height)
    lineTo(0f, size.height)
    close()
}

internal val PointsDown: Shape = GenericShape { size, _ ->
    moveTo(0f, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width / 2, size.height)
    close()
}
