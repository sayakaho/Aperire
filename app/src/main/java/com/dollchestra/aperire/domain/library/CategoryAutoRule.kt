package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.extractOriginalDirectoryName
import com.dollchestra.aperire.domain.book.resolveImportOrigin
import java.util.Locale
import java.util.regex.PatternSyntaxException
import kotlinx.serialization.Serializable

private val SUBJECT_DELIMITER_REGEX = Regex("[,，;；/｜|]+")

@Serializable
enum class CategoryRuleMatchMode {
    ALL,
    ANY
}

@Serializable
enum class CategoryMembershipFilter {
    Uncategorized,
    Categorized;

    val ruleValue: String
        get() = name.lowercase(Locale.ROOT)

    companion object {
        fun fromRuleValue(raw: String): CategoryMembershipFilter? {
            val cleaned = raw.trim().lowercase(Locale.ROOT)
            return entries.firstOrNull { it.ruleValue == cleaned }
        }
    }
}

@Serializable
enum class CategoryRuleField {
    Author,
    Subject,
    Title,
    Series,
    Publisher,
    Format,
    SourcePath,
    ImportOrigin,
    ReadingStatus,
    CategoryStatus;

    val supportedOperators: List<CategoryRuleOperator>
        get() = when (this) {
            Format,
            CategoryStatus -> listOf(CategoryRuleOperator.EQUALS)
            ImportOrigin,
            ReadingStatus -> listOf(CategoryRuleOperator.EQUALS, CategoryRuleOperator.NOT_EQUALS)
            else -> listOf(
                CategoryRuleOperator.CONTAINS,
                CategoryRuleOperator.EQUALS,
                CategoryRuleOperator.NOT_CONTAINS,
                CategoryRuleOperator.REGEX
            )
        }

    fun toAliasScope(): GroupAliasScope? = when (this) {
        Author -> GroupAliasScope.Author
        Series -> GroupAliasScope.Series
        else -> null
    }
}

@Serializable
enum class CategoryRuleOperator {
    CONTAINS,
    EQUALS,
    NOT_EQUALS,
    NOT_CONTAINS,
    REGEX
}

