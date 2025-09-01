package com.example.fd.camera

import android.app.Application

/**
 * アプリケーションクラス
 */
class CameraApplication : Application() {
    
    private lateinit var detectionDataLogger: DetectionDataLogger
    private lateinit var dailyReportGenerator: DailyReportGenerator
    
    override fun onCreate() {
        super.onCreate()
        
        // 設定を初期化
        AppConfig.initialize(this)
        
        // グローバルインスタンスを初期化
        detectionDataLogger = DetectionDataLogger(this)
        dailyReportGenerator = DailyReportGenerator(this)
        
        // 日次レポートのスケジュール
        dailyReportGenerator.startDailyReportSchedule()
    }
    
    fun getDetectionDataLogger(): DetectionDataLogger = detectionDataLogger
    fun getDailyReportGenerator(): DailyReportGenerator = dailyReportGenerator
} 