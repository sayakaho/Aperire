package com.dollchestra.aperire.ui.discover

import androidx.compose.runtime.Immutable
import com.dollchestra.aperire.domain.extension.DateRangeFilterValue
import com.dollchestra.aperire.domain.extension.FilterFieldSpec
import com.dollchestra.aperire.domain.extension.FilterOption
import com.dollchestra.aperire.domain.extension.FilterOptionGroup
import com.dollchestra.aperire.domain.extension.FilterPlacement
import com.dollchestra.aperire.domain.extension.FilterRole
import com.dollchestra.aperire.domain.extension.FilterValueMap
import com.dollchestra.aperire.domain.extension.RangeFilterValue

private const val INLINE_OPTION_THRESHOLD = 8

@Immutable
data class DynamicFilterOptionsState(
    val groups: List<FilterOptionGroup> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
)

@Immutable
data class ActiveFilterChipSummary(
    val id: String,
    val fieldKey: String,
    val label: String,
    val isExcluded: Boolean = false,
    val optionValue: String? = null,
)

fun FilterFieldSpec.showsInBar(): Boolean =
    placement == FilterPlacement.Bar || placement == FilterPlacement.Both

fun FilterFieldSpec.showsInSheet(): Boolean =
    role != FilterRole.Sort && (placement == FilterPlacement.Sheet || placement == FilterPlacement.Both)

fun resolveOptionGroups(
    spec: FilterFieldSpec,
    dynamicOptions: Map<String, DynamicFilterOptionsState> = emptyMap(),
): List<FilterOptionGroup> = when (spec) {
    is FilterFieldSpec.Select -> {
        val dynamic = dynamicOptions[spec.key]?.groups.orEmpty()
        when {
            dynamic.isNotEmpty() -> dynamic
            spec.optionGroups.isNotEmpty() -> spec.optionGroups
            spec.options.isNotEmpty() -> listOf(FilterOptionGroup(label = "", options = spec.options))
            else -> emptyList()
        }
    }
    is FilterFieldSpec.Multi -> {
        val dynamic = dynamicOptions[spec.key]?.groups.orEmpty()
        when {
            dynamic.isNotEmpty() -> dynamic
            spec.optionGroups.isNotEmpty() -> spec.optionGroups
            spec.options.isNotEmpty() -> listOf(FilterOptionGroup(label = "", options = spec.options))
            else -> emptyList()
        }
    }
    else -> emptyList()
}

fun FilterFieldSpec.requiresSubPicker(
    dynamicOptionsMap: Map<String, DynamicFilterOptionsState> = emptyMap(),
): Boolean = when (this) {
    is FilterFieldSpec.Select -> {
        if (this.dynamicOptions) return true
        val groups = resolveOptionGroups(this, dynamicOptionsMap)
        groups.size > 1 || groups.sumOf { it.options.size } > INLINE_OPTION_THRESHOLD
    }
    is FilterFieldSpec.Multi -> {
        if (this.dynamicOptions) return true
        val groups = resolveOptionGroups(this, dynamicOptionsMap)
        groups.size > 1 || groups.sumOf { it.options.size } > INLINE_OPTION_THRESHOLD
    }
    else -> false
}

fun buildDefaultFilters(specs: List<FilterFieldSpec>): FilterValueMap {
    val selects = LinkedHashMap<String, String>()
    val toggles = LinkedHashMap<String, Boolean>()
    for (spec in specs) {
        when (spec) {
            is FilterFieldSpec.Select -> selects[spec.key] = spec.defaultValue
            is FilterFieldSpec.Toggle -> if (spec.defaultValue) toggles[spec.key] = true
            is FilterFieldSpec.Multi,
            is FilterFieldSpec.Range,
            is FilterFieldSpec.DateRange,
            is FilterFieldSpec.Text,
            -> Unit
        }
    }
    return FilterValueMap(select = selects, toggle = toggles)
}

fun resetFilterValuesPreservingSort(
    specs: List<FilterFieldSpec>,
    current: FilterValueMap,
): FilterValueMap {
    val defaults = buildDefaultFilters(specs)
    val preservedSelects = LinkedHashMap(defaults.select)
    for (spec in specs) {
        if (spec is FilterFieldSpec.Select && spec.role == FilterRole.Sort) {
            current.select[spec.key]?.let { preservedSelects[spec.key] = it }
        }
    }
    return defaults.copy(select = preservedSelects)
}

