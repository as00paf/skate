package com.pafoid.skate.editor.operations

import java.util.IllformedLocaleException
import java.util.Locale

internal object LanguageCodes {
    fun isValid(code: String): Boolean {
        val locale = try {
            Locale.Builder().setLanguageTag(code.replace('_', '-')).build()
        } catch (_: IllformedLocaleException) {
            return false
        }
        return isNamed(locale.language, locale.getDisplayLanguage(Locale.ENGLISH)) &&
            (locale.country.isEmpty() || isNamed(locale.country, locale.getDisplayCountry(Locale.ENGLISH)))
    }

    private fun isNamed(code: String, name: String): Boolean = code.isNotEmpty() && name != code
}
