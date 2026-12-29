package com.lindajw.app

import android.app.Application
import com.lindajw.app.data.AppLog
import com.lindajw.app.data.AppSettings

/** 应用入口：进程启动即初始化设置并开始日志捕获。 */
class NefuJwApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppSettings.init(this)
        AppLog.init(this)
    }
}
