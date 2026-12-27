package com.datazone.tooth.presentation.patients

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.datazone.tooth.R
import com.datazone.tooth.core.util.displayDate
import com.datazone.tooth.domain.*
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.theme.ClinicLayout

@Composable
fun PatientDirectory(
    vm: PatientsViewModel, add: () -> Unit, edit: (Long, ProfileSection) -> Unit, chart: (Long, Long) -> Unit,
) {
    val selection by vm.selection.collectAsStateWithLifecycle()
    val result by vm.results.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val split = maxWidth >= ClinicLayout.splitRegisterBreakpoint
        val listWidth = (maxWidth * .36f).coerceIn(320.dp, 412.dp)
        val selected = selection ?: if (split) (result as? Load.Ready)?.value?.firstOrNull()?.id else null
        BackHandler(!split && selected != null) { vm.select(null) }
        Row(Modifier.fillMaxSize()) {
            if (split || selected == null) {
                val width = if (split) Modifier.width(listWidth)
                    else Modifier.fillMaxWidth()
                Surface(width.fillMaxHeight(), color = colors.surface) {
                    Register(vm, result, selected, add) {
                        focus.clearFocus()
                        vm.select(it)
                    }
                }
            }
            if (split) VerticalDivider()
            if (split || selected != null) {
                AnimatedContent(
                    targetState = selected,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(100)) },
                    label = "Patient profile",
                ) { id ->
                    if (id != null) {
                        PatientRecord(id, vm, if (split) null else ({ vm.select(null) }), edit, chart)
                    } else if (result is Load.Reading) {
                        Loading()
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            EmptyState("No patient selected", "Select a record to review the patient profile.")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Register(
    vm: PatientsViewModel, result: Load<List<PatientSummary>>, selection: Long?,
    add: () -> Unit, view: (Long) -> Unit,
) {
    val filter by vm.query.collectAsStateWithLifecycle()
    val state = rememberLazyListState()
    LaunchedEffect(filter) { state.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 20.dp)) {
        item {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Patients", Modifier.weight(1f), style = type.headlineSmall)
                    PrimaryAction("Add patient", add, icon = R.drawable.ic_plus)
                }
                GlassTextField(
                    "Name, ID, phone or email", filter.text,
                    { vm.filter(filter.copy(text = it.take(254))) }, icon = R.drawable.ic_search,
                    trailing = if (filter.text.isBlank()) null else ({
                        IconButton({ vm.filter(filter.copy(text = "")) }) {
                            Glyph(R.drawable.ic_x, description = "Clear search")
                        }
                    }),
                )
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(false, true).forEachIndexed { index, archived ->
                        SegmentedButton(
                            selected = filter.archived == archived,
                            onClick = { vm.filter(filter.copy(archived = archived)) },
                            shape = SegmentedButtonDefaults.itemShape(index, 2),
                            modifier = Modifier.heightIn(min = 48.dp),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = colors.primaryContainer,
                                activeContentColor = colors.onPrimaryContainer,
                                activeBorderColor = colors.primary,
                            ),
                        ) { Text(if (archived) "Archived" else "Active") }
                    }
                }
                PatientFilters(filter.filters) { vm.filter(filter.copy(filters = it)) }
                SortSelector(filter.order) { vm.filter(filter.copy(order = it)) }
            }
            HorizontalDivider()
        }
        when (result) {
            Load.Reading -> item { LoadingSkeleton() }
            Load.Failed -> item { ReadError(vm::retry) }
            is Load.Ready -> {
                val rows = result.value
                if (filter.after != null) item {
                    TextButton({ vm.previousPage(filter) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Glyph(R.drawable.ic_chevron_left)
                        Text("Previous patients")
                    }
                }
                if (rows.isEmpty()) item {
                    when {
                        filter.after != null -> EmptyState("End of results", "Return to the previous page or change your search.")
                        filter.filters.count > 0 -> EmptyState(
                            "No matching patients", "Change or clear the current filters.", R.drawable.ic_search,
                            "Clear filters", { vm.filter(filter.copy(filters = com.datazone.tooth.domain.RegisterFilters())) },
                        )
                        filter.text.isNotBlank() -> EmptyState(
                            "No matching patients", "Check the spelling or switch between active and archived records.",
                            R.drawable.ic_search, "Clear search", { vm.filter(filter.copy(text = "")) },
                        )
                        filter.archived -> EmptyState("Archive is empty", "Archived patients will appear here.", R.drawable.ic_archive)
                        else -> EmptyState("No active patients", "Use Add patient to create your first record.")
                    }
                }
                items(rows.take(filter.limit), key = { it.id }) { row ->
                    PatientRow(row, highlighted = row.id == selection) { view(row.id) }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                }
                if (rows.size > filter.limit) item {
                    TextButton({ vm.nextPage(filter, rows[filter.limit - 1]) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Next patients")
                        Glyph(R.drawable.ic_chevron_right)
                    }
                }
            }
        }
    }
}

