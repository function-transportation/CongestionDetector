package com.example.fd.camera

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileOutputStream

class ObjectDetectorFactory {
    private companion object {
        const val TAG = "ObjectDetectorFactory"
        const val MODEL_FILE_NAME = "yolox.torchscript.pt"
    }

    /**
     * ObjectDetectorを作成します
     * @param context Androidコンテキスト
     * @return 初期化されたObjectDetector、失敗時はnull
     */
    fun createObjectDetector(context: Context): ObjectDetector? {
        return try {
            // モデルファイルをassetsから読み込んで一時ファイルとして保存
            val weightsPath = prepareModelFile(context)
            if (weightsPath != null) {
                ObjectDetector(weightsPath)
            } else {
                Log.e(TAG, "モデルファイルの準備に失敗しました")
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "ObjectDetectorの作成に失敗しました: ${e.message}")
            null
        }
    }

    /**
     * モデルファイルをassetsから読み込んで一時ファイルとして保存します
     * @param context Androidコンテキスト
     * @return モデルファイルの絶対パス、失敗時はnull
     */
    private fun prepareModelFile(context: Context): String? {
        return try {
            val weightsPath = File(context.filesDir, MODEL_FILE_NAME).absolutePath
            val modelFile = File(weightsPath)
            
            // ファイルが既に存在する場合はそのまま返す
            if (modelFile.exists()) {
                Log.d(TAG, "モデルファイルは既に存在します: $weightsPath")
                return weightsPath
            }

            // assetsからファイルをコピー
            context.assets.open(MODEL_FILE_NAME).use { input ->
                FileOutputStream(weightsPath).use { output ->
                    input.copyTo(output)
                }
            }
            
            Log.d(TAG, "モデルファイルを準備しました: $weightsPath")
            weightsPath
        } catch (e: Exception) {
            Log.e(TAG, "モデルファイルの準備に失敗しました: ${e.message}")
            null
        }
    }
} 