package com.datazone.tooth.presentation.patients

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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.datazone.tooth.R
import com.datazone.tooth.core.util.displayDate
import com.datazone.tooth.domain.*
import com.datazone.tooth.presentation.components.*

@Composable
fun PatientRow(row: PatientSummary, onView: (Long) -> Unit) {
    val initials = row.name.trim().split(Regex("\\s+")).take(2).joinToString("") { it.take(1).uppercase() }
    BoxWithConstraints(
        Modifier.fillMaxWidth().clickable { onView(row.id) }.padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        val wide = maxWidth >= 530.dp
        Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(44.dp).background(colors.secondaryContainer, CircleShape), Alignment.Center) {
                Text(initials, style = type.labelLarge, color = colors.onSecondaryContainer)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(row.name, style = type.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    patientNumber(row.id) + if (wide) "" else "  ·  Born " + row.birthDate.displayDate(),
                    style = type.bodySmall, color = colors.onSurfaceVariant,
                )
            }
            if (wide) {
                Text("Born " + row.birthDate.displayDate(), Modifier.weight(.74f), style = type.bodyMedium)
                Text(row.phone, Modifier.weight(.8f), style = type.bodyMedium)
            }
            Glyph(R.drawable.ic_chevron_right, 19.dp, colors.onSurfaceVariant)
        }
    }
}

@Composable
fun PatientList(vm: PatientsViewModel, add: () -> Unit, view: (Long) -> Unit) {
    val filter by vm.query.collectAsStateWithLifecycle()
    val result by vm.results.collectAsStateWithLifecycle()
    val state = rememberLazyListState()
    LaunchedEffect(filter.text, filter.order, filter.archived) { state.scrollToItem(0) }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val inset = if (maxWidth >= 600.dp) 32.dp else 18.dp
        val small = maxWidth < 400.dp
        LazyColumn(
            Modifier.widthIn(max = 1060.dp).fillMaxSize(), state = state,
            contentPadding = PaddingValues(inset),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Patients", Modifier.weight(1f), style = type.headlineMedium)
                    PrimaryAction(if (small) "Add" else "Add patient", add, icon = R.drawable.ic_plus)
                }
                Spacer(Modifier.height(16.dp))
                Input(
                    "Name, phone or ID", filter.text,
                    { vm.filter(filter.copy(text = it.take(120))) }, icon = R.drawable.ic_search,
                    trailing = {
                        if (filter.text.isNotEmpty()) IconButton({ vm.filter(filter.copy(text = "")) }) {
                            Glyph(R.drawable.ic_x, description = "Clear search")
                        }
                    },
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Options(
                        filter.archived, listOf(false, true), { if (it) "Archived" else "Active" },
                        { vm.filter(filter.copy(archived = it)) }, Modifier.weight(1f),
                        if (small) null else R.drawable.ic_book_user,
                    )
                    Options(
                        filter.order, SortOrder.entries, { it.label },
                        { vm.filter(filter.copy(order = it)) }, Modifier.weight(1.25f),
                        if (small) null else R.drawable.ic_arrow_down_up,
                    )
                }
                Spacer(Modifier.height(20.dp))
            }
            when (val data = result) {
                Load.Reading -> item { Loading() }
                Load.Failed -> item { ReadError(vm::retry) }
                is Load.Ready -> {
                    val rows = data.value
                    if (rows.isEmpty()) item {
                        Panel(padding = 6.dp) {
                            when {
                                filter.text.isNotBlank() -> EmptyPanel(
                                    "No matching patients", "Try a different name, phone number or patient ID.",
                                    R.drawable.ic_search, "Clear search", { vm.filter(filter.copy(text = "")) },
                                )
                                filter.archived -> EmptyPanel("Archive is empty", "Archived patients will appear here.", R.drawable.ic_archive)
                                else -> EmptyPanel("No active patients", "Add a patient to start a new record.", action = "Add patient", onClick = add)
                            }
                        }
                    }
                    items(rows.take(filter.limit), key = { it.id }) { row ->
                        Surface(color = colors.surface, shape = MaterialTheme.shapes.medium) {
                            PatientRow(row, view)
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    if (rows.size > filter.limit) item {
                        TextButton(vm::more, Modifier.fillMaxWidth()) { Text("Show more patients") }
                    }
                }
            }
        }
    }
}
