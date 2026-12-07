package com.dollchestra.aperire.domain.system

/**
 * 语义化版本号与 Nightly 构建号数学比较算子。
 */
object VersionMath {

    private const val NIGHTLY_TAG = "nightly"
    private val PRE_RELEASE_TOKEN_REGEX = Regex("\\d+|[A-Za-z]+")

    fun isNightlyTag(tag: String): Boolean = tag.trim().equals(NIGHTLY_TAG, ignoreCase = true)

    fun isUpdateAvailable(
        remoteTag: String,
        currentVersion: String,
        remoteVersionCode: Long? = null,
        currentVersionCode: Long? = null,
    ): Boolean {
        if (isNightlyTag(remoteTag)) {
            if (remoteVersionCode != null && currentVersionCode != null) {
                return remoteVersionCode > currentVersionCode
            }
            return false
        }
        return isNewerVersion(remoteTag, currentVersion)
    }

    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean =
        compareVersions(remoteTag, currentVersion) > 0

    fun compareVersions(left: String, right: String): Int {
        val cleanLeft = left.trim().removePrefix("v").removePrefix("V").substringBefore('+').trim()
        val cleanRight = right.trim().removePrefix("v").removePrefix("V").substringBefore('+').trim()
        if (cleanLeft == cleanRight) return 0

        val leftCore = cleanLeft.substringBefore('-')
        val rightCore = cleanRight.substringBefore('-')

        val leftParts = leftCore.split(".").mapNotNull { it.toIntOrNull() }
        val rightParts = rightCore.split(".").mapNotNull { it.toIntOrNull() }
        val length = maxOf(leftParts.size, rightParts.size)
        for (i in 0 until length) {
            val l = leftParts.getOrElse(i) { 0 }
            val r = rightParts.getOrElse(i) { 0 }
            if (l != r) return l.compareTo(r)
        }

        val leftHasPreRelease = cleanLeft.contains('-')
        val rightHasPreRelease = cleanRight.contains('-')

        return when {
            !leftHasPreRelease && rightHasPreRelease -> 1
            leftHasPreRelease && !rightHasPreRelease -> -1
            leftHasPreRelease && rightHasPreRelease -> comparePreRelease(
                remotePre = cleanLeft.substringAfter('-'),
                currentPre = cleanRight.substringAfter('-'),
            )
            else -> 0
        }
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
