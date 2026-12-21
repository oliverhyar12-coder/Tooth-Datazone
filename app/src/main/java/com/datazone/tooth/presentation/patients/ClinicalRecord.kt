package com.datazone.tooth.presentation.patients

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.datazone.tooth.R
import com.datazone.tooth.core.util.*
import com.datazone.tooth.data.database.*
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.chart.RecordType
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.finance.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

@Composable
internal fun PatientFilters(filters: RegisterFilters, apply: (RegisterFilters) -> Unit) {
    var edit by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton({ edit = true }, Modifier.weight(1f).heightIn(min = 48.dp)) {
            Glyph(R.drawable.ic_settings_2)
            Spacer(Modifier.width(10.dp))
            Text(if (filters.count == 0) "Advanced filters" else "Filters  ·  ${filters.count}")
        }
        if (filters.count > 0) TextButton({ apply(RegisterFilters()) }) { Text("Reset") }
    }
    if (!edit) return
    var draft by remember { mutableStateOf(filters) }
    GlassDialog("Filter patients", { edit = false }, "Apply filters", confirm = { apply(draft); edit = false }) {
        Options(draft.gender, listOf(null) + Gender.entries, { it?.label ?: "All genders" }, { draft = draft.copy(gender = it) })
        Criterion("Medical alerts", draft.alerts) { draft = draft.copy(alerts = it) }
        Criterion("Allergy field recorded", draft.allergy) { draft = draft.copy(allergy = it) }
        Criterion("Open treatment plans", draft.openPlans) { draft = draft.copy(openPlans = it) }
        Criterion("Under 18", draft.children) { draft = draft.copy(children = it) }
        Criterion("Registered this month", draft.thisMonth) { draft = draft.copy(thisMonth = it) }
        TextButton({ draft = RegisterFilters() }) { Text("Clear all") }
    }
}

@Composable
private fun Criterion(title: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, null)
        Text(title, Modifier.padding(start = 12.dp))
    }
}

@Composable
internal fun AlertBanner(text: String) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = colors.errorContainer, contentColor = colors.onErrorContainer) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Glyph(R.drawable.ic_triangle_alert, 20.dp)
            Text("Medical alert · $text", style = type.titleSmall)
        }
    }
}

