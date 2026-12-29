package com.fitness.app.ui.nav

import com.fitness.app.data.MealTarget
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalDining
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalDining
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.graphics.vector.ImageVector

@kotlinx.serialization.Serializable
data class ScheduledTraining(val planId: Long, val scheduleId: String)

sealed class Destinations(val route: String) {
    object Home : Destinations("home")
    object Nutrition : Destinations("nutrition")
    object Training : Destinations("training")
    object Calendar : Destinations("calendar")   // 已从 Tab 移除，作为子页保留（主页入口进入）
    object Profile : Destinations("profile")
    object Category : Destinations("category")   // 已从 Tab 移除，作为子页保留（主页快捷入口使用）
    object Search : Destinations("search")
    object Favorites : Destinations("favorites")
    object Settings : Destinations("settings")
    object About : Destinations("about")
    object Plans : Destinations("plans")

    object Exercise : Destinations("exercise/{exerciseId}") {
        fun create(id: String) = "exercise/$id"
    }

    object List : Destinations("list/{type}/{key}") {
        fun create(type: String, key: String) = "list/$type/$key"
    }

    object PlanEditor : Destinations("planEditor/{planId}") {
        fun create(id: Long) = "planEditor/$id"
    }

    object PlanDetail : Destinations("planDetail/{planId}") {
        fun create(id: Long) = "planDetail/$id"
    }

    object Picker : Destinations("picker/{planId}") {
        fun create(planId: Long) = "picker/$planId"
    }

    object FoodDetail : Destinations("food/{foodId}?date={date}&meal={meal}") {
        fun create(id: String, date: String = "", meal: String = ""): String {
            val base = "food/$id"
            return if (date.isBlank() && meal.isBlank()) base else "$base?date=$date&meal=${Uri.encode(meal)}"
        }
    }

    object AddFood : Destinations("addFood/{dateKey}/{mealIndex}") {
        fun create(dateKey: String, mealIndex: Int) = "addFood/$dateKey/$mealIndex"
    }

    object Weight : Destinations("weight")
    object ProfileEdit : Destinations("profileEdit")

    object FoodList : Destinations("foodList/{category}?date={date}&meal={meal}") {
        fun create(category: String, target: MealTarget) = "foodList/${Uri.encode(category)}${mealQuery(target)}"
    }

    object PlanTemplates : Destinations("planTemplates")

    object PlanTemplateDetail : Destinations("planTemplate/{templateId}") {
        fun create(id: String) = "planTemplate/$id"
    }

    object Recipes : Destinations("recipes?date={date}&meal={meal}") {
        fun create(target: MealTarget) = "recipes${mealQuery(target)}"
    }

    object RecipeDetail : Destinations("recipe/{recipeId}?date={date}&meal={meal}") {
        fun create(id: String, target: MealTarget? = null) = "recipe/$id${target?.let(::mealQuery).orEmpty()}"
    }

    object RecipeEditor : Destinations("recipeEditor/{recipeId}") {
        fun create(id: String) = "recipeEditor/$id"
    }
}

private fun mealQuery(target: MealTarget) = "?date=${target.date}&meal=${Uri.encode(target.meal)}"

data class TabItem(
    val dest: Destinations,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector
)

// 5 Tab：今日 / 营养 / 训练(正中间) / 动作库 / 我的（日历自 v3.8 起改为子页，从主页进入）
val tabs: List<TabItem> = listOf(
    TabItem(Destinations.Home, "今日", Icons.Outlined.Home, Icons.Filled.Home),
    TabItem(Destinations.Nutrition, "营养", Icons.Outlined.LocalDining, Icons.Filled.LocalDining),
    TabItem(Destinations.Training, "训练", Icons.Outlined.PlayCircle, Icons.Filled.PlayCircle),
    TabItem(Destinations.Search, "动作库", Icons.Outlined.Search, Icons.Filled.Search),
    TabItem(Destinations.Profile, "我的", Icons.Outlined.Person, Icons.Filled.Person)
)

val tabRoutes: Set<String> = tabs.map { it.dest.route }.toSet()
