package app.pocketkoan.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.launch
import app.pocketkoan.AppContainer
import app.pocketkoan.ui.screens.ChatScreen
import app.pocketkoan.ui.search.SearchScreen
import app.pocketkoan.ui.screens.FilesScreen
import app.pocketkoan.ui.screens.ModelPickerScreen
import app.pocketkoan.ui.screens.OnboardingScreen
import app.pocketkoan.ui.screens.ProjectsScreen
import app.pocketkoan.ui.screens.SessionsScreen
import app.pocketkoan.ui.screens.SettingsScreen
import app.pocketkoan.ui.share.ShareViewModel
import app.pocketkoan.ui.share.SharedText

private object Routes {
    const val ONBOARDING = "onboarding"
    const val PROJECTS = "projects"
    const val SETTINGS = "settings"
    const val MODELS = "models"
    const val SHARE = "share"
    const val SEARCH = "search"
    const val SESSIONS = "sessions/{projectId}"
    const val FILES = "files/{projectId}"
    const val CHAT = "chat/{sessionId}?messageId={messageId}"

    fun sessions(projectId: String) = "sessions/$projectId"
    fun files(projectId: String) = "files/$projectId"
    /** [messageId] scrolls the chat to a search hit instead of the end. */
    fun chat(sessionId: String, messageId: String? = null): String =
        "chat/$sessionId?messageId=${messageId.orEmpty()}"
}

@Composable
fun AppNav(
    container: AppContainer,
    hasKey: Boolean,
    pendingShare: SharedText? = null,
    initialChat: String? = null,
    /** Widget tap: create a chat in the last project once navigation is ready. */
    createChatOnOpen: Boolean = false,
    onSharedConsumed: () -> Unit = {},
    onNewChatConsumed: () -> Unit = {},
) {
    val nav = rememberNavController()

    // The widget cannot start an activity from a broadcast on Android 10+, so the chat is
    // created here, in the foreground, instead of in the receiver. The flag is consumed
    // once: leaving it set made a rotation create another empty chat every time.
    LaunchedEffect(createChatOnOpen, hasKey) {
        if (!createChatOnOpen) return@LaunchedEffect
        onNewChatConsumed()
        if (!hasKey) return@LaunchedEffect
        val project = container.projects.latest() ?: container.projects.create("Pocket Koan")
        val session = container.sessions.create(project.id)
        nav.navigate(Routes.chat(session.id))
    }

    // A share that arrives while the app is already open used to be dropped because
    // `recreate()` restored the old back stack. Navigation reacts to the state instead.
    LaunchedEffect(pendingShare, hasKey) {
        if (pendingShare == null || !hasKey) return@LaunchedEffect
        if (nav.currentBackStackEntry == null) return@LaunchedEffect
        if (nav.currentDestination?.route == Routes.SHARE) return@LaunchedEffect
        nav.navigate(Routes.SHARE) { launchSingleTop = true }
    }

    NavHost(
        navController = nav,
        startDestination = when {
            !hasKey -> Routes.ONBOARDING
            pendingShare != null -> Routes.SHARE
            initialChat != null -> Routes.chat(initialChat)
            else -> Routes.PROJECTS
        },
        enterTransition = {
            slideInHorizontally(tween(240)) { it / 8 } + fadeIn(tween(200))
        },
        exitTransition = { fadeOut(tween(120)) },
        popEnterTransition = { fadeIn(tween(180)) },
        popExitTransition = {
            slideOutHorizontally(tween(200)) { it / 8 } + fadeOut(tween(160))
        },
    ) {
        composable(Routes.ONBOARDING) {
            OnboardingScreen(
                container = container,
                onDone = {
                    // A share that arrived before onboarding must not be lost.
                    val target = if (pendingShare != null) Routes.SHARE else Routes.PROJECTS
                    nav.navigate(target) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                    }
                },
            )
        }
        composable(Routes.SEARCH) {
            SearchScreen(
                container = container,
                onBack = { nav.popBackStack() },
                onOpenHit = { hit ->
                    nav.navigate(Routes.chat(hit.sessionId, hit.messageId)) {
                        popUpTo(Routes.SEARCH) { inclusive = false }
                    }
                },
            )
        }
        composable(Routes.PROJECTS) {
            ProjectsScreen(
                container = container,
                onOpenProject = { projectId -> nav.navigate(Routes.sessions(projectId)) },
                onOpenChat = { sessionId -> nav.navigate(Routes.chat(sessionId)) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                onOpenSearch = { nav.navigate(Routes.SEARCH) },
            )
        }
        composable(Routes.SHARE) {
            val shared = pendingShare
            if (shared == null) {
                // Nothing to share (state was restored without an intent): go home.
                LaunchedEffect(Unit) {
                    nav.navigate(Routes.PROJECTS) {
                        popUpTo(Routes.SHARE) { inclusive = true }
                    }
                }
                return@composable
            }
            ShareLanding(
                container = container,
                shared = shared,
                onReady = { sessionId ->
                    onSharedConsumed()
                    nav.navigate(Routes.chat(sessionId)) {
                        popUpTo(Routes.SHARE) { inclusive = true }
                    }
                },
                onCancel = {
                    onSharedConsumed()
                    nav.navigate(Routes.PROJECTS) {
                        popUpTo(Routes.SHARE) { inclusive = true }
                    }
                },
            )
        }
        composable(Routes.SESSIONS) { entry ->
            val projectId = entry.arguments?.getString("projectId") ?: return@composable
            SessionsScreen(
                container = container,
                projectId = projectId,
                onBack = { nav.popBackStack() },
                onOpenChat = { sessionId -> nav.navigate(Routes.chat(sessionId)) },
                onOpenFiles = { nav.navigate(Routes.files(projectId)) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.FILES) { entry ->
            val projectId = entry.arguments?.getString("projectId") ?: return@composable
            FilesScreen(
                container = container,
                projectId = projectId,
                onBack = { nav.popBackStack() },
            )
        }
        composable(Routes.CHAT) { entry ->
            val sessionId = entry.arguments?.getString("sessionId") ?: return@composable
            val messageId = entry.arguments?.getString("messageId")?.ifBlank { null }
            ChatScreen(
                container = container,
                sessionId = sessionId,
                scrollToMessageId = messageId,
                onBack = { nav.popBackStack() },
                onOpenModels = { nav.navigate(Routes.MODELS) },
                onOpenFiles = { projectId -> nav.navigate(Routes.files(projectId)) },
                onOpenChat = { id ->
                    // Replacing the current chat keeps the back stack from growing.
                    nav.navigate(Routes.chat(id)) {
                        popUpTo(Routes.CHAT) { inclusive = true }
                    }
                },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.MODELS) {
            ModelPickerScreen(
                container = container,
                onBack = { nav.popBackStack() },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                container = container,
                onBack = { nav.popBackStack() },
                onOpenModels = { nav.navigate(Routes.MODELS) },
                onKeyRemoved = {
                    nav.navigate(Routes.ONBOARDING) {
                        popUpTo(nav.graph.id) { inclusive = true }
                    }
                },
            )
        }
    }
}
