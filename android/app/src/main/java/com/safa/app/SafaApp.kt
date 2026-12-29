package com.safa.app

import android.app.Application
import com.safa.app.data.Notifications
import com.safa.app.data.PlayerNotifier
import com.safa.app.ui.PlayerHolder

/**
 * نقطة دخول تطبيق Sound ASO — تهيئة قنوات الإشعارات ومحرك التشغيل
 * على مستوى التطبيق، عشان المشغّل يكمل شغال حتى لو الواجهة اتقفلت.
 */
class SafaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannel(this)
        PlayerNotifier.ensureChannel(this)
        PlayerHolder.init(this)
    }
}
