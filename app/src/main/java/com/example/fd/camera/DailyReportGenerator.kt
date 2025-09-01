package com.example.fd.camera

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone
/**
 * 日次レポート生成・送信機能
 */
class DailyReportGenerator(private val context: Context) {
    
    private companion object {
        const val TAG = "DailyReportGenerator"
    }
    
    private val dataLogger: DetectionDataLogger
        get() = (context.applicationContext as CameraApplication).getDetectionDataLogger()
    
    private val slackNotifier = SlackNotifier(context)
    
    fun startDailyReportSchedule() {
        scheduleDailyReport()
    }
    
    private fun scheduleDailyReport() {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, DailyReportReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        
        // 設定ファイルから時刻を取得
        val reportHour = AppConfig.dailyReportHour
        val reportMinute = AppConfig.dailyReportMinute
        
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("Asia/Tokyo")).apply {
            set(Calendar.HOUR_OF_DAY, reportHour)
            set(Calendar.MINUTE, reportMinute)
            
            // 今日の指定時刻が既に過ぎている場合は明日に設定
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        
        alarmManager.setRepeating(
            AlarmManager.RTC_WAKEUP,
            calendar.timeInMillis,
            AlarmManager.INTERVAL_DAY,
            pendingIntent
        )
    }
    // 日時レポートを生成してSlackに送信
    suspend fun generateAndSendDailyReport() {
        try {
            // CSVファイルを作成
            val csvFile = dataLogger.exportTodaysDataToCsv()
            if (csvFile == null) {
                Log.w(TAG, "今日のデータが存在しないため、レポート生成をスキップ")
                return
            }
            // SlackにCSVファイルをアップロード
            val success = slackNotifier.uploadCsvFile(csvFile)
            if (success) {
                deleteOldCsvFiles()
            } else {
                Log.w(TAG, "日次レポートのSlackアップロードに失敗")
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "日次レポート処理中にエラー: ${e.message}")
        }
    }
    
    // 古いCSVファイルを削除
    private fun deleteOldCsvFiles(daysToKeep: Int = 7) {
        try {
            val csvDir = java.io.File(context.filesDir, "csv_reports")
            if (!csvDir.exists()) return
            
            val cutoffTime = System.currentTimeMillis() - (daysToKeep * 24 * 60 * 60 * 1000L)
            var deletedCount = 0
            
            csvDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".csv") && file.lastModified() < cutoffTime) {
                    if (file.delete()) {
                        deletedCount++
                    }
                }
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "古いCSVファイルの削除中にエラー: ${e.message}")
        }
    }
}

class DailyReportReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null) return
        
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? CameraApplication
                app?.getDailyReportGenerator()?.generateAndSendDailyReport()
            } catch (e: Exception) {
                Log.e("DailyReportReceiver", "日次レポート送信中にエラー: ${e.message}")
            }
        }
    }
} 