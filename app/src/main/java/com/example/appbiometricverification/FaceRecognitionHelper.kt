
package com.example.appbiometricverification

import android.content.Context
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.channels.FileChannel

class FaceRecognitionHelper(context: Context) {

    private var interpreter: Interpreter

    init {
        val modelFile = context.assets.openFd("mobile_facenet.tflite")
        val inputStream = FileInputStream(modelFile.fileDescriptor)

        val modelBuffer = inputStream.channel.map(
            FileChannel.MapMode.READ_ONLY,
            modelFile.startOffset,
            modelFile.declaredLength
        )

        val options = Interpreter.Options().apply {
            setNumThreads(2)
        }

        interpreter = Interpreter(modelBuffer, options)

        inputStream.close()
        modelFile.close()
    }

    // Genera los embeddings de dos imágenes para compararlas.
    fun generateEmbeddings(
        image1: Array<Array<Array<FloatArray>>>,
        image2: Array<Array<Array<FloatArray>>>
    ): Array<FloatArray> {

        require(image1.size == 1 && image2.size == 1) {
            "Cada imagen debe tener dimensión de lote 1"
        }

        for (image in listOf(image1, image2)) {

            require(image[0].size == 3) {
                "La imagen debe tener tres canales RGB"
            }

            for (channel in image[0]) {

                require(channel.size == 112) {
                    "La imagen debe tener 112 filas"
                }

                for (row in channel) {
                    require(row.size == 112) {
                        "La imagen debe tener 112 columnas"
                    }
                }
            }
        }

        val output = Array(2) {
            FloatArray(128)
        }

        val inputs = arrayOf(image1, image2)
        val outputs = mapOf(0 to output)

        interpreter.runForMultipleInputsOutputs(
            inputs,
            outputs
        )

        return output
    }

    // Genera el embedding de una sola imagen.
    fun generateEmbedding(
        image: Array<Array<Array<FloatArray>>>
    ): FloatArray {

        val output = generateEmbeddings(image, image)

        return output[0]
    }

    fun close() {
        interpreter.close()
    }
}

