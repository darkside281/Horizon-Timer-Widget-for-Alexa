package com.alexatimer.widget.data

enum class AlexaRegion(
    val code: String,
    val displayName: String,
    val amazonDomain: String,
    val alexaHost: String
) {
    US("US", "United States (amazon.com)", "amazon.com", "pitangui.amazon.com"),
    UK("UK", "United Kingdom (amazon.co.uk)", "amazon.co.uk", "layla.amazon.co.uk"),
    CA("CA", "Canada (amazon.ca)", "amazon.ca", "alexa.amazon.ca"),
    DE("DE", "Germany (amazon.de)", "amazon.de", "layla.amazon.de"),
    FR("FR", "France (amazon.fr)", "amazon.fr", "layla.amazon.fr"),
    IT("IT", "Italy (amazon.it)", "amazon.it", "layla.amazon.it"),
    ES("ES", "Spain (amazon.es)", "amazon.es", "layla.amazon.es"),
    AU("AU", "Australia (amazon.com.au)", "amazon.com.au", "alexa.amazon.com.au"),
    IN("IN", "India (amazon.in)", "amazon.in", "alexa.amazon.in"),
    JP("JP", "Japan (amazon.co.jp)", "amazon.co.jp", "alexa.amazon.co.jp");

    val alexaWebUrl: String
        get() = "https://alexa.$amazonDomain"

    val notificationsEndpoints: List<String>
        get() = listOf(
            "https://alexa.$amazonDomain/api/notifications",
            "https://$alexaHost/api/notifications"
        ).distinct()

    companion object {
        fun fromCode(code: String?): AlexaRegion {
            return entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: US
        }
    }
}
