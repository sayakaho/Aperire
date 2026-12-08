package com.dollchestra.aperire.domain.extension

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator

const val SUPPORTED_EXTENSION_API_VERSION = 1

@Serializable
data class ExtensionManifest(
    val id: String,
    val name: String,
    val version: String,
    val apiVersion: Int = SUPPORTED_EXTENSION_API_VERSION,
    val lang: String,
    val domains: List<String>,
    val description: String = "",
    val homepageUrl: String? = null,
    val entry: String = "",
    val sha256: String = "",
    val sizeBytes: Long = 0L,
)

@Serializable
data class ExtensionRepositoryManifest(
    val schemaVersion: Int = 1,
    val repositoryName: String? = null,
    val extensions: List<ExtensionManifest> = emptyList(),
)

@Serializable
data class ExtensionRepositoryConfig(
    val url: String,
    val name: String = "",
    val addedAtMs: Long = 0L,
)

@Serializable
data class InstalledExtensionMetadata(
    val manifest: ExtensionManifest,
    val sourceRepoUrl: String,
    val installedAtMs: Long = 0L,
)

data class ExtensionRepositorySnapshot(
    val repo: ExtensionRepositoryConfig,
    val manifest: ExtensionRepositoryManifest?,
    val errorMessage: String? = null,
)

data class ExtensionUpdateCandidate(
    val repoUrl: String,
    val remote: ExtensionManifest,
    val current: ExtensionManifest,
    val newlyAddedDomains: List<String>,
)

@Serializable
enum class SemanticIcon {
    @SerialName("star") Star,
    @SerialName("favorite") Favorite,
    @SerialName("visibility") Visibility,
    @SerialName("words") Words,
    @SerialName("chapters") Chapters,
    @SerialName("schedule") Schedule,
    @SerialName("award") Award,
    @SerialName("warning") Warning,
    @SerialName("person") Person,
    @SerialName("tag") Tag,
}

@Serializable
enum class BadgeTone {
    @SerialName("default") Default,
    @SerialName("accent") Accent,
    @SerialName("warning") Warning,
    @SerialName("award") Award,
}

@Serializable
enum class WorkSerialStatus {
    @SerialName("ongoing") Ongoing,
    @SerialName("completed") Completed,
    @SerialName("short") Short,
    @SerialName("hiatus") Hiatus,
    @SerialName("unknown") Unknown,
}

@Serializable
enum class WritingModeHint {
    @SerialName("vertical-rl") VerticalRl,
    @SerialName("horizontal-tb") HorizontalTb,
    @SerialName("auto") Auto,
}

@Serializable
enum class FilterRole {
    @SerialName("sort") Sort,
    @SerialName("filter") Filter,
}

@Serializable
enum class FilterPlacement {
    @SerialName("bar") Bar,
    @SerialName("sheet") Sheet,
    @SerialName("both") Both,
}

@Serializable
data class FilterGroupSpec(
    val id: String,
    val label: String,
    val collapsed: Boolean = false,
)

@Serializable
data class FilterOption(
    val value: String,
    val label: String,
    val subtitle: String? = null,
)

@Serializable
data class FilterOptionGroup(
    val label: String,
    val options: List<FilterOption> = emptyList(),
)

@Serializable
data class RangePreset(
    val value: String,
    val label: String,
    val min: Long? = null,
    val max: Long? = null,
)

@Serializable
data class DateRangePreset(
    val value: String,
    val label: String,
)

@Serializable
data class RangeFilterValue(
    val preset: String? = null,
    val min: Long? = null,
    val max: Long? = null,
) {
    val isActive: Boolean
        get() = !preset.isNullOrBlank() || min != null || max != null
}