fun isFieldActive(spec: FilterFieldSpec, values: FilterValueMap): Boolean = when (spec) {
    is FilterFieldSpec.Select -> {
        val current = values.select[spec.key]
        current != null && current != spec.defaultValue
    }
    is FilterFieldSpec.Multi -> {
        !values.include[spec.key].isNullOrEmpty() || !values.exclude[spec.key].isNullOrEmpty()
    }
    is FilterFieldSpec.Range -> values.range[spec.key]?.isActive == true
    is FilterFieldSpec.DateRange -> values.dateRange[spec.key]?.isActive == true
    is FilterFieldSpec.Toggle -> (values.toggle[spec.key] ?: false) != spec.defaultValue
    is FilterFieldSpec.Text -> !values.text[spec.key].isNullOrBlank()
}

fun countActiveFilters(
    specs: List<FilterFieldSpec>,
    values: FilterValueMap,
    includeSort: Boolean = false,
): Int {
    var count = 0
    for (spec in specs) {
        if (!includeSort && spec.role == FilterRole.Sort) continue
        if (isFieldActive(spec, values)) count++
    }
    return count
}

fun countActiveFiltersInGroup(
    specs: List<FilterFieldSpec>,
    groupId: String?,
    values: FilterValueMap,
): Int {
    var count = 0
    for (spec in specs) {
        if (spec.group != groupId || !spec.showsInSheet()) continue
        if (isFieldActive(spec, values)) count++
    }
    return count
}

fun buildActiveFilterSummaries(
    specs: List<FilterFieldSpec>,
    values: FilterValueMap,
    dynamicOptions: Map<String, DynamicFilterOptionsState> = emptyMap(),
): List<ActiveFilterChipSummary> {
    val result = ArrayList<ActiveFilterChipSummary>()
    for (spec in specs) {
        if (spec.role != FilterRole.Sort) {
            appendActiveSummariesForSpec(spec, values, dynamicOptions, result)
        }
    }
    return result
}

private fun appendActiveSummariesForSpec(
    spec: FilterFieldSpec,
    values: FilterValueMap,
    dynamicOptions: Map<String, DynamicFilterOptionsState>,
    result: MutableList<ActiveFilterChipSummary>,
) {
    when (spec) {
        is FilterFieldSpec.Select -> {
            val current = values.select[spec.key]
            if (current != null && current != spec.defaultValue) {
                val optionLabel = findOptionLabel(spec, current, dynamicOptions) ?: current
                result.add(
                    ActiveFilterChipSummary(
                        id = "select:${spec.key}:$current",
                        fieldKey = spec.key,
                        label = optionLabel,
                    )
                )
            }
        }
        is FilterFieldSpec.Multi -> appendMultiFilterSummaries(spec, values, dynamicOptions, result)
        is FilterFieldSpec.Range -> {
            val range = values.range[spec.key]
            if (range != null && range.isActive) {
                result.add(
                    ActiveFilterChipSummary(
                        id = "range:${spec.key}",
                        fieldKey = spec.key,
                        label = formatRangeLabel(spec, range),
                    )
                )
            }
        }
        is FilterFieldSpec.DateRange -> {
            val dateRange = values.dateRange[spec.key]
            if (dateRange != null && dateRange.isActive) {
                result.add(
                    ActiveFilterChipSummary(
                        id = "date:${spec.key}",
                        fieldKey = spec.key,
                        label = formatDateRangeLabel(spec, dateRange),
                    )
                )
            }
        }
        is FilterFieldSpec.Toggle -> {
            val current = values.toggle[spec.key] ?: false
            if (current != spec.defaultValue) {
                result.add(
                    ActiveFilterChipSummary(
                        id = "toggle:${spec.key}",
                        fieldKey = spec.key,
                        label = spec.label,
                    )
                )
            }
        }
        is FilterFieldSpec.Text -> {
            val text = values.text[spec.key]?.trim().orEmpty()
            if (text.isNotEmpty()) {
                result.add(
                    ActiveFilterChipSummary(
                        id = "text:${spec.key}",
                        fieldKey = spec.key,
                        label = "${spec.label}: $text",
                    )
                )
            }
        }
    }
}

