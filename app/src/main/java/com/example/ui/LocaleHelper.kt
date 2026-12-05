package com.example.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import com.example.data.local.AppLanguage
import java.util.Locale

object LocaleHelper {
  fun wrapContext(base: Context, language: AppLanguage): Context {
    if (language == AppLanguage.SYSTEM) return base
    val locale = Locale.forLanguageTag(language.code)
    Locale.setDefault(locale)
    val config = Configuration(base.resources.configuration)
    config.setLocale(locale)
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
