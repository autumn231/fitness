package com.fitness.app.ui.nav

import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Column
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.scale
import androidx.navigation.NavType
import androidx.navigation.NavBackStackEntry
import com.fitness.app.data.MealTarget
import com.fitness.app.data.DateKeys
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.toRoute
import com.fitness.app.data.ExerciseRepository
import com.fitness.app.data.Meals
import com.fitness.app.ui.feature.AboutScreen
import com.fitness.app.ui.feature.AddFoodScreen
import com.fitness.app.ui.feature.CalendarScreen
import com.fitness.app.ui.feature.CategoryScreen
import com.fitness.app.ui.feature.ExerciseDetailScreen
import com.fitness.app.ui.feature.FavoritesScreen
import com.fitness.app.ui.feature.FoodDetailScreen
import com.fitness.app.ui.feature.FoodListScreen
import com.fitness.app.ui.feature.HomeScreen
import com.fitness.app.ui.feature.ListScreen
import com.fitness.app.ui.feature.NutritionScreen
import com.fitness.app.ui.feature.PickerScreen
import com.fitness.app.ui.feature.PlanDetailScreen
import com.fitness.app.ui.feature.PlanEditorScreen
import com.fitness.app.ui.feature.PlanScreen
import com.fitness.app.ui.feature.PlanTemplateDetailScreen
import com.fitness.app.ui.feature.PlanTemplateListScreen
import com.fitness.app.ui.feature.RecipeDetailScreen
import com.fitness.app.ui.feature.RecipeEditorScreen
import com.fitness.app.ui.feature.RecipeListScreen
import com.fitness.app.ui.feature.ProfileEditScreen
import com.fitness.app.ui.feature.ProfileScreen
import com.fitness.app.ui.feature.SearchScreen
import com.fitness.app.ui.feature.SettingsScreen
import com.fitness.app.ui.feature.TrainingScreen
import com.fitness.app.ui.feature.WeightScreen

/**
 * 应用根容器：主导航与本地目录并行启动（5 Tab + 子页路由）。
 */
