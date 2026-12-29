package com.safa.app

import android.app.Application
import com.safa.app.data.Notifications

/**
 * نقطة دخول تطبيق صَفا — تهيئة قناة الإشعارات عند الإقلاع.
 */
class SafaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannel(this)
    }
}
