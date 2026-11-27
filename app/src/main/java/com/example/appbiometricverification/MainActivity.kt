
package com.example.appbiometricverification

import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var viewFinder: PreviewView
    private lateinit var tvStatus: TextView
    private lateinit var btnRegister: Button
    private lateinit var btnVerify: Button

    private lateinit var cameraExecutor: ExecutorService

    private var faceLandmarker: FaceLandmarker? = null
    private lateinit var verificationManager: FaceVerificationManager

    private val registrationFaces = mutableListOf<Bitmap>()

    @Volatile
    private var registrationInProgress = false

    @Volatile
    private var registrationStep = 0


    private lateinit var currentUsername: String

    private enum class CaptureMode {
        NONE,
        REGISTER,
        VERIFY
    }


    @Volatile
    private var captureMode = CaptureMode.NONE
    // Variables para el reto de detección de vida
    @Volatile
    private var livenessTarget = "LEFT"

    @Volatile
    private var livenessStage = 0

    @Volatile
    private var livenessStableFrames = 0

    private val requiredStableFrames = 15
    @Volatile
    private var livenessStartTime = 0L

    private val livenessTimeout = 30000L

    companion object {
        private const val REQUEST_CODE_PERMISSIONS = 10
        private val REQUIRED_PERMISSIONS =
            arrayOf(Manifest.permission.CAMERA)
    }


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Recuperar el usuario que inició sesión
        currentUsername = intent.getStringExtra("USERNAME")?.trim().orEmpty()

        // Evitar acceder a la pantalla sin una cuenta autenticada
        if (currentUsername.isBlank()) {
            Toast.makeText(
                this,
                "Debes iniciar sesión nuevamente",
                Toast.LENGTH_SHORT
            ).show()

            val loginIntent = Intent(this, LoginActivity::class.java)
            loginIntent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TASK

            startActivity(loginIntent)
            finish()
            return
        }

        val btnLogout = findViewById<Button>(R.id.btnLogout)


        btnLogout.setOnClickListener {
            val intent = Intent(this, LoginActivity::class.java)

            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TASK

            startActivity(intent)
            finish()
        }
        viewFinder = findViewById(R.id.viewFinder)
        tvStatus = findViewById(R.id.tvStatus)
        btnRegister = findViewById(R.id.btnRegister)
        btnVerify = findViewById(R.id.btnVerify)

        cameraExecutor = Executors.newSingleThreadExecutor()

        try {
            createFaceLandmarker()
            verificationManager = FaceVerificationManager(this, currentUsername)
        } catch (e: Exception) {
            tvStatus.text = "Error al cargar MediaPipe: ${e.message}"
            return
        }

        if (allPermissionsGranted()) {
            startCamera()
        } else {
            ActivityCompat.requestPermissions(
                this,
                REQUIRED_PERMISSIONS,
                REQUEST_CODE_PERMISSIONS
            )
        }


        btnRegister.setOnClickListener {

            if (!registrationInProgress) {

                registrationFaces.forEach { it.recycle() }
                registrationFaces.clear()

                registrationStep = 0
                registrationInProgress = true
            }

            if (captureMode != CaptureMode.NONE) {
                return@setOnClickListener
            }

            captureMode = CaptureMode.REGISTER

            tvStatus.text = when (registrationStep) {
                0 -> "Captura 1/3: mira de frente a la cámara."
                1 -> "Captura 2/3: gira ligeramente hacia la izquierda."
                2 -> "Captura 3/3: gira ligeramente hacia la derecha."
                else -> "Procesando registro facial..."
            }
        }


        btnVerify.setOnClickListener {

            if (captureMode != CaptureMode.NONE) {
                return@setOnClickListener
            }

            if (!verificationManager.hasRegisteredFace()) {
                tvStatus.text = "Primero debes registrar un rostro."
                return@setOnClickListener
            }

            // Elegir aleatoriamente la dirección del reto
            livenessTarget = if (kotlin.random.Random.nextBoolean()) {
                "LEFT"
            } else {
                "RIGHT"
            }

            // Reiniciar el reto
            livenessStage = 0
            livenessStableFrames = 0
            livenessStartTime = System.currentTimeMillis()

            captureMode = CaptureMode.VERIFY

            tvStatus.text =
                "Prueba de vida: mira directamente a la cámara."
        }
    }

    private fun createFaceLandmarker() {

        val baseOptions = BaseOptions.builder()
            .setModelAssetPath("face_landmarker.task")
            .build()

        val options = FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.IMAGE)
            .setNumFaces(1)
            .build()

        faceLandmarker =
            FaceLandmarker.createFromOptions(this, options)
    }

    private fun startCamera() {

        val cameraProviderFuture =
            ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({

            val cameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder()
                .build()
                .also {
                    it.setSurfaceProvider(viewFinder.surfaceProvider)
                }

            val imageAnalysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(
                    ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                )
                .setOutputImageFormat(
                    ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888
                )
                .build()

            imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
                analyzeImage(imageProxy)
            }

            val cameraSelector =
                CameraSelector.DEFAULT_FRONT_CAMERA

            try {
                cameraProvider.unbindAll()

                cameraProvider.bindToLifecycle(
                    this,
                    cameraSelector,
                    preview,
                    imageAnalysis
                )

                tvStatus.text = "Estado: Cámara lista"

            } catch (e: Exception) {
                tvStatus.text = "Error al iniciar cámara: ${e.message}"
            }

        }, ContextCompat.getMainExecutor(this))
    }


    private fun analyzeImage(imageProxy: ImageProxy) {

        var bitmap: Bitmap? = null
        var alignedFace: Bitmap? = null

        try {
            // Consultar qué operación solicitó el usuario
            val currentMode = captureMode

            if (currentMode == CaptureMode.NONE) return
            if (
                currentMode == CaptureMode.VERIFY &&
                System.currentTimeMillis() - livenessStartTime > livenessTimeout
            ) {
                captureMode = CaptureMode.NONE
                livenessStage = 0
                livenessStableFrames = 0

                runOnUiThread {
                    tvStatus.text =
                        "Tiempo agotado. Pulsa Verificar para intentarlo nuevamente."

                    Toast.makeText(
                        this,
                        "No se completó la prueba de vida",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                return
            }

            val landmarker = faceLandmarker ?: return

            // Convertir la imagen de la cámara a Bitmap
            bitmap = imageProxyToBitmap(imageProxy)

            // Preparar imagen para MediaPipe
            val mpImage = BitmapImageBuilder(bitmap).build()

            // Detectar el rostro
            val result = landmarker.detect(mpImage)

            val landmarks = result.faceLandmarks().firstOrNull()

            if (landmarks == null) {

                if (currentMode == CaptureMode.VERIFY) {
                    livenessStableFrames = 0
                }

                runOnUiThread {
                    tvStatus.text = "Buscando rostro..."
                }

                return
            }

            if (currentMode == CaptureMode.REGISTER) {

                val detectedPose = detectHeadPose(landmarks)

                val expectedPose = when (registrationStep) {
                    0 -> "FRONT"
                    1 -> "LEFT"
                    2 -> "RIGHT"
                    else -> "UNKNOWN"
                }

                if (detectedPose != expectedPose) {

                    runOnUiThread {

                        tvStatus.text = when (expectedPose) {
                            "FRONT" -> "Mira directamente a la cámara."
                            "LEFT" -> "Gira un poco más hacia la izquierda."
                            "RIGHT" -> "Gira un poco más hacia la derecha."
                            else -> "Posición no válida."
                        }
                    }

                    return
                }
            }


            // Evitar procesar varias veces la misma solicitud
            // El registro utiliza una sola captura por solicitud.
// La verificación mantiene la cámara activa mientras se realiza el reto.
            if (currentMode == CaptureMode.REGISTER) {
                captureMode = CaptureMode.NONE
            }

// Alinear el rostro detectado
            val faceAligner = FaceAligner()
            alignedFace = faceAligner.align(bitmap, landmarks)

            when (currentMode) {


                CaptureMode.REGISTER -> {

                    val faceCopy = alignedFace.copy(
                        Bitmap.Config.ARGB_8888,
                        false
                    )

                    registrationFaces.add(faceCopy)
                    registrationStep++

                    if (registrationStep == 3) {

                        val saved = verificationManager.registerThree(
                            registrationFaces
                        )

                        registrationFaces.forEach {
                            it.recycle()
                        }

                        registrationFaces.clear()
                        registrationInProgress = false
                        registrationStep = 0

                        runOnUiThread {

                            if (saved) {
                                tvStatus.text =
                                    "Tres capturas registradas correctamente"

                                Toast.makeText(
                                    this,
                                    "Registro facial exitoso",
                                    Toast.LENGTH_SHORT
                                ).show()

                            } else {
                                tvStatus.text =
                                    "No se pudieron guardar los embeddings"
                            }

                            btnRegister.text = "Registrar rostro"
                        }

                    } else {

                        runOnUiThread {

                            tvStatus.text = when (registrationStep) {
                                1 -> "Primera captura guardada. Pulsa Registrar rostro y gira ligeramente a la izquierda."
                                2 -> "Segunda captura guardada. Pulsa Registrar rostro y gira ligeramente a la derecha."
                                else -> "Continuar registro"
                            }
                        }
                    }
                }


                CaptureMode.VERIFY -> {

                    // Comprobar si el reto superó el tiempo permitido
                    val elapsedTime =
                        System.currentTimeMillis() - livenessStartTime

                    if (elapsedTime > livenessTimeout) {

                        captureMode = CaptureMode.NONE
                        livenessStage = 0
                        livenessStableFrames = 0

                        runOnUiThread {
                            tvStatus.text =
                                "Tiempo agotado. Pulsa Verificar para intentarlo nuevamente."

                            Toast.makeText(
                                this,
                                "No se completó la prueba de vida",
                                Toast.LENGTH_SHORT
                            ).show()
                        }

                        return
                    }

                    val detectedPose = detectHeadPose(landmarks)

                    when (livenessStage) {

                        // ETAPA 1: mirar de frente
                        0 -> {

                            if (detectedPose == "FRONT") {
                                livenessStableFrames++
                            } else {
                                livenessStableFrames = 0
                            }

                            runOnUiThread {
                                tvStatus.text =
                                    "Reto 1/3: mira directamente a la cámara.\n" +
                                            "Detección: $detectedPose\n" +
                                            "Estabilidad: $livenessStableFrames/$requiredStableFrames"
                            }

                            if (livenessStableFrames >= requiredStableFrames) {

                                livenessStage = 1
                                livenessStableFrames = 0

                                runOnUiThread {
                                    tvStatus.text =
                                        if (livenessTarget == "LEFT") {
                                            "Reto 2/3: gira hacia la izquierda."
                                        } else {
                                            "Reto 2/3: gira hacia la derecha."
                                        }
                                }
                            }

                            return
                        }

                        // ETAPA 2: realizar el giro aleatorio
                        // ETAPA 2: realizar el giro aleatorio
                        1 -> {

                            if (detectedPose == livenessTarget) {
                                livenessStableFrames++
                            } else {
                                livenessStableFrames = 0
                            }

                            runOnUiThread {
                                tvStatus.text =
                                    "Reto 2/3: gira hacia ${if (livenessTarget == "LEFT") "la izquierda" else "la derecha"}.\n" +
                                            "Detectado: $detectedPose\n" +
                                            "Estabilidad: $livenessStableFrames/$requiredStableFrames"
                            }

                            if (livenessStableFrames >= requiredStableFrames) {

                                livenessStage = 2
                                livenessStableFrames = 0

                                runOnUiThread {
                                    tvStatus.text =
                                        "Reto 3/3: vuelve a mirar de frente."
                                }
                            }

                            return
                        }

                        // ETAPA 3: regresar a la posición frontal
                        2 -> {

                            if (detectedPose == "FRONT") {
                                livenessStableFrames++
                            } else {
                                livenessStableFrames = 0
                            }

                            if (livenessStableFrames < requiredStableFrames) {
                                return
                            }

                            // Reto completado
                            livenessStage = 3
                            captureMode = CaptureMode.NONE

                            runOnUiThread {
                                tvStatus.text =
                                    "Reto completado. Verificando identidad..."
                            }

                            val comparison =
                                if (verificationManager.hasRegisteredEmbeddings()) {
                                    verificationManager.verifyWithEmbeddings(alignedFace)
                                } else {
                                    verificationManager.verify(alignedFace)
                                }

                            runOnUiThread {

                                if (comparison == null) {

                                    tvStatus.text =
                                        "No fue posible verificar el rostro"

                                } else if (comparison.isSamePerson) {

                                    tvStatus.text =
                                        "Coincidencia facial detectada"

                                    Toast.makeText(
                                        this,
                                        "Coincidencia encontrada",
                                        Toast.LENGTH_SHORT
                                    ).show()

                                } else {

                                    tvStatus.text =
                                        "No se encontró coincidencia"

                                    Toast.makeText(
                                        this,
                                        "Los rostros no coinciden",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }

                            return
                        }

                        else -> {
                            captureMode = CaptureMode.NONE
                            return
                        }
                    }
                }

                CaptureMode.NONE -> {
                    // No realizar ninguna operación
                }
            }

        } catch (e: Exception) {

            captureMode = CaptureMode.NONE

            runOnUiThread {
                tvStatus.text = "Error al procesar rostro: ${e.message}"
            }

        } finally {

            alignedFace?.recycle()
            bitmap?.recycle()
            imageProxy.close()
        }
    }


    private fun imageProxyToBitmap(imageProxy: ImageProxy): Bitmap {

        val plane = imageProxy.planes[0]
        val buffer = plane.buffer

        val width = imageProxy.width
        val height = imageProxy.height

        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride

        val pixels = IntArray(width * height)

        for (y in 0 until height) {
            for (x in 0 until width) {

                val index = y * rowStride + x * pixelStride

                val r = buffer.get(index).toInt() and 0xFF
                val g = buffer.get(index + 1).toInt() and 0xFF
                val b = buffer.get(index + 2).toInt() and 0xFF

                pixels[y * width + x] =
                    (0xFF shl 24) or
                            (r shl 16) or
                            (g shl 8) or b
            }
        }

        val bitmap = Bitmap.createBitmap(
            pixels,
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        val rotation = imageProxy.imageInfo.rotationDegrees

        if (rotation == 0) {
            return bitmap
        }

        val matrix = Matrix().apply {
            postRotate(rotation.toFloat())
        }

        val rotatedBitmap = Bitmap.createBitmap(
            bitmap,
            0,
            0,
            width,
            height,
            matrix,
            true
        )

        bitmap.recycle()

        return rotatedBitmap
    }

    private fun allPermissionsGranted(): Boolean {
        return REQUIRED_PERMISSIONS.all {
            ContextCompat.checkSelfPermission(
                baseContext,
                it
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (requestCode == REQUEST_CODE_PERMISSIONS) {
            if (allPermissionsGranted()) {
                startCamera()
            } else {
                Toast.makeText(
                    this,
                    "Permiso de cámara denegado",
                    Toast.LENGTH_SHORT
                ).show()

                finish()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        // Detener el procesamiento de la cámara.
        cameraExecutor.shutdown()

        // Cerrar MediaPipe.
        faceLandmarker?.close()
        faceLandmarker = null

        // Cerrar TensorFlow Lite.
        if (::verificationManager.isInitialized) {
            verificationManager.close()
        }
    }

    private fun detectHeadPose(
        landmarks: List<com.google.mediapipe.tasks.components.containers.NormalizedLandmark>
    ): String {

        if (landmarks.size <= 362) return "UNKNOWN"

        // Centro del ojo izquierdo
        val leftEyeCenter =
            (landmarks[33].x() + landmarks[133].x()) / 2f

        // Centro del ojo derecho
        val rightEyeCenter =
            (landmarks[362].x() + landmarks[263].x()) / 2f

        // Posición de la nariz
        val nose = landmarks[1].x()

        val eyeDistance =
            kotlin.math.abs(rightEyeCenter - leftEyeCenter)

        if (eyeDistance < 0.001f) return "UNKNOWN"

        val eyeCenter =
            (leftEyeCenter + rightEyeCenter) / 2f

        val offset =
            (nose - eyeCenter) / eyeDistance

        return when {
            kotlin.math.abs(offset) < 0.18f -> "FRONT"
            offset > 0.25f -> "LEFT"
            offset < -0.25f -> "RIGHT"
            else -> "UNKNOWN"
        }
    }


}
