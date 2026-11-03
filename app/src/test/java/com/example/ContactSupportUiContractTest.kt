package com.example

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Contact screen contracts: no production filtering, navigation, or account logic changed. */
class ContactSupportUiContractTest {
    private fun source(relative: String): String {
        val roots = listOf(File("src/main"), File("app/src/main"))
        val root = roots.first { it.isDirectory }
        return File(root, relative).readText()
    }

    @Test
    fun tutorialAndAllOfficialChannelActionsUseRealRideBossDestinations() {
        val page = source("java/com/example/ui/screens/contact/ContactScreen.kt")
        for (url in listOf(
            "https://www.youtube.com/shorts/PEt3C4bNvwk",
            "https://t.me/RideBossHelp",
            "https://t.me/RideBossOfficial",
            "https://www.instagram.com/RideBossOfficial/",
            "https://www.youtube.com/@RideBossOfficial",
            "https://www.facebook.com/RideBossOfficial"
        )) {
            assertTrue("Missing official destination: " + url, page.contains(url))
        }
        assertTrue(page.contains("onClick = onClick"))
        assertTrue(page.contains("tutorial_watch"))
        assertTrue(page.contains("contact_official_channels"))
        for (name in listOf(
            "telegram_support", "telegram_community", "instagram", "youtube", "facebook"
        )) {
            assertTrue(page.contains("\"" + name + "\""))
        }
        for (action in listOf("\"OPEN\"", "\"JOIN\"", "\"SUBSCRIBE\"", "\"VISIT\"", "\"WATCH\"")) {
            assertTrue(page.contains(action))
        }
        assertFalse(page.contains("whatsapp.com"))
    }

    @Test
    fun authenticLocalLogoVectorsAreBundledAndNoNetworkImageIsRequired() {
        val page = source("java/com/example/ui/screens/contact/ContactScreen.kt")
        assertTrue(page.contains("painterResource(channel.logo)"))
        for (name in listOf("telegram", "instagram", "youtube", "facebook")) {
            val xml = source("res/drawable/ic_brand_" + name + ".xml")
            assertTrue("Not an Android vector: " + name, xml.contains("<vector"))
            assertTrue(xml.contains("android:viewportWidth=\"24\""))
            assertTrue(xml.contains("android:pathData="))
            assertTrue(xml.contains("Simple Icons"))
            assertTrue(page.contains("R.drawable.ic_brand_" + name))
        }
    }

    @Test
    fun compactScrollAndDarkModeKeepFaqAndSupportCardAccessible() {
        val page = source("java/com/example/ui/screens/contact/ContactScreen.kt")
        assertTrue(page.contains("verticalScroll(rememberScrollState())"))
        assertTrue(page.contains("navigationBarsPadding()"))
        assertTrue(page.contains("isSystemInDarkTheme()"))
        assertTrue(page.contains("MaterialTheme.colorScheme.onSurface"))
        assertTrue(page.contains("contact_support_hero"))
        assertTrue(page.contains("contact_tutorial_card"))
        assertTrue(page.contains("contact_faq"))
        assertTrue(page.contains("heightIn(min = 44.dp)"))
        assertTrue(page.contains("Frequently Asked Questions"))
        assertTrue(page.contains("How are ride rules evaluated?"))
        assertTrue(page.contains("How do I renew my plan?"))
    }
}
