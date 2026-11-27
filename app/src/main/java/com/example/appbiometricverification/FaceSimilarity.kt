package com.example.appbiometricverification

import kotlin.math.acos
import kotlin.math.sqrt

class FaceSimilarity(
    private val threshold: Double = 70.0
) {

    data class Result(
        val cosineSimilarity: Float,
        val angleDegrees: Double,
        val isSamePerson: Boolean
    )

    init {
        require(threshold > 0.0 && threshold <= 180.0) {
            "El umbral debe estar entre 0 y 180 grados"
        }
    }

    fun compare(
        embedding1: FloatArray,
        embedding2: FloatArray
    ): Result {

        require(embedding1.size == 128) {
            "El primer vector debe tener 128 valores"
        }

        require(embedding2.size == 128) {
            "El segundo vector debe tener 128 valores"
        }

        var dotProduct = 0.0
        var norm1 = 0.0
        var norm2 = 0.0

        for (i in embedding1.indices) {

            val a = embedding1[i].toDouble()
            val b = embedding2[i].toDouble()

            require(a.isFinite() && b.isFinite()) {
                "El vector contiene valores no válidos"
            }

            dotProduct += a * b
            norm1 += a * a
            norm2 += b * b
        }

        require(norm1 > 0.0 && norm2 > 0.0) {
            "No se pueden comparar vectores vacíos"
        }

        val cosine = (
                dotProduct / (sqrt(norm1) * sqrt(norm2))
                ).coerceIn(-1.0, 1.0)

        val angle = Math.toDegrees(acos(cosine))

        return Result(
            cosineSimilarity = cosine.toFloat(),
            angleDegrees = angle,
            isSamePerson = angle < threshold
        )
    }
}