private fun appendMultiFilterSummaries(
    spec: FilterFieldSpec.Multi,
    values: FilterValueMap,
    dynamicOptions: Map<String, DynamicFilterOptionsState>,
    result: MutableList<ActiveFilterChipSummary>,
) {
    for (value in values.include[spec.key].orEmpty()) {
        val optionLabel = findOptionLabel(spec, value, dynamicOptions) ?: value
        result.add(
            ActiveFilterChipSummary(
                id = "inc:${spec.key}:$value",
                fieldKey = spec.key,
                label = optionLabel,
                isExcluded = false,
                optionValue = value,
            )
        )
    }
    for (value in values.exclude[spec.key].orEmpty()) {
        val optionLabel = findOptionLabel(spec, value, dynamicOptions) ?: value
        result.add(
            ActiveFilterChipSummary(
                id = "exc:${spec.key}:$value",
                fieldKey = spec.key,
                label = optionLabel,
                isExcluded = true,
                optionValue = value,
            )
        )
    }
}

fun removeActiveFilterChip(
    specs: List<FilterFieldSpec>,
    values: FilterValueMap,
    summary: ActiveFilterChipSummary,
): FilterValueMap {
    val spec = specs.firstOrNull { it.key == summary.fieldKey } ?: return values
    return when (spec) {
        is FilterFieldSpec.Select -> values.copy(
            select = values.select + (spec.key to spec.defaultValue),
        )
        is FilterFieldSpec.Multi -> {
            val target = summary.optionValue ?: return values
            if (summary.isExcluded) {
                val next = values.exclude[spec.key].orEmpty().filterNot { it == target }
                values.copy(
                    exclude = if (next.isEmpty()) values.exclude - spec.key else values.exclude + (spec.key to next),
                )
            } else {
                val next = values.include[spec.key].orEmpty().filterNot { it == target }
                values.copy(
                    include = if (next.isEmpty()) values.include - spec.key else values.include + (spec.key to next),
                )
            }
        }
        is FilterFieldSpec.Range -> values.copy(range = values.range - spec.key)
        is FilterFieldSpec.DateRange -> values.copy(dateRange = values.dateRange - spec.key)
        is FilterFieldSpec.Toggle -> values.copy(toggle = values.toggle + (spec.key to spec.defaultValue))
        is FilterFieldSpec.Text -> values.copy(text = values.text - spec.key)
    }
}

fun findOptionLabel(
    spec: FilterFieldSpec,
    value: String,
    dynamicOptions: Map<String, DynamicFilterOptionsState> = emptyMap(),
): String? {
    for (group in resolveOptionGroups(spec, dynamicOptions)) {
        val hit = group.options.firstOrNull { it.value == value }
        if (hit != null) return hit.label
    }
    return null
}

fun formatRangeLabel(spec: FilterFieldSpec.Range, value: RangeFilterValue): String {
    if (!value.preset.isNullOrBlank()) {
        val presetLabel = spec.presets.firstOrNull { it.value == value.preset }?.label
        if (!presetLabel.isNullOrBlank()) return presetLabel
    }
    val unit = spec.unit.orEmpty()
    val minStr = value.min?.toString().orEmpty()
    val maxStr = value.max?.toString().orEmpty()
    return "${spec.label}: $minStr–$maxStr$unit"
}

fun formatDateRangeLabel(spec: FilterFieldSpec.DateRange, value: DateRangeFilterValue): String {
    if (!value.preset.isNullOrBlank()) {
        val presetLabel = spec.presets.firstOrNull { it.value == value.preset }?.label
        if (!presetLabel.isNullOrBlank()) return "${spec.label}: $presetLabel"
    }
    val start = value.start.orEmpty()
    val end = value.end.orEmpty()
    return "${spec.label}: $start–$end"
}

fun filterOptionGroupsByQuery(
    groups: List<FilterOptionGroup>,
    query: String,
): List<FilterOptionGroup> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return groups
    return groups.mapNotNull { group ->
        val groupMatches = group.label.contains(trimmed, ignoreCase = true)
        val matchedOptions: List<FilterOption> = if (groupMatches) {
            group.options
        } else {
            group.options.filter { opt ->
                opt.label.contains(trimmed, ignoreCase = true) ||
                    opt.subtitle?.contains(trimmed, ignoreCase = true) == true
            }
        }
        if (matchedOptions.isEmpty()) null else group.copy(options = matchedOptions)
    }
}
