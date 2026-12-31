package com.mohamedsaad.eldeeb

import com.mohamedsaad.eldeeb.engine.Aria2Exception
import com.mohamedsaad.eldeeb.ui.Strings

/**
 * The one place a machine's complaint becomes an Arabic sentence.
 *
 * aria2 answers in its own vocabulary ("Timeout.", "HTTP/1.1 403 Forbidden", "aria2 2: ..."),
 * the extractor answers in English, and a web page answers in JavaScript. None of that is a
 * thing to show a person who reads Arabic. Our own sentences are already Arabic, so they pass
 * through untouched - this only translates the ones that are not.
 */
object PlainError {

    val GENERIC: String get() = Strings.get(R.string.err_generic)

    /**
     * True only for a genuine certificate or handshake complaint. Deliberately narrower than
     * the substring test that picks the Arabic sentence: a URL or an unrelated word containing
     * "ssl" must not make the app claim the server's certificate is bad.
     */
    fun isTlsFailure(raw: String?): Boolean {
        val text = raw?.lowercase() ?: return false
        return text.contains("ssl/tls handshake") ||
            text.contains("certificate") ||
            text.contains("certpath") ||
            text.contains("ssl handshake") ||
            text.contains("tls handshake") ||
            text.contains("unable to get local issuer")
    }

    /** Any Arabic letter means the line was written for a person, not printed by a machine. */
    fun isArabic(text: String): Boolean = text.any { it in '\u0600'..'\u06FF' }

    fun forThrowable(error: Throwable?): String {
        if (error == null) return GENERIC
        val raw = error.message.orEmpty()
        if (raw.isNotBlank() && isArabic(raw)) return raw
        if (error is Aria2Exception) return forAria2(error.code, raw)
        return forText(raw)
    }

    /** aria2's own error codes, from its manual, each one turned into what it means for him. */
    fun forAria2(code: Int, message: String = ""): String = when (code) {
        2 -> TIMEOUT
        3 -> NOT_FOUND
        4 -> TOO_MANY_TRIES
        5 -> TOO_SLOW
        6 -> NETWORK
        8 -> NO_RESUME
        9 -> NO_SPACE
        13 -> ALREADY_THERE
        16, 17 -> CANT_WRITE
        18 -> CANT_MKDIR
        19 -> NO_HOST
        22 -> BAD_RESPONSE
        23 -> TOO_MANY_REDIRECTS
        24 -> NEEDS_SIGN_IN
        29 -> SERVER_BUSY
        32 -> CHECKSUM
        1, 7, 10, 11, 12, 14, 15, 20, 21, 25, 26, 27, 28, 30, 31 -> forText(message)
        else -> forText(message)
    }

    /** The English text aria2, the extractor or a page left behind, read for its meaning. */
    fun forText(raw: String): String {
        val text = raw.lowercase()
        if (text.isBlank()) return GENERIC
        return when {
            text.contains("not enough disk") || text.contains("no space") ||
                text.contains("disk full") || text.contains("enospc") -> NO_SPACE

            text.contains("timeout") || text.contains("timed out") -> TIMEOUT

            text.contains("name resolution") || text.contains("unable to resolve host") ||
                text.contains("unknownhost") || text.contains("no address associated") -> NO_HOST

            text.contains("403") || text.contains("forbidden") -> REFUSED
            text.contains("401") || text.contains("unauthorized") -> NEEDS_SIGN_IN
            text.contains("404") || text.contains("not found") -> NOT_FOUND
            text.contains("429") || text.contains("too many requests") -> SERVER_BUSY
            text.contains("503") || text.contains("502") || text.contains("500") ||
                text.contains("internal server error") -> SERVER_BUSY

            // "unable to get local issuer" and "self signed certificate in certificate chain"
            // are both what OpenSSL says when it has no trust store at all: with nothing to
            // verify against, every chain looks self-signed. That is the app's fault, not the
            // server's, and the sentence has to say so.
            text.contains("unable to get local issuer") ||
                text.contains("self signed certificate") ||
                text.contains("failed to load trusted ca") ||
                text.contains("ca certificates") -> NO_TRUST_STORE

            text.contains("certificate") || text.contains("ssl") ||
                text.contains("tls") || text.contains("certpath") -> BAD_CERT

            text.contains("permission") || text.contains("eacces") ||
                text.contains("operation not permitted") -> CANT_WRITE

            text.contains("connect") || text.contains("network") ||
                text.contains("unreachable") || text.contains("reset") ||
                text.contains("broken pipe") || text.contains("refused") -> NETWORK

            text.contains("empty response") || text.contains("http 5") -> ENGINE
            text.contains("stream") || text.contains("manifest") -> STREAM
            else -> GENERIC
        }
    }

    val TIMEOUT: String get() = Strings.get(R.string.err_timeout)
    val NETWORK: String get() = Strings.get(R.string.err_network)
    val NO_HOST: String get() = Strings.get(R.string.err_no_host)
    val NOT_FOUND: String get() = Strings.get(R.string.err_not_found)
    val REFUSED: String get() = Strings.get(R.string.err_refused)
    val NEEDS_SIGN_IN: String get() = Strings.get(R.string.err_needs_sign_in)
    val SERVER_BUSY: String get() = Strings.get(R.string.err_server_busy)
    val TOO_MANY_TRIES: String get() = Strings.get(R.string.err_too_many_tries)
    val TOO_SLOW: String get() = Strings.get(R.string.err_too_slow)
    val NO_RESUME: String get() = Strings.get(R.string.err_no_resume)
    val NO_SPACE: String get() = Strings.get(R.string.err_no_space)
    val CANT_WRITE: String get() = Strings.get(R.string.err_cant_write)
    val CANT_MKDIR: String get() = Strings.get(R.string.err_cant_mkdir)
    val ALREADY_THERE: String get() = Strings.get(R.string.err_already_there)
    val BAD_RESPONSE: String get() = Strings.get(R.string.err_bad_response)
    val TOO_MANY_REDIRECTS: String get() = Strings.get(R.string.err_too_many_redirects)
    val BAD_CERT: String get() = Strings.get(R.string.err_bad_cert)
    val NO_TRUST_STORE: String get() = Strings.get(R.string.err_tls_no_trust)
    val CHECKSUM: String get() = Strings.get(R.string.err_checksum)
    val STREAM: String get() = Strings.get(R.string.err_stream)
    val ENGINE: String get() = Strings.get(R.string.err_engine)
}
