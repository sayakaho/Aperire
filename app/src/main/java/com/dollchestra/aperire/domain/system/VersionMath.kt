package com.dollchestra.aperire.domain.system

/**
 * 语义化版本号数学比较算子。
 */
object VersionMath {

    private val PRE_RELEASE_TOKEN_REGEX = Regex("\\d+|[A-Za-z]+")

    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val cleanRemote = remoteTag.trim().removePrefix("v").removePrefix("V").substringBefore('+').trim()
        val cleanCurrent = currentVersion.trim().removePrefix("v").removePrefix("V").substringBefore('+').trim()
        if (cleanRemote == cleanCurrent) return false

        val remoteCore = cleanRemote.substringBefore('-')
        val currentCore = cleanCurrent.substringBefore('-')

        val remoteParts = remoteCore.split(".").mapNotNull { it.toIntOrNull() }
        val currentParts = currentCore.split(".").mapNotNull { it.toIntOrNull() }
        val length = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until length) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }

        val remoteHasPreRelease = cleanRemote.contains('-')
        val currentHasPreRelease = cleanCurrent.contains('-')

        if (currentHasPreRelease && !remoteHasPreRelease) return true
        if (!currentHasPreRelease && remoteHasPreRelease) return false
        if (currentHasPreRelease && remoteHasPreRelease) {
            return comparePreRelease(
                remotePre = cleanRemote.substringAfter('-'),
                currentPre = cleanCurrent.substringAfter('-'),
            ) > 0
        }

        return false
    }

    private fun comparePreRelease(remotePre: String, currentPre: String): Int {
        val remoteTokens = PRE_RELEASE_TOKEN_REGEX.findAll(remotePre).map { it.value }.toList()
        val currentTokens = PRE_RELEASE_TOKEN_REGEX.findAll(currentPre).map { it.value }.toList()
        val commonSize = minOf(remoteTokens.size, currentTokens.size)
        for (i in 0 until commonSize) {
            val rToken = remoteTokens[i]
            val cToken = currentTokens[i]
            val rInt = rToken.toIntOrNull()
            val cInt = cToken.toIntOrNull()
            val cmp = when {
                rInt != null && cInt != null -> rInt.compareTo(cInt)
                rInt != null -> -1
                cInt != null -> 1
                else -> rToken.compareTo(cToken, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return remoteTokens.size.compareTo(currentTokens.size)
    }
}
