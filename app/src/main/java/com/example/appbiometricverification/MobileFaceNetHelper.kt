
package com.example.appbiometricverification

import android.content.Context
import android.graphics.Bitmap
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.channels.FileChannel
import kotlin.math.acos
import kotlin.math.sqrt

data class FaceComparison(
    val cosineSimilarity: Float,
    val angleDegrees: Float
)

class MobileFaceNetHelper(context: Context) {

    private val interpreter: Interpreter

    init {
        val file = context.assets.openFd("mobile_facenet.tflite")
        val stream = FileInputStream(file.fileDescriptor)

        val model = stream.channel.map(
            FileChannel.MapMode.READ_ONLY,
            file.startOffset,
            file.declaredLength
        )

        interpreter = Interpreter(model)

        stream.close()
        file.close()
    }

    private fun prepareImage(bitmap: Bitmap): Array<Array<Array<FloatArray>>> {

        val resized = Bitmap.createScaledBitmap(
            bitmap,
            112,
            112,
            true
        )

        val input = Array(1) {
            Array(3) {
                Array(112) {
                    FloatArray(112)
                }
            }
        }

        val pixels = IntArray(112 * 112)

        resized.getPixels(
            pixels,
            0,
            112,
            0,
            0,
            112,
            112
        )

        val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
        val std = floatArrayOf(0.229f, 0.224f, 0.225f)

        for (y in 0 until 112) {
            for (x in 0 until 112) {

                val pixel = pixels[y * 112 + x]

                val red = ((pixel shr 16) and 0xFF) / 255f
                val green = ((pixel shr 8) and 0xFF) / 255f
                val blue = (pixel and 0xFF) / 255f

                input[0][0][y][x] = (red - mean[0]) / std[0]
                input[0][1][y][x] = (green - mean[1]) / std[1]
                input[0][2][y][x] = (blue - mean[2]) / std[2]
            }
        }

        if (resized !== bitmap) {
            resized.recycle()
        }

        return input
    }

    fun compareFaces(
        face1: Bitmap,
        face2: Bitmap
    ): FaceComparison {

        val input1 = prepareImage(face1)
        val input2 = prepareImage(face2)

        val output = Array(2) {
            FloatArray(128)
        }

        val inputs = arrayOf(input1, input2)
        val outputs = hashMapOf<Int, Any>(
            0 to output
        )

        interpreter.runForMultipleInputsOutputs(
            inputs,
            outputs
        )

        val embedding1 = normalize(output[0])
        val embedding2 = normalize(output[1])

        var dotProduct = 0f

        for (i in 0 until 128) {
            dotProduct += embedding1[i] * embedding2[i]
        }

        val similarity = dotProduct.coerceIn(-1f, 1f)

        val angle = Math.toDegrees(
            acos(similarity.toDouble())
        ).toFloat()

        return FaceComparison(
            cosineSimilarity = similarity,
            angleDegrees = angle
        )
    }

    private fun normalize(vector: FloatArray): FloatArray {

        var sum = 0f

        for (value in vector) {
            sum += value * value
        }

        val magnitude = sqrt(sum)

        if (magnitude == 0f) {
            throw IllegalStateException(
                "El modelo produjo un vector vacío."
            )
        }

        return FloatArray(vector.size) {
            vector[it] / magnitude
        }
    }

    fun close() {
        interpreter.close()
    }
}
