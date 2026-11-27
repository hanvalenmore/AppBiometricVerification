

package com.example.appbiometricverification

import android.content.Context
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.channels.FileChannel

class ModelInspector(private val context: Context) {

    fun inspect(): String {

        val file = context.assets.openFd("mobile_facenet.tflite")

        val stream = FileInputStream(file.fileDescriptor)

        val model = stream.channel.map(
            FileChannel.MapMode.READ_ONLY,
            file.startOffset,
            file.declaredLength
        )

        val interpreter = Interpreter(model)

        try {
            val info = StringBuilder()

            info.append("MODELO MOBILEFACENET\n\n")

            info.append("CANTIDAD DE ENTRADAS: ")
            info.append(interpreter.inputTensorCount)
            info.append("\n")

            for (i in 0 until interpreter.inputTensorCount) {

                val tensor = interpreter.getInputTensor(i)

                info.append("\nENTRADA $i\n")
                info.append("Nombre: ${tensor.name()}\n")
                info.append("Dimensiones: ${tensor.shape().contentToString()}\n")
                info.append("Tipo: ${tensor.dataType()}\n")
            }

            info.append("\nCANTIDAD DE SALIDAS: ")
            info.append(interpreter.outputTensorCount)
            info.append("\n")

            for (i in 0 until interpreter.outputTensorCount) {

                val tensor = interpreter.getOutputTensor(i)

                info.append("\nSALIDA $i\n")
                info.append("Nombre: ${tensor.name()}\n")
                info.append("Dimensiones: ${tensor.shape().contentToString()}\n")
                info.append("Tipo: ${tensor.dataType()}\n")
            }

            return info.toString()

        } finally {
            interpreter.close()
            stream.close()
            file.close()
        }
    }
}
