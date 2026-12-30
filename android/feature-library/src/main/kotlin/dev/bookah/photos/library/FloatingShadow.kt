package dev.bookah.photos.library

import android.graphics.BlurMaskFilter
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.dp

/**
 * The soft shadow of a floating bar or button, drawn only outside its shape. Android's own elevation shadow also lies under the shape, with a rough polygon
 * cut out of its middle, and the bars are 15% see-through: the polygon showed behind the icons.
 */
internal fun Modifier.floatingShadow(shape: Shape): Modifier = drawWithCache {
    val outline: Outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    val paint = Paint().apply {
        color = Color.Black.copy(alpha = 0.22f)
        asFrameworkPaint().maskFilter = BlurMaskFilter(5.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
    }
    val down = 3.dp.toPx()
    onDrawBehind {
        clipPath(path, ClipOp.Difference) {
            drawIntoCanvas { canvas ->
                canvas.save(); canvas.translate(0f, down); canvas.drawPath(path, paint); canvas.restore()
            }
        }
    }
}