@Serializable
data class CategoryRuleCondition(
    val field: CategoryRuleField = CategoryRuleField.Author,
    val operator: CategoryRuleOperator = CategoryRuleOperator.CONTAINS,
    val value: String = ""
) {
    val trimmedValue: String
        get() = value.trim()

    val isEffective: Boolean
        get() = when (this.field) {
            CategoryRuleField.ImportOrigin -> BookImportOrigin.fromRuleValue(trimmedValue) != null
            CategoryRuleField.ReadingStatus -> BookshelfReadingStatusFilter.fromRuleValue(trimmedValue) != null
            CategoryRuleField.CategoryStatus -> CategoryMembershipFilter.fromRuleValue(trimmedValue) != null
            else -> trimmedValue.isNotEmpty()
        }

    fun isRegexInvalid(): Boolean {
        if (operator != CategoryRuleOperator.REGEX || trimmedValue.isEmpty()) return false
        return compileRegexOrNull(trimmedValue) == null
    }

    fun normalized(): CategoryRuleCondition? {
        val cleaned = trimmedValue
        if (cleaned.isEmpty()) return null
        val safeOperator = if (operator in field.supportedOperators) {
            operator
        } else {
            field.supportedOperators.first()
        }
        val normalizedValue = when (field) {
            CategoryRuleField.Format -> BookFormat.fromExtension(cleaned)?.extension ?: cleaned.lowercase()
            CategoryRuleField.ImportOrigin -> BookImportOrigin.fromRuleValue(cleaned)?.ruleValue ?: return null
            CategoryRuleField.ReadingStatus -> BookshelfReadingStatusFilter.fromRuleValue(cleaned)?.ruleValue ?: return null
            CategoryRuleField.CategoryStatus -> CategoryMembershipFilter.fromRuleValue(cleaned)?.ruleValue ?: return null
            else -> cleaned
        }
        return CategoryRuleCondition(
            field = field,
            operator = safeOperator,
            value = normalizedValue
        )
    }

    fun matches(
        book: Book,
        progress: ReadingProgress?,
        aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
        mergeCjkVariants: Boolean = true,
        isCategorized: Boolean = false
    ): Boolean = matches(
        book = book,
        readingStatus = book.resolveReadingStatus(progress),
        aliasIndex = aliasIndex,
        mergeCjkVariants = mergeCjkVariants,
        isCategorized = isCategorized
    )

    fun matches(
        book: Book,
        readingStatus: BookshelfReadingStatusFilter? = null,
        aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
        mergeCjkVariants: Boolean = true,
        isCategorized: Boolean = false
    ): Boolean {
        val target = trimmedValue
        if (target.isEmpty()) return false
        return when (field) {
            CategoryRuleField.Author -> matchAliasAwareValue(
                candidate = book.author,
                target = target,
                scope = GroupAliasScope.Author,
                aliasIndex = aliasIndex,
                mergeCjkVariants = mergeCjkVariants
            )
            CategoryRuleField.Subject -> matchMultiValues(
                candidates = parseBookSubjects(book.subjects),
                target = target,
                mergeCjkVariants = mergeCjkVariants
            )
            CategoryRuleField.Title -> matchSingleValue(
                candidate = book.title,
                target = target,
                mergeCjkVariants = mergeCjkVariants
            )
            CategoryRuleField.Series -> matchAliasAwareValue(
                candidate = book.series,
                target = target,
                scope = GroupAliasScope.Series,
                aliasIndex = aliasIndex,
                mergeCjkVariants = mergeCjkVariants
            )
            CategoryRuleField.Publisher -> matchSingleValue(
                candidate = book.publisher,
                target = target,
                mergeCjkVariants = mergeCjkVariants
            )
            CategoryRuleField.Format -> book.format.equals(target, ignoreCase = true)
            CategoryRuleField.SourcePath -> matchSourcePath(book, target, mergeCjkVariants)
            CategoryRuleField.ImportOrigin -> matchImportOrigin(book, target)
            CategoryRuleField.ReadingStatus -> matchReadingStatus(book, readingStatus, target)
            CategoryRuleField.CategoryStatus -> matchCategoryStatus(target, isCategorized)
        }
    }

    private fun matchSourcePath(
        book: Book,
        target: String,
        mergeCjkVariants: Boolean
    ): Boolean {
        val candidates = buildList {
            book.originalFileName.trim().takeIf { it.isNotEmpty() }?.let(::add)
            book.extractOriginalDirectoryName()?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
        }
        return matchMultiValues(candidates, target, mergeCjkVariants = mergeCjkVariants)
    }

    private fun matchImportOrigin(book: Book, target: String): Boolean {
        val expected = BookImportOrigin.fromRuleValue(target) ?: return false
        return applyEqualityOperator(book.resolveImportOrigin() == expected)
    }

    private fun matchReadingStatus(
        book: Book,
        readingStatus: BookshelfReadingStatusFilter?,
        target: String
    ): Boolean {
        val expected = BookshelfReadingStatusFilter.fromRuleValue(target) ?: return false
        val actual = readingStatus ?: book.resolveReadingStatus(null)
        return applyEqualityOperator(actual == expected)
    }

    private fun matchCategoryStatus(target: String, isCategorized: Boolean): Boolean {
        val expected = CategoryMembershipFilter.fromRuleValue(target) ?: return false
        val matchesExpected = when (expected) {
            CategoryMembershipFilter.Uncategorized -> !isCategorized
            CategoryMembershipFilter.Categorized -> isCategorized
        }
        return applyEqualityOperator(matchesExpected)
    }

    private fun applyEqualityOperator(matchesExpected: Boolean): Boolean = when (operator) {
        CategoryRuleOperator.NOT_EQUALS -> !matchesExpected
        else -> matchesExpected
    }

    private fun matchAliasAwareValue(
        candidate: String?,
        target: String,
        scope: GroupAliasScope,
        aliasIndex: GroupAliasIndex,
        mergeCjkVariants: Boolean
    ): Boolean {
        val cleanCandidate = candidate?.trim()?.takeIf { it.isNotEmpty() }
        if (operator == CategoryRuleOperator.REGEX) {
            val regex = compileRegexOrNull(target) ?: return false
            if (cleanCandidate == null) return false
            if (regex.containsMatchIn(cleanCandidate)) return true
            val identity = aliasIndex.resolveGroupIdentity(scope, cleanCandidate, mergeCjkVariants)
            identity.matchedRule?.let { rule ->
                if (regex.containsMatchIn(rule.canonicalName) || rule.aliases.any { regex.containsMatchIn(it) }) {
                    return true
                }
            }
            return aliasIndex.searchVariantsFor(scope, cleanCandidate, mergeCjkVariants)
                .any { regex.containsMatchIn(it) }
        }

        if (cleanCandidate == null) {
            return operator == CategoryRuleOperator.NOT_EQUALS || operator == CategoryRuleOperator.NOT_CONTAINS
        }

        val candidateVariants = aliasIndex.searchVariantsFor(scope, cleanCandidate, mergeCjkVariants)
        val targetVariants = aliasIndex.searchVariantsFor(scope, target, mergeCjkVariants)
        val candidateKey = aliasIndex.resolveGroupIdentity(scope, cleanCandidate, mergeCjkVariants).key
        val targetKey = aliasIndex.resolveGroupIdentity(scope, target, mergeCjkVariants).key
        val sameIdentity = candidateKey.isNotEmpty() && candidateKey == targetKey

        val matchesEqual = sameIdentity ||
            candidateVariants.any { cv -> targetVariants.any { tv -> cv == tv } }
        val matchesContains = sameIdentity ||
            candidateVariants.any { cv -> targetVariants.any { tv -> cv.contains(tv) } }

        return when (operator) {
            CategoryRuleOperator.EQUALS -> matchesEqual
            CategoryRuleOperator.NOT_EQUALS -> !matchesEqual
            CategoryRuleOperator.CONTAINS -> matchesContains
            CategoryRuleOperator.NOT_CONTAINS -> !matchesContains
            CategoryRuleOperator.REGEX -> false
        }
    }

    private fun matchSingleValue(
        candidate: String?,
        target: String,
        mergeCjkVariants: Boolean
    ): Boolean {
        val cleanCandidate = candidate?.trim()?.takeIf { it.isNotEmpty() }
        if (operator == CategoryRuleOperator.REGEX) {
            val regex = compileRegexOrNull(target) ?: return false
            if (cleanCandidate == null) return false
            if (regex.containsMatchIn(cleanCandidate)) return true
            if (!mergeCjkVariants) return false
            val normalizedCandidate = normalizeSearchField(cleanCandidate, mergeCjkVariants = true)
            return normalizedCandidate.isNotEmpty() && regex.containsMatchIn(normalizedCandidate)
        }
        if (cleanCandidate == null) {
            return operator == CategoryRuleOperator.NOT_EQUALS || operator == CategoryRuleOperator.NOT_CONTAINS
        }
        val normCandidate = normalizeSearchField(cleanCandidate, mergeCjkVariants)
        val normTarget = normalizeSearchField(target, mergeCjkVariants)
        return when (operator) {
            CategoryRuleOperator.CONTAINS -> normCandidate.contains(normTarget)
            CategoryRuleOperator.EQUALS -> normCandidate == normTarget
            CategoryRuleOperator.NOT_EQUALS -> normCandidate != normTarget
            CategoryRuleOperator.NOT_CONTAINS -> !normCandidate.contains(normTarget)
            CategoryRuleOperator.REGEX -> false
        }
    }

    private fun matchMultiValues(
        candidates: List<String>,
        target: String,
        mergeCjkVariants: Boolean
    ): Boolean {
        if (operator == CategoryRuleOperator.REGEX) {
            val regex = compileRegexOrNull(target) ?: return false
            return candidates.any { raw ->
                regex.containsMatchIn(raw) ||
                    (mergeCjkVariants && regex.containsMatchIn(normalizeSearchField(raw, mergeCjkVariants = true)))
            }
        }
        val normTarget = normalizeSearchField(target, mergeCjkVariants)
        val normCandidates = candidates.map { normalizeSearchField(it, mergeCjkVariants) }
        return when (operator) {
            CategoryRuleOperator.CONTAINS -> normCandidates.any { it.contains(normTarget) }
            CategoryRuleOperator.EQUALS -> normCandidates.any { it == normTarget }
            CategoryRuleOperator.NOT_EQUALS -> normCandidates.none { it == normTarget }
            CategoryRuleOperator.NOT_CONTAINS -> normCandidates.none { it.contains(normTarget) }
            CategoryRuleOperator.REGEX -> false
        }
    }
}

