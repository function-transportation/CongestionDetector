package com.example.fd.camera

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class SlackNotifier(private val context: Context) {
    
    private companion object {
        const val TAG = "SlackNotifier"
        const val SLACK_API_BASE_URL = "https://slack.com/api/"
        const val MAX_RETRY_ATTEMPTS = 3
        const val INITIAL_RETRY_DELAY_MS = 1000L
        const val MAX_RETRY_DELAY_MS = 10000L
        const val BACKOFF_MULTIPLIER = 2
    }
    
    private val botToken: String = BuildConfig.SLACK_BOT_TOKEN
    private val channelId: String = BuildConfig.SLACK_CHANNEL_ID
    
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    // CSVファイルをSlackチャンネルにアップロード
    suspend fun uploadCsvFile(csvFile: File): Boolean = withContext(Dispatchers.IO) {
        if (!validateUploadPreconditions(csvFile)) {
            return@withContext false
        }
        return@withContext executeWithRetry("ファイルアップロード") {
            performFileUpload(csvFile)
        }
    }
    
    private fun validateUploadPreconditions(csvFile: File): Boolean {
        if (botToken == "YOUR_SLACK_BOT_TOKEN_HERE" || botToken.isBlank()) {
            Log.e(TAG, "Slack Bot Token未設定")
            return false
        }
        if (!csvFile.exists() || !csvFile.canRead() || csvFile.length() == 0L) {
            Log.e(TAG, "CSVファイル不正")
            return false
        }
        if (!isNetworkAvailable()) {
            Log.e(TAG, "ネットワーク未接続")
            return false
        }
        return true
    }
    
    private suspend fun performFileUpload(csvFile: File): Boolean {
        try {
            val (uploadUrl, fileId) = getUploadUrlAndFileId(csvFile.name, csvFile.length())
                ?: throw SlackApiException("アップロードURL取得失敗")

            if (!uploadFileToUrl(uploadUrl, csvFile)) {
                throw SlackApiException("ファイルアップロード失敗")
            }

            if (!completeUploadExternal(fileId, csvFile.name)) {
                throw SlackApiException("アップロード確定失敗")
            }
            return true
        } catch (e: Exception) {
            Log.e(TAG, "ファイルアップロードエラー: ${e.message}")
            throw SlackApiException("アップロードエラー", e)
        }
    }
    
    private suspend fun <T> executeWithRetry(
        operationName: String,
        operation: suspend () -> T
    ): T {
        var lastException: Exception? = null
        var delay = INITIAL_RETRY_DELAY_MS
        
        repeat(MAX_RETRY_ATTEMPTS) { attempt ->
            try {
                return operation()
            } catch (e: Exception) {
                lastException = e
                if (!isRetryableException(e) || attempt == MAX_RETRY_ATTEMPTS - 1) {
                    throw e
                }
                kotlinx.coroutines.delay(delay)
                delay = minOf(delay * BACKOFF_MULTIPLIER, MAX_RETRY_DELAY_MS)
            }
        }
        throw lastException ?: Exception("$operationName で不明なエラー")
    }
    
    private fun isRetryableException(e: Exception): Boolean {
        return when (e) {
            is IOException -> true
            is java.net.SocketTimeoutException -> true
            is java.net.ConnectException -> true
            is java.net.UnknownHostException -> false
            is SlackApiException -> e.isRetryable
            else -> false
        }
    }

    private suspend fun getUploadUrlAndFileId(filename: String, fileSize: Long): Pair<String, String>? {
        val url = "${SLACK_API_BASE_URL}files.getUploadURLExternal"
        val requestBody = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("token", botToken)
            .addFormDataPart("filename", filename)
            .addFormDataPart("length", fileSize.toString())
            .build()
        val request = Request.Builder()
            .url(url)
            .post(requestBody)
            .build()
        return client.newCall(request).execute().use { response ->
            handleUploadUrlResponse(response)
        }
    }
    
    private fun handleUploadUrlResponse(response: okhttp3.Response): Pair<String, String>? {
        if (!response.isSuccessful) {
            throw SlackApiException("HTTPエラー: ${response.code}", isRetryable = response.code in 500..599)
        }
        val responseBody = response.body?.string() ?: throw SlackApiException("空レスポンス")
        val json = JSONObject(responseBody)
        return if (json.getBoolean("ok")) {
            val uploadUrl = json.getString("upload_url")
            val fileId = json.getString("file_id")
            Pair(uploadUrl, fileId)
        } else {
            val error = json.optString("error", "不明なエラー")
            throw SlackApiException("APIエラー: $error", isRetryable = error != "invalid_auth")
        }
    }

    private suspend fun uploadFileToUrl(uploadUrl: String, file: File): Boolean {
        val requestBody = file.asRequestBody("application/octet-stream".toMediaType())
        
        val request = Request.Builder()
            .url(uploadUrl)
            .post(requestBody)
            .addHeader("Content-Type", "application/octet-stream")
            .build()

        return client.newCall(request).execute().use { response ->
            if (response.isSuccessful) {
                true
            } else {
                throw SlackApiException("アップロード失敗: ${response.code}", 
                    isRetryable = response.code in 500..599 || response.code == 429)
            }
        }
    }

    private suspend fun completeUploadExternal(fileId: String, title: String): Boolean {
        val url = "${SLACK_API_BASE_URL}files.completeUploadExternal"

        val json = JSONObject().apply {
            put("files", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", fileId)
                    put("title", title)
                })
            })
            put("channel_id", channelId)
        }
        val requestBody = json.toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $botToken")
            .addHeader("Content-Type", "application/json")
            .post(requestBody)
            .build()
        return client.newCall(request).execute().use { response ->
            handleCompleteUploadResponse(response)
        }
    }
    
    private fun handleCompleteUploadResponse(response: okhttp3.Response): Boolean {
        if (!response.isSuccessful) {
            throw SlackApiException("HTTPエラー: ${response.code}", isRetryable = response.code in 500..599)
        }
        val responseBody = response.body?.string() ?: throw SlackApiException("空レスポンス")
        val json = JSONObject(responseBody)
        return if (json.getBoolean("ok")) {
            true
        } else {
            val error = json.optString("error", "不明なエラー")
            throw SlackApiException("APIエラー: $error", isRetryable = error != "invalid_auth")
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
               capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    }

    // 混雑通知メッセージを送信
    suspend fun sendCongestionNotification(detectionCount: Int, threshold: Int): Boolean = withContext(Dispatchers.IO) {
        if (!validateNotificationPreconditions()) {
            return@withContext false
        }
        return@withContext executeWithRetry("混雑通知送信") {
            performCongestionNotification(detectionCount, threshold)
        }
    }

    private fun validateNotificationPreconditions(): Boolean {
        if (botToken == "YOUR_SLACK_BOT_TOKEN_HERE" || botToken.isBlank()) {
            Log.e(TAG, "Slack Bot Token未設定")
            return false
        }
        
        if (channelId == "YOUR_SLACK_CHANNEL_ID_HERE" || channelId.isBlank()) {
            Log.e(TAG, "Slack Channel ID未設定")
            return false
        }
        
        if (!isNetworkAvailable()) {
            Log.e(TAG, "ネットワーク未接続")
            return false
        }
        
        return true
    }

    private suspend fun performCongestionNotification(detectionCount: Int, threshold: Int): Boolean {
        val url = "${SLACK_API_BASE_URL}chat.postMessage"
        
        val currentTime = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).apply {
            timeZone = TimeZone.getTimeZone("Asia/Tokyo")
        }.format(Date())
        
        val message = "🚨 混雑検知アラート\n" +
                "検出された人数: ${detectionCount}人\n" +
                "閾値: ${threshold}人\n" +
                "時刻: $currentTime"

        val json = JSONObject().apply {
            put("channel", channelId)
            put("text", message)
            put("username", SlackConfig.BOT_USERNAME)
            put("icon_emoji", SlackConfig.BOT_ICON)
        }
        val requestBody = json.toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $botToken")
            .addHeader("Content-Type", "application/json")
            .post(requestBody)
            .build()
        return client.newCall(request).execute().use { response ->
            handleCongestionNotificationResponse(response)
        }
    }

    private fun handleCongestionNotificationResponse(response: okhttp3.Response): Boolean {
        if (!response.isSuccessful) {
            throw SlackApiException("HTTPエラー: ${response.code}", isRetryable = response.code in 500..599)
        }
        val responseBody = response.body?.string() ?: throw SlackApiException("空レスポンス")
        val json = JSONObject(responseBody)
        return if (json.getBoolean("ok")) {
            true
        } else {
            val error = json.optString("error", "不明なエラー")
            throw SlackApiException("APIエラー: $error", isRetryable = error != "invalid_auth")
        }
    }
}

class SlackApiException(
    message: String,
    cause: Throwable? = null,
    val isRetryable: Boolean = true
) : Exception(message, cause) 