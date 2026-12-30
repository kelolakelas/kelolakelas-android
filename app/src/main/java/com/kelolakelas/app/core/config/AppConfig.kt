package com.kelolakelas.app.core.config

import com.kelolakelas.app.BuildConfig

data class AppConfig(
    val environmentName: String = BuildConfig.ENV_NAME,
    val apiBaseUrl: String = BuildConfig.API_BASE_URL,
    val webBaseUrl: String = BuildConfig.WEB_BASE_URL,
    val appVersion: String = BuildConfig.VERSION_NAME,
)
