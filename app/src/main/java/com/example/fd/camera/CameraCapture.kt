package com.example.fd.camera

import android.content.Context
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import android.graphics.BitmapFactory
import android.view.Surface
import android.graphics.Matrix
import kotlin.coroutines.resume

class CameraCapture(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner
) {
    private companion object {
        const val TAG = "CameraCapture"
        // 回転設定
        private val TARGET_ROTATION = Surface.ROTATION_90
        private val ROTATION_DEGREES = 90f
    }

    private var imageCapture: ImageCapture? = null
    private var cameraProvider: ProcessCameraProvider? = null

    // カメラを初期化（横向き撮影）

    suspend fun initializeCamera(): Boolean {
        return withContext(Dispatchers.Main) {
            try {
                val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                cameraProvider = cameraProviderFuture.get()

                // ImageCaptureの設定（横向き固定）
                imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setTargetRotation(TARGET_ROTATION)  // ← 定数参照
                    .build()

                // プレビューの設定
                val preview = Preview.Builder()
                    .setTargetRotation(TARGET_ROTATION)  // ← 定数参照
                    .build()

                // カメラセレクター（背面カメラ）
                val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                // カメラをアンバインド
                cameraProvider?.unbindAll()

                // カメラをバインド
                cameraProvider?.bindToLifecycle(
                    lifecycleOwner,
                    cameraSelector,
                    preview,
                    imageCapture
                )

                true
            } catch (exception: Exception) {
                Log.e(TAG, "カメラの初期化に失敗: ${exception.message}")
                false
            }
        }
    }

    // 写真を撮影して直接Bitmapを返す

    suspend fun capturePhotoBitmap(): Bitmap? = withContext(Dispatchers.Main) {
        val imageCapture = this@CameraCapture.imageCapture ?: return@withContext null
        
        try {
            suspendCancellableCoroutine<Bitmap?> { continuation ->
                imageCapture.takePicture(
                    ContextCompat.getMainExecutor(context),
                    object : ImageCapture.OnImageCapturedCallback() {
                        override fun onCaptureSuccess(image: ImageProxy) {
                            val bitmap = imageProxyToBitmap(image)
                            image.close()
                            continuation.resume(bitmap)
                        }
                        
                        override fun onError(exception: ImageCaptureException) {
                            Log.e(TAG, "写真撮影に失敗: ${exception.message}")
                            continuation.resume(null)
                        }
                    }
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "撮影中にエラー: ${e.message}")
            null
        }
    }

    // ImageProxyをBitmapに変換（回転補正付き）
    
    private fun imageProxyToBitmap(image: ImageProxy): Bitmap? {
        return try {
            val buffer = image.planes[0].buffer
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            
            // 回転補正（90度時計回りに回転）
            val matrix = Matrix().apply {
                postRotate(ROTATION_DEGREES)  // ← 定数参照
            }
            
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (e: Exception) {
            Log.e(TAG, "ImageProxy → Bitmap変換エラー: ${e.message}")
            null
        }
    }

    // カメラリソースを解放
    fun cleanup() {
        cameraProvider?.unbindAll()
    }
} 