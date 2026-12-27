package com.mono.launcher.notifications

import android.app.PendingIntent
import com.mono.launcher.data.AppEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton

/** One installed copy of an app: the same package can also exist in a work or clone profile. */
data class NotificationSource(val packageName: String, val userSerial: Long)

val AppEntry.notificationSource get() = NotificationSource(packageName, userSerial)

/** Latest notification for one app. In memory only, never persisted. */
data class NotificationState(
    val key: String,
    val source: NotificationSource,
    val title: String,
    val text: String,
    val postedAt: Long,
    val count: Int,
    val keys: List<String>,
    val contentIntent: PendingIntent?,
    val autoCancel: Boolean,
)

@Singleton
class NotificationStore @Inject constructor() {
    private val _bySource = MutableStateFlow<Map<NotificationSource, NotificationState>>(emptyMap())
    val bySource: StateFlow<Map<NotificationSource, NotificationState>> = _bySource.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private var listener: WeakReference<MonoNotificationListener>? = null

    internal fun attach(service: MonoNotificationListener) {
        listener = WeakReference(service)
        _connected.value = true
    }

    internal fun detach() {
        listener = null
        _connected.value = false
        _bySource.value = emptyMap()
    }

    internal fun publish(map: Map<NotificationSource, NotificationState>) {
        _bySource.value = map
    }

    fun dismiss(source: NotificationSource) {
        val state = _bySource.value[source] ?: return
        listener?.get()?.dismiss(state.keys)
        _bySource.value = _bySource.value - source
    }

    /** Opens the notification's own target; returns false if there was nothing to send. */
    fun open(source: NotificationSource): Boolean {
        val intent = _bySource.value[source]?.contentIntent ?: return false
        return runCatching { intent.send() }.isSuccess
    }

    /** Mirrors the shade: tapping an auto-cancel notification removes it. */
    fun dismissIfAutoCancel(source: NotificationSource) {
        if (_bySource.value[source]?.autoCancel == true) dismiss(source)
    }
}
