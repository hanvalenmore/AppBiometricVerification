
package com.example.appbiometricverification

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import kotlin.math.max

class FaceAligner {

    companion object {
        private const val OUTPUT_SIZE = 112

        // Puntos de referencia para la alineación 112 x 112
        private val REFERENCE_POINTS = arrayOf(
            Pair(44.1964f, 53.1309f),
            Pair(62.3545f, 53.0009f),
            Pair(50.6835f, 66.4911f),
            Pair(41.0329f, 80.2437f),
            Pair(60.4866f, 80.1361f)
        )
    }

    private data class Point(
        val x: Float,
        val y: Float
    )

    fun align(
        bitmap: Bitmap,
        landmarks: List<NormalizedLandmark>
    ): Bitmap {

        require(landmarks.size > 291) {
            "No se encontraron suficientes puntos faciales"
        }

        fun getPoint(index: Int): Point {
            val landmark = landmarks[index]

            return Point(
                landmark.x() * bitmap.width,
                landmark.y() * bitmap.height
            )
        }

        fun averagePoint(a: Int, b: Int): Point {
            val p1 = getPoint(a)
            val p2 = getPoint(b)

            return Point(
                (p1.x + p2.x) / 2f,
                (p1.y + p2.y) / 2f
            )
        }

        // Centros de los ojos
        val eyes = listOf(
            averagePoint(33, 133),
            averagePoint(362, 263)
        ).sortedBy { it.x }

        // Comisuras de la boca
        val mouth = listOf(
            getPoint(61),
            getPoint(291)
        ).sortedBy { it.x }

        // Cinco puntos en orden de izquierda a derecha
        val sourcePoints = listOf(
            eyes[0],
            eyes[1],
            getPoint(1),
            mouth[0],
            mouth[1]
        )

        val targetPoints = REFERENCE_POINTS.map {
            Point(it.first, it.second)
        }

        val matrix = calculateTransform(
            sourcePoints,
            targetPoints
        )

        val output = Bitmap.createBitmap(
            OUTPUT_SIZE,
            OUTPUT_SIZE,
            Bitmap.Config.ARGB_8888
        )

        val canvas = Canvas(output)
        canvas.drawColor(Color.BLACK)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isFilterBitmap = true
        }

        canvas.drawBitmap(bitmap, matrix, paint)

        return output
    }

    private fun calculateTransform(
        source: List<Point>,
        target: List<Point>
    ): Matrix {

        var sourceX = 0f
        var sourceY = 0f
        var targetX = 0f
        var targetY = 0f

        for (i in source.indices) {
            sourceX += source[i].x
            sourceY += source[i].y
            targetX += target[i].x
            targetY += target[i].y
        }

        val count = source.size.toFloat()

        sourceX /= count
        sourceY /= count
        targetX /= count
        targetY /= count

        var numeratorA = 0f
        var numeratorB = 0f
        var denominator = 0f

        for (i in source.indices) {

            val sx = source[i].x - sourceX
            val sy = source[i].y - sourceY

            val tx = target[i].x - targetX
            val ty = target[i].y - targetY

            numeratorA += sx * tx + sy * ty
            numeratorB += sx * ty - sy * tx

            denominator += sx * sx + sy * sy
        }

        require(denominator > 0.0001f) {
            "No se pudo calcular la alineación facial"
        }

        val a = numeratorA / denominator
        val b = numeratorB / denominator

        val scale = max(
            kotlin.math.sqrt(a * a + b * b),
            0.0001f
        )

        val translateX = targetX - a * sourceX + b * sourceY
        val translateY = targetY - b * sourceX - a * sourceY

        return Matrix().apply {
            setValues(
                floatArrayOf(
                    a, -b, translateX,
                    b,  a, translateY,
                    0f, 0f, 1f
                )
            )
        }
    }
}
