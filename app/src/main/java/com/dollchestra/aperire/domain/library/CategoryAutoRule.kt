package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.extractOriginalDirectoryName
import com.dollchestra.aperire.domain.book.resolveImportOrigin
import java.util.regex.PatternSyntaxException
import kotlinx.serialization.Serializable

private val SUBJECT_DELIMITER_REGEX = Regex("[,，;；/｜|]+")

@Serializable
enum class CategoryRuleMatchMode {
    ALL,
    ANY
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
    ReadingStatus;

    val supportedOperators: List<CategoryRuleOperator>
        get() = when (this) {
            Format -> listOf(CategoryRuleOperator.EQUALS)
            ImportOrigin,
            ReadingStatus -> listOf(CategoryRuleOperator.EQUALS, CategoryRuleOperator.NOT_EQUALS)
            else -> listOf(
                CategoryRuleOperator.CONTAINS,
                CategoryRuleOperator.EQUALS,
                CategoryRuleOperator.NOT_CONTAINS,
                CategoryRuleOperator.REGEX
            )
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
            else -> cleaned
        }
        return CategoryRuleCondition(
            field = field,
            operator = safeOperator,
            value = normalizedValue
        )
    }

    fun matches(book: Book, progress: ReadingProgress?): Boolean =
        matches(book = book, readingStatus = book.resolveReadingStatus(progress))

    fun matches(book: Book, readingStatus: BookshelfReadingStatusFilter? = null): Boolean {
        val target = trimmedValue
        if (target.isEmpty()) return false
        return when (field) {
            CategoryRuleField.Author -> matchSingleValue(book.author, target)
            CategoryRuleField.Subject -> matchMultiValues(parseBookSubjects(book.subjects), target)
            CategoryRuleField.Title -> matchSingleValue(book.title, target)
            CategoryRuleField.Series -> matchSingleValue(book.series, target)
            CategoryRuleField.Publisher -> matchSingleValue(book.publisher, target)
            CategoryRuleField.Format -> book.format.equals(target, ignoreCase = true)
            CategoryRuleField.SourcePath -> {
                val candidates = buildList {
                    book.originalFileName.trim().takeIf { it.isNotEmpty() }?.let(::add)
                    book.extractOriginalDirectoryName()?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
                }
                matchMultiValues(candidates, target)
            }
            CategoryRuleField.ImportOrigin -> {
                val expected = BookImportOrigin.fromRuleValue(target) ?: return false
                val actual = book.resolveImportOrigin()
                when (operator) {
                    CategoryRuleOperator.NOT_EQUALS -> actual != expected
                    else -> actual == expected
                }
            }
            CategoryRuleField.ReadingStatus -> {
                val expected = BookshelfReadingStatusFilter.fromRuleValue(target) ?: return false
                val actual = readingStatus ?: book.resolveReadingStatus(null)
                when (operator) {
                    CategoryRuleOperator.NOT_EQUALS -> actual != expected
                    else -> actual == expected
                }
            }
        }
    }

    private fun matchSingleValue(candidate: String?, target: String): Boolean {
        val cleanCandidate = candidate?.trim()?.takeIf { it.isNotEmpty() }
        return when (operator) {
            CategoryRuleOperator.CONTAINS -> cleanCandidate?.contains(target, ignoreCase = true) == true
            CategoryRuleOperator.EQUALS -> cleanCandidate?.equals(target, ignoreCase = true) == true
            CategoryRuleOperator.NOT_EQUALS -> cleanCandidate?.equals(target, ignoreCase = true) != true
            CategoryRuleOperator.NOT_CONTAINS -> cleanCandidate?.contains(target, ignoreCase = true) != true
            CategoryRuleOperator.REGEX -> {
                val regex = compileRegexOrNull(target) ?: return false
                cleanCandidate != null && regex.containsMatchIn(cleanCandidate)
            }
        }
    }

    private fun matchMultiValues(candidates: List<String>, target: String): Boolean {
        return when (operator) {
            CategoryRuleOperator.CONTAINS -> candidates.any { it.contains(target, ignoreCase = true) }
            CategoryRuleOperator.EQUALS -> candidates.any { it.equals(target, ignoreCase = true) }
            CategoryRuleOperator.NOT_EQUALS -> candidates.none { it.equals(target, ignoreCase = true) }
            CategoryRuleOperator.NOT_CONTAINS -> candidates.none { it.contains(target, ignoreCase = true) }
            CategoryRuleOperator.REGEX -> {
                val regex = compileRegexOrNull(target) ?: return false
                candidates.any { regex.containsMatchIn(it) }
            }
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

    fun matches(book: Book, progress: ReadingProgress?): Boolean =
        matches(book = book, readingStatus = book.resolveReadingStatus(progress))

    fun matches(book: Book, readingStatus: BookshelfReadingStatusFilter? = null): Boolean {
        if (!enabled) return false
        val active = effectiveConditions
        if (active.isEmpty()) return false
        return when (matchMode) {
            CategoryRuleMatchMode.ALL -> active.all { it.matches(book, readingStatus) }
            CategoryRuleMatchMode.ANY -> active.any { it.matches(book, readingStatus) }
        }
    }
}

/**
 * 计算各自定义分类的实时有效书目映射（手动归类 ∪ 自动规则实时命中）。
 */
fun resolveEffectiveCategoryBookMap(
    books: List<Book>,
    categories: List<Category>,
    manualCategoryBookMap: Map<Long, Set<Long>>,
    readingStatusByBookId: Map<Long, BookshelfReadingStatusFilter> = emptyMap()
): Map<Long, Set<Long>> {
    if (categories.isEmpty()) return manualCategoryBookMap
    var hasActiveRule = false
    for (category in categories) {
        if (category.hasActiveAutoRule) {
            hasActiveRule = true
            break
        }
    }
    if (!hasActiveRule) return manualCategoryBookMap

    val result = HashMap<Long, Set<Long>>(categories.size)
    for (category in categories) {
        val manualIds = manualCategoryBookMap[category.id].orEmpty()
        val rule = category.autoRule?.takeIf { it.isActive }
        if (rule == null) {
            if (manualIds.isNotEmpty()) {
                result[category.id] = manualIds
            }
            continue
        }

        val combined = LinkedHashSet<Long>(manualIds)
        for (book in books) {
            val status = readingStatusByBookId[book.id] ?: book.resolveReadingStatus(null)
            if (rule.matches(book, status)) {
                combined.add(book.id)
            }
        }
        if (combined.isNotEmpty()) {
            result[category.id] = combined
        }
    }
    return result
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
        CategoryRuleField.ReadingStatus -> emptyList()
    }

    companion object {
        private const val MAX_SUGGESTIONS_PER_FIELD = 24

        fun fromBooks(books: List<Book>): CategoryRuleSuggestions {
            if (books.isEmpty()) return CategoryRuleSuggestions()
            return CategoryRuleSuggestions(
                authors = rankDistinctValues(books.mapNotNull { it.author }),
                subjects = rankDistinctValues(books.flatMap { parseBookSubjects(it.subjects) }),
                series = rankDistinctValues(books.mapNotNull { it.series }),
                publishers = rankDistinctValues(books.mapNotNull { it.publisher }),
                directories = rankDistinctValues(books.mapNotNull { it.extractOriginalDirectoryName() })
            )
        }

        private fun rankDistinctValues(rawValues: List<String>): List<String> {
            val counts = LinkedHashMap<String, Int>()
            val displayNames = LinkedHashMap<String, String>()
            for (raw in rawValues) {
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) continue
                val key = trimmed.lowercase()
                counts[key] = (counts[key] ?: 0) + 1
                displayNames.putIfAbsent(key, trimmed)
            }
            return counts.entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .take(MAX_SUGGESTIONS_PER_FIELD)
                .mapNotNull { displayNames[it.key] }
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
