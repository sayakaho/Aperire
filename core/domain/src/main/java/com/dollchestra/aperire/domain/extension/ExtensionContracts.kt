package com.dollchestra.aperire.domain.extension

sealed class ExtensionException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

class ExtensionNotFoundException(extensionId: String) :
    ExtensionException("Extension not found: $extensionId")

class ExtensionDomainBlockedException(extensionId: String, host: String) :
    ExtensionException("Extension '$extensionId' blocked from accessing undeclared host '$host'")

class ExtensionAuthRequiredException(extensionId: String) :
    ExtensionException("Extension '$extensionId' requires authentication")

class ExtensionRateLimitException(extensionId: String, val retryAfterMs: Long) :
    ExtensionException("Extension '$extensionId' hit rate limit (retryAfterMs=$retryAfterMs)")

class ExtensionRuntimeException(message: String, cause: Throwable? = null) :
    ExtensionException(message, cause)

interface ExtensionEngine {
    suspend fun getManifest(extensionId: String): ExtensionManifest
    suspend fun getCapabilities(extensionId: String): ExtensionCapabilities
    suspend fun getFilterOptions(
        extensionId: String,
        scope: String,
        fieldKey: String,
        filters: FilterValueMap = FilterValueMap(),
        query: String? = null,
    ): List<FilterOptionGroup>
    suspend fun matchUrl(url: String): ResolvedUrlMatch?
    suspend fun getFeed(extensionId: String, request: FeedRequest): PagedResult<RemoteWorkSummary>
    suspend fun search(extensionId: String, request: SearchRequest): PagedResult<RemoteWorkSummary>
    suspend fun getAuthor(
        extensionId: String,
        authorId: String,
        page: Int = 1,
        cursor: String? = null,
    ): RemoteAuthorProfile
    suspend fun getWorkDetail(extensionId: String, workId: String): RemoteWorkDetail
    suspend fun getToc(extensionId: String, workId: String): List<RemoteTocNode>
    suspend fun getTocPage(
        extensionId: String,
        workId: String,
        page: Int = 1,
        cursor: String? = null,
    ): PagedResult<RemoteTocNode>
    suspend fun getChapterContent(
        extensionId: String,
        workId: String,
        chapterId: String,
    ): RemoteChapterContent
    suspend fun checkAuthStatus(extensionId: String): ExtensionAuthStatus
    suspend fun getUserCollection(
        extensionId: String,
        collectionId: String,
        page: Int = 1,
        cursor: String? = null,
    ): PagedResult<RemoteWorkSummary>
    fun getExtensionSettings(extensionId: String): Map<String, String>
    suspend fun updateExtensionSettings(
        extensionId: String,
        updates: Map<String, String?>,
    ): List<String>
}
