// Copyright (c) 2026 Fancy (zyfzsi) <https://github.com/zyfzsi/NinebotDash>
// SPDX-License-Identifier: GPL-3.0-only
// Licensed under the GNU General Public License v3.0 with additional terms under Section 7 (see NOTICE).

package com.zyfzsi.ninebotdash.media

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Notification-listener entry point used purely to obtain the notification-access grant, which lets
 * [NowPlayingBridge] query [android.media.session.MediaSessionManager] active sessions root-free.
 * It never reads or stores notification content.
 */
class NowPlayingListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        notifyBridge()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        notifyBridge()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        notifyBridge()
    }

    private fun notifyBridge() {
        runCatching { NowPlayingBridge.get(applicationContext).onListenerEvent() }
    }
}
