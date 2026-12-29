package com.datazone.tooth.presentation.chart

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.datazone.tooth.R
import com.datazone.tooth.core.util.display
import com.datazone.tooth.core.util.displayTimestamp
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.patients.Load

@Composable
internal fun ToothDetails(state: DentalState, vm: DentalViewModel, open: (FormTarget) -> Unit, showModel: Boolean) {
    val chart = state.chart ?: return
    val compare = state.data?.comparison
    val selection = state.selection
    val fdi = selection.focused
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (fdi == null) {
            Text(if (compare == null) "Tooth details" else "Chart comparison", style = type.titleLarge)
            if (compare != null) Differences(chart, compare, vm::select)
            else {
                Text("Select a tooth to review findings and history.", style = type.bodyMedium,
                    color = colors.onSurfaceVariant)
                if (showModel) Text("The 3D view shows this exam’s findings on illustrative teeth. Select a tooth to inspect its shape or record a tilt or rotation.",
                    style = type.bodyMedium, color = colors.onSurfaceVariant)
                val groups = chart.byTooth.toSortedMap()
                if (groups.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Recorded findings", style = type.titleMedium)
                    groups.forEach { (id, rows) ->
                        TextButton({ vm.select(id) }, Modifier.fillMaxWidth()) {
                            Column(Modifier.weight(1f)) {
                                Text("FDI $id", style = type.labelLarge)
                                Text(rows.joinToString { it.finding!!.label }, color = colors.onSurface, style = type.bodyMedium)
                            }
                            if (rows.any { it.finding!!.attention }) Glyph(R.drawable.ic_flag, 18.dp, colors.error, "Flagged")
                            Glyph(R.drawable.ic_chevron_right, 18.dp)
                        }
                    }
                }
            }
            return@Column
        }
        val tooth = Tooth.require(fdi)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ToothElevation(tooth, Modifier.size(48.dp, 74.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("FDI $fdi", style = type.headlineSmall)
                Text(tooth.name, style = type.bodyMedium, color = colors.onSurfaceVariant)
            }
            IconButton(vm::clearSelection) { Glyph(R.drawable.ic_x, description = "Clear selection") }
        }
        if (selection.ids.size > 1) {
            Text("${selection.ids.size} selected  ·  " + selection.ids.joinToString(), color = colors.primary, style = type.labelLarge)
        }
        if (state.editable) PrimaryAction(
            if (selection.ids.size > 1) "Add to ${selection.ids.size} teeth" else "Add finding",
            { open(FormTarget(chart, selection.ids, ChangeKind.ADD)) }, Modifier.fillMaxWidth(), R.drawable.ic_plus,
        )
        if (showModel && state.editable && selection.ids.size == 1) {
            OutlinedButton({ open(FormTarget(chart, selection.ids, ChangeKind.ADD, positionOnly = true)) },
                Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) {
                Text("Record tilt or rotation")
            }
        }
        if (compare != null) {
            ComparisonDetails(chart, fdi, "Latest")
            ComparisonDetails(compare, fdi, "Earlier")
        } else {
            val current = chart.byTooth[fdi].orEmpty()
            Text("Exam #${chart.exam.id}  ·  " + chart.exam.date.display(), style = type.labelLarge, color = colors.onSurfaceVariant)
            Text(if (selection.multiple) "FDI $fdi findings" else "Current findings", style = type.titleMedium)
            if (current.isEmpty()) {
                Text("Unassessed", style = type.bodyMedium, color = colors.onSurfaceVariant)
            }
            current.forEach { revision ->
                FindingCard(revision, state.editable) { action ->
                    open(FormTarget(chart, setOf(fdi), action, revision))
                }
            }
            chart.revisions.filter { it.fdi == fdi && it.id < 0 && it.change.kind == ChangeKind.INVALIDATE }
                .forEach { Text("Invalidation pending  ·  " + it.change.reason, color = colors.error, style = type.bodyMedium) }
            if (selection.ids.size == 1) ToothTreatments(chart.exam, fdi, state.editable, state.dirty)
            else if (state.editable && !state.dirty) GroupPlanner(chart.exam, selection.ids)
            ToothHistory(vm, chart, fdi)
        }
    }
}

@Composable
private fun FindingCard(revision: Revision, editable: Boolean, act: (ChangeKind) -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceVariant) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FindingDetails(checkNotNull(revision.finding))
            Text(
                if (revision.id < 0) "Unsaved" else revision.change.kind.label + "  ·  " + revision.recordedAt.displayTimestamp(),
                style = type.bodySmall, color = colors.onSurfaceVariant,
            )
            if (revision.change.reason.isNotBlank()) Text("Reason  ·  " + revision.change.reason, style = type.bodyMedium)
            if (editable) {
                HorizontalDivider()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton({ act(ChangeKind.EDIT) }, contentPadding = PaddingValues(6.dp)) { Text("Edit") }
                    if (revision.id > 0) {
                        TextButton({ act(ChangeKind.CORRECT) }, contentPadding = PaddingValues(6.dp)) { Text("Correct") }
                    }
                    IconButton({ act(ChangeKind.INVALIDATE) }) {
                        Glyph(R.drawable.ic_ban, 19.dp, colors.error,
                            if (revision.id > 0) "Invalidate finding" else "Remove unsaved finding")
                    }
                }
            }
        }
    }
}

