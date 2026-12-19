package com.datazone.tooth.presentation.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.patients.*
import com.datazone.tooth.presentation.theme.*
import java.time.LocalDate
import kotlinx.coroutines.delay

@Composable
fun Dashboard(
    clinic: Clinic, vm: PatientsViewModel, add: () -> Unit, view: (Long) -> Unit, all: () -> Unit,
) {
    val overview by vm.dashboard.collectAsStateWithLifecycle()
    val date by produceState(LocalDate.now()) {
        while (true) {
            delay(30_000)
            value = LocalDate.now()
        }
    }
    ScrollPage(limit = 1060.dp) {
        Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Welcome, ${clinic.dentist}", style = type.headlineMedium)
                Text(date.longDisplay(), style = type.bodyMedium, color = colors.onSurfaceVariant)
            }
            OfflineBadge()
        }
        when (val result = overview) {
            Load.Reading -> Loading()
            Load.Failed -> ReadError(vm::retry)
            is Load.Ready -> {
                val data = result.value
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth >= 580.dp) {
                        Row(
                            Modifier.height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            CountCard(data.total, Modifier.weight(1.2f).fillMaxHeight())
                            Column(
                                Modifier.weight(1f).fillMaxHeight()
                                    .background(colors.primaryContainer, MaterialTheme.shapes.large).padding(22.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                            ) {
                                Text("Patient registration", style = type.titleLarge, color = colors.onPrimaryContainer)
                                PrimaryAction("Add patient", add, icon = R.drawable.ic_user_round_plus)
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            CountCard(data.total)
                            PrimaryAction("Add patient", add, Modifier.fillMaxWidth(), R.drawable.ic_user_round_plus)
                        }
                    }
                }
                Panel(padding = 0.dp) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Recent patients", style = type.titleLarge)
                            Text("Most recently updated", color = colors.onSurfaceVariant, style = type.bodySmall)
                        }
                        TextButton(all) { Text("View all") }
                    }
                    Column {
                        HorizontalDivider()
                        if (data.recent.isEmpty()) {
                            EmptyPanel(
                                if (data.total == 0L) "Your register is empty" else "No active records",
                                if (data.total == 0L) "Add your first patient to see their record here."
                                else "Restore a patient from the archive to see their record here.",
                            )
                        }
                        data.recent.forEachIndexed { index, row ->
                            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 20.dp))
                            PatientRow(row, view)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountCard(total: Long, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), color = Navy, shape = MaterialTheme.shapes.large) {
        Box {
            Canvas(Modifier.matchParentSize()) {
                repeat(5) { i ->
                    drawCircle(Sea.copy(alpha = .14f), (50 + i * 14).dp.toPx(),
                        Offset(size.width - 8.dp.toPx(), size.height), style = Stroke(1.2.dp.toPx()))
                }
            }
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Glyph(R.drawable.ic_users_round, 22.dp, Sea)
                    Text("Registered patients", color = Color.White, style = type.titleMedium)
                }
                Text(total.toString(), style = type.displaySmall, color = Color.White)
                Text("Includes archived records", style = type.bodySmall, color = Mist)
            }
        }
    }
}
