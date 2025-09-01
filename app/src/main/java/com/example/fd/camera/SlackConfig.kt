package com.example.fd.camera

/**
 * Slack設定の共通定数
 * 機密データは BuildConfig から取得
 */
object SlackConfig {
    // Bot設定
    const val BOT_USERNAME = "Camera Detection Bot"
    const val BOT_ICON = ":camera:"
    
    // Bot Tokenが設定されているかチェック
    fun isBotTokenConfigured(): Boolean {
        return try {
            BuildConfig.SLACK_BOT_TOKEN.isNotEmpty() && 
            BuildConfig.SLACK_BOT_TOKEN != "YOUR_SLACK_BOT_TOKEN_HERE"
        } catch (e: Exception) {
            false
        }
    }
    
    // Channel IDが設定されているかチェック
    fun isChannelIdConfigured(): Boolean {
        return try {
            BuildConfig.SLACK_CHANNEL_ID.isNotEmpty() && 
            BuildConfig.SLACK_CHANNEL_ID != "YOUR_SLACK_CHANNEL_ID_HERE"
        } catch (e: Exception) {
            false
        }
    }
} 