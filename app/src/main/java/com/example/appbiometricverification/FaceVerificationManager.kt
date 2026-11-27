
package com.example.appbiometricverification

import android.content.Context
import android.graphics.Bitmap
import java.util.Locale

class FaceVerificationManager(
    context: Context,
    username: String
) {

    private val currentUsername = username.trim().lowercase(Locale.ROOT)

    init {
        require(currentUsername.isNotBlank()) {
            "El nombre de usuario no puede estar vacío"
        }
    }

    private val storage = FaceTemplateStorage(
        context,
        currentUsername
    )

    private val preprocessor = FacePreprocessor()
    private val recognition = FaceRecognitionHelper(context)
    private val similarity = FaceSimilarity()

    // Registro anterior: conserva una imagen cifrada.
    fun register(alignedFace: Bitmap): Boolean {
        return try {
            storage.save(alignedFace)
        } catch (e: Exception) {
            false
        }
    }

    // Nuevo registro: genera y guarda tres embeddings.
    fun registerThree(alignedFaces: List<Bitmap>): Boolean {
        return try {

            if (alignedFaces.size != 3) return false

            val embeddings = alignedFaces.map { face ->
                val tensor = preprocessor.bitmapToTensor(face)
                recognition.generateEmbedding(tensor)
            }

            storage.saveEmbeddings(embeddings)

        } catch (e: Exception) {
            false
        }
    }

    // Verificación anterior basada en una imagen registrada.
    fun verify(alignedFace: Bitmap): FaceSimilarity.Result? {
        if (!storage.exists()) return null

        val registeredFace = storage.load() ?: return null

        return try {
            val registeredTensor =
                preprocessor.bitmapToTensor(registeredFace)

            val currentTensor =
                preprocessor.bitmapToTensor(alignedFace)

            val embeddings = recognition.generateEmbeddings(
                registeredTensor,
                currentTensor
            )

            similarity.compare(
                embeddings[0],
                embeddings[1]
            )

        } catch (e: Exception) {
            null
        } finally {
            registeredFace.recycle()
        }
    }

    // Nueva verificación: compara con los tres embeddings guardados.
    fun verifyWithEmbeddings(
        alignedFace: Bitmap
    ): FaceSimilarity.Result? {

        val registeredEmbeddings = storage.loadEmbeddings()
            ?: return null

        return try {

            // Debemos tener exactamente tres registros.
            if (registeredEmbeddings.size != 3) {
                return null
            }

            // Convertir el rostro actual en un embedding.
            val currentTensor =
                preprocessor.bitmapToTensor(alignedFace)

            val currentEmbedding =
                recognition.generateEmbedding(currentTensor)

            // Comparar con los tres registros.
            val results = registeredEmbeddings.map { registeredEmbedding ->

                similarity.compare(
                    registeredEmbedding,
                    currentEmbedding
                )
            }

            // Ordenar los resultados por ángulo.
            val sortedResults = results.sortedBy {
                it.angleDegrees
            }

            // Obtener el resultado intermedio.
            sortedResults[1]

        } catch (e: Exception) {
            null
        }
    }

    fun hasRegisteredFace(): Boolean {
        return storage.exists() || storage.hasEmbeddings()
    }

    fun hasRegisteredEmbeddings(): Boolean {
        return storage.hasEmbeddings()
    }

    fun deleteRegisteredFace(): Boolean {
        val imageDeleted = storage.delete()
        val embeddingsDeleted = storage.deleteEmbeddings()

        return imageDeleted && embeddingsDeleted
    }

    fun close() {
        recognition.close()
    }
}
