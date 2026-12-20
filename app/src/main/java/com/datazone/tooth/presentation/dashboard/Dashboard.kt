package com.datazone.tooth.presentation.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.datazone.tooth.R
import com.datazone.tooth.core.util.longDisplay
import com.datazone.tooth.domain.Clinic
import com.datazone.tooth.domain.PatientStats
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.patients.*
import com.datazone.tooth.presentation.theme.*
import java.time.format.DateTimeFormatter

@Composable
fun Dashboard(
    clinic: Clinic, vm: PatientsViewModel, add: () -> Unit,
    view: (Long, Boolean) -> Unit, all: (Boolean) -> Unit,
) {
    val overview by vm.dashboard.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    ScrollPage(limit = 1150.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 680.dp
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Row(
                    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Welcome, ${clinic.dentist}", style = type.headlineMedium)
                        Text(today.longDisplay(), style = type.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    OfflineBadge()
                    if (wide) PrimaryAction("Add patient", add, icon = R.drawable.ic_user_round_plus)
                }
                if (!wide) PrimaryAction("Add patient", add, Modifier.fillMaxWidth(), R.drawable.ic_user_round_plus)
            }
        }
        when (val result = overview) {
            Load.Reading -> Loading()
            Load.Failed -> ReadError(vm::retry)
            is Load.Ready -> {
                val data = result.value
                Metrics(data.stats, today.format(DateTimeFormatter.ofPattern("MMMM yyyy")), all)
                Panel(padding = 0.dp) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Recently added", style = type.titleLarge)
                            Text("Latest registrations", style = type.bodySmall, color = colors.onSurfaceVariant)
                        }
                        TextButton({ all(false) }) {
                            Text("Patients")
                            Spacer(Modifier.width(6.dp))
                            Glyph(R.drawable.ic_arrow_right, 17.dp)
                        }
                    }
                    Column {
                        HorizontalDivider()
                        if (data.recent.isEmpty()) {
                            EmptyPanel("Your register is empty", "Add your first patient to see their record here.")
                        }
                        data.recent.forEachIndexed { index, row ->
                            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 20.dp))
                            PatientRow(row, recent = true) { view(row.id, row.archived) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Metrics(stats: PatientStats, month: String, directory: (Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= 630.dp
        val active: @Composable (Modifier) -> Unit = { modifier ->
            Surface(
                onClick = { directory(false) }, modifier = modifier,
                color = Navy, shape = MaterialTheme.shapes.large,
            ) {
                Box {
                    Canvas(Modifier.matchParentSize()) {
                        repeat(5) { i ->
                            drawCircle(
                                Sea.copy(alpha = .16f), (44 + i * 13).dp.toPx(),
                                Offset(size.width - 6.dp.toPx(), size.height), style = Stroke(1.dp.toPx()),
                            )
                        }
                    }
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Glyph(R.drawable.ic_user_round_check, 23.dp, Sea)
                        Text(stats.active.toString(), style = type.headlineLarge, color = Color.White)
                        Text("Active patients", style = type.titleMedium, color = Color.White)
                    }
                }
            }
        }
        val others: @Composable RowScope.() -> Unit = {
            Surface(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                color = colors.primaryContainer, shape = MaterialTheme.shapes.large,
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Glyph(R.drawable.ic_calendar_plus, 22.dp, colors.onPrimaryContainer)
                    Text(stats.thisMonth.toString(), style = type.headlineLarge, color = colors.onPrimaryContainer)
                    Text("Added this month", style = type.titleMedium, color = colors.onPrimaryContainer)
                    Text(month, style = type.bodySmall, color = colors.onPrimaryContainer)
                }
            }
            Surface(
                onClick = { directory(true) }, modifier = Modifier.weight(1f).fillMaxHeight(),
                border = BorderStroke(1.dp, colors.outlineVariant), shape = MaterialTheme.shapes.large,
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Glyph(R.drawable.ic_archive, 22.dp, colors.onSurfaceVariant)
                    Text(stats.archived.toString(), style = type.headlineLarge)
                    Text("Archived patients", style = type.titleMedium)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!wide) active(Modifier.fillMaxWidth())
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(if (wide) 18.dp else 12.dp),
            ) {
                if (wide) active(Modifier.weight(1f).fillMaxHeight())
                others()
            }
        }
    }
}
