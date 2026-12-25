package com.lindajw.app

import android.os.Bundle
import android.webkit.CookieManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.lindajw.app.ui.AppRoot
import com.lindajw.app.data.AppSettings
import com.lindajw.app.data.GrabberSettings
import com.lindajw.app.data.UserScriptStore
import com.lindajw.app.ui.theme.NEFUTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        CookieManager.getInstance().setAcceptCookie(true)
        AppSettings.init(this)
        UserScriptStore.init(this)
        GrabberSettings.init(this)
        setContent {
            NEFUTheme {
                AppRoot()
            }
        }
    }
}
