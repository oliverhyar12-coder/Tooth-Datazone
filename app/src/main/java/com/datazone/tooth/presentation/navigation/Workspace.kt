package com.datazone.tooth.presentation.navigation

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.datazone.tooth.R
import com.datazone.tooth.presentation.auth.Gate
import com.datazone.tooth.presentation.auth.SessionViewModel
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.dashboard.Dashboard
import com.datazone.tooth.presentation.finance.*
import com.datazone.tooth.presentation.chart.DentalViewModel
import com.datazone.tooth.presentation.chart.DentalWorkspace
import com.datazone.tooth.domain.PatientQuery
import com.datazone.tooth.presentation.patients.PatientDirectory
import com.datazone.tooth.presentation.patients.PatientEditor
import com.datazone.tooth.presentation.patients.ProfileSection
import com.datazone.tooth.presentation.patients.PatientsViewModel
import com.datazone.tooth.presentation.settings.ChangePin
import com.datazone.tooth.presentation.settings.EditClinic
import com.datazone.tooth.presentation.settings.Settings
import com.datazone.tooth.presentation.settings.SessionAutomation
import com.datazone.tooth.presentation.theme.*

internal enum class Section(val route: String, val label: String, val icon: Int) {
    HOME("home", "Dashboard", R.drawable.ic_layout_dashboard),
    PATIENTS("patients", "Patients", R.drawable.ic_users_round),
    SCHEDULE("schedule", "Schedule", R.drawable.ic_calendar_days),
    FINANCE("finance", "Finance", R.drawable.ic_wallet),
    SETTINGS("settings", "Settings", R.drawable.ic_settings_2),
}