@Composable
private fun SortSelector(order: SortOrder, change: (SortOrder) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Sort by", style = type.labelMedium, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
        Box {
            TextButton({ expanded = true }) {
                Glyph(R.drawable.ic_arrow_down_up, 17.dp)
                Spacer(Modifier.width(8.dp))
                Text(order.label)
                Glyph(R.drawable.ic_chevron_down, 18.dp)
            }
            DropdownMenu(expanded, { expanded = false }) {
                SortOrder.entries.forEach { value ->
                    DropdownMenuItem(
                        text = { Text(value.label) }, onClick = { expanded = false; change(value) },
                        trailingIcon = { if (value == order) Glyph(R.drawable.ic_check, 18.dp, colors.primary) },
                    )
                }
            }
        }
    }
}

private val nameBreak = Regex("\\s+")

@Composable
fun PatientAvatar(name: String, large: Boolean = false) {
    val initials = remember(name) {
        name.trim().split(nameBreak, limit = 3).take(2).joinToString("") { part ->
            if (part.isEmpty()) "" else part.substring(0, part.offsetByCodePoints(0, 1)).uppercase()
        }
    }
    Box(
        Modifier.size(if (large) 56.dp else 42.dp).clearAndSetSemantics {}.clip(CircleShape)
            .background(if (large) colors.primary else colors.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(initials, style = if (large) type.titleLarge else type.labelLarge,
            color = if (large) colors.onPrimary else colors.onSecondaryContainer)
    }
}

@Composable
fun PatientRow(
    row: PatientSummary, recent: Boolean = false, highlighted: Boolean = false, onClick: () -> Unit,
) {
    val background by animateColorAsState(
        if (highlighted) colors.primaryContainer else colors.surface, label = "Selected patient",
    )
    BoxWithConstraints(
        Modifier.fillMaxWidth().background(background).semantics { selected = highlighted }
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        val wide = maxWidth >= 525.dp
        Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PatientAvatar(row.name)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(row.name, style = type.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    patientNumber(row.id) + if (recent && row.archived) "  ·  Archived" else "",
                    style = type.bodySmall, color = colors.onSurfaceVariant,
                )
                if (!wide) {
                    Text(
                        if (recent) "Registered " + row.registered.displayDate()
                        else "Born " + row.birthDate.displayDate(),
                        style = type.bodySmall, color = colors.onSurfaceVariant,
                    )
                }
            }
            if (wide) {
                Column(Modifier.weight(.78f)) {
                    Text(if (recent) "Registered" else "Date of birth", style = type.labelSmall, color = colors.onSurfaceVariant)
                    Text((if (recent) row.registered else row.birthDate).displayDate(), style = type.bodyMedium)
                }
                Text(row.phone, Modifier.weight(.75f), style = type.bodyMedium)
            }
            Glyph(R.drawable.ic_chevron_right, 19.dp, if (highlighted) colors.primary else colors.onSurfaceVariant)
        }
    }
}