@Composable
private fun FindingDetails(finding: Finding) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ConditionBadge(finding.condition)
        Column(Modifier.weight(1f)) {
            Text(finding.label, style = type.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Glyph(if (finding.type == RecordType.COMPLETED) R.drawable.ic_clipboard_check else R.drawable.ic_eye,
                    14.dp, colors.onSurfaceVariant)
                Text(finding.type.label, style = type.labelMedium, color = colors.onSurfaceVariant)
            }
        }
    }
    Text(finding.site, style = type.labelLarge, color = colors.primary)
    if (finding.attention) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Glyph(R.drawable.ic_flag, 16.dp, colors.error)
        Text("Flagged for attention", color = colors.error, style = type.labelMedium)
    }
    if (finding.notes.isNotBlank()) Text(finding.notes, style = type.bodyMedium)
}

@Composable
private fun ComparisonDetails(chart: Chart, fdi: Int, label: String) {
    HorizontalDivider()
    Text("$label  ·  " + chart.exam.date.display() + "  ·  #${chart.exam.id}", style = type.titleMedium)
    val entries = chart.byTooth[fdi].orEmpty()
    when {
        !chart.exam.dentition.contains(fdi) -> Text("Outside this dentition")
        entries.isEmpty() -> Text("Unassessed")
        else -> entries.forEach { FindingDetails(checkNotNull(it.finding)) }
    }
}

@Composable
private fun Differences(chart: Chart, prior: Chart, select: (Int) -> Unit) {
    fun Chart.values(id: Int) = byTooth[id].orEmpty().mapNotNull { it.finding }.toSet()
    val changed = (chart.byTooth.keys + prior.byTooth.keys).sorted().filter { chart.values(it) != prior.values(it) }
    if (chart.exam.dentition != prior.exam.dentition) {
        Text("These exams use different dentitions.", style = type.bodyMedium)
    }
    if (changed.isEmpty()) Text("No differences in recorded findings.", style = type.bodyMedium)
    else {
        Text("Different entries on ${changed.size} " + if (changed.size == 1) "tooth" else "teeth", style = type.labelLarge)
        changed.forEach { id ->
            TextButton({ select(id) }, Modifier.fillMaxWidth()) {
                Text("FDI $id", Modifier.weight(1f))
                Text("${prior.values(id).size} → ${chart.values(id).size}", style = type.bodyMedium)
                Glyph(R.drawable.ic_chevron_right, 18.dp)
            }
        }
    }
    Text("Select a tooth on either chart to compare its entries. Unassessed teeth have no recorded finding.",
        style = type.bodyMedium, color = colors.onSurfaceVariant)
}

@Composable
private fun ToothHistory(vm: DentalViewModel, chart: Chart, fdi: Int) {
    val exam = chart.exam
    var expanded by remember(fdi, exam.id) { mutableStateOf(false) }
    HorizontalDivider()
    TextButton({ expanded = !expanded }, Modifier.fillMaxWidth()) {
        Glyph(R.drawable.ic_history, 18.dp)
        Spacer(Modifier.width(8.dp))
        Text("Previous findings", Modifier.weight(1f))
        Glyph(R.drawable.ic_chevron_down, 18.dp)
    }
    if (!expanded) return
    val history by remember(vm, fdi) { vm.history(fdi) }.collectAsStateWithLifecycle(Load.Reading)
    when (val result = history) {
        Load.Reading -> Loading()
        Load.Failed -> ReadError { expanded = false; vm.retry() }
        is Load.Ready -> {
            val records = result.value.filter { it.date < exam.date || (it.date == exam.date && it.examId <= exam.id) }
            if (records.isEmpty()) Text("No saved entries through this exam.", style = type.bodyMedium)
            val superseded = records.mapNotNull { it.revision.change.previousId }.toSet()
            records.forEach { item ->
                val revision = item.revision
                HorizontalDivider()
                Text("Exam #${item.examId}  ·  " + item.date.display(), style = type.titleMedium)
                Text("${revision.change.kind.label} #${revision.id}  ·  " + revision.recordedAt.displayTimestamp(),
                    style = type.labelMedium, color = colors.onSurfaceVariant)
                if (revision.id in superseded) Text("Superseded", color = colors.error, style = type.labelMedium)
                revision.change.previousId?.let { Text("Revises #$it", style = type.bodySmall) }
                revision.finding?.let { FindingDetails(it) }
                if (revision.change.reason.isNotBlank()) Text("Reason  ·  " + revision.change.reason, style = type.bodyMedium)
            }
        }
    }
}
