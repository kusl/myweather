package com.kusl.myweather.data.remote

import com.kusl.myweather.BuildConfig
import java.util.concurrent.atomic.AtomicReference

class UserAgentProvider(initial: String = DEFAULT) {
    private val ref = AtomicReference(UserAgentRules.sanitize(initial))

    fun current(): String = ref.get()

    fun update(value: String) = ref.set(UserAgentRules.sanitize(value))

    companion object {
        const val DEFAULT = "MyWeather/" + BuildConfig.VERSION_NAME + " (+https://github.com/kusl/myweather)"
    }
}

enum class UserAgentProblem(val explanation: String) {
    Blank("Enter something, or reset to the default."),
    TooLong("Keep it under 200 characters."),
    UnsupportedCharacters("Use plain English letters, digits and punctuation only."),
}

object UserAgentRules {
    private const val MAX_LENGTH = 200
    private const val PLACEHOLDER = "set-your-contact@example.com"
    private val PRINTABLE = ' '..'~'
    private val CONTACT = Regex("""[^\s@]+@[^\s@]+\.[^\s@]+|https?://\S+|\b\w[\w-]*\.\w{2,}/\S+""")

    fun problem(value: String): UserAgentProblem? {
        val text = value.trim()
        return when {
            text.isEmpty() -> UserAgentProblem.Blank
            text.length > MAX_LENGTH -> UserAgentProblem.TooLong
            text.any { it !in PRINTABLE } -> UserAgentProblem.UnsupportedCharacters
            else -> null
        }
    }

    fun hasContact(value: String): Boolean = PLACEHOLDER !in value && CONTACT.containsMatchIn(value)

    fun sanitize(value: String): String {
        val text = value.trim()
        return if (problem(text) != null || PLACEHOLDER in text) UserAgentProvider.DEFAULT else text
    }
}
