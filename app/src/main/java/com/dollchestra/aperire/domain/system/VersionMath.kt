package com.dollchestra.aperire.domain.system

/**
 * 语义化版本号数学比较算子。
 */
object VersionMath {

    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val cleanRemote = remoteTag.removePrefix("v").trim()
        val cleanCurrent = currentVersion.removePrefix("v").trim()
        if (cleanRemote == cleanCurrent) return false

        val remoteParts = cleanRemote.split(".").mapNotNull { part ->
            part.takeWhile { it.isDigit() }.toIntOrNull()
        }
        val currentParts = cleanCurrent.split(".").mapNotNull { part ->
            part.takeWhile { it.isDigit() }.toIntOrNull()
        }
        val length = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until length) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }

        val remoteHasPreRelease = cleanRemote.contains("-")
        val currentHasPreRelease = cleanCurrent.contains("-")

        if (currentHasPreRelease && !remoteHasPreRelease) {
            return true
        }
        if (!currentHasPreRelease && remoteHasPreRelease) {
            return false
        }
        if (currentHasPreRelease && remoteHasPreRelease) {
            val remotePre = cleanRemote.substringAfter("-")
            val currentPre = cleanCurrent.substringAfter("-")
            return remotePre > currentPre
        }

        return false
    }
}