@Composable
fun Workspace(
    open: Gate.Open, session: SessionViewModel, busy: Boolean, message: String?,
    available: Boolean, biometric: (pinToRemove: String?) -> Unit,
) {
    // All patient screens and cached query results share only this unlocked lifetime.
    val owner = remember(open.patients) {
        object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
    }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
        val finance = viewModel { FinanceViewModel(open.finance, open.patients) }
        val patients = viewModel { PatientsViewModel(open.patients, session.sortPreference, open.dental, finance.today) }
        val nav = rememberNavController()
        val entry by nav.currentBackStackEntryAsState()
        val route = entry?.destination?.route ?: Section.HOME.route
        val section = when (route.substringBefore('/')) {
            "patients" -> Section.PATIENTS
            "settings" -> Section.SETTINGS
            "schedule" -> Section.SCHEDULE
            "finance" -> Section.FINANCE
            else -> Section.HOME
        }
        val editing = route.endsWith("/edit") || route.endsWith("/add") || route.endsWith("/pin") || route.endsWith("/chart")
        fun go(next: Section) {
            if (next == Section.PATIENTS) patients.select(null)
            if (next == Section.HOME) {
                nav.popBackStack(Section.HOME.route, false)
            } else {
                nav.navigate(next.route) {
                    popUpTo(Section.HOME.route)
                    launchSingleTop = true
                }
            }
        }
        fun back() { nav.popBackStack() }
        fun add() = nav.navigate("patients/add")
        fun details(id: Long, archived: Boolean) {
            go(Section.PATIENTS)
            patients.showPatient(id, archived)
        }
        fun edit(id: Long, part: ProfileSection) = nav.navigate("patients/$id/${part.name}/edit")
        val notice by patients.notice.collectAsStateWithLifecycle()
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(notice) {
            notice?.let { snackbar.showSnackbar(it); patients.clearNotice() }
        }
        LaunchedEffect(message) {
            if (message != null) {
                snackbar.showSnackbar(message)
                session.dismissMessage()
            }
        }
        LaunchedEffect(finance.notice) {
            finance.notice?.let {
                snackbar.showSnackbar(it)
                finance.notice = null
            }
        }
        CompositionLocalProvider(LocalFinance provides finance) {
            SessionAutomation {
                FinanceSheets(finance, open.clinic)
                AdaptiveScaffold(open.clinic.name, section, editing, ::go, session::lock, snackbar) { padding ->
                    NavHost(
                        nav, Section.HOME.route, Modifier.fillMaxSize().padding(padding),
                        enterTransition = { fadeIn(tween(160)) + slideInHorizontally(tween(180)) { it / 32 } },
                        exitTransition = { fadeOut(tween(110)) },
                        popEnterTransition = { fadeIn(tween(150)) },
                    ) {
                        composable(Section.HOME.route) {
                            Dashboard(open.clinic, patients, ::add, ::details,
                                { go(Section.SCHEDULE) }, { go(Section.FINANCE) }) { archived ->
                                patients.filter(PatientQuery(order = patients.query.value.order, archived = archived))
                                go(Section.PATIENTS)
                            }
                        }
                        composable(Section.PATIENTS.route) {
                            PatientDirectory(patients, ::add, ::edit) { id, exam ->
                                patients.select(id)
                                nav.navigate("patients/$id/$exam/chart") { launchSingleTop = true }
                            }
                        }
                        composable(
                            "patients/{id}/{exam}/chart",
                            listOf(navArgument("id") { type = NavType.LongType }, navArgument("exam") { type = NavType.LongType }),
                        ) { destination ->
                            val args = checkNotNull(destination.arguments)
                            val exam = args.getLong("exam")
                            val chart = viewModel {
                                DentalViewModel(args.getLong("id"), open.patients, open.dental, exam.takeIf { it > 0 })
                            }
                            DentalWorkspace(chart, startNew = exam < 0, back = ::back)
                        }
                        composable("patients/add") {
                            PatientEditor(null, ProfileSection.OVERVIEW, patients, ::back, ::details)
                        }
                        composable(
                            "patients/{id}/{part}/edit",
                            listOf(navArgument("id") { type = NavType.LongType }, navArgument("part") { type = NavType.StringType }),
                        ) { destination ->
                            val args = checkNotNull(destination.arguments)
                            val part = ProfileSection.valueOf(checkNotNull(args.getString("part")))
                            PatientEditor(args.getLong("id"), part, patients, ::back, ::details)
                        }
                        composable(Section.SCHEDULE.route) { Schedule() }
                        composable(Section.FINANCE.route) { Finance(::details) }
                        composable(Section.SETTINGS.route) {
                            Settings(
                                open, available, busy, { nav.navigate("settings/edit") },
                                { nav.navigate("settings/pin") },
                                { if (open.biometric) session.disableBiometric() else biometric(null) },
                                session::updatePreferences, session::lock,
                                { value, remove -> if (remove) biometric(value) else session.addPin(value) },
                            )
                        }
                        composable("settings/edit") {
                            EditClinic(open.clinic, busy, ::back) { session.updateClinic(it, ::back) }
                        }
                        composable("settings/pin") { ChangePin(busy, ::back, session::changePin) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdaptiveScaffold(
    clinic: String, section: Section, editing: Boolean, go: (Section) -> Unit, lock: () -> Unit,
    snackbar: SnackbarHostState, content: @Composable (PaddingValues) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val choose: (Section) -> Unit = {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        go(it)
    }
    PremiumBackground {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val tablet = maxWidth >= ClinicLayout.navigationBreakpoint ||
                (maxHeight < ClinicLayout.shortWindow && maxWidth >= ClinicLayout.landscapeNavigationBreakpoint)
            val compact = maxWidth < ClinicLayout.expandedNavigationBreakpoint ||
                (section == Section.PATIENTS && maxWidth < ClinicLayout.patientExpandedNavigationBreakpoint)
            Row(Modifier.fillMaxSize()) {
                if (tablet && !editing) GlassSidebar(clinic, compact, section, choose, lock)
                Scaffold(
                    modifier = Modifier.weight(1f), contentWindowInsets = WindowInsets(0),
                    containerColor = Color.Transparent, contentColor = colors.onBackground,
                    snackbarHost = { SnackbarHost(snackbar) },
                    bottomBar = { if (!tablet && !editing) GlassNavigationBar(section, choose) },
                    content = content,
                )
            }
        }
    }
}

@Composable
private fun GlassSidebar(
    clinic: String, compact: Boolean, selected: Section, go: (Section) -> Unit, lock: () -> Unit,
) {
    Column(
        Modifier.width(if (compact) ClinicLayout.compactNavigationWidth else ClinicLayout.expandedNavigationWidth)
            .fillMaxHeight().background(BrandInk)
            .padding(horizontal = if (compact) 6.dp else 14.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.padding(vertical = 10.dp)) { Brand(compact) }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = Color.White.copy(alpha = .14f))
            if (!compact) {
                Text(clinic, Modifier.fillMaxWidth().padding(14.dp), color = BrandMuted,
                    style = type.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            } else Spacer(Modifier.height(10.dp))
            Section.entries.forEach { item ->
                val active = selected == item
                val tint by animateColorAsState(if (active) Color.White else BrandMuted, label = "Section color")
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                        .background(if (active) BrandGold.copy(alpha = .18f) else Color.Transparent)
                        .selectable(active, role = Role.Tab) { go(item) }
                        .heightIn(min = ClinicLayout.controlHeight).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (compact) Arrangement.Center else Arrangement.spacedBy(14.dp),
                ) {
                    Glyph(item.icon, 22.dp, tint, if (compact) item.label else null)
                    if (!compact) Text(item.label, color = tint, style = type.labelLarge)
                }
            }
        }
        TextButton(lock, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Glyph(R.drawable.ic_lock_keyhole, tint = BrandMuted, description = if (compact) "Lock clinic" else null)
            if (!compact) {
                Spacer(Modifier.width(12.dp))
                Text("Lock clinic", Modifier.weight(1f), color = BrandMuted)
            }
        }
    }
}
