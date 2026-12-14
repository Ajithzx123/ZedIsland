package com.zedisland.island.messages

/**
 * Decides whether a notification becomes an island message preview. Pure Kotlin (JVM-testable).
 * Principle: only things a person would read as a message. Never ongoing, silent, grouped
 * summaries, media, calls, secret ones, our own, or from blocked apps.
 */
data class NotifFacts(
    val packageName: String,
    val ownPackage: String,
    val ongoing: Boolean,
    val groupSummary: Boolean,
    val mediaStyle: Boolean,
    val category: String?,
    val importance: Int,       // NotificationManager.IMPORTANCE_* (0 none .. 5 max); -1 unknown
    val secret: Boolean,       // VISIBILITY_SECRET
    val title: String,
    val text: String,
)

object MessageFilter {

    enum class Result(val reason: String) {
        SHOW("ok"), OFF("previews off"), OWN("own app"), BLOCKED("app blocked"), ONGOING("ongoing"),
        SUMMARY("group summary"), MEDIA("media style"), CATEGORY("category excluded"),
        SILENT("silent (low importance)"), SECRET("secret"), EMPTY("no text"),
    }

    // Handled elsewhere (calls, timers, progress) or not message-like.
    private val excludedCategories = setOf("call", "alarm", "progress", "transport", "service", "sys",
        "status", "recommendation", "navigation", "stopwatch", "location_sharing", "workout")

    fun decide(f: NotifFacts, enabled: Boolean, blocked: Set<String>): Result = when {
        !enabled -> Result.OFF
        f.packageName == f.ownPackage -> Result.OWN
        f.packageName in blocked -> Result.BLOCKED
        f.secret -> Result.SECRET
        f.ongoing -> Result.ONGOING
        f.groupSummary -> Result.SUMMARY
        f.mediaStyle -> Result.MEDIA
        f.category != null && f.category in excludedCategories -> Result.CATEGORY
        f.importance in 0..2 -> Result.SILENT // none, min, low: the user chose no pop-up for these
        f.title.isBlank() && f.text.isBlank() -> Result.EMPTY
        else -> Result.SHOW
    }

    /** Collapses whitespace/newlines for a one-line preview. */
    fun oneLine(s: String) = s.replace(Regex("\\s+"), " ").trim()
}
