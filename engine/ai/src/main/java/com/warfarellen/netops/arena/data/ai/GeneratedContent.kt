package com.warfarellen.netops.arena.data.ai

/** The model answered, but its content failed the app's checks on every attempt. [message] is technical; the UI shows its own text. */
class InvalidGeneratedContentException(what: String, val problems: List<String>) :
    AiException(AiErrorKind.REJECTED, "The $what is invalid: ${problems.joinToString("; ")}")

/** Checks that generated content is about what was asked for: a DHCP request must not end up as an HTTP task. */
object RequestMatch {
    private val word = Regex("[A-Za-z][A-Za-z0-9]*(?:[-./][A-Za-z0-9]+)*")

    /** Protocol names in the request: words with two or more capitals ("DHCP", "QUIC", "OSPFv3"), or a request that is one Latin word. */
    fun protocolNames(request: String): List<String> {
        val single = request.trim().takeIf { word.matches(it) }
        return (listOfNotNull(single) + word.findAll(request).map { it.value }.filter { w -> w.count(Char::isUpperCase) >= 2 })
            .distinctBy { it.lowercase() }
    }

    /** Null when [content] mentions at least one requested protocol, or when the request names none. */
    fun problem(request: String, content: List<String>): String? {
        val names = protocolNames(request)
        if (names.isEmpty()) return null
        val text = squash(content.joinToString(" "))
        return if (names.any { squash(it) in text }) null
        else "the result is about something else: it must be about ${names.joinToString(", ")}, exactly as requested"
    }

    // "TLS 1.3", "TLS1.3" and "tls-1.3" are the same name.
    private fun squash(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
}