@Serializable
data class CategoryAutoRule(
    val enabled: Boolean = true,
    val matchMode: CategoryRuleMatchMode = CategoryRuleMatchMode.ALL,
    val conditions: List<CategoryRuleCondition> = emptyList()
) {
    val effectiveConditions: List<CategoryRuleCondition>
        get() = conditions.filter { it.isEffective }

    val isActive: Boolean
        get() = enabled && effectiveConditions.isNotEmpty()

    val usesCategoryStatus: Boolean
        get() = effectiveConditions.any { it.field == CategoryRuleField.CategoryStatus }

    fun hasInvalidRegex(): Boolean = conditions.any { it.isRegexInvalid() }

    fun normalized(): CategoryAutoRule? {
        val cleaned = conditions.mapNotNull { it.normalized() }
        if (cleaned.isEmpty()) return null
        return CategoryAutoRule(
            enabled = enabled,
            matchMode = matchMode,
            conditions = cleaned
        )
    }

    fun matches(
        book: Book,
        progress: ReadingProgress?,
        aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
        mergeCjkVariants: Boolean = true,
        isCategorized: Boolean = false
    ): Boolean = matches(
        book = book,
        readingStatus = book.resolveReadingStatus(progress),
        aliasIndex = aliasIndex,
        mergeCjkVariants = mergeCjkVariants,
        isCategorized = isCategorized
    )

    fun matches(
        book: Book,
        readingStatus: BookshelfReadingStatusFilter? = null,
        aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
        mergeCjkVariants: Boolean = true,
        isCategorized: Boolean = false
    ): Boolean {
        if (!enabled) return false
        val active = effectiveConditions
        if (active.isEmpty()) return false
        return when (matchMode) {
            CategoryRuleMatchMode.ALL -> active.all {
                it.matches(
                    book = book,
                    readingStatus = readingStatus,
                    aliasIndex = aliasIndex,
                    mergeCjkVariants = mergeCjkVariants,
                    isCategorized = isCategorized
                )
            }
            CategoryRuleMatchMode.ANY -> active.any {
                it.matches(
                    book = book,
                    readingStatus = readingStatus,
                    aliasIndex = aliasIndex,
                    mergeCjkVariants = mergeCjkVariants,
                    isCategorized = isCategorized
                )
            }
        }
    }
}

