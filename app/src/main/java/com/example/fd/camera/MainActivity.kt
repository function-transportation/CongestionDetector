package com.example.fd.camera

import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.example.fd.camera.ui.theme.CameraRecorderTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.graphics.Bitmap
import com.example.fd.camera.AppConfig

class MainActivity : ComponentActivity() {
    private companion object {
        const val TAG = "MainActivity"
    }

    private var objectDetector: ObjectDetector? = null
    private lateinit var objectDetectorFactory: ObjectDetectorFactory
    private lateinit var slackNotifier: SlackNotifier
    private lateinit var cameraCapture: CameraCapture
    
    // ループ処理用のJob
    private var detectionLoopJob: Job? = null
    private var loopCount = 0

    private lateinit var detectionDataLogger: DetectionDataLogger

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        
        // 設定を初期化
        AppConfig.initialize(this)
        
        // 各コンポーネントを初期化
        objectDetectorFactory = ObjectDetectorFactory()
        slackNotifier = SlackNotifier(this)
        cameraCapture = CameraCapture(this, this)
        
        // DetectionDataLoggerを取得
        detectionDataLogger = (application as CameraApplication).getDetectionDataLogger()

        setContent {
            CameraRecorderTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {}
            }
        }
    }

    override fun onResume() {
        super.onResume()

        // カメラ権限チェック
        if (!VideoRecorder.checkPermission(this)) {
            val m = "camera & recordAudio permission is not granted"
            Log.w(TAG, m)
            showMessage(m)
            return
        }

        // ObjectDetectorを作成（まだ作成されていない場合）
        if (objectDetector == null) {
            objectDetector = objectDetectorFactory.createObjectDetector(this)
            if (objectDetector == null) {
                showMessage("ObjectDetectorの作成に失敗しました")
                return
            }
        }

        // 自動的に撮影と処理をループで開始
        startDetectionLoop()
    }

    override fun onPause() {
        // ループ処理を停止
        stopDetectionLoop()
        cameraCapture.cleanup()
        super.onPause()
    }

    /**
     * 検出ループを開始
     */
    private fun startDetectionLoop() {
        // 既存のループがある場合は停止
        stopDetectionLoop()
        
        val intervalMs = AppConfig.detectionIntervalMs
        Log.d(TAG, "検出ループを開始します（間隔: ${intervalMs / 1000}秒）")
        showMessage("検出ループを開始します")
        
        detectionLoopJob = lifecycleScope.launch {
            try {
                // カメラを初期化（一度だけ）
                Log.d(TAG, "カメラを初期化中...")
                val cameraInitialized = cameraCapture.initializeCamera()
                if (!cameraInitialized) {
                    Log.e(TAG, "カメラの初期化に失敗しました")
                    showMessage("カメラの初期化に失敗しました")
                    return@launch
                }
                Log.d(TAG, "カメラの初期化完了")

                // カメラ初期化後、少し待機
                delay(2000)

                // ループ処理開始
                while (true) {
                    loopCount++
                    
                    try {
                        // 撮影と物体検出を実行
                        executeCaptureAndDetection()
                    } catch (e: Exception) {
                        Log.e(TAG, "ループ処理でエラー: ${e.message}")
                        showMessage("処理中にエラーが発生しました")
                    }
                    
                    // 指定した間隔で待機
                    delay(intervalMs) 
                }
            } catch (e: Exception) {
                Log.e(TAG, "検出ループでエラー: ${e.message}")
                showMessage("検出ループでエラーが発生しました")
            }
        }
    }

    /**
     * 検出ループを停止
     */
    private fun stopDetectionLoop() {
        detectionLoopJob?.cancel()
        detectionLoopJob = null
    }

    /**
     * 撮影と物体検出を実行（1回分の処理）
     */
    private suspend fun executeCaptureAndDetection() {
        var bitmap: Bitmap? = null
        
        try {
            showMessage("撮影中...（${loopCount}回目）")
            Log.d(TAG, "写真撮影中")
            

            bitmap = cameraCapture.capturePhotoBitmap()
            if (bitmap == null) {
                Log.e(TAG, "写真撮影に失敗")
                showMessage("写真撮影に失敗しました")
                return
            }

            Log.d(TAG, "物体検出中")
            showMessage("物体検出中...（${loopCount}回目）")

            val detections = objectDetector?.detectObjects(bitmap, confidenceThreshold = 0.5f) ?: emptyList()

            detectionDataLogger.logDetection(detections.size, loopCount)

            // 閾値設定
            val threshold = AppConfig.congestionThreshold
            val isCongested = detections.size > threshold
            
            if (isCongested) {
                lifecycleScope.launch {
                    val success = slackNotifier.sendCongestionNotification(
                        detectionCount = detections.size,
                        threshold = threshold  
                    )
                    if (success) {
                        Log.i(TAG, "Slack通知を送信しました")
                        showMessage("混雑検知！Slack通知送信（${loopCount}回目）")
                    } else {
                        Log.w(TAG, "Slack通知の送信に失敗しました")
                        showMessage("混雑検知！（Slack通知失敗）")
                    }
                }
            } else {
                showMessage("正常状態（${loopCount}回目）")
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "処理中にエラー: ${e.message}")
        } finally {
            // メモリ解放
            bitmap?.recycle()
        }
    }

    private fun showMessage(message: String) {
        runOnUiThread {
            Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show()
        }
    }
}