@Serializable
data class DateRangeFilterValue(
    val preset: String? = null,
    val start: String? = null,
    val end: String? = null,
) {
    val isActive: Boolean
        get() = !preset.isNullOrBlank() || !start.isNullOrBlank() || !end.isNullOrBlank()
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("type")
sealed interface FilterFieldSpec {
    val key: String
    val label: String
    val role: FilterRole
    val placement: FilterPlacement
    val group: String?

    @Serializable
    @SerialName("select")
    data class Select(
        override val key: String,
        override val label: String,
        val options: List<FilterOption> = emptyList(),
        val optionGroups: List<FilterOptionGroup> = emptyList(),
        val defaultValue: String = "",
        val dynamicOptions: Boolean = false,
        override val role: FilterRole = FilterRole.Filter,
        override val placement: FilterPlacement = FilterPlacement.Sheet,
        override val group: String? = null,
    ) : FilterFieldSpec

    @Serializable
    @SerialName("multi")
    data class Multi(
        override val key: String,
        override val label: String,
        val options: List<FilterOption> = emptyList(),
        val optionGroups: List<FilterOptionGroup> = emptyList(),
        val supportsExclude: Boolean = false,
        val dynamicOptions: Boolean = false,
        override val role: FilterRole = FilterRole.Filter,
        override val placement: FilterPlacement = FilterPlacement.Sheet,
        override val group: String? = null,
    ) : FilterFieldSpec

    @Serializable
    @SerialName("range")
    data class Range(
        override val key: String,
        override val label: String,
        val unit: String? = null,
        val presets: List<RangePreset> = emptyList(),
        val allowCustom: Boolean = true,
        val minPlaceholder: String? = null,
        val maxPlaceholder: String? = null,
        override val role: FilterRole = FilterRole.Filter,
        override val placement: FilterPlacement = FilterPlacement.Sheet,
        override val group: String? = null,
    ) : FilterFieldSpec

    @Serializable
    @SerialName("date_range")
    data class DateRange(
        override val key: String,
        override val label: String,
        val presets: List<DateRangePreset> = emptyList(),
        val allowCustom: Boolean = true,
        override val role: FilterRole = FilterRole.Filter,
        override val placement: FilterPlacement = FilterPlacement.Sheet,
        override val group: String? = null,
    ) : FilterFieldSpec

    @Serializable
    @SerialName("toggle")
    data class Toggle(
        override val key: String,
        override val label: String,
        val defaultValue: Boolean = false,
        override val role: FilterRole = FilterRole.Filter,
        override val placement: FilterPlacement = FilterPlacement.Sheet,
        override val group: String? = null,
    ) : FilterFieldSpec

    @Serializable
    @SerialName("text")
    data class Text(
        override val key: String,
        override val label: String,
        val placeholder: String? = null,
        override val role: FilterRole = FilterRole.Filter,
        override val placement: FilterPlacement = FilterPlacement.Sheet,
        override val group: String? = null,
    ) : FilterFieldSpec
}

@Serializable
data class FeedSpec(
    val id: String,
    val label: String,
    val filters: List<FilterFieldSpec> = emptyList(),
    val filterGroups: List<FilterGroupSpec> = emptyList(),
)

@Serializable
data class UserCollectionSpec(
    val id: String,
    val label: String,
)

@Serializable
data class ExtensionAuthSpec(
    val loginUrl: String,
    val logoutUrl: String? = null,
    val cookieDomains: List<String> = emptyList(),
    val requiredCookieNames: List<String> = emptyList(),
    val collections: List<UserCollectionSpec> = emptyList(),
)

@Serializable
data class ExtensionCapabilities(
    val feeds: List<FeedSpec> = emptyList(),
    val searchFilters: List<FilterFieldSpec> = emptyList(),
    val searchFilterGroups: List<FilterGroupSpec> = emptyList(),
    val supportsSearch: Boolean = false,
    val supportsAuthorPage: Boolean = false,
    val supportsChapterPreview: Boolean = false,
    val auth: ExtensionAuthSpec? = null,
)

@Serializable
data class ExtensionAuthStatus(
    val isLoggedIn: Boolean = false,
    val displayName: String? = null,
    val userId: String? = null,
)

@Serializable
data class SemanticMetric(
    val icon: SemanticIcon,
    val label: String,
    val value: String,
)

@Serializable
data class SemanticBadge(
    val text: String,
    val tone: BadgeTone = BadgeTone.Default,
)

@Serializable
data class ClickableTag(
    val label: String,
    val filterKey: String? = null,
    val filterValue: String? = null,
)

@Serializable
data class ExtraDetailSection(
    val title: String,
    val body: String? = null,
    val items: List<String> = emptyList(),
)

@Serializable
data class RemoteWorkSummary(
    val workId: String,
    val title: String,
    val authorName: String,
    val authorId: String? = null,
    val subtitle: String? = null,
    val synopsis: String? = null,
    val genre: String? = null,
    val coverUrl: String? = null,
    val status: WorkSerialStatus = WorkSerialStatus.Unknown,
    val metrics: List<SemanticMetric> = emptyList(),
    val badges: List<SemanticBadge> = emptyList(),
    val tags: List<String> = emptyList(),
    val updatedAt: String? = null,
    val webUrl: String,
)

@Serializable
data class RemoteWorkDetail(
    val workId: String,
    val title: String,
    val authorName: String,
    val authorId: String? = null,
    val subtitle: String? = null,
    val description: String = "",
    val genre: String? = null,
    val coverUrl: String? = null,
    val language: String = "ja",
    val writingMode: WritingModeHint = WritingModeHint.Auto,
    val status: WorkSerialStatus = WorkSerialStatus.Unknown,
    val metrics: List<SemanticMetric> = emptyList(),
    val badges: List<SemanticBadge> = emptyList(),
    val tags: List<ClickableTag> = emptyList(),
    val extraSections: List<ExtraDetailSection> = emptyList(),
    val updatedAt: String? = null,
    val webUrl: String,
)

@Serializable
data class RemoteTocNode(
    val id: String,
    val title: String,
    val isGroup: Boolean = false,
    val groupId: String? = null,
    val groupTitle: String? = null,
    val publishedAt: String? = null,
    val updatedAt: String? = null,
    val wordCount: Long? = null,
    val webUrl: String? = null,
    val requiresAuth: Boolean = false,
)

@Serializable
data class RemoteChapterContent(
    val chapterId: String,
    val title: String,
    val groupTitle: String? = null,
    val bodyHtml: String,
    val authorNoteBefore: String? = null,
    val authorNoteAfter: String? = null,
    val publishedAt: String? = null,
    val updatedAt: String? = null,
    val imageUrls: List<String> = emptyList(),
)

@Serializable
data class RemoteAuthorProfile(
    val authorId: String,
    val name: String,
    val bio: String? = null,
    val webUrl: String,
    val works: List<RemoteWorkSummary> = emptyList(),
    val hasNextPage: Boolean = false,
)

@Serializable
data class PagedResult<T>(
    val items: List<T> = emptyList(),
    val page: Int = 1,
    val hasNextPage: Boolean = false,
)

@Serializable
data class FilterValueMap(
    val select: Map<String, String> = emptyMap(),
    val include: Map<String, List<String>> = emptyMap(),
    val exclude: Map<String, List<String>> = emptyMap(),
    val toggle: Map<String, Boolean> = emptyMap(),
    val text: Map<String, String> = emptyMap(),
    val range: Map<String, RangeFilterValue> = emptyMap(),
    val dateRange: Map<String, DateRangeFilterValue> = emptyMap(),
)

@Serializable
data class FeedRequest(
    val feedId: String,
    val page: Int = 1,
    val filters: FilterValueMap = FilterValueMap(),
)

@Serializable
data class SearchRequest(
    val query: String,
    val page: Int = 1,
    val filters: FilterValueMap = FilterValueMap(),
)

@Serializable
enum class MatchedTargetType {
    @SerialName("work") Work,
    @SerialName("episode") Episode,
    @SerialName("author") Author,
}

@Serializable
data class MatchedTarget(
    val type: MatchedTargetType,
    val workId: String? = null,
    val chapterId: String? = null,
    val authorId: String? = null,
)

data class ResolvedUrlMatch(
    val extensionId: String,
    val target: MatchedTarget,
)

@Serializable
data class ExtensionDownloadSpec(
    val extensionId: String,
    val extensionName: String,
    val remoteWorkId: String,
    val remoteUrl: String,
    val selectedChapterIds: List<String>? = null,
    val isIncrementalUpdate: Boolean = false,
) {
    val canonicalKey: String
        get() = "ext://$extensionId/work/$remoteWorkId"
}

data class ExtensionDownloadRequest(
    val spec: ExtensionDownloadSpec,
    val displayTitle: String,
    val targetCategoryIds: List<Long> = emptyList(),
    val existingBookId: Long? = null,
)

data class RemoteBookBinding(
    val bookUuid: String,
    val extensionId: String,
    val remoteWorkId: String,
    val remoteUrl: String,
    val authorId: String? = null,
    val workStatus: WorkSerialStatus = WorkSerialStatus.Unknown,
    val remoteUpdatedAt: String? = null,
    val lastSyncedAt: Long = 0L,
    val latestKnownChapterCount: Int = 0,
    val hasUnreadRemoteUpdate: Boolean = false,
)

data class RemoteChapterCacheEntry(
    val bookUuid: String,
    val chapterId: String,
    val orderIndex: Int,
    val groupId: String? = null,
    val groupTitle: String? = null,
    val title: String,
    val remoteUpdatedAt: String? = null,
    val localFileName: String,
    val contentHash: String,
    val fetchedAt: Long = 0L,
)

data class RemoteUpdateCheckResult(
    val bookUuid: String,
    val newChapterCount: Int,
    val updatedChapterCount: Int,
    val latestTotalChapters: Int,
) {
    val hasChanges: Boolean
        get() = newChapterCount > 0 || updatedChapterCount > 0
}

/**
 * 对比远端最新目录与本地章节缓存，筛选出需要抓取的新增/修订章节。
 */
fun computeChapterSyncDiff(
    remoteEpisodes: List<RemoteTocNode>,
    cachedById: Map<String, RemoteChapterCacheEntry>,
    selectedChapterIds: Set<String>? = null,
): List<RemoteTocNode> {
    val episodes = remoteEpisodes.filter { !it.isGroup }
    val scoped = if (selectedChapterIds.isNullOrEmpty()) {
        episodes
    } else {
        episodes.filter { it.id in selectedChapterIds }
    }
    return scoped.filter { ep ->
        val cached = cachedById[ep.id] ?: return@filter true
        val remoteUpdated = ep.updatedAt
        val cachedUpdated = cached.remoteUpdatedAt
        !remoteUpdated.isNullOrBlank() && remoteUpdated != cachedUpdated
    }
}
