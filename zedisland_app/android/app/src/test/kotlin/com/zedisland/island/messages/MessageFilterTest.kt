package com.zedisland.island.messages

import com.zedisland.island.messages.MessageFilter.Result
import org.junit.Assert.assertEquals
import org.junit.Test

class MessageFilterTest {
    private fun f(pkg: String = "com.whatsapp", ongoing: Boolean = false, summary: Boolean = false, media: Boolean = false,
                  cat: String? = "msg", imp: Int = 4, secret: Boolean = false, title: String = "Asha", text: String = "Hello") =
        NotifFacts(pkg, "com.zedisland.island", ongoing, summary, media, cat, imp, secret, title, text)

    private fun d(x: NotifFacts, on: Boolean = true, blocked: Set<String> = emptySet()) = MessageFilter.decide(x, on, blocked)

    @Test fun normalMessageShows() = assertEquals(Result.SHOW, d(f()))
    @Test fun offSwitchWins() = assertEquals(Result.OFF, d(f(), on = false))
    @Test fun ownAppIgnored() = assertEquals(Result.OWN, d(f(pkg = "com.zedisland.island")))
    @Test fun blockedAppIgnored() = assertEquals(Result.BLOCKED, d(f(), blocked = setOf("com.whatsapp")))
    @Test fun ongoingIgnored() = assertEquals(Result.ONGOING, d(f(ongoing = true)))
    @Test fun groupSummaryIgnored() = assertEquals(Result.SUMMARY, d(f(summary = true)))
    @Test fun mediaStyleIgnored() = assertEquals(Result.MEDIA, d(f(media = true)))
    @Test fun callCategoryIgnored() = assertEquals(Result.CATEGORY, d(f(cat = "call")))
    @Test fun progressCategoryIgnored() = assertEquals(Result.CATEGORY, d(f(cat = "progress")))
    @Test fun silentIgnored() { assertEquals(Result.SILENT, d(f(imp = 2))); assertEquals(Result.SILENT, d(f(imp = 1))) }
    @Test fun defaultImportanceShows() = assertEquals(Result.SHOW, d(f(imp = 3)))
    @Test fun unknownImportanceShows() = assertEquals(Result.SHOW, d(f(imp = -1)))
    @Test fun secretIgnored() = assertEquals(Result.SECRET, d(f(secret = true)))
    @Test fun emptyIgnored() = assertEquals(Result.EMPTY, d(f(title = " ", text = "")))
    @Test fun titleOnlyShows() = assertEquals(Result.SHOW, d(f(title = "Delivery", text = "")))
    @Test fun oneLineCollapsesWhitespace() = assertEquals("a b c", MessageFilter.oneLine("  a\n b \t c  "))
    @Test fun blockedBeatsEverythingElse() = assertEquals(Result.BLOCKED, d(f(ongoing = true), blocked = setOf("com.whatsapp")))
}
