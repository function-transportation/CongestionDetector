package com.example.fd.camera

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// 検出データのログ記録とCSV出力を管理するクラス
class DetectionDataLogger(private val context: Context) {
    private companion object {
        const val TAG = "DetectionDataLogger"
    }
    
    private val dataRecords = mutableListOf<DetectionRecord>()
    
    // 検出データを記録
    fun logDetection(detectionCount: Int, loopNumber: Int) {
        
        val record = DetectionRecord(
            timestamp = System.currentTimeMillis(),
            detectionCount = detectionCount,
            loopNumber = loopNumber
        )
        
        synchronized(dataRecords) {
            dataRecords.add(record)
        }
        
    }
    
    suspend fun exportTodaysDataToCsv(): File? = withContext(Dispatchers.IO) {
        // JST基準で今日の日付を取得
        val jstFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).apply {
            timeZone = TimeZone.getTimeZone("Asia/Tokyo")
        }
        val today = jstFormatter.format(Date())
        Log.d(TAG, "今日の日付: $today")
        
        synchronized(dataRecords) {
            Log.d(TAG, "全レコード数: ${dataRecords.size}")
            
            // 全レコードの日付をログ出力
            dataRecords.forEach { record ->
                Log.d(TAG, "レコード日付: ${record.getDateString()}, 時刻: ${record.timestamp}")
            }
            
            val todaysRecords = dataRecords.filter { it.getDateString() == today }
            Log.d(TAG, "今日のレコード数: ${todaysRecords.size}")
            
            if (todaysRecords.isEmpty()) {
                Log.w(TAG, "今日のデータがありません")
                return@withContext null
            }
            
            try {
                // CSVファイルを作成
                val csvDir = File(context.filesDir, "csv_reports")
                if (!csvDir.exists()) {
                    csvDir.mkdirs()
                }
                
                val csvFile = File(csvDir, "detection_report_$today.csv")
                
                FileWriter(csvFile).use { writer ->
                    // ヘッダーを書き込み
                    writer.write(DetectionRecord.getCsvHeader() + "\n")
                    
                    // データを書き込み
                    todaysRecords.forEach { record ->
                        writer.write(record.toCsvRow() + "\n")
                    }
                }
                
                Log.i(TAG, "CSVファイルを作成しました: ${csvFile.absolutePath}")
                Log.i(TAG, "出力レコード数: ${todaysRecords.size}")
                
                csvFile
            } catch (e: Exception) {
                Log.e(TAG, "CSVファイルの作成に失敗しました: ${e.message}")
                null
            }
        }
    }
    
    // 古いデータを削除（メモリ管理のため）
    fun cleanupOldData(daysToKeep: Int = 7) {
        val cutoffTime = System.currentTimeMillis() - (daysToKeep * 24 * 60 * 60 * 1000L)
        
        synchronized(dataRecords) {
            val oldSize = dataRecords.size
            dataRecords.removeAll { it.timestamp < cutoffTime }
            val newSize = dataRecords.size
            
            if (oldSize != newSize) {
                Log.d(TAG, "古いデータを削除しました: ${oldSize - newSize}件")
            }
        }
    }
    
    // 今日のデータ数を取得

    fun getTodaysDataCount(): Int {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        
        synchronized(dataRecords) {
            return dataRecords.count { it.getDateString() == today }
        }
    }
} 