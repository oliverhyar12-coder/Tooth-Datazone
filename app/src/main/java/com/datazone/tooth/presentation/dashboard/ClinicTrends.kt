package com.datazone.tooth.presentation.dashboard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.datazone.tooth.domain.Stage
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.finance.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
internal fun ClinicTrends(today: LocalDate) {
    val care = LocalFinance.current.repo.care
    Text("Clinical activity", style = type.titleLarge)
    Live(today, read = { care.trends(today) }) { data ->
        Split({
            GlassCard {
                Text("New patients per month", style = type.titleMedium)
                val highest = data.months.maxOf { it.second }.coerceAtLeast(1)
                val formatter = remember { DateTimeFormatter.ofPattern("MMM") }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    data.months.forEach { (month, total) ->
                        val height by animateFloatAsState(total.toFloat() / highest, spring(stiffness = Glass.stiffness),
                            label = "New patients")
                        Column(Modifier.weight(1f).clearAndSetSemantics {
                            contentDescription = "$month · $total new patients"
                        }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            AnimatedContent(total, label = "Count") { Text(it.toString(), style = type.labelLarge) }
                            Box(Modifier.height(86.dp).width(22.dp).clip(MaterialTheme.shapes.small)
                                .background(colors.surfaceVariant), contentAlignment = Alignment.BottomCenter) {
                                Box(Modifier.fillMaxWidth().fillMaxHeight(height.coerceIn(0f, 1f))
                                    .clip(MaterialTheme.shapes.small).background(colors.primary))
                            }
                            Text(month.format(formatter), style = type.labelSmall)
                        }
                    }
                }
                Text("Last six months · Includes archived patients", style = type.bodySmall, color = colors.onSurfaceVariant)
            }
        }, {
            GlassCard {
                Text("Treatment completion", style = type.titleMedium)
                if (data.tracked == 0L) {
                    Text("No tracked plans yet. Start a plan from a tooth in the chart.", style = type.bodyMedium)
                } else {
                    val fraction by animateFloatAsState(data.completed.toFloat() / data.tracked, label = "Completed plans")
                    AmountLine("Plans completed", "${data.completed} of ${data.tracked}")
                    LinearProgressIndicator({ fraction.coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(8.dp))
                    AmountLine("Planned", (data.progress[Stage.PLANNED] ?: 0L).toString())
                    AmountLine("Scheduled", (data.progress[Stage.SCHEDULED] ?: 0L).toString())
                    AmountLine("On hold", (data.progress[Stage.HOLD] ?: 0L).toString())
                    AmountLine("Ongoing", (data.progress[Stage.ONGOING] ?: 0L).toString())
                }
                Text("All time · Cancelled plans excluded", color = colors.onSurfaceVariant, style = type.bodySmall)
            }
        })
        GlassCard {
            Text("Most common treatments", style = type.titleMedium)
            if (data.procedures.isEmpty()) Text("Completed chart procedures will appear here.")
            else {
                val max = data.procedures.maxOf { it.second }
                data.procedures.forEach { (procedure, count) ->
                    AmountLine(procedure, count.toString())
                    LinearProgressIndicator({ count.toFloat() / max }, Modifier.fillMaxWidth())
                }
                Text("All time · Current procedure records across examinations", style = type.bodySmall,
                    color = colors.onSurfaceVariant)
            }
        }
    }
}
