package com.datazone.tooth.presentation.patients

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

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.window.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale

@Composable
internal fun PhotoGallery(patient: Patient, plan: Long? = null) = key(patient.id, plan) {
    val vm = LocalFinance.current
    val docs = LocalDocuments.current
    val repo = vm.repo.clinical
    val cache = remember { android.util.LruCache<Long, android.graphics.Bitmap>(12) }
    ExpandableCard("Clinical photos", "Before, during and after treatment") {
        var archived by remember { mutableStateOf(false) }
        var offset by remember(archived) { mutableIntStateOf(0) }
        var compare by remember(archived) { mutableStateOf<ClinicalPhoto?>(null) }
        var open by remember { mutableStateOf<List<ClinicalPhoto>>(emptyList()) }
        var archive by remember { mutableStateOf<ClinicalPhoto?>(null) }
        if (!patient.archived && plan == null) FlowRow {
            TextButton({ docs.launch(Transfer(Operation.CAMERA, patient = patient.id)) }) { Text("Take photo") }
            TextButton({ docs.launch(Transfer(Operation.PHOTO, patient = patient.id)) }) { Text("Import image") }
        }
        LabeledSwitch("Archived photos", archived) { archived = it }
        if (compare != null) TextButton({ compare = null }) { Text("Select another photo · cancel comparison") }
        Live(patient.id, archived, plan, offset, read = {
            repo.photos(patient.id, archived, plan, 7, offset)
        }) { rows ->
            if (rows.isEmpty()) Text("No photos on this page.")
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = if (maxWidth >= 640.dp) 3 else if (maxWidth >= 400.dp) 2 else 1
                Column {
                    rows.take(6).chunked(columns).forEach { group ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            group.forEach { item ->
                                val photo = item.photo
                                val id = photo.fileId
                                key(id) {
                                    Column(Modifier.weight(1f)) {
                                        val label = "${photo.phase} · ${photo.date}"
                                        if (!archived) {
                                            Live(id, read = { flow {
                                                val bmp = cache.get(id) ?: decodePreview(vm.repo.care.read(patient.id, id), 360)
                                                    .also { cache.put(id, it) }
                                                emit(bmp)
                                            }.flowOn(Dispatchers.IO) }) { bmp ->
                                                Image(bmp.asImageBitmap(), "Open $label", Modifier.fillMaxWidth().height(140.dp)
                                                    .clip(MaterialTheme.shapes.medium).clickable {
                                                        open = listOfNotNull(compare, photo).distinctBy { it.fileId }
                                                        compare = null
                                                    }, contentScale = ContentScale.Crop)
                                            }
                                        }
                                        Text(label, style = type.titleSmall)
                                        photo.fdi?.let { Text("FDI $it" + (photo.planId?.let { planId -> " · Plan #$planId" } ?: "")) }
                                        if (photo.notes.isNotBlank()) Text(photo.notes)
                                        FlowRow {
                                            if (!archived) TextButton({ compare = photo }) { Text("Compare") }
                                            if (!patient.archived) TextButton({ archive = photo }) {
                                                Text(if (archived) "Restore" else "Archive")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row {
                if (offset > 0) TextButton({ offset -= 6 }) { Text("Previous photos") }
                if (rows.size > 6) TextButton({ offset += 6 }) { Text("More photos") }
            }
        }
        if (open.isNotEmpty()) PhotoViewer(patient, open) { open = emptyList() }
        archive?.let { photo ->
            val verb = if (archived) "Restore" else "Archive"
            CareDialog("$verb photo?", verb, { archive = null }, {
                vm.repo.care.archive(patient.id, photo.fileId, !archived)
                compare = null
                cache.remove(photo.fileId)
            }) { Text("${photo.date} · ${photo.phase}. The original clinical copy and annotations are retained.") }
        }
    }
}

@Composable
private fun PhotoViewer(patient: Patient, photos: List<ClinicalPhoto>, close: () -> Unit) {
    val repo = LocalFinance.current.repo
    val left = photos.first()
    var split by remember { mutableStateOf(false) }
    var amount by remember { mutableFloatStateOf(.5f) }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var marking by remember { mutableStateOf(false) }
    var point by remember { mutableStateOf<Offset?>(null) }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn)) {
        ProtectClinicalDialog()
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(photos.joinToString(" / ") { "${it.phase} · ${it.date}" }, Modifier.weight(1f))
                    TextButton(close) { Text("Close") }
                }
                Live(left.fileId, read = { repo.clinical.marks(left.fileId) }) { marks ->
                    Live(photos, read = { flow {
                        emit(photos.map { decodePreview(repo.care.read(patient.id, it.fileId), if (photos.size == 1) 2048 else 1200) })
                    }.flowOn(Dispatchers.IO) }) { images ->
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds()
                            .pointerInput(Unit) {
                                detectTransformGestures { _, movement, zoom, _ ->
                                    scale = (scale * zoom).coerceIn(1f, 6f)
                                    val x = size.width * (scale - 1) / 2
                                    val y = size.height * (scale - 1) / 2
                                    pan = Offset((pan.x + movement.x).coerceIn(-x, x), (pan.y + movement.y).coerceIn(-y, y))
                                }
                            }) {
                            val half = images.size > 1 && !split
                            val width = if (half) maxWidth / 2 else maxWidth
                            val height = maxHeight
                            images.forEachIndexed { i, bmp ->
                                val ratio = bmp.width.toFloat() / bmp.height
                                val imageWidth = minOf(width, height * ratio)
                                Box(Modifier.offset(x = width * (if (half) i else 0)).width(width).fillMaxHeight()
                                    .drawWithContent {
                                        if (split && i == 1) clipRect(right = size.width * amount) { this@drawWithContent.drawContent() }
                                        else drawContent()
                                    }.clipToBounds(), contentAlignment = Alignment.Center) {
                                    Box(Modifier.size(imageWidth, imageWidth / ratio)
                                        .graphicsLayer(scaleX = scale, scaleY = scale, translationX = pan.x, translationY = pan.y)
                                        .pointerInput(marking) {
                                            if (marking) detectTapGestures {
                                                point = Offset((it.x / size.width).coerceIn(0f, 1f), (it.y / size.height).coerceIn(0f, 1f))
                                            }
                                        }) {
                                        Image(bmp.asImageBitmap(), photos[i].phase.name, Modifier.fillMaxSize())
                                        if (images.size == 1) Canvas(Modifier.matchParentSize()) {
                                            marks.forEach {
                                                val center = Offset(it.xPermille * size.width / 1000, it.yPermille * size.height / 1000)
                                                drawCircle(Color.Black, 7.dp.toPx(), center)
                                                drawCircle(Color.Yellow, 5.dp.toPx(), center)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (split) Slider(amount, { amount = it }, Modifier.semantics { contentDescription = "Comparison divider" })
                        FlowRow {
                            TextButton({ scale = 1f; pan = Offset.Zero }) { Text("Reset zoom") }
                            if (images.size == 2) TextButton({ split = !split }) { Text(if (split) "Side by side" else "Slider") }
                            else if (!patient.archived) TextButton({ marking = !marking }) {
                                Text(if (marking) "Tap image to mark · cancel" else "Annotate")
                            }
                        }
                        if (images.size == 1) Column(Modifier.heightIn(max = 96.dp).verticalScroll(rememberScrollState())) {
                            marks.forEach { Text("(${it.xPermille / 10}%, ${it.yPermille / 10}%) · ${it.notes}") }
                        }
                    }
                }
            }
        }
    }
    point?.let { selected ->
        var note by remember { mutableStateOf("") }
        CareDialog("Add annotation", "Save", { point = null; marking = false }, {
            repo.clinical.annotate(patient.id, PhotoMark(fileId = left.fileId, xPermille = (selected.x * 1000).toInt(),
                yPermille = (selected.y * 1000).toInt(), notes = note))
        }) { GlassTextField("Clinical note", note, { note = it }, lines = 3) }
    }
}
