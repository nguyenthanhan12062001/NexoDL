package com.example.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import com.example.data.local.AppLanguage
import java.util.Locale

object LocaleHelper {
  fun wrapContext(base: Context, language: AppLanguage): Context {
    val locale = when (language) {
      AppLanguage.SYSTEM -> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
          Resources.getSystem().configuration.locales.get(0) ?: Locale.getDefault()
        } else {
          @Suppress("DEPRECATION")
          Resources.getSystem().configuration.locale ?: Locale.getDefault()
        }
      }
      AppLanguage.ENGLISH -> Locale.ENGLISH
      AppLanguage.VIETNAMESE -> Locale.Builder().setLanguage("vi").build()
      AppLanguage.INDONESIAN -> Locale.Builder().setLanguage("in").build()
    }
    Locale.setDefault(locale)
    val config = Configuration(base.resources.configuration)
    config.setLocale(locale)
    config.setLayoutDirection(locale)

    @Suppress("DEPRECATION")
    runCatching {
      base.resources.updateConfiguration(config, base.resources.displayMetrics)
    }

    val localized = base.createConfigurationContext(config)
    return object : ContextWrapper(base) {
      override fun getResources(): Resources = localized.resources
    }
  }

  tailrec fun findActivity(context: Context): Activity? =
    when (context) {
      is Activity -> context
      is ContextWrapper -> findActivity(context.baseContext)
      else -> null
    }
}
