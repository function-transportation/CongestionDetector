package com.example.fd.camera

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.IOException

/**
 * アプリケーション設定を管理するクラス
 * assets/config.json から設定を読み込む
 */
object AppConfig {
    private const val TAG = "AppConfig"
    private const val CONFIG_FILE = "config.json"
    
    // デフォルト値 (config.jsonのデフォルト値)
    private const val DEFAULT_DETECTION_INTERVAL_MS = 10_000L
    private const val DEFAULT_CONGESTION_THRESHOLD = 10
    private const val DEFAULT_DAILY_REPORT_HOUR = 23
    private const val DEFAULT_DAILY_REPORT_MINUTE = 59
    
    private var config: JSONObject? = null
    
    /**
     * 設定を初期化（アプリ起動時に一度呼び出す）
     */
    fun initialize(context: Context) {
        try {
            val inputStream = context.assets.open(CONFIG_FILE)
            val configText = inputStream.bufferedReader().use { it.readText() }
            config = JSONObject(configText)
            Log.d(TAG, "設定ファイルを読み込みました: $configText")
        } catch (e: IOException) {
            Log.e(TAG, "設定ファイルの読み込みに失敗しました。デフォルト値を使用します: ${e.message}")
            config = null
        } catch (e: Exception) {
            Log.e(TAG, "設定ファイルの解析に失敗しました。デフォルト値を使用します: ${e.message}")
            config = null
        }
    }
    
    /**
     * 検出処理の実行間隔（ミリ秒）
     */
    val detectionIntervalMs: Long
        get() = config?.optLong("detection_interval_ms", DEFAULT_DETECTION_INTERVAL_MS) 
            ?: DEFAULT_DETECTION_INTERVAL_MS
    
    /**
     * 混雑判定の閾値（人数）
     */
    val congestionThreshold: Int
        get() = config?.optInt("congestion_threshold", DEFAULT_CONGESTION_THRESHOLD) 
            ?: DEFAULT_CONGESTION_THRESHOLD
    
    /**
     * 日次レポートの時刻（時）
     */
    val dailyReportHour: Int
        get() = config?.optInt("daily_report_hour", DEFAULT_DAILY_REPORT_HOUR) 
            ?: DEFAULT_DAILY_REPORT_HOUR
    
    /**
     * 日次レポートの時刻（分）
     */
    val dailyReportMinute: Int
        get() = config?.optInt("daily_report_minute", DEFAULT_DAILY_REPORT_MINUTE) 
            ?: DEFAULT_DAILY_REPORT_MINUTE
}
