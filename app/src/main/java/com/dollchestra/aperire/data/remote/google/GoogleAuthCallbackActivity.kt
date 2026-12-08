package com.dollchestra.aperire.data.remote.google

import android.os.Bundle
import androidx.activity.ComponentActivity
import com.dollchestra.aperire.data.AppDataRegistry

/**
 * 接收 Google OAuth2 PKCE 自定义 Scheme 重定向回调的无界面透明中转 Activity。
 */
class GoogleAuthCallbackActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppDataRegistry.googleAuthManager(applicationContext).handleRedirectUri(intent?.data)
        finish()
    }
}
