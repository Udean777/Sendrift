package id.sendrift.com.ui.screens.nearby

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.sendrift.com.ui.theme.rememberReducedMotion

@Composable
internal fun DraftFolderIllustration(
    count: Int,
    open: Boolean,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val expanded = open || count > 0
    val animSpec =
        if (reducedMotion) {
            tween<Float>(0)
        } else {
            spring(dampingRatio = 0.72f, stiffness = 340f)
        }

    val folderScale by animateFloatAsState(
        targetValue = if (open) 1.08f else 1f,
        animationSpec = animSpec,
        label = "draftFolderScale",
    )
    val flapScaleY by animateFloatAsState(
        targetValue = if (open) 0.78f else 1f,
        animationSpec = animSpec,
        label = "draftFlapScaleY",
    )
    val cardY by animateFloatAsState(
        targetValue =
            when {
                open -> -16f
                expanded -> -8f
                else -> 9f
            },
        animationSpec = animSpec,
        label = "draftCardY",
    )
    val cardRotate by animateFloatAsState(
        targetValue = if (expanded) 20f else 4f,
        animationSpec = animSpec,
        label = "draftCardRotate",
    )
    val cardSpreadX by animateFloatAsState(
        targetValue = if (expanded) 21f else 9f,
        animationSpec = animSpec,
        label = "draftCardSpreadX",
    )
    val checkProgress by animateFloatAsState(
        targetValue = if (count > 0) 1f else 0f,
        animationSpec = if (reducedMotion) tween(0) else spring(stiffness = Spring.StiffnessMedium),
        label = "draftCheckProgress",
    )

    val outlineColor = Color(0xFF251D49)
    val pageColors = listOf(Color(0xFFBBAAFF), Color(0xFF71EFD9), Color(0xFFFAF8FF))

    Canvas(modifier = modifier.size(width = 144.dp, height = 110.dp)) {
        val sx = size.width / 144f
        val sy = size.height / 110f

        scale(scale = folderScale, pivot = Offset(size.width / 2f, size.height / 2f)) {
            // Folder back
            val backPath =
                Path().apply {
                    moveTo(24f * sx, 87f * sy)
                    lineTo(24f * sx, 38f * sy)
                    quadraticTo(24f * sx, 31f * sy, 31f * sx, 31f * sy)
                    lineTo(60f * sx, 31f * sy)
                    lineTo(70f * sx, 41f * sy)
                    lineTo(112f * sx, 41f * sy)
                    quadraticTo(120f * sx, 41f * sy, 120f * sx, 49f * sy)
                    lineTo(120f * sx, 87f * sy)
                    close()
                }
            drawPath(backPath, color = Color(0xFFE59942))
            drawPath(backPath, color = outlineColor, style = Stroke(width = 3f * sx, join = StrokeJoin.Round))

            // 3 fanning document cards
            for (index in 0..2) {
                val side = (index - 1).toFloat()
                withTransform({
                    translate(left = side * cardSpreadX * sx, top = cardY * sy)
                    rotate(degrees = side * cardRotate, pivot = Offset(72f * sx, 82f * sy))
                }) {
                    drawRoundRect(
                        color = pageColors[index],
                        topLeft = Offset(52f * sx, 28f * sy),
                        size = Size(40f * sx, 54f * sy),
                        cornerRadius = CornerRadius(6f * sx, 6f * sy),
                    )
                    drawRoundRect(
                        color = outlineColor,
                        topLeft = Offset(52f * sx, 28f * sy),
                        size = Size(40f * sx, 54f * sy),
                        cornerRadius = CornerRadius(6f * sx, 6f * sy),
                        style = Stroke(width = 2.5f * sx),
                    )
                    drawLine(
                        color = Color(0xFF514771),
                        start = Offset(60f * sx, 39f * sy),
                        end = Offset(84f * sx, 39f * sy),
                        strokeWidth = 3f * sx,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = Color(0xFF514771),
                        start = Offset(60f * sx, 46f * sy),
                        end = Offset(76f * sx, 46f * sy),
                        strokeWidth = 3f * sx,
                        cap = StrokeCap.Round,
                    )
                }
            }

            // Folder front flap
            withTransform({
                scale(scaleX = 1f, scaleY = flapScaleY, pivot = Offset(72f * sx, 96f * sy))
            }) {
                val flapPath =
                    Path().apply {
                        moveTo(18f * sx, 54f * sy)
                        quadraticTo(17f * sx, 50f * sy, 23f * sx, 50f * sy)
                        lineTo(121f * sx, 50f * sy)
                        quadraticTo(127f * sx, 50f * sy, 126f * sx, 55f * sy)
                        lineTo(119f * sx, 91f * sy)
                        quadraticTo(118f * sx, 96f * sy, 111f * sx, 96f * sy)
                        lineTo(33f * sx, 96f * sy)
                        quadraticTo(26f * sx, 96f * sy, 25f * sx, 91f * sy)
                        close()
                    }
                drawPath(flapPath, color = Color(0xFFFFDA78))
                drawPath(flapPath, color = outlineColor, style = Stroke(width = 3f * sx, join = StrokeJoin.Round))
            }

            // Center badge with up-arrow (empty) or checkmark (items > 0)
            drawCircle(
                color = outlineColor,
                radius = 13f * sx,
                center = Offset(72f * sx, 76f * sy),
            )
            val p1x = 66f
            val p1y = 76f
            val p2x = 72f + (70f - 72f) * checkProgress
            val p2y = 70f + (80f - 70f) * checkProgress
            val p3x = 78f
            val p3y = 76f + (72f - 76f) * checkProgress
            val glyphPath =
                Path().apply {
                    moveTo(p1x * sx, p1y * sy)
                    lineTo(p2x * sx, p2y * sy)
                    lineTo(p3x * sx, p3y * sy)
                }
            drawPath(
                path = glyphPath,
                color = Color(0xFF76F7DB),
                style = Stroke(width = 3f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

@Composable
internal fun CourierAstronautIllustration(
    modifier: Modifier = Modifier,
    size: Dp = 156.dp,
) {
    Canvas(modifier = modifier.size(width = size, height = size * 0.85f)) {
        val sx = this.size.width / 540f
        val sy = this.size.height / 460f
        val outline = Color(0xFF1A1238)
        val mint = Color(0xFF76F7DB)
        val lavender = Color(0xFFAFA2FF)

        // Indigo planet backdrop
        drawCircle(
            color = Color(0xFF6852EE),
            radius = 182f * sx,
            center = Offset(270f * sx, 230f * sy),
        )

        // Dashed circular orbit
        drawCircle(
            color = lavender,
            radius = 207f * sx,
            center = Offset(270f * sx, 230f * sy),
            style =
                Stroke(
                    width = 2.4f * sx,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f * sx, 11f * sx)),
                ),
        )

        // Tilted elliptical orbit
        rotate(degrees = -28f, pivot = Offset(270f * sx, 230f * sy)) {
            drawOval(
                color = lavender,
                topLeft = Offset((270f - 255f) * sx, (230f - 82f) * sy),
                size = Size(510f * sx, 164f * sy),
                style = Stroke(width = 2.4f * sx),
            )
        }

        // Stars & sparkles
        fun drawStar(
            cx: Float,
            cy: Float,
            r: Float,
        ) {
            val path =
                Path().apply {
                    moveTo(cx * sx, (cy - r) * sy)
                    quadraticTo(cx * sx, cy * sy, (cx + r) * sx, cy * sy)
                    quadraticTo(cx * sx, cy * sy, cx * sx, (cy + r) * sy)
                    quadraticTo(cx * sx, cy * sy, (cx - r) * sx, cy * sy)
                    quadraticTo(cx * sx, cy * sy, cx * sx, (cy - r) * sy)
                    close()
                }
            drawPath(path, color = mint)
        }
        drawStar(60f, 104f, 22f)
        drawStar(466f, 332f, 20f)
        drawStar(383f, 40f, 18f)
        drawCircle(color = mint, radius = 7f * sx, center = Offset(91f * sx, 383f * sy))
        drawCircle(color = mint, radius = 10f * sx, center = Offset(485f * sx, 118f * sy))

        // Pilot body (tilted 9 deg)
        rotate(degrees = 9f, pivot = Offset(270f * sx, 235f * sy)) {
            val suitBrush =
                Brush.verticalGradient(
                    0f to Color(0xFFFFFFFF),
                    0.68f to Color(0xFFF4F2FF),
                    1f to Color(0xFFC1B6F4),
                    startY = 180f * sy,
                    endY = 410f * sy,
                )

            // Backpack
            drawRoundRect(
                color = Color(0xFF8574DF),
                topLeft = Offset(185f * sx, 195f * sy),
                size = Size(153f * sx, 109f * sy),
                cornerRadius = CornerRadius(25f * sx, 25f * sy),
            )
            drawRoundRect(
                color = outline,
                topLeft = Offset(185f * sx, 195f * sy),
                size = Size(153f * sx, 109f * sy),
                cornerRadius = CornerRadius(25f * sx, 25f * sy),
                style = Stroke(width = 7f * sx),
            )

            // Torso
            drawRoundRect(
                brush = suitBrush,
                topLeft = Offset(209f * sx, 200f * sy),
                size = Size(122f * sx, 136f * sy),
                cornerRadius = CornerRadius(44f * sx, 44f * sy),
            )
            drawRoundRect(
                color = outline,
                topLeft = Offset(209f * sx, 200f * sy),
                size = Size(122f * sx, 136f * sy),
                cornerRadius = CornerRadius(44f * sx, 44f * sy),
                style = Stroke(width = 7f * sx),
            )

            // Belt
            drawLine(
                color = Color(0xFF7160CD),
                start = Offset(221f * sx, 302f * sy),
                end = Offset(320f * sx, 302f * sy),
                strokeWidth = 14f * sx,
                cap = StrokeCap.Round,
            )

            // Collar
            drawRoundRect(
                color = Color(0xFF9D91E2),
                topLeft = Offset(231f * sx, 186f * sy),
                size = Size(82f * sx, 34f * sy),
                cornerRadius = CornerRadius(16f * sx, 16f * sy),
            )
            drawRoundRect(
                color = outline,
                topLeft = Offset(231f * sx, 186f * sy),
                size = Size(82f * sx, 34f * sy),
                cornerRadius = CornerRadius(16f * sx, 16f * sy),
                style = Stroke(width = 7f * sx),
            )

            // Golden folder held in front
            val folderBack =
                Path().apply {
                    moveTo(204f * sx, 239f * sy)
                    quadraticTo(204f * sx, 232f * sy, 211f * sx, 232f * sy)
                    lineTo(251f * sx, 232f * sy)
                    lineTo(265f * sx, 244f * sy)
                    lineTo(328f * sx, 244f * sy)
                    quadraticTo(336f * sx, 244f * sy, 336f * sx, 252f * sy)
                    lineTo(331f * sx, 312f * sy)
                    lineTo(209f * sx, 312f * sy)
                    close()
                }
            drawPath(folderBack, color = Color(0xFFFFAC46))
            drawPath(folderBack, color = outline, style = Stroke(width = 7f * sx, join = StrokeJoin.Round))

            val folderFront =
                Path().apply {
                    moveTo(198f * sx, 261f * sy)
                    lineTo(342f * sx, 261f * sy)
                    lineTo(332f * sx, 315f * sy)
                    quadraticTo(331f * sx, 321f * sy, 324f * sx, 321f * sy)
                    lineTo(216f * sx, 321f * sy)
                    quadraticTo(209f * sx, 321f * sy, 208f * sx, 315f * sy)
                    close()
                }
            drawPath(folderFront, color = Color(0xFFFFDA75))
            drawPath(folderFront, color = outline, style = Stroke(width = 7f * sx, join = StrokeJoin.Round))

            // Upload arrow on folder
            val arrowPath =
                Path().apply {
                    moveTo(258f * sx, 291f * sy)
                    lineTo(270f * sx, 279f * sy)
                    lineTo(282f * sx, 291f * sy)
                    moveTo(270f * sx, 280f * sy)
                    lineTo(270f * sx, 300f * sy)
                }
            drawPath(arrowPath, color = outline, style = Stroke(width = 6f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round))

            // Gloves gripping the folder
            drawOval(color = Color.White, topLeft = Offset(192f * sx, 266f * sy), size = Size(42f * sx, 38f * sy))
            drawOval(
                color = outline,
                topLeft = Offset(192f * sx, 266f * sy),
                size = Size(42f * sx, 38f * sy),
                style =
                    Stroke(
                        width =
                            7f * sx,
                    ),
            )
            drawOval(color = Color.White, topLeft = Offset(306f * sx, 266f * sy), size = Size(42f * sx, 38f * sy))
            drawOval(
                color = outline,
                topLeft = Offset(306f * sx, 266f * sy),
                size = Size(42f * sx, 38f * sy),
                style =
                    Stroke(
                        width =
                            7f * sx,
                    ),
            )
        }

        // Astronaut Helmet Head (matching SendriftLogoMark, scaled 3.1x at (128, -29))
        translate(left = 128f * sx, top = -29f * sy) {
            val hsx = 3.1f * sx
            val hsy = 3.1f * sy

            // Pulse arcs
            drawArc(
                color = Color(0xFF64F7DE),
                startAngle = 142f,
                sweepAngle = 76f,
                useCenter = false,
                topLeft = Offset(12f * hsx, 13f * hsy),
                size = Size(76f * hsx, 76f * hsy),
                style = Stroke(width = 2.8f * hsx, cap = StrokeCap.Round),
            )
            drawArc(
                color = Color(0xFF64F7DE),
                startAngle = -38f,
                sweepAngle = 76f,
                useCenter = false,
                topLeft = Offset(12f * hsx, 13f * hsy),
                size = Size(76f * hsx, 76f * hsy),
                style = Stroke(width = 2.8f * hsx, cap = StrokeCap.Round),
            )
            drawArc(
                color = Color(0xFFA68BFF),
                startAngle = 144f,
                sweepAngle = 72f,
                useCenter = false,
                topLeft = Offset(19f * hsx, 20f * hsy),
                size = Size(62f * hsx, 62f * hsy),
                style = Stroke(width = 2.5f * hsx, cap = StrokeCap.Round),
            )
            drawArc(
                color = Color(0xFFA68BFF),
                startAngle = -36f,
                sweepAngle = 72f,
                useCenter = false,
                topLeft = Offset(19f * hsx, 20f * hsy),
                size = Size(62f * hsx, 62f * hsy),
                style = Stroke(width = 2.5f * hsx, cap = StrokeCap.Round),
            )

            // Antenna
            drawLine(
                color = outline,
                start = Offset(50f * hsx, 22f * hsy),
                end = Offset(50f * hsx, 33f * hsy),
                strokeWidth = 3.2f * hsx,
                cap = StrokeCap.Round,
            )
            drawCircle(color = Color(0xFF68F7DF), radius = 4.3f * hsx, center = Offset(50f * hsx, 19.5f * hsy))
            drawCircle(
                color = outline,
                radius = 4.3f * hsx,
                center = Offset(50f * hsx, 19.5f * hsy),
                style = Stroke(width = 1.9f * hsx),
            )

            // Ear pods
            drawRoundRect(
                color = Color(0xFFE6E0FF),
                topLeft = Offset(23f * hsx, 48.5f * hsy),
                size = Size(7.2f * hsx, 14.5f * hsy),
                cornerRadius = CornerRadius(3.6f * hsx, 3.6f * hsy),
            )
            drawRoundRect(
                color = outline,
                topLeft = Offset(23f * hsx, 48.5f * hsy),
                size = Size(7.2f * hsx, 14.5f * hsy),
                cornerRadius = CornerRadius(3.6f * hsx, 3.6f * hsy),
                style = Stroke(width = 2.2f * hsx),
            )
            drawRoundRect(
                color = Color(0xFFE6E0FF),
                topLeft = Offset(69.8f * hsx, 48.5f * hsy),
                size = Size(7.2f * hsx, 14.5f * hsy),
                cornerRadius = CornerRadius(3.6f * hsx, 3.6f * hsy),
            )
            drawRoundRect(
                color = outline,
                topLeft = Offset(69.8f * hsx, 48.5f * hsy),
                size = Size(7.2f * hsx, 14.5f * hsy),
                cornerRadius = CornerRadius(3.6f * hsx, 3.6f * hsy),
                style = Stroke(width = 2.2f * hsx),
            )

            // Helmet shell
            val helmetBrush =
                Brush.verticalGradient(
                    0f to Color(0xFFFFFFFF),
                    0.68f to Color(0xFFE4DEFF),
                    1f to Color(0xFFC0B5F2),
                    startY = 32f * hsy,
                    endY = 79f * hsy,
                )
            drawOval(brush = helmetBrush, topLeft = Offset(26.5f * hsx, 33f * hsy), size = Size(47f * hsx, 45f * hsy))
            drawOval(
                color = outline,
                topLeft = Offset(26.5f * hsx, 33f * hsy),
                size = Size(47f * hsx, 45f * hsy),
                style = Stroke(width = 2.6f * hsx),
            )

            // Visor
            val visorBrush =
                Brush.linearGradient(
                    0f to Color(0xFF359A9B),
                    0.48f to Color(0xFF1D3354),
                    1f to Color(0xFF281852),
                    start = Offset(34f * hsx, 40f * hsy),
                    end = Offset(66f * hsx, 70f * hsy),
                )
            drawRoundRect(
                brush = visorBrush,
                topLeft = Offset(31.5f * hsx, 40.5f * hsy),
                size = Size(37f * hsx, 29.5f * hsy),
                cornerRadius = CornerRadius(14.5f * hsx, 14.5f * hsy),
            )
            drawRoundRect(
                color = outline,
                topLeft = Offset(31.5f * hsx, 40.5f * hsy),
                size = Size(37f * hsx, 29.5f * hsy),
                cornerRadius = CornerRadius(14.5f * hsx, 14.5f * hsy),
                style = Stroke(width = 2.4f * hsx),
            )

            // Eyes & smile
            drawOval(color = Color(0xFF64F7DE), topLeft = Offset(39.3f * hsx, 51.3f * hsy), size = Size(5.4f * hsx, 7.4f * hsy))
            drawOval(color = Color(0xFF64F7DE), topLeft = Offset(55.3f * hsx, 51.3f * hsy), size = Size(5.4f * hsx, 7.4f * hsy))
            val smilePath =
                Path().apply {
                    moveTo(45.2f * hsx, 61.6f * hsy)
                    cubicTo(46.8f * hsx, 65.4f * hsy, 53.2f * hsx, 65.4f * hsy, 54.8f * hsx, 61.6f * hsy)
                    cubicTo(51.8f * hsx, 62.6f * hsy, 48.2f * hsx, 62.6f * hsy, 45.2f * hsx, 61.6f * hsy)
                    close()
                }
            drawPath(smilePath, color = Color(0xFF64F7DE))
        }
    }
}
