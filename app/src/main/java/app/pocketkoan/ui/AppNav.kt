package app.pocketkoan.ui

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.pocketkoan.AppContainer
import app.pocketkoan.ui.screens.ChatScreen
import app.pocketkoan.ui.screens.ModelPickerScreen
import app.pocketkoan.ui.screens.OnboardingScreen
import app.pocketkoan.ui.screens.ProjectsScreen
import app.pocketkoan.ui.screens.SettingsScreen

private object Routes {
    const val ONBOARDING = "onboarding"
    const val PROJECTS = "projects"
    const val SETTINGS = "settings"
    const val MODELS = "models"
    const val CHAT = "chat/{sessionId}"

    fun chat(sessionId: String) = "chat/$sessionId"
}

@Composable
fun AppNav(container: AppContainer, hasKey: Boolean) {
    val nav = rememberNavController()

    NavHost(
        navController = nav,
        startDestination = if (hasKey) Routes.PROJECTS else Routes.ONBOARDING,
    ) {
        composable(Routes.ONBOARDING) {
            OnboardingScreen(
                container = container,
                onDone = {
                    nav.navigate(Routes.PROJECTS) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                    }
                },
            )
        }
        composable(Routes.PROJECTS) {
            ProjectsScreen(
                container = container,
                onOpenChat = { sessionId -> nav.navigate(Routes.chat(sessionId)) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.CHAT) { entry ->
            val sessionId = entry.arguments?.getString("sessionId") ?: return@composable
            ChatScreen(
                container = container,
                sessionId = sessionId,
                onBack = { nav.popBackStack() },
                onOpenModels = { nav.navigate(Routes.MODELS) },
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
