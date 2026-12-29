package com.supernova.launcher.data

// Which listed apps were installed since the last listing, for the ones whose
// install the launcher didn't hear of: its process was gone at the time. The
// newest install time seen so far is kept between runs (StoreKeys), and only
// a later one counts, so an update, an app enabled again and the apps that
// were there before the first listing never do.
internal object NewInstalls {

    // One entry per app of the launcher's own profile. before is the last
    // listing; an app in it is known, unless it was uninstalled since.
    fun missed(
        before: List<LaunchableApp>,
        now: List<LaunchableApp>,
        uninstalled: Set<String>,
        ownSerial: Long,
        newestSeen: Long?
    ): List<LaunchableApp> {
        if (before.isEmpty() || newestSeen == null) return emptyList()
        return now.filter {
            it.userSerial == ownSerial && it.installTime > newestSeen && !isKnown(before, uninstalled, it)
        }.distinctBy { it.packageName }
    }

    // An unarchived app is announced as an added one, but was listed all along.
    fun isKnown(before: List<LaunchableApp>, uninstalled: Set<String>, app: LaunchableApp): Boolean =
        app.packageName !in uninstalled &&
            before.any { it.packageName == app.packageName && it.userSerial == app.userSerial }

    // What to keep for the next listing. It never goes back when the newest
    // app is uninstalled or left out mid-update; a time still to come (the
    // clock was wrong) isn't kept, or nothing would count until then.
    fun newest(now: List<LaunchableApp>, ownSerial: Long, newestSeen: Long?, clock: Long): Long =
        (now.filter { it.userSerial == ownSerial }.map { it.installTime } + listOfNotNull(newestSeen))
            .filter { it <= clock }
            .maxOrNull() ?: 0L
}
