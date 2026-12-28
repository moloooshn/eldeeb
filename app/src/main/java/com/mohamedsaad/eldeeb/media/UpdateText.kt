package com.mohamedsaad.eldeeb.media
import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings

/**
 * The updater answers in its own vocabulary - "ALREADY_UP_TO_DATE", "UPDATED" - and that
 * must never reach a person who reads Arabic. Every outcome becomes a plain sentence here,
 * including the failures, so no enum and no stack text can leak into a toast.
 */
object UpdateText {

    val UP_TO_DATE: String get() = Strings.get(R.string.upd_up_to_date)

    fun forResult(raw: String, version: String?): String = when (raw.trim().uppercase()) {
        "ALREADY_UP_TO_DATE" -> UP_TO_DATE
        "UPDATED" -> if (version.isNullOrBlank()) {
            Strings.get(R.string.upd_updated)
        } else {
            Strings.get(R.string.upd_updated_version, version)
        }
        else -> if (version.isNullOrBlank()) Strings.get(R.string.upd_updated) else Strings.get(R.string.upd_current_version, version)
    }

    fun forFailure(error: Throwable?): String {
        val text = ((error?.javaClass?.simpleName ?: "") + " " + (error?.message ?: "")).lowercase()
        return when {
            text.contains("unable to resolve host") ||
                text.contains("unknownhost") ||
                text.contains("timeout") ||
                text.contains("timed out") ||
                text.contains("connect") ||
                text.contains("network") -> Strings.get(R.string.upd_fail_network)
            text.contains("space") || text.contains("no space") -> Strings.get(R.string.upd_fail_space)
            text.contains("permission") || text.contains("denied") -> Strings.get(R.string.upd_fail_permission)
            else -> Strings.get(R.string.upd_fail_other)
        }
    }

    /** True when the app is on the newest extractor, so the button can say so. */
    fun isCurrent(raw: String): Boolean = raw.trim().uppercase() == "ALREADY_UP_TO_DATE" ||
        raw.trim().uppercase() == "UPDATED"
}
