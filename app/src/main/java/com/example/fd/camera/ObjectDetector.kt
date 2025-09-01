package com.example.fd.camera

import android.graphics.Bitmap
import android.util.Log
import org.pytorch.IValue
import org.pytorch.Module
import org.pytorch.Tensor
import org.pytorch.torchvision.TensorImageUtils
import kotlin.math.*
import androidx.core.graphics.scale


// NMS用のデータクラス
data class Detection(
    val bbox: FloatArray,  // [x1, y1, x2, y2]
    val confidence: Float, // 信頼度
    val classId: Int      // クラスID
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as Detection
        if (!bbox.contentEquals(other.bbox)) return false
        if (confidence != other.confidence) return false
        if (classId != other.classId) return false
        return true
    }

    override fun hashCode(): Int {
        var result = bbox.contentHashCode()
        result = 31 * result + confidence.hashCode()
        result = 31 * result + classId
        return result
    }
}

class ObjectDetector(private val modelPath: String) {
    private companion object {
        const val TAG = "ObjectDetector"
    }

    private var module: Module? = null
    private val rgbMean = floatArrayOf(0.485f, 0.456f, 0.406f)
    val rgbStd = floatArrayOf(0.229f, 0.224f, 0.225f)

    init {
        loadModel()
    }

    private fun loadModel() {
        try {
            module = Module.load(modelPath)
            Log.d(TAG, "モデルの読み込みが完了しました")
        } catch (e: Exception) {
            Log.e(TAG, "モデルの読み込みに失敗しました: ${e.message}")
        }
    }

    fun detectObjects(bitmap: Bitmap, confidenceThreshold: Float = 0.5f): List<Detection> {
        val module = this.module ?: return emptyList()
        
        val startTime = System.nanoTime()
        
        val resizedBitmap = bitmap.scale(1088, 608)
        val resizeTime = System.nanoTime()

        val tensor: Tensor = TensorImageUtils.bitmapToFloat32Tensor(resizedBitmap, rgbMean, rgbStd)
        val preprocessTime = System.nanoTime()
        
        val outputTensor = module.forward(IValue.from(tensor)).toTensor()
        val inferenceTime = System.nanoTime()
        
        val shape = outputTensor.shape()
        
        val output = outputTensor.dataAsFloatArray
        
        // 信頼度が閾値以上の検出結果を抽出
        val numDetections = shape[1].toInt()
        val numFeatures = shape[2].toInt()
        
        val highConfidenceDetections = mutableListOf<FloatArray>()
        for (i in 0 until numDetections) {
            val startIndex: Int = i * numFeatures
            val confidence = output[startIndex + 4] // 5番目の要素が信頼度
            if (confidence >= confidenceThreshold) {
                val detection = FloatArray(6) { output[startIndex + it] }
                highConfidenceDetections.add(detection)
            }
        }

        // YOLOXの出力形式: (x_center, y_center, width, height) から (x1, y1, x2, y2) に変換
        val detections = highConfidenceDetections.map { detection ->
            val x_center = detection[0]
            val y_center = detection[1]
            val width = detection[2]
            val height = detection[3]
            
            val x1 = x_center - width / 2
            val y1 = y_center - height / 2
            val x2 = x_center + width / 2
            val y2 = y_center + height / 2
            
            Detection(
                bbox = floatArrayOf(x1, y1, x2, y2),
                confidence = detection[4],
                classId = 0  // クラスIDは一旦0固定
            )
        }

        // NMSを適用
        val nmsStartTime = System.nanoTime()
        val nmsResults = nonMaxSuppression(detections)
        val nmsEndTime = System.nanoTime()

        val endTime = System.nanoTime()

        return nmsResults
    }

    // IoU計算
    private fun calculateIoU(box1: FloatArray, box2: FloatArray): Float {
        val x1 = max(box1[0], box2[0])
        val y1 = max(box1[1], box2[1])
        val x2 = min(box1[2], box2[2])
        val y2 = min(box1[3], box2[3])
        
        val intersection = max(0f, x2 - x1) * max(0f, y2 - y1)
        val area1 = (box1[2] - box1[0]) * (box1[3] - box1[1])
        val area2 = (box2[2] - box2[0]) * (box2[3] - box2[1])
        val union = area1 + area2 - intersection
        
        return if (union > 0f) intersection / union else 0f
    }
    
    // NMS実装
    private fun nonMaxSuppression(
        detections: List<Detection>,
        iouThreshold: Float = 0.9f
    ): List<Detection> {
        if (detections.isEmpty()) return emptyList()
        
        // 信頼度でソート
        val sortedDetections = detections.sortedByDescending { it.confidence }.toMutableList()
        val selected = mutableListOf<Detection>()
        
        while (sortedDetections.isNotEmpty()) {
            // 最も信頼度の高い検出結果を選択
            val current = sortedDetections.first()
            selected.add(current)
            
            // 残りの検出結果から重複を除去
            val remaining = sortedDetections.drop(1).filter { detection ->
                // 同じクラスでない場合はスキップ
                if (detection.classId != current.classId) return@filter true
                
                // IoUが閾値未満のものだけを残す
                calculateIoU(current.bbox, detection.bbox) < iouThreshold
            }
            
            sortedDetections.clear()
            sortedDetections.addAll(remaining)
        }
        
        return selected
    }
} 