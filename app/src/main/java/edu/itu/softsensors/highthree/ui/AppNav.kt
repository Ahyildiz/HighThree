package edu.itu.softsensors.highthree.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import edu.itu.softsensors.highthree.LocalContainer
import edu.itu.softsensors.highthree.ui.screens.AddPatientScreen
import edu.itu.softsensors.highthree.ui.screens.CameraAccessContent
import edu.itu.softsensors.highthree.ui.screens.ComparisonScreen
import edu.itu.softsensors.highthree.ui.screens.HomeScreen
import edu.itu.softsensors.highthree.ui.screens.PatientOverviewScreen
import edu.itu.softsensors.highthree.ui.screens.PatientPickerScreen
import edu.itu.softsensors.highthree.ui.screens.PatientsScreen
import edu.itu.softsensors.highthree.ui.screens.PoseScreen
import edu.itu.softsensors.highthree.ui.screens.PrepareScreen
import edu.itu.softsensors.highthree.ui.screens.RecordScreen
import edu.itu.softsensors.highthree.ui.screens.ResultsScreen
import edu.itu.softsensors.highthree.ui.screens.SessionDetailScreen
import edu.itu.softsensors.highthree.ui.screens.SessionsScreen
import edu.itu.softsensors.highthree.ui.screens.NewSessionScreen
import edu.itu.softsensors.highthree.ui.screens.FreeMovementScreen
import edu.itu.softsensors.highthree.data.NewSessionPlan
import edu.itu.softsensors.highthree.data.NewSessionTarget
import edu.itu.softsensors.highthree.ui.screens.SettingsScreen
import edu.itu.softsensors.highthree.ui.screens.SquatCalibrateScreen
import edu.itu.softsensors.highthree.ui.screens.SquatIntroScreen
import edu.itu.softsensors.highthree.ui.screens.SquatLiveScreen
import edu.itu.softsensors.highthree.ui.screens.SquatWarningScreen
import edu.itu.softsensors.highthree.ui.screens.TrackScreen
import edu.itu.softsensors.highthree.ui.screens.UnderDevelopmentScreen
import edu.itu.softsensors.highthree.ui.screens.WarningDetailScreen
import edu.itu.softsensors.highthree.ui.screens.WarningScreen
import edu.itu.softsensors.highthree.ui.theme.Accent
import edu.itu.softsensors.highthree.vision.BodyPart

object Routes {
    const val HOME = "home"; const val TRACK = "track"; const val PATIENTS = "patients"; const val SESSIONS = "sessions"; const val SETTINGS = "settings"
    const val UNDER_DEV = "under_dev"
    const val PREPARE = "guided/prepare"; const val G_CAMERA = "guided/camera/{part}"; const val POSE = "guided/pose"
    const val WARNING = "guided/warning"; const val WARNING_DETAIL = "guided/warning_detail"; const val RESULTS = "guided/results"
    const val PICKER = "picker/{purpose}"
    const val PATIENT_ADD = "patient_add"; const val PATIENT = "patient/{id}"; const val COMPARE = "compare/{id}"
    const val SESSION = "session/{id}?saved={saved}"
    const val RECORD = "record"; const val NEW_SESSION = "sessions/new"; const val FREE = "sessions/free"
    const val SQUAT_INTRO = "squat/intro"; const val SQUAT_CALIB = "squat/calibrate"; const val SQUAT_WARNING = "squat/warning"; const val SQUAT_LIVE = "squat/live"
    fun session(id: String, saved: Boolean = false) = "session/$id?saved=$saved"
}

private data class Tab(val route: String, val label: (Strings) -> String, val icon: ImageVector)

private val TABS = listOf(
    Tab(Routes.HOME, { it.home }, Icons.Filled.Home),
    Tab(Routes.TRACK, { it.track }, Icons.Filled.Face),
    Tab(Routes.PATIENTS, { it.patients }, Icons.Filled.Person),
    @Suppress("DEPRECATION") Tab(Routes.SESSIONS, { it.sessions }, Icons.Filled.List),
    Tab(Routes.SETTINGS, { it.settings }, Icons.Filled.Settings),
)

/** True while the flow was started from Sessions › New session (its chooser is on the back stack). */
fun NavHostController.inNewSession() = runCatching { getBackStackEntry(Routes.NEW_SESSION) }.isSuccess

