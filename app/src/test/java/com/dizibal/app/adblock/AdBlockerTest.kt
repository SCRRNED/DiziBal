package com.dizibal.app.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AdBlockerTest {

    private lateinit var blocker: AdBlocker

    @Before
    fun setUp() {
        blocker = AdBlocker()
        blocker.setRules(
            setOf("llvpn.com", "googletagmanager.com", "doubleclick.net", "adsterra.com"),
            setOf("trusted.example.com")
        )
    }

    @Test
    fun blocksKnownAdDomainsAndSubdomains() {
        assertTrue(blocker.shouldBlock("https://llvpn.com/tag.min.js", false))
        assertTrue(blocker.shouldBlock("https://a.b.llvpn.com/tag.min.js", false))
        assertTrue(blocker.shouldBlock("https://www.googletagmanager.com/gtag/js?id=G-1", false))
        assertTrue(blocker.shouldBlock("https://securepubads.doubleclick.net/x.js", false))
    }

    @Test
    fun allowsSiteContent() {
        assertFalse(blocker.shouldBlock("https://dizibal.org/", true))
        assertFalse(blocker.shouldBlock("https://dizibal.org/build/assets/app.js", false))
        assertFalse(blocker.shouldBlock("https://dizibal.org/video/bolum/230", false))
        assertFalse(blocker.shouldBlock("https://dizibal.org/storage/tmdb/stills/w300/x.webp", false))
        assertFalse(blocker.shouldBlock("https://image.tmdb.org/t/p/w500/x.jpg", false))
        assertFalse(blocker.shouldBlock("https://fonts.gstatic.com/s/x.woff2", false))
    }

    @Test
    fun allowsMediaAndSubtitleStreams() {
        assertFalse(blocker.shouldBlock("https://cdn.example.com/hls/master.m3u8", false))
        assertFalse(blocker.shouldBlock("https://cdn.example.com/hls/seg-1.ts", false))
        assertFalse(blocker.shouldBlock("https://cdn.example.com/video.mp4", false))
        assertFalse(blocker.shouldBlock("https://cdn.example.com/sub/tr.vtt", false))
    }

    @Test
    fun blocksFirstPartyAdEndpointsOnly() {
        assertTrue(blocker.shouldBlock("https://dizibal.org/e/g", false))
        assertTrue(blocker.shouldBlock("https://dizibal.org/e/s", false))
        assertTrue(blocker.shouldBlock("https://dizibal.org/reklam/izlenim", false))
        // Main frame documents are never blocked at request level.
        assertFalse(blocker.shouldBlock("https://dizibal.org/e/g", true))
        // Ad click endpoints on the site are still allowed as top-level document
        // navigations; navigation checks ask the user about external hosts anyway.
        assertFalse(blocker.shouldBlock("https://dizibal.org/ara?q=naruto", false))
    }

    @Test
    fun allowListWinsOverBlockList() {
        blocker.setRules(setOf("example.com"), setOf("trusted.example.com"))
        assertTrue(blocker.isHostBlocked("ads.example.com"))
        assertFalse(blocker.isHostBlocked("trusted.example.com"))
        assertFalse(blocker.isHostBlocked("www.trusted.example.com"))
    }

    @Test
    fun disabledBlockerAllowsEverything() {
        blocker.enabled = false
        assertFalse(blocker.shouldBlock("https://llvpn.com/tag.min.js", false))
        assertFalse(blocker.shouldBlock("https://dizibal.org/e/g", false))
    }

    @Test
    fun ignoresNonHttpSchemes() {
        assertFalse(blocker.shouldBlock("blob:https://dizibal.org/1234", false))
        assertFalse(blocker.shouldBlock("data:text/plain,hello", false))
        assertFalse(blocker.shouldBlock("intent://llvpn.com/x", false))
    }

    @Test
    fun parsesHostsFormatLists() {
        val parsed = AdBlocker.parseRules(
            """
            ! comment
            [Adblock Plus 2.0]
            0.0.0.0 ads.example.com # inline comment
            127.0.0.1 tracker.example.net
            0.0.0.0 localhost
            """.trimIndent()
        )
        assertTrue(parsed.block.contains("ads.example.com"))
        assertTrue(parsed.block.contains("tracker.example.net"))
        assertFalse(parsed.block.contains("localhost"))
    }

    @Test
    fun parsesAbpDomainRulesAndIgnoresCosmeticOrRegexRules() {
        val parsed = AdBlocker.parseRules(
            """
            ||popunder.example.org^
            ||tracker.example.org^${'$'}third-party
            @@||trusted.example.org^
            ||example.com^${'$'}script,domain=foo.com
            ||ads.example.com/banner/*${'$'}xmlhttprequest
            example.com##.ad-banner
            /ad[0-9]+\.js/
            """.trimIndent()
        )
        assertEquals(setOf("popunder.example.org", "tracker.example.org"), parsed.block)
        assertEquals(setOf("trusted.example.org"), parsed.allow)
    }

    @Test
    fun urlParsingHelpers() {
        assertEquals("dizibal.org", AdBlocker.hostOf("https://dizibal.org/anime/naruto?x=1"))
        assertEquals("dizibal.org", AdBlocker.hostOf("https://user:pass@dizibal.org:443/x"))
        assertEquals("/e/g", AdBlocker.pathOf("https://dizibal.org/e/g?x=1"))
        assertEquals("/", AdBlocker.pathOf("https://dizibal.org"))
        assertEquals("https", AdBlocker.schemeOf("https://dizibal.org/"))
        assertTrue(AdBlocker.isSiteHost("www.dizibal.org"))
        assertTrue(AdBlocker.isSiteHost("DIZIBAL.ORG"))
        assertFalse(AdBlocker.isSiteHost("notdizibal.org"))
    }
}
