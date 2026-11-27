
package com.example.appbiometricverification

import android.graphics.Bitmap

class FacePreprocessor {

    companion object {
        private const val SIZE = 112
    }

    fun bitmapToTensor(
        bitmap: Bitmap
    ): Array<Array<Array<FloatArray>>> {

        require(
            bitmap.width == SIZE && bitmap.height == SIZE
        ) {
            "La imagen debe medir 112 x 112 píxeles"
        }

        // Formato: [1, 3, 112, 112]
        val tensor = Array(1) {
            Array(3) {
                Array(SIZE) {
                    FloatArray(SIZE)
                }
            }
        }

        for (y in 0 until SIZE) {
            for (x in 0 until SIZE) {

                val pixel = bitmap.getPixel(x, y)

                val red = android.graphics.Color.red(pixel)
                val green = android.graphics.Color.green(pixel)
                val blue = android.graphics.Color.blue(pixel)

                // Convertir RGB de 0-255 a 0-1
                tensor[0][0][y][x] = red / 255f
                tensor[0][1][y][x] = green / 255f
                tensor[0][2][y][x] = blue / 255f
            }
        }

        return tensor
    }
}