/** The tab a guided flow was started from: Track, or Sessions (New session). */
private fun NavHostController.origin() =
    if (runCatching { getBackStackEntry(Routes.TRACK) }.isSuccess) Routes.TRACK
    else if (runCatching { getBackStackEntry(Routes.SESSIONS) }.isSuccess) Routes.SESSIONS else Routes.HOME

private fun NavHostController.popToOrigin() { popBackStack(origin(), false) }

/** Saved from Sessions › New session: highlight it, open it, Back returns to Sessions (new session on top). */
private fun NavHostController.finishNewSession(c: edu.itu.softsensors.highthree.AppContainer, id: String) {
    c.highlightSession.value = id
    navigate(Routes.session(id, true)) { popUpTo(Routes.SESSIONS) }
}

private fun NavHostController.tab(route: String) = navigate(route) {
    popUpTo(Routes.HOME) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
fun AppNav(startTab: String? = null) {
    val nav = rememberNavController()
    // optional deep start (adb: --es screen track); Home stays the root so Back behaves as usual
    androidx.compose.runtime.LaunchedEffect(startTab) {
        if (startTab != null && TABS.any { it.route == startTab } && startTab != Routes.HOME) nav.tab(startTab)
    }
    val c = LocalContainer.current
    val s = LocalStrings.current
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (TABS.any { it.route == current }) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    TABS.forEach { t ->
                        NavigationBarItem(
                            selected = current == t.route, onClick = { nav.tab(t.route) },
                            icon = { Icon(t.icon, contentDescription = null) }, label = { Text(t.label(s)) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = Accent, selectedTextColor = Accent, indicatorColor = Accent.copy(alpha = 0.12f)),
                        )
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            NavHost(nav, startDestination = Routes.HOME) {
                composable(Routes.HOME) {
                    HomeScreen(
                        onTrack = { nav.tab(Routes.TRACK) }, onSessions = { nav.tab(Routes.SESSIONS) }, onPatients = { nav.tab(Routes.PATIENTS) },
                        onExercises = { nav.navigate(Routes.UNDER_DEV) }, onWearableDemo = { nav.navigate(Routes.SQUAT_INTRO) },
                    )
                }
                composable(Routes.TRACK) { TrackScreen(onGuided = { nav.navigate(Routes.PREPARE) }, onRecord = { nav.navigate(Routes.RECORD) }, onWearableDemo = { nav.navigate(Routes.SQUAT_INTRO) }) }
                composable(Routes.PATIENTS) { PatientsScreen(onPatient = { nav.navigate("patient/$it") }, onAdd = { nav.navigate(Routes.PATIENT_ADD) }) }
                composable(Routes.SESSIONS) { SessionsScreen(onSession = { nav.navigate(Routes.session(it)) }, onNewSession = { nav.navigate(Routes.NEW_SESSION) }) }
                composable(Routes.NEW_SESSION) {
                    NewSessionScreen(
                        onBack = { nav.popBackStack() },
                        onChangePatient = { nav.navigate("picker/new_session") },
                        onStart = { t ->
                            when (t) {
                                is NewSessionTarget.Guided -> { c.preselectPart = t.part; nav.navigate(Routes.PREPARE) }
                                NewSessionTarget.Squat -> nav.navigate(Routes.SQUAT_INTRO)
                                is NewSessionTarget.Free -> { c.freeTarget = t; nav.navigate(Routes.FREE) }
                            }
                        },
                    )
                }
                // ---------- free movement ----------
                composable(Routes.FREE) {
                    val t = c.freeTarget ?: return@composable LaunchedEffect(Unit) { nav.popBackStack() }
                    val granted by c.cameraGranted.collectAsStateWithLifecycle()
                    if (!granted) CameraAccessContent(t.part, onBack = { nav.popBackStack() })
                    else FreeMovementScreen(
                        t.part, t.title,
                        onBack = { nav.popBackStack() },
                        onSaved = { id -> c.freeTarget = null; nav.finishNewSession(c, id) },
                        onDiscard = { nav.popBackStack() },
                    )
                }
                composable(Routes.SETTINGS) { SettingsScreen(onWearable = { nav.navigate(Routes.UNDER_DEV) }) }
                composable(Routes.UNDER_DEV) { UnderDevelopmentScreen(onBack = { nav.popBackStack() }) }

                // ---------- guided calibration ----------
                composable(Routes.PREPARE) {
                    val granted by c.cameraGranted.collectAsStateWithLifecycle()
                    PrepareScreen(
                        onBack = { nav.popBackStack() },
                        onStart = { part ->
                            if (granted) { c.startGuided(part); nav.navigate(Routes.POSE) } else nav.navigate("guided/camera/${part.name}")
                        },
                        onChangePatient = { nav.navigate("picker/prepare") },
                    )
                }
                composable(Routes.G_CAMERA, arguments = listOf(navArgument("part") { type = NavType.StringType })) { e ->
                    val part = runCatching { BodyPart.valueOf(e.arguments?.getString("part") ?: "") }.getOrDefault(BodyPart.HAND_R)
                    val granted by c.cameraGranted.collectAsStateWithLifecycle()
                    LaunchedEffect(granted) {
                        if (granted) { c.startGuided(part); nav.navigate(Routes.POSE) { popUpTo(Routes.PREPARE) } }
                    }
                    CameraAccessContent(part, onBack = { nav.popBackStack() })
                }
                composable(Routes.POSE) {
                    val g = c.guided ?: return@composable LaunchedEffect(Unit) { nav.popToOrigin() }
                    PoseScreen(
                        g,
                        onBack = { c.stopGuided(); nav.popBackStack(Routes.PREPARE, false) },
                        onWarning = { nav.navigate(Routes.WARNING) { launchSingleTop = true } },
                        onDone = { c.stopGuided(); nav.navigate(Routes.RESULTS) { popUpTo(Routes.PREPARE) { inclusive = true } } },
                    )
                }
                composable(Routes.WARNING) {
                    val g = c.guided ?: return@composable LaunchedEffect(Unit) { nav.popToOrigin() }
                    WarningScreen(
                        g,
                        onBack = { c.stopGuided(); nav.popBackStack(Routes.PREPARE, false) },
                        onInspect = { nav.navigate(Routes.WARNING_DETAIL) },
                        onRetry = { g.retry(); nav.popBackStack(Routes.POSE, false) },
                        onSkip = { g.skip(); nav.popBackStack(Routes.POSE, false) },
                    )
                }
                composable(Routes.WARNING_DETAIL) {
                    val g = c.guided ?: return@composable LaunchedEffect(Unit) { nav.popToOrigin() }
                    WarningDetailScreen(g, onBack = { nav.popBackStack() }, onRetry = { g.retry(); nav.popBackStack(Routes.POSE, false) })
                }
                composable(Routes.RESULTS) {
                    val g = c.guided ?: return@composable LaunchedEffect(Unit) { nav.popToOrigin() }
                    ResultsScreen(
                        g,
                        onBack = { nav.popToOrigin() },
                        onChangePatient = { nav.navigate("picker/guided_change") },
                        onSave = {
                            val saved = if (nav.inNewSession() && g.patientId != null) c.saveGuided() else null
                            if (saved != null) nav.finishNewSession(c, saved.id) else nav.navigate("picker/guided_save")
                        },
                        onRedo = { val o = if (nav.inNewSession()) Routes.NEW_SESSION else nav.origin(); c.preselectPart = g.part; nav.navigate(Routes.PREPARE) { popUpTo(o) } },
                    )
                }
                composable(Routes.PICKER, arguments = listOf(navArgument("purpose") { type = NavType.StringType })) { e ->
                    val purpose = e.arguments?.getString("purpose") ?: "prepare"
                    val g = c.guided
                    val initial = when (purpose) {
                        "guided_change", "guided_save" -> g?.patientId ?: c.lastPatient.value
                        else -> c.lastPatient.value
                    }
                    PatientPickerScreen(
                        title = if (purpose.endsWith("save")) s.saveForWhichPatient else s.changePatient,
                        confirmLabel = { if (purpose.endsWith("save")) "Save for $it" else "Select $it" },
                        initial = initial,
                        onBack = { nav.popBackStack() },
                        onAdd = { nav.navigate(Routes.PATIENT_ADD) },
                        onConfirm = { pid ->
                            when (purpose) {
                                "guided_change" -> { g?.patientId = pid; c.lastPatient.value = pid; nav.popBackStack() }
                                "guided_save" -> {
                                    g?.patientId = pid
                                    val saved = c.saveGuided()
                                    if (saved != null && nav.inNewSession()) nav.finishNewSession(c, saved.id)
                                    else if (saved != null) nav.navigate(Routes.session(saved.id, true)) { popUpTo(Routes.TRACK) } else nav.popBackStack()
                                }
                                "squat_save" -> {
                                    val saved = c.squat.save(pid)
                                    if (saved != null && nav.inNewSession()) { c.lastPatient.value = pid; nav.finishNewSession(c, saved.id) } else if (saved != null) { c.lastPatient.value = pid; nav.navigate(Routes.session(saved.id, true)) { popUpTo(Routes.SQUAT_INTRO) { inclusive = true } } } else nav.popBackStack()
                                }
                                "record_save" -> {
                                    val saved = c.saveRecording(pid)
                                    if (saved != null) nav.navigate(Routes.session(saved.id, true)) { popUpTo(Routes.TRACK) } else nav.popBackStack()
                                }
                                else -> { c.lastPatient.value = pid; nav.popBackStack() }
                            }
                        },
                    )
                }

                // ---------- patients / sessions ----------
                composable(Routes.PATIENT_ADD) { AddPatientScreen(onBack = { nav.popBackStack() }, onCreated = { nav.popBackStack() }) }
                composable(Routes.PATIENT, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                    val id = e.arguments?.getString("id") ?: ""
                    PatientOverviewScreen(
                        id, onBack = { nav.popBackStack() }, onSession = { nav.navigate(Routes.session(it)) },
                        onCompare = { nav.navigate("compare/$id") }, onUnderDev = { nav.navigate(Routes.UNDER_DEV) },
                    )
                }
                composable(Routes.COMPARE, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                    ComparisonScreen(e.arguments?.getString("id") ?: "", onBack = { nav.popBackStack() })
                }
                composable(
                    Routes.SESSION,
                    arguments = listOf(
                        navArgument("id") { type = NavType.StringType },
                        navArgument("saved") { type = NavType.BoolType; defaultValue = false },
                    ),
                ) { e ->
                    SessionDetailScreen(
                        e.arguments?.getString("id") ?: "", e.arguments?.getBoolean("saved") == true,
                        onBack = { nav.popBackStack() }, onPatient = { nav.navigate("patient/$it") },
                    )
                }

                // ---------- wearable demo · squat ----------
                composable(Routes.SQUAT_INTRO) {
                    SquatIntroScreen(onBack = { nav.popBackStack() }, onStart = { c.squat.start(); nav.navigate(Routes.SQUAT_CALIB) })
                }
                composable(Routes.SQUAT_CALIB) {
                    if (c.squat.calibrator == null) c.squat.start()
                    SquatCalibrateScreen(
                        onBack = { nav.popBackStack(Routes.SQUAT_INTRO, false) },
                        onWarning = { nav.navigate(Routes.SQUAT_WARNING) { launchSingleTop = true } },
                        onDone = { nav.navigate(Routes.SQUAT_LIVE) { popUpTo(Routes.SQUAT_CALIB) { inclusive = true } } },
                    )
                }
                composable(Routes.SQUAT_WARNING) {
                    SquatWarningScreen(
                        onBack = { nav.popBackStack(Routes.SQUAT_INTRO, false) },
                        onRetry = { c.squat.retry(); nav.popBackStack(Routes.SQUAT_CALIB, false) },
                        onStartOver = { c.squat.start(); nav.popBackStack(Routes.SQUAT_CALIB, false) },
                    )
                }
                composable(Routes.SQUAT_LIVE) {
                    SquatLiveScreen(
                        onBack = { nav.popBackStack(Routes.SQUAT_INTRO, false) },
                        onSave = {
                            val pid = c.lastPatient.value
                            val saved = if (nav.inNewSession() && pid != null) c.squat.save(pid) else null
                            if (saved != null) nav.finishNewSession(c, saved.id) else nav.navigate("picker/squat_save")
                        },
                        onAgain = { c.squat.start(); nav.navigate(Routes.SQUAT_CALIB) { popUpTo(Routes.SQUAT_INTRO) } },
                    )
                }

                // ---------- free recording ----------
                composable(Routes.RECORD) {
                    val granted by c.cameraGranted.collectAsStateWithLifecycle()
                    if (!granted) {
                        CameraAccessContent(c.settings.state.value.selectedPart, onBack = { nav.popBackStack() })
                    } else {
                        RecordScreen(onBack = { nav.popBackStack() }, onStopped = { nav.navigate("picker/record_save") })
                    }
                }
            }
        }
    }
}
