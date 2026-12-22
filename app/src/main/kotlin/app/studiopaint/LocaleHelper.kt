// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * In-app language choice that works on every supported Android version (minSdk 29).
 * The tag is kept in SharedPreferences and applied in Activity.attachBaseContext; null means "follow the system".
 */
object LocaleHelper {
    class Lang(val tag: String, val nativeName: String)

    // Names are written in their own language on purpose, so people can find theirs.
    val supported = listOf(
        Lang("en", "English"), Lang("es", "Español"), Lang("zh-CN", "中文（简体）"), Lang("pt", "Português"),
        Lang("fr", "Français"), Lang("de", "Deutsch"), Lang("ja", "日本語"), Lang("ar", "العربية"),
        Lang("hi", "हिन्दी"), Lang("ru", "Русский"),
    )

    private const val PREFS = "prefs"
    private const val KEY = "lang"

    fun saved(ctx: Context): String? = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)

    fun save(ctx: Context, tag: String?) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (tag == null) remove(KEY) else putString(KEY, tag)
        }.apply()
    }

    fun wrap(base: Context): Context {
        val tag = saved(base) ?: return base
        val loc = Locale.forLanguageTag(tag)
        Locale.setDefault(loc)
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(loc)
        cfg.setLayoutDirection(loc)
        return base.createConfigurationContext(cfg)
    }
}
