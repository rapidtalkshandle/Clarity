package com.pixelassembly.clarity.data.local

data class SupportedBrowser(
    val packageName: String,
    val displayName: String,
    val urlBarViewIds: List<String>
)

object AdultDomainBlocklist {

    val supportedBrowsers: List<SupportedBrowser> = listOf(
        SupportedBrowser(
            packageName = "com.android.chrome",
            displayName = "Google Chrome",
            urlBarViewIds = listOf("com.android.chrome:id/url_bar")
        ),
        SupportedBrowser(
            packageName = "com.chrome.beta",
            displayName = "Chrome Beta",
            urlBarViewIds = listOf("com.chrome.beta:id/url_bar")
        ),
        SupportedBrowser(
            packageName = "org.mozilla.firefox",
            displayName = "Firefox",
            urlBarViewIds = listOf(
                "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
                "org.mozilla.firefox:id/url_bar_title"
            )
        ),
        SupportedBrowser(
            packageName = "com.brave.browser",
            displayName = "Brave",
            urlBarViewIds = listOf("com.brave.browser:id/url_bar")
        ),
        SupportedBrowser(
            packageName = "com.microsoft.emmx",
            displayName = "Microsoft Edge",
            urlBarViewIds = listOf("com.microsoft.emmx:id/url_bar")
        ),
        SupportedBrowser(
            packageName = "com.sec.android.app.sbrowser",
            displayName = "Samsung Internet",
            urlBarViewIds = listOf("com.sec.android.app.sbrowser:id/location_bar_edit_text")
        ),
        SupportedBrowser(
            packageName = "com.opera.browser",
            displayName = "Opera",
            urlBarViewIds = listOf("com.opera.browser:id/url_field")
        ),
        SupportedBrowser(
            packageName = "com.duckduckgo.mobile.android",
            displayName = "DuckDuckGo",
            urlBarViewIds = listOf("com.duckduckgo.mobile.android:id/omnibarTextInput")
        ),
        SupportedBrowser(
            packageName = "com.vivaldi.browser",
            displayName = "Vivaldi",
            urlBarViewIds = listOf("com.vivaldi.browser:id/url_bar")
        )
    )

    val browserPackageSet: Set<String> = supportedBrowsers.map { it.packageName }.toSet()

    // Maintained on-device adult domain blocklist (exact domains and clear adult host tokens).
    val maintainedAdultDomains: Set<String> = setOf(
        "pornhub.com",
        "xvideos.com",
        "xnxx.com",
        "xhamster.com",
        "redtube.com",
        "youporn.com",
        "tube8.com",
        "spankbang.com",
        "eporner.com",
        "txxx.com",
        "chaturbate.com",
        "stripchat.com",
        "bongacams.com",
        "livejasmin.com",
        "cam4.com",
        "onlyfans.com",
        "rule34.xxx",
        "nhentai.net",
        "hanime.tv",
        "hentaihaven.xxx",
        "brazzers.com",
        "bangbros.com",
        "realitykings.com",
        "naughtyamerica.com",
        "beeg.com",
        "hqporner.com",
        "tnaflix.com",
        "ixxx.com",
        "motherless.com",
        "literotica.com",
        "fetlife.com",
        "fapello.com",
        "simpcity.su",
        "coomer.su",
        "kemono.su"
    )

    private val adultHostKeywords: Set<String> = setOf(
        "porn",
        "xxx",
        "hentai",
        "nsfw",
        "camgirl",
        "escort",
        "xvideos",
        "xnxx",
        "xhamster"
    )

    // Emergency, phone, dialer, and system apps are NEVER blocked ("Calls always work").
    val alwaysAllowedPackages: Set<String> = setOf(
        "com.pixelassembly.clarity",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.android.phone",
        "com.android.incallui",
        "com.android.contacts",
        "com.google.android.contacts",
        "com.android.emergency",
        "com.android.settings",
        "com.android.systemui"
    )

    val commonDistractingPackages: Set<String> = setOf(
        "com.instagram.android",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.google.android.youtube",
        "com.twitter.android",
        "com.reddit.frontpage",
        "com.snapchat.android",
        "com.facebook.katana",
        "com.facebook.orca",
        "com.pinterest",
        "com.netflix.mediaclient",
        "tv.twitch.android.app",
        "com.threads.android"
    )

    fun extractHostFromText(rawText: String): String? {
        val cleaned = rawText.trim().lowercase()
        if (cleaned.isEmpty() || cleaned.contains(' ')) return null
        val withoutScheme = cleaned
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
        val host = withoutScheme.substringBefore('/').substringBefore('?').substringBefore(':')
        return if (host.contains('.') && host.length >= 4) host else null
    }

    fun matchesDomain(hostOrText: String, targetDomain: String): Boolean {
        val normalizedTarget = targetDomain.trim().lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .substringBefore('/')
        if (normalizedTarget.isEmpty()) return false
        val host = extractHostFromText(hostOrText) ?: hostOrText.trim().lowercase()
        return host == normalizedTarget || host.endsWith(".$normalizedTarget")
    }

    fun matchesAdultFilter(urlBarText: String): String? {
        val host = extractHostFromText(urlBarText) ?: return null
        val exactMatch = maintainedAdultDomains.firstOrNull { domain ->
            host == domain || host.endsWith(".$domain")
        }
        if (exactMatch != null) return exactMatch

        val keywordMatch = adultHostKeywords.firstOrNull { kw ->
            host.contains(kw)
        }
        return keywordMatch?.let { host }
    }
}