@Composable
fun FitnessRootScreen(repo: ExerciseRepository) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    val catalogs by repo.catalogs.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(repo) {
        ExerciseRepository.Catalog.entries.forEach { catalog ->
            launch { repo.loadCatalog(catalog) }
        }
    }

    val showBottomBar = currentRoute in tabRoutes

    // 统一导航：Tab 路由用 Tab 切换逻辑（saveState/restoreState），子页用普通 push
    val navigateTo: (String) -> Unit = { route ->
        if (route in tabRoutes) {
            nav.navigate(route) {
                popUpTo(Destinations.Home.route) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        } else {
            nav.navigate(route)
        }
    }

    Scaffold(
        // 系统栏内边距交给各个页面自己处理（页面里都有 TopAppBar / statusBarsPadding），
        // 这里再套一层会让页面顶部多出一条状态栏高度的空白。
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            AnimatedVisibility(
                visible = showBottomBar,
                enter = slideInVertically(tween(200)) { it } + fadeIn(tween(200)),
                exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(200))
            ) {
                ModernNavigationBar(
                    tabs = tabs,
                    currentRoute = currentRoute,
                    onNavigate = navigateTo
                )
            }
        }
    ) { inner ->
        Column(Modifier.padding(inner)) {
            catalogs.forEach { (catalog, status) ->
                if (status == ExerciseRepository.CatalogStatus.Failed) {
                    com.fitness.app.ui.common.RetryState("${catalog.label}库加载失败") {
                        scope.launch { repo.loadCatalog(catalog) }
                    }
                }
            }
            NavHost(
                navController = nav,
                startDestination = Destinations.Home.route,
                modifier = Modifier.weight(1f),
                enterTransition = { slideInHorizontally() },
                exitTransition = { slideOutHorizontally() },
                popEnterTransition = { popSlideInHorizontally() },
                popExitTransition = { popSlideOutHorizontally() }
            ) {
                // Tab 主页 — 使用淡入淡出避免与底部栏切换冲突
                composable(
                    Destinations.Home.route,
                    enterTransition = { tabFadeIn() },
                    exitTransition = { tabFadeOut() },
                    popEnterTransition = { tabFadeIn() },
                    popExitTransition = { tabFadeOut() }
                ) {
                    HomeScreen(repo, navigateTo)
                }
                composable(
                    Destinations.Nutrition.route,
                    enterTransition = { tabFadeIn() },
                    exitTransition = { tabFadeOut() },
                    popEnterTransition = { tabFadeIn() },
                    popExitTransition = { tabFadeOut() }
                ) {
                    NutritionScreen(repo, navigateTo)
                }
                composable(
                    Destinations.Training.route,
                    enterTransition = { tabFadeIn() },
                    exitTransition = { tabFadeOut() },
                    popEnterTransition = { tabFadeIn() },
                    popExitTransition = { tabFadeOut() }
                ) {
                    TrainingScreen(repo, navigateTo)
                }
                composable(
                    Destinations.Search.route,
                    enterTransition = { tabFadeIn() },
                    exitTransition = { tabFadeOut() },
                    popEnterTransition = { tabFadeIn() },
                    popExitTransition = { tabFadeOut() }
                ) {
                    SearchScreen(
                        repo = repo,
                        onBack = null,
                        onNavigate = navigateTo
                    )
                }
                composable(
                    Destinations.Profile.route,
                    enterTransition = { tabFadeIn() },
                    exitTransition = { tabFadeOut() },
                    popEnterTransition = { tabFadeIn() },
                    popExitTransition = { tabFadeOut() }
                ) {
                    ProfileScreen(repo, navigateTo)
                }

                // 子页 — 滑动动画
                composable(Destinations.Category.route) {
                    CategoryScreen(
                        repo = repo,
                        onNavigate = navigateTo,
                        onBack = { nav.popBackStack() }
                    )
                }
                composable(Destinations.Plans.route) {
                    PlanScreen(repo, navigateTo) { nav.popBackStack() }
                }
                composable<ScheduledTraining> { entry ->
                    val args = entry.toRoute<ScheduledTraining>()
                    TrainingScreen(repo, navigateTo, args.planId, args.scheduleId) { nav.popBackStack() }
                }
                composable(Destinations.Calendar.route) {
                    CalendarScreen(
                        repo = repo,
                        onStartTraining = { nav.navigate(it) { launchSingleTop = true } },
                        onBack = { nav.popBackStack() }
                    )
                }
                composable(Destinations.Favorites.route) {
                    FavoritesScreen(repo, navigateTo) { nav.popBackStack() }
                }
                composable(Destinations.About.route) {
                    AboutScreen { nav.popBackStack() }
                }
                composable(Destinations.Settings.route) {
                    SettingsScreen(repo) { nav.popBackStack() }
                }
                composable(
                    Destinations.Exercise.route,
                    arguments = listOf(navArgument("exerciseId") { type = NavType.StringType })
                ) { entry ->
                    val id = entry.arguments?.getString("exerciseId").orEmpty()
                    ExerciseDetailScreen(repo, id) { nav.popBackStack() }
                }
                composable(
                    Destinations.List.route,
                    arguments = listOf(
                        navArgument("type") { type = NavType.StringType },
                        navArgument("key") { type = NavType.StringType }
                    )
                ) { entry ->
                    val type = entry.arguments?.getString("type").orEmpty()
                    val key = entry.arguments?.getString("key").orEmpty()
                    ListScreen(
                        repo = repo,
                        type = type,
                        key = key,
                        onBack = { nav.popBackStack() },
                        onNavigate = navigateTo
                    )
                }
                composable(
                    Destinations.PlanEditor.route,
                    arguments = listOf(navArgument("planId") { type = NavType.LongType })
                ) { entry ->
                    val planId = entry.arguments?.getLong("planId") ?: 0L
                    PlanEditorScreen(
                        repo, planId,
                        onSaved = { id ->
                            nav.popBackStack()
                            if (planId == 0L) nav.navigate(Destinations.PlanDetail.create(id))
                        },
                        onDeleted = { nav.popBackStack(Destinations.Plans.route, inclusive = false) },
                        onBack = { nav.popBackStack() }
                    )
                }
                composable(
                    Destinations.PlanDetail.route,
                    arguments = listOf(navArgument("planId") { type = NavType.LongType })
                ) { entry ->
                    val planId = entry.arguments?.getLong("planId") ?: 0L
                    PlanDetailScreen(
                        repo, planId,
                        onBack = { nav.popBackStack() },
                        onEdit = { nav.navigate(Destinations.PlanEditor.create(planId)) },
                        onPick = { nav.navigate(Destinations.Picker.create(planId)) },
                        onOpenExercise = { id -> nav.navigate(Destinations.Exercise.create(id)) }
                    )
                }
                composable(
                    Destinations.Picker.route,
                    arguments = listOf(navArgument("planId") { type = NavType.LongType })
                ) { entry ->
                    val planId = entry.arguments?.getLong("planId") ?: 0L
                    PickerScreen(
                        repo, planId,
                        onBack = { nav.popBackStack() },
                        onOpenExercise = { id -> nav.navigate(Destinations.Exercise.create(id)) }
                    )
                }
                composable(
                    Destinations.FoodDetail.route,
                    arguments = listOf(
                        navArgument("foodId") { type = NavType.StringType },
                        navArgument("date") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("meal") {
                            type = NavType.StringType
                            defaultValue = ""
                        }
                    )
                ) { entry ->
                    val id = entry.arguments?.getString("foodId").orEmpty()
                    FoodDetailScreen(
                        repo = repo,
                        foodId = id,
                        target = entry.mealTarget(),
                        onBack = { nav.popBackStack() }
                    )
                }
                composable(
                    Destinations.AddFood.route,
                    arguments = listOf(
                        navArgument("dateKey") { type = NavType.StringType },
                        navArgument("mealIndex") { type = NavType.IntType }
                    )
                ) { entry ->
                    val dateKey = entry.arguments?.getString("dateKey").orEmpty()
                    val mealIndex = entry.arguments?.getInt("mealIndex") ?: 0
                    AddFoodScreen(
                        repo = repo,
                        dateKey = dateKey,
                        meal = Meals.ALL.getOrElse(mealIndex) { Meals.SNACK },
                        onBack = { nav.popBackStack() }
                    )
                }
                composable(Destinations.Weight.route) {
                    WeightScreen(
                        repo = repo,
                        onBack = { nav.popBackStack() }
                    )
                }
                composable(Destinations.ProfileEdit.route) {
                    ProfileEditScreen(
                        repo = repo,
                        onBack = { nav.popBackStack() }
                    )
                }
                composable(
                    Destinations.FoodList.route,
                    arguments = listOf(navArgument("category") { type = NavType.StringType }) + mealArguments
                ) { entry ->
                    val category = entry.arguments?.getString("category").orEmpty()
                    val target = entry.mealTarget() ?: MealTarget(DateKeys.today(), Meals.inferNow())
                    FoodListScreen(
                        repo = repo,
                        category = category,
                        target = target,
                        onBack = { nav.popBackStack() },
                        onOpenFood = { id -> nav.navigate(Destinations.FoodDetail.create(id, target.date, target.meal)) }
                    )
                }
                composable(Destinations.PlanTemplates.route) {
                    PlanTemplateListScreen(
                        repo = repo,
                        onNavigate = navigateTo,
                        onBack = { nav.popBackStack() }
                    )
                }
                composable(
                    Destinations.PlanTemplateDetail.route,
                    arguments = listOf(navArgument("templateId") { type = NavType.StringType })
                ) { entry ->
                    val templateId = entry.arguments?.getString("templateId").orEmpty()
                    PlanTemplateDetailScreen(
                        repo = repo,
                        templateId = templateId,
                        onBack = { nav.popBackStack() },
                        onOpenExercise = { id -> nav.navigate(Destinations.Exercise.create(id)) },
                        onApplied = { nav.popBackStack(Destinations.Plans.route, false) }
                    )
                }
                composable(Destinations.Recipes.route, arguments = mealArguments) { entry ->
                    RecipeListScreen(
                        repo = repo,
                        target = entry.mealTarget(),
                        onNavigate = navigateTo,
                        onBack = { nav.popBackStack() }
                    )
                }
                composable(
                    Destinations.RecipeDetail.route,
                    arguments = listOf(navArgument("recipeId") { type = NavType.StringType }) + mealArguments
                ) { entry ->
                    val recipeId = entry.arguments?.getString("recipeId").orEmpty()
                    RecipeDetailScreen(
                        repo = repo,
                        target = entry.mealTarget(),
                        recipeId = recipeId,
                        onNavigate = navigateTo,
                        onBack = { nav.popBackStack() }
                    )
                }
                composable(
                    Destinations.RecipeEditor.route,
                    arguments = listOf(navArgument("recipeId") { type = NavType.StringType })
                ) { entry ->
                    val recipeId = entry.arguments?.getString("recipeId").orEmpty()
                    RecipeEditorScreen(
                        repo = repo,
                        recipeId = recipeId,
                        onBack = { nav.popBackStack() },
                        onDone = { nav.popBackStack() }
                    )
                }
            }
        }
    }
}

@Composable
private fun ModernNavigationBar(
    tabs: List<TabItem>,
    currentRoute: String?,
    onNavigate: (String) -> Unit
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 0.dp
    ) {
        tabs.forEach { tab ->
            val selected = currentRoute == tab.dest.route
            NavigationBarItem(
                modifier = Modifier.testTag("tab_${tab.label}"),
                selected = selected,
                onClick = { if (!selected) onNavigate(tab.dest.route) },
                icon = {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.icon,
                        contentDescription = tab.label
                    )
                },
                label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
                alwaysShowLabel = true,
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}

private val mealArguments = listOf("date", "meal").map { key ->
    navArgument(key) { type = NavType.StringType; defaultValue = "" }
}

private fun NavBackStackEntry.mealTarget(): MealTarget? {
    val date = arguments?.getString("date").orEmpty()
    val meal = arguments?.getString("meal").orEmpty()
    return if (DateKeys.parse(date) != null && meal in Meals.ALL) MealTarget(date, meal) else null
}
