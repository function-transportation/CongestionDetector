package com.example.fd.camera

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 検出データのレコード
 */
data class DetectionRecord(
    val timestamp: Long,
    val detectionCount: Int,
    val loopNumber: Int
) {
    // CSV形式の文字列に変換（JST時間）
     
    fun toCsvRow(): String {
        val jstFormatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).apply {
            timeZone = TimeZone.getTimeZone("Asia/Tokyo")
        }
        val dateTime = jstFormatter.format(Date(timestamp))
        return "$dateTime,$detectionCount,$loopNumber"
    }
    
    // 日付を取得（YYYY-MM-DD形式、JST）
    fun getDateString(): String {
        val jstFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).apply {
            timeZone = TimeZone.getTimeZone("Asia/Tokyo")
        }
        return jstFormatter.format(Date(timestamp))
    }
    
    companion object {
        // CSVヘッダーを取得
        fun getCsvHeader(): String {
            return "DateTime,DetectionCount,LoopNumber"
        }
    }
} 