/**
 * 汇总已归属任意分类的书目集合（手动归类 ∪ 非 CategoryStatus 自动规则命中），
 * 为两阶段求值与编辑器「未分类」实时预览提供无环基准。
 */
fun resolveCategorizedBookIds(
    books: List<Book>,
    categories: List<Category>,
    manualCategoryBookMap: Map<Long, Set<Long>>,
    readingStatusByBookId: Map<Long, BookshelfReadingStatusFilter> = emptyMap(),
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    mergeCjkVariants: Boolean = true,
    excludingCategoryId: Long? = null
): Set<Long> {
    if (categories.isEmpty()) return emptySet()
    val categorized = HashSet<Long>()
    for (category in categories) {
        if (excludingCategoryId != null && category.id == excludingCategoryId) continue
        manualCategoryBookMap[category.id]?.let(categorized::addAll)
        val rule = category.autoRule?.takeIf { it.isActive && !it.usesCategoryStatus }
        if (rule != null) {
            collectMatchedBookIds(
                books = books,
                rule = rule,
                readingStatusByBookId = readingStatusByBookId,
                aliasIndex = aliasIndex,
                mergeCjkVariants = mergeCjkVariants,
                target = categorized,
                skipAlreadyInTarget = true
            )
        }
    }
    return categorized
}

/**
 * 计算各自定义分类的实时有效书目映射（手动归类 ∪ 自动规则实时命中）。
 *
 * 含 [CategoryRuleField.CategoryStatus] 条件的规则在第二阶段求值，避免自引用循环。
 */
fun resolveEffectiveCategoryBookMap(
    books: List<Book>,
    categories: List<Category>,
    manualCategoryBookMap: Map<Long, Set<Long>>,
    readingStatusByBookId: Map<Long, BookshelfReadingStatusFilter> = emptyMap(),
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    mergeCjkVariants: Boolean = true
): Map<Long, Set<Long>> {
    if (categories.isEmpty()) return manualCategoryBookMap
    val activeRules = categories.mapNotNull { category -> category.autoRule?.takeIf { it.isActive } }
    if (activeRules.isEmpty()) return manualCategoryBookMap

    val hasCategoryStatusRule = activeRules.any { it.usesCategoryStatus }
    val result = HashMap<Long, Set<Long>>(categories.size)
    val categorizedInPass1 = if (hasCategoryStatusRule) HashSet<Long>() else null

    applyDirectCategoryRules(
        books = books,
        categories = categories,
        manualCategoryBookMap = manualCategoryBookMap,
        readingStatusByBookId = readingStatusByBookId,
        aliasIndex = aliasIndex,
        mergeCjkVariants = mergeCjkVariants,
        result = result,
        categorizedInPass1 = categorizedInPass1
    )

    if (hasCategoryStatusRule) {
        applyCategoryStatusRules(
            books = books,
            categories = categories,
            manualCategoryBookMap = manualCategoryBookMap,
            readingStatusByBookId = readingStatusByBookId,
            aliasIndex = aliasIndex,
            mergeCjkVariants = mergeCjkVariants,
            categorizedSet = categorizedInPass1.orEmpty(),
            result = result
        )
    }

    return result
}

private fun applyDirectCategoryRules(
    books: List<Book>,
    categories: List<Category>,
    manualCategoryBookMap: Map<Long, Set<Long>>,
    readingStatusByBookId: Map<Long, BookshelfReadingStatusFilter>,
    aliasIndex: GroupAliasIndex,
    mergeCjkVariants: Boolean,
    result: MutableMap<Long, Set<Long>>,
    categorizedInPass1: MutableSet<Long>?
) {
    for (category in categories) {
        val manualIds = manualCategoryBookMap[category.id].orEmpty()
        if (categorizedInPass1 != null && manualIds.isNotEmpty()) {
            categorizedInPass1.addAll(manualIds)
        }
        val rule = category.autoRule?.takeIf { it.isActive }
        when {
            rule == null -> if (manualIds.isNotEmpty()) result[category.id] = manualIds
            rule.usesCategoryStatus -> Unit
            else -> {
                val combined = LinkedHashSet<Long>(manualIds)
                collectMatchedBookIds(
                    books = books,
                    rule = rule,
                    readingStatusByBookId = readingStatusByBookId,
                    aliasIndex = aliasIndex,
                    mergeCjkVariants = mergeCjkVariants,
                    target = combined,
                    alsoAddTo = categorizedInPass1
                )
                if (combined.isNotEmpty()) {
                    result[category.id] = combined
                }
            }
        }
    }
}

private fun applyCategoryStatusRules(
    books: List<Book>,
    categories: List<Category>,
    manualCategoryBookMap: Map<Long, Set<Long>>,
    readingStatusByBookId: Map<Long, BookshelfReadingStatusFilter>,
    aliasIndex: GroupAliasIndex,
    mergeCjkVariants: Boolean,
    categorizedSet: Set<Long>,
    result: MutableMap<Long, Set<Long>>
) {
    for (category in categories) {
        val rule = category.autoRule?.takeIf { it.isActive && it.usesCategoryStatus } ?: continue
        val combined = LinkedHashSet<Long>(manualCategoryBookMap[category.id].orEmpty())
        collectMatchedBookIds(
            books = books,
            rule = rule,
            readingStatusByBookId = readingStatusByBookId,
            aliasIndex = aliasIndex,
            mergeCjkVariants = mergeCjkVariants,
            categorizedSet = categorizedSet,
            target = combined
        )
        if (combined.isNotEmpty()) {
            result[category.id] = combined
        }
    }
}

private fun collectMatchedBookIds(
    books: List<Book>,
    rule: CategoryAutoRule,
    readingStatusByBookId: Map<Long, BookshelfReadingStatusFilter>,
    aliasIndex: GroupAliasIndex,
    mergeCjkVariants: Boolean,
    target: MutableSet<Long>,
    alsoAddTo: MutableSet<Long>? = null,
    categorizedSet: Set<Long>? = null,
    skipAlreadyInTarget: Boolean = false
) {
    for (book in books) {
        if (skipAlreadyInTarget && book.id in target) continue
        val status = readingStatusByBookId[book.id] ?: book.resolveReadingStatus(null)
        val isCategorized = categorizedSet != null && book.id in categorizedSet
        if (
            rule.matches(
                book = book,
                readingStatus = status,
                aliasIndex = aliasIndex,
                mergeCjkVariants = mergeCjkVariants,
                isCategorized = isCategorized
            )
        ) {
            target.add(book.id)
            alsoAddTo?.add(book.id)
        }
    }
}

