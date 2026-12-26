package com.anyfilm.app.data.download

/**
 * True when [name] is a single plain path segment that can be resolved inside
 * the app's documents directory without escaping it. Remote titles, URLs and
 * persisted job records are untrusted input; separators, NUL and the special
 * "." / ".." entries are rejected so a download can never write outside the
 * private files directory.
 */
internal fun isSafeDocumentName(name: String): Boolean =
    name.isNotEmpty() &&
        name != "." &&
        name != ".." &&
        name.none { it == '/' || it == '\\' || it == '\u0000' }

/**
 * Only https URLs are handed to the background download service. Plain http
 * is blocked by the network security config anyway; refusing it up front makes
 * the failure explicit and never sends request headers over cleartext.
 */
internal fun isHttpsUrl(url: String): Boolean =
    url.startsWith("https://", ignoreCase = true) && url.length > "https://".length
