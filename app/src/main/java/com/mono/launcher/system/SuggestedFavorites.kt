package com.mono.launcher.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.Telephony
import com.mono.launcher.data.AppEntry
import com.mono.launcher.data.AppKey

/** Everyday apps to pre-tick in onboarding: the phone's own choice for calls, messages, web and so on. */
object SuggestedFavorites {
    private const val MAX = 6

    fun find(context: Context, apps: List<AppEntry>): List<AppKey> {
        val pm = context.packageManager
        fun resolve(intent: Intent) = runCatching { pm.resolveActivity(intent, 0)?.activityInfo?.packageName }.getOrNull()
        fun category(name: String) = resolve(Intent(Intent.ACTION_MAIN).addCategory(name))

        // Lazy, so nothing more is looked up once MAX apps are found.
        val packages = sequenceOf<() -> String?>(
            { resolve(Intent(Intent.ACTION_DIAL)) },
            { runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull() },
            { resolve(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)) },
            { resolve(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) },
            { category(Intent.CATEGORY_APP_GALLERY) },
            { category(Intent.CATEGORY_APP_MAPS) },
            { category(Intent.CATEGORY_APP_EMAIL) },
        )
        // With no default set, Android answers with its chooser, which matches no installed app here.
        val personal = apps.filter { it.profileTag == null }.groupBy { it.packageName }
        return packages
            .mapNotNull { it() }
            .distinct()
            .mapNotNull { pkg ->
                val entries = personal[pkg] ?: return@mapNotNull null
                val main = pm.getLaunchIntentForPackage(pkg)?.component?.className
                (entries.firstOrNull { it.activityName == main } ?: entries.first()).key
            }
            .take(MAX)
            .toList()
    }
}