data class CategoryRuleSuggestions(
    val authors: List<String> = emptyList(),
    val subjects: List<String> = emptyList(),
    val series: List<String> = emptyList(),
    val publishers: List<String> = emptyList(),
    val directories: List<String> = emptyList()
) {
    fun forField(field: CategoryRuleField): List<String> = when (field) {
        CategoryRuleField.Author -> authors
        CategoryRuleField.Subject -> subjects
        CategoryRuleField.Series -> series
        CategoryRuleField.Publisher -> publishers
        CategoryRuleField.SourcePath -> directories
        CategoryRuleField.Title,
        CategoryRuleField.Format,
        CategoryRuleField.ImportOrigin,
        CategoryRuleField.ReadingStatus,
        CategoryRuleField.CategoryStatus -> emptyList()
    }

    companion object {
        private const val MAX_SUGGESTIONS_PER_FIELD = 24

        fun fromBooks(
            books: List<Book>,
            aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
            mergeCjkVariants: Boolean = true,
            preferSimplifiedDisplay: Boolean = isDefaultLocaleSimplifiedChinese()
        ): CategoryRuleSuggestions {
            if (books.isEmpty()) return CategoryRuleSuggestions()
            return CategoryRuleSuggestions(
                authors = rankAliasScopedValues(
                    rawValues = books.mapNotNull { it.author },
                    scope = GroupAliasScope.Author,
                    aliasIndex = aliasIndex,
                    mergeCjkVariants = mergeCjkVariants,
                    preferSimplifiedDisplay = preferSimplifiedDisplay
                ),
                subjects = rankDistinctValues(
                    rawValues = books.flatMap { parseBookSubjects(it.subjects) },
                    mergeCjkVariants = mergeCjkVariants,
                    preferSimplifiedDisplay = preferSimplifiedDisplay
                ),
                series = rankAliasScopedValues(
                    rawValues = books.mapNotNull { it.series },
                    scope = GroupAliasScope.Series,
                    aliasIndex = aliasIndex,
                    mergeCjkVariants = mergeCjkVariants,
                    preferSimplifiedDisplay = preferSimplifiedDisplay
                ),
                publishers = rankDistinctValues(
                    rawValues = books.mapNotNull { it.publisher },
                    mergeCjkVariants = mergeCjkVariants,
                    preferSimplifiedDisplay = preferSimplifiedDisplay
                ),
                directories = rankDistinctValues(
                    rawValues = books.mapNotNull { it.extractOriginalDirectoryName() },
                    mergeCjkVariants = mergeCjkVariants,
                    preferSimplifiedDisplay = preferSimplifiedDisplay
                )
            )
        }

        private fun rankAliasScopedValues(
            rawValues: List<String>,
            scope: GroupAliasScope,
            aliasIndex: GroupAliasIndex,
            mergeCjkVariants: Boolean,
            preferSimplifiedDisplay: Boolean
        ): List<String> {
            val buckets = LinkedHashMap<String, MutableList<String>>()
            val canonicalOverrides = HashMap<String, String>()
            for (raw in rawValues) {
                val trimmed = raw.trim()
                if (trimmed.isNotEmpty()) {
                    val identity = aliasIndex.resolveGroupIdentity(scope, trimmed, mergeCjkVariants)
                    if (identity.key.isNotEmpty()) {
                        buckets.getOrPut(identity.key) { mutableListOf() }.add(trimmed)
                        identity.canonicalNameOverride?.let { canonicalOverrides.putIfAbsent(identity.key, it) }
                    }
                }
            }
            return buckets.entries
                .sortedWith(compareByDescending<Map.Entry<String, MutableList<String>>> { it.value.size }.thenBy { it.key })
                .take(MAX_SUGGESTIONS_PER_FIELD)
                .map { (key, values) ->
                    canonicalOverrides[key] ?: resolveCanonicalGroupName(
                        rawValues = values,
                        preferSimplifiedScript = preferSimplifiedDisplay
                    )
                }
        }

        private fun rankDistinctValues(
            rawValues: List<String>,
            mergeCjkVariants: Boolean,
            preferSimplifiedDisplay: Boolean
        ): List<String> {
            val buckets = LinkedHashMap<String, MutableList<String>>()
            for (raw in rawValues) {
                val trimmed = raw.trim()
                if (trimmed.isNotEmpty()) {
                    val key = normalizeSearchField(trimmed, mergeCjkVariants)
                    if (key.isNotEmpty()) {
                        buckets.getOrPut(key) { mutableListOf() }.add(trimmed)
                    }
                }
            }
            return buckets.entries
                .sortedWith(compareByDescending<Map.Entry<String, MutableList<String>>> { it.value.size }.thenBy { it.key })
                .take(MAX_SUGGESTIONS_PER_FIELD)
                .map { (_, values) ->
                    resolveCanonicalGroupName(
                        rawValues = values,
                        preferSimplifiedScript = preferSimplifiedDisplay
                    )
                }
        }
    }
}

fun parseBookSubjects(rawSubjects: String?): List<String> {
    if (rawSubjects.isNullOrBlank()) return emptyList()
    return rawSubjects
        .split(SUBJECT_DELIMITER_REGEX)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
}

private fun compileRegexOrNull(pattern: String): Regex? {
    return try {
        Regex(pattern, setOf(RegexOption.IGNORE_CASE))
    } catch (_: PatternSyntaxException) {
        null
    }
}