@Composable
internal fun CareDialog(
    title: String, action: String, close: () -> Unit, save: suspend () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    GlassDialog(title, close, action, busy, error, confirm = {
        if (!busy) {
            busy = true
            scope.launch {
                try {
                    save()
                    close()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (invalid: IllegalArgumentException) {
                    error = invalid.message ?: "Review the selected record."
                } catch (_: Exception) {
                    error = "Couldn’t save. Check storage and reopen the record."
                } finally {
                    busy = false
                }
            }
        }
    }, content = content)
}

internal fun CareItem.label() = "FDI $fdi · " + step.code.labelFor(RecordType.COMPLETED) +
    if (step.faces.isBlank()) "" else " · ${step.faces}"

@Composable
internal fun TreatmentTimeline(patient: Patient, open: (Long) -> Unit) {
    val care = LocalFinance.current.repo.care
    val id = patient.id
    Live(id, read = { care.pending(id) }) { plans ->
        if (plans.isNotEmpty()) GlassCard {
            Text("Active treatment plans", style = type.titleLarge)
            plans.forEach { item ->
                TextButton({ open(item.examId) }, Modifier.fillMaxWidth()) {
                    Text(item.label(), Modifier.weight(1f))
                    Text(item.step.stage.label)
                    Glyph(R.drawable.ic_chevron_right)
                }
            }
        }
    }
    ExpandableCard("Treatment timeline", "Plans, progress and chart revisions") {
        var limit by remember(id) { mutableIntStateOf(10) }
        Live(id, limit, read = { care.timeline(id, limit + 1) }) { rows ->
            if (rows.isEmpty()) Text("No dental events recorded. Select a tooth in the chart to plan treatment.")
            rows.take(limit).forEach { event ->
                HorizontalDivider()
                Text("FDI ${event.fdi} · " + (event.code?.labelFor(
                    if (event.stage.endsWith("COMPLETED")) RecordType.COMPLETED else RecordType.OBSERVED
                ) ?: "Finding invalidated") + event.faces.orEmpty().let { if (it.isEmpty()) "" else " · $it" }, style = type.titleMedium)
                Text(event.stage.lowercase().replaceFirstChar { it.uppercase() } + " · " + event.recordedAt.displayTimestamp(),
                    style = type.labelLarge, color = colors.primary)
                if (event.notes.isNotBlank()) Text(event.notes)
                TextButton({ open(event.examId) }) { Text("Exam #${event.examId} · " + event.examDate.displayDate()) }
            }
            if (rows.size > limit) TextButton({ limit += 10 }) { Text("Earlier events") }
        }
    }
}

@Composable
internal fun RecordHistory(patient: Patient) {
    val care = LocalFinance.current.repo.care
    ExpandableCard("Record history", "Profile, visits and attachment changes") {
        var limit by remember(patient.id) { mutableIntStateOf(10) }
        Live(patient.id, limit, read = { care.events(patient.id, limit + 1) }) { rows ->
            if (rows.isEmpty()) Text("No changes recorded since the upgrade.")
            rows.take(limit).forEach { event ->
                HorizontalDivider()
                Text(event.action, style = type.titleMedium)
                Text(event.recordedAt.displayTimestamp(), color = colors.primary, style = type.labelLarge)
                if (event.detail.isNotBlank()) Text(event.detail, style = type.bodyMedium)
            }
            if (rows.size > limit) TextButton({ limit += 10 }) { Text("Earlier changes") }
        }
    }
}

@Composable
internal fun Attachments(patient: Patient) {
    val id = patient.id
    val care = LocalFinance.current.repo.care
    val documents = LocalDocuments.current
    var archived by remember(id) { mutableStateOf(false) }
    var selected by remember(id) { mutableStateOf<ClinicalFile?>(null) }
    var preview by remember(id) { mutableStateOf<ClinicalFile?>(null) }
    var limit by remember(archived) { mutableIntStateOf(10) }
    GlassCard {
        Text("Clinical attachments", style = type.titleLarge)
        Text("Select a local JPEG, PNG or PDF up to 8 MiB. Unlock again after the picker and confirm the patient.", style = type.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!patient.archived) GlassButton("Attach file", { documents.launch(Transfer(Operation.ADD_FILE, patient = id)) })
            FilterChip(archived, { archived = !archived }, { Text("Archived files") })
        }
        Live(id, archived, limit, read = { care.files(id, archived, limit + 1) }) { files ->
            if (files.isEmpty()) Text(if (archived) "No archived attachments." else "No files attached.")
            files.take(limit).forEach { item ->
                HorizontalDivider()
                Text(item.label, style = type.titleMedium)
                Text(item.mime.substringAfter('/').uppercase() + " · " + item.recordedAt.displayTimestamp(), style = type.labelLarge)
                FlowRow {
                    if (!archived) {
                        if (item.mime.startsWith("image/")) TextButton({ preview = item }) { Text("View image") }
                        TextButton({ documents.launch(Transfer(
                            when (item.mime) {
                                "image/jpeg" -> Operation.SAVE_IMAGE
                                "image/png" -> Operation.SAVE_PNG
                                else -> Operation.SAVE_PDF
                            },
                            id = item.id, patient = id,
                        )) }) { Text("Save copy") }
                    }
                    if (!patient.archived) TextButton({ selected = item }) { Text(if (archived) "Restore" else "Archive") }
                }
            }
            if (files.size > limit) TextButton({ limit += 10 }) { Text("More attachments") }
        }
    }
    selected?.let { file ->
        val action = if (file.archived) "Restore" else "Archive"
        CareDialog("$action attachment?", action, { selected = null }, { care.archive(id, file.id, !file.archived) }) {
            Text(file.label)
            Text("The encrypted original will be retained.")
        }
    }
    preview?.let { file ->
        GlassDialog(file.label, { preview = null }) {
            Text("Sampled preview. Check the original for clinical detail and orientation.", style = type.bodySmall)
            Live(id, file.id, read = { flow {
                val bytes = care.read(id, file.id)
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                check(options.outWidth in 1..32768 && options.outHeight in 1..32768)
                options.inSampleSize = 1
                while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 2048) options.inSampleSize *= 2
                options.inJustDecodeBounds = false
                emit(checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)).asImageBitmap())
            }.flowOn(Dispatchers.IO) }) { image -> Image(image, file.label, Modifier.fillMaxWidth()) }
        }
    }
}
