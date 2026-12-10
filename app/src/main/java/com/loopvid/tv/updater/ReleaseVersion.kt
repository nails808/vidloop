package com.loopvid.tv.updater

/** Compares the stable, numeric versions used by GitHub release tags. */
internal object ReleaseVersion {
    private val numericVersion = Regex("[vV]?\\d+(?:\\.\\d+)*")

    fun isNewer(candidateTag: String, installedVersion: String): Boolean {
        val candidate = parts(candidateTag) ?: return false
        val installed = parts(installedVersion) ?: listOf(0L)
        val size = maxOf(candidate.size, installed.size)

        for (index in 0 until size) {
            val candidatePart = candidate.getOrElse(index) { 0L }
            val installedPart = installed.getOrElse(index) { 0L }
            if (candidatePart != installedPart) return candidatePart > installedPart
        }
        return false
    }

    private fun parts(value: String): List<Long>? {
        val trimmed = value.trim()
        if (!numericVersion.matches(trimmed)) return null
        val withoutPrefix = if (trimmed.first() == 'v' || trimmed.first() == 'V') {
            trimmed.substring(1)
        } else {
            trimmed
        }
        return withoutPrefix.split('.').map(String::toLong)
    }
}
