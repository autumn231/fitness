package com.fitness.app.data

import com.fitness.app.i18n.displayName
import com.fitness.app.i18n.bodyPartZh
import com.fitness.app.i18n.equipmentZh
import com.fitness.app.i18n.muscleZh
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.distinctUntilChanged

import android.content.Context
import androidx.room.withTransaction
import com.fitness.app.data.local.EnergyTargetEntity
import com.fitness.app.data.local.MealOperationEntity
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.withLock
import com.fitness.app.data.local.AppDatabase
import com.fitness.app.data.local.CalendarPlanEntity
import com.fitness.app.data.local.FavoriteEntity
import com.fitness.app.data.local.FoodLogEntity
import com.fitness.app.data.local.MealTemplateEntity
import com.fitness.app.data.local.MealTemplateItemEntity
import com.fitness.app.data.local.MealTemplateWithItems
import com.fitness.app.data.local.PlanEntity
import com.fitness.app.data.local.PlanItemEntity
import com.fitness.app.data.local.PlanWithItems
import com.fitness.app.data.local.ProfileEntity
import com.fitness.app.data.local.RecentEntity
import com.fitness.app.data.local.UserRecipeEntity
import com.fitness.app.data.local.UserRecipeItemEntity
import com.fitness.app.data.local.UserRecipeWithItems
import com.fitness.app.data.local.WeightLogEntity
import com.fitness.app.data.local.WorkoutSessionEntity
import com.fitness.app.data.local.WorkoutSetEntity
import com.fitness.app.i18n.displayName
import com.fitness.app.data.model.Exercise
import com.fitness.app.data.model.Food
import com.fitness.app.data.model.NutritionTotals
import com.fitness.app.data.model.PlanTemplate
import com.fitness.app.data.model.Recipe
import com.fitness.app.data.model.RecipeIngredient
import com.fitness.app.data.prefs.SettingsDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * 仓库：内存中持有全部动作与食物（启动时一次性加载），并暴露 Room 收藏/最近/计划/食物日志 与设置。
 */
class ExerciseRepository(
    private val context: Context,
    val database: AppDatabase,
    val settings: SettingsDataStore
) {
    @Volatile
    private var loaded: List<Exercise> = emptyList()

    @Volatile
    private var byIdMap: Map<String, Exercise> = emptyMap()

    @Volatile
    private var foods: List<Food> = emptyList()

    @Volatile
    private var foodByIdMap: Map<String, Food> = emptyMap()

    @Volatile
    private var planTemplates: List<PlanTemplate> = emptyList()

    @Volatile
    private var recipes: List<Recipe> = emptyList()

    @Volatile
    private var recipeByIdMap: Map<String, Recipe> = emptyMap()

    @Volatile private var exerciseSearch = emptyList<IndexedSearchRow<Exercise>>()
    @Volatile private var foodSearch = emptyList<IndexedSearchRow<Food>>()
    @Volatile private var recipeSearch = emptyList<IndexedSearchRow<Recipe>>()

    private fun List<Recipe>.recipeIndex() = indexForSearch {
        listOf(it.title, it.category) + it.tags
    }

    enum class Catalog(val label: String) {
        Exercises("动作"), Foods("食物"), Recipes("食谱"), Templates("训练模板")
    }

    enum class CatalogStatus { Loading, Ready, Failed }

    private val _catalogs = MutableStateFlow(Catalog.entries.associateWith { CatalogStatus.Loading })
    val catalogs = _catalogs.asStateFlow()
    private val catalogLocks = Catalog.entries.associateWith { kotlinx.coroutines.sync.Mutex() }

    suspend fun loadCatalog(catalog: Catalog) = catalogLocks.getValue(catalog).withLock {
        if (_catalogs.value[catalog] == CatalogStatus.Ready) return@withLock
        _catalogs.update { it + (catalog to CatalogStatus.Loading) }
        try {
            withContext(Dispatchers.IO) {
                when (catalog) {
                    Catalog.Exercises -> AssetsLoader.loadExercises(context).also {
                        check(it.isNotEmpty())
                        byIdMap = it.associateBy { exercise -> exercise.id }
                        exerciseSearch = it.indexForSearch { ex ->
                            listOf(ex.name, ex.displayName(), ex.body_part, ex.equipment,
                                ex.target, ex.muscle_group, bodyPartZh(ex.body_part),
                                equipmentZh(ex.equipment), muscleZh(ex.target), muscleZh(ex.muscle_group))
                        }
                        loaded = it
                    }
                    Catalog.Foods -> AssetsLoader.loadFoods(context).also {
                        check(it.isNotEmpty())
                        foodByIdMap = it.associateBy { food -> food.id }
                        foodSearch = it.indexForSearch { food -> listOf(food.name, food.category, food.subcategory) }
                        foods = it
                    }
                    Catalog.Recipes -> AssetsLoader.loadRecipes(context).also {
                        check(it.isNotEmpty())
                        recipeByIdMap = it.associateBy { recipe -> recipe.id }
                        recipeSearch = it.recipeIndex()
                        recipes = it
                    }
                    Catalog.Templates -> {
                        planTemplates = AssetsLoader.loadPlanTemplates(context).also { check(it.isNotEmpty()) }
                    }
                }
            }
            _catalogs.update { it + (catalog to CatalogStatus.Ready) }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            android.util.Log.w("FitnessCatalog", "Cannot load ${catalog.name}", exception)
            _catalogs.update { it + (catalog to CatalogStatus.Failed) }
        }
    }

    fun all(): List<Exercise> = loaded

    fun byId(id: String): Exercise? = byIdMap[id]

    // ---------- 食物 ----------
    fun allFoods(): List<Food> = foods

    fun foodById(id: String): Food? = foodByIdMap[id]

    internal suspend fun searchFoods(query: String, limit: Int, category: String? = null) =
        foodSearch.findPage(query, limit) { category == null || it.category == category }

    internal suspend fun searchExercises(
        query: String,
        bodyParts: Set<String> = emptySet(),
        equipments: Set<String> = emptySet(),
        targets: Set<String> = emptySet(),
        ids: Set<String>? = null
    ) = exerciseSearch.findPage(query, if (query.isBlank()) Int.MAX_VALUE else 50) {
        (ids == null || it.id in ids) &&
            (bodyParts.isEmpty() || it.body_part in bodyParts) &&
            (equipments.isEmpty() || it.equipment in equipments) &&
            (targets.isEmpty() || it.target in targets)
    }

    /** 按大类获取食物。 */
    fun foodsByCategory(category: String): List<Food> =
        foods.filter { it.category == category }

    /** 所有食物大类（按数据量降序）。 */
    fun foodCategories(): List<Pair<String, Int>> =
        foods.groupBy { it.category }
            .map { (cat, list) -> cat to list.size }
            .sortedByDescending { it.second }

    // ---------- 收藏 ----------
    fun observeFavorites(): Flow<List<FavoriteEntity>> = database.favoriteDao().observeAll()

    fun observeIsFavorite(id: String): Flow<Boolean> = database.favoriteDao().observeIsFavorite(id)

    suspend fun toggleFavorite(id: String) {
        val dao = database.favoriteDao()
        if (dao.isFavorite(id)) dao.remove(id) else dao.add(FavoriteEntity(id))
    }

    // ---------- 最近浏览 ----------
    fun observeRecents(limit: Int = 50): Flow<List<RecentEntity>> =
        database.recentDao().observeAll(limit)

    suspend fun recordView(id: String) = database.recentDao().upsert(RecentEntity(id))

    /** 清空所有最近浏览记录 */
    suspend fun clearRecents() = database.recentDao().clear()

    /** 清空所有收藏 */
    suspend fun clearFavorites() = database.favoriteDao().clear()

    // ---------- 训练计划 ----------
    fun observePlans(): Flow<List<PlanWithItems>> = database.planDao().observePlans()

    fun observePlan(id: Long): Flow<PlanWithItems?> = database.planDao().observePlan(id)

    suspend fun createPlan(name: String, note: String = ""): Long =
        database.planDao().insertPlan(PlanEntity(name = name, note = note))

    suspend fun updatePlan(plan: PlanEntity) = database.planDao().updatePlan(plan)

    /**
     * 删除计划时同步清掉它下面的动作与日历安排。
     * 之前只删了 plans 表，plan_items / calendar_plans 变成孤儿数据，
     * 日历里会一直显示"已删除的计划"。
     */
    suspend fun deletePlan(id: Long) {
        database.withTransaction {
            database.planDao().deleteItemsByPlan(id)
            database.calendarDao().removeByPlan(id)
            database.planDao().deletePlan(id)
        }
    }

    suspend fun addItem(item: PlanItemEntity): Long = database.planDao().insertItem(item)

    suspend fun updateItemSets(id: Long, count: Int) {
        require(count in 1..30)
        database.planDao().updateItemSets(id, count)
    }

    suspend fun updateItemTarget(id: Long, target: String) =
        database.planDao().updateItemTarget(id, target)

    suspend fun restorePlanItem(item: PlanItemEntity) = database.withTransaction {
        if (database.planDao().exists(item.planId)) addItem(item)
    }

    suspend fun deleteItem(itemId: Long) = database.planDao().deleteItem(itemId)

    // ---------- 日历安排 ----------
    fun observeCalendarPlans(): Flow<List<CalendarPlanEntity>> = database.calendarDao().observeAll()

    suspend fun setCalendarPlan(dateKey: String, planId: Long) =
        database.calendarDao().upsert(CalendarPlanEntity(dateKey = dateKey, planId = planId))

    suspend fun removeCalendarPlan(dateKey: String) = database.calendarDao().remove(dateKey)

    // ---------- 食物摄入日志 ----------
    fun observeFoodLogs(dateKey: String): Flow<List<FoodLogEntity>> =
        database.foodLogDao().observeByDate(dateKey)

    /** 全部摄入记录（趋势统计用）。 */
    fun observeAllFoodLogs(): Flow<List<FoodLogEntity>> =
        database.foodLogDao().observeAll()

    /** 添加一条摄入记录：根据食物 id 与克数自动计算营养。 */
    suspend fun addFoodLog(
        food: Food,
        amountGram: Double,
        target: MealTarget
    ): Long {
        require(amountGram in 0.1..5000.0)
        val factor = amountGram / 100.0
        val entity = FoodLogEntity(
            dateKey = target.date,
            foodId = food.id,
            foodName = food.name,
            amountGram = amountGram,
            energy = food.energy * factor,
            protein = food.protein * factor,
            carbs = food.carbs * factor,
            fat = food.fat * factor,
            meal = target.meal
        )
        return database.foodLogDao().insert(entity)
    }

    /** Quick Add：只知道总热量时直接入账，不拆食材（外食场景）。 */
    suspend fun quickAddFoodLog(
        energyKcal: Double,
        name: String,
        dateKey: String,
        meal: String
    ): Long {
        MealTarget(dateKey, meal)
        require(energyKcal in 1.0..10000.0)
        val entity = FoodLogEntity(
            dateKey = dateKey,
            foodId = QUICK_ADD_FOOD_ID,
            foodName = name.ifBlank { "快速添加" },
            amountGram = 0.0,
            energy = energyKcal,
            protein = 0.0,
            carbs = 0.0,
            fat = 0.0,
            meal = meal
        )
        return database.foodLogDao().insert(entity)
    }

    /** 改一条记录的克数：能找到原食物时按每 100g 成分重算，否则按原克数等比缩放。 */
    suspend fun updateFoodLogAmount(log: FoodLogEntity, newGram: Double) {
        require(log.kind == FoodEntryKind.CatalogFood && newGram in 0.1..5000.0)
        val food = foodById(log.foodId)
        val updated = if (food != null) {
            val f = newGram / 100.0
            log.copy(
                amountGram = newGram,
                energy = food.energy * f,
                protein = food.protein * f,
                carbs = food.carbs * f,
                fat = food.fat * f
            )
        } else if (log.amountGram > 0) {
            val r = newGram / log.amountGram
            log.copy(
                amountGram = newGram,
                energy = log.energy * r,
                protein = log.protein * r,
                carbs = log.carbs * r,
                fat = log.fat * r
            )
        } else {
            log.copy(amountGram = newGram)
        }
        database.foodLogDao().update(updated)
    }

    /** 把某天某餐整组复制到目标日期的同餐（「复制昨天同餐」的实现）。返回复制条数。 */
    suspend fun copyMeal(fromDateKey: String, target: MealTarget, operationId: String): Int =
        mealBatch(operationId) {
            val dao = database.foodLogDao()
            val rows = dao.getByDateAndMeal(fromDateKey, target.meal)
            val now = System.currentTimeMillis()
            rows.forEachIndexed { idx, row ->
                dao.insert(row.copy(id = 0, dateKey = target.date, addedAt = now + idx, batchId = operationId))
            }
            rows.size
        }

    private suspend fun mealBatch(operationId: String, write: suspend () -> Int): Int =
        database.withTransaction {
            val dao = database.foodLogDao()
            dao.getOperation(operationId)?.let { return@withTransaction it.count }
            val count = write()
            dao.recordOperation(MealOperationEntity(operationId, count))
            count
        }

    suspend fun undoMealBatch(operationId: String): Int = database.withTransaction {
        val dao = database.foodLogDao()
        val count = dao.deleteBatch(operationId)
        dao.markOperationUndone(operationId)
        count
    }

    suspend fun restoreFoodLog(log: FoodLogEntity) = database.foodLogDao().insert(log)

    suspend fun editEnergyLog(log: FoodLogEntity, name: String, kcal: Double) = database.withTransaction {
        require(log.kind == FoodEntryKind.EnergyOnly && kcal in 1.0..10000.0)
        val dao = database.foodLogDao()
        dao.get(log.id)?.let { dao.update(it.copy(foodName = name.trim().ifBlank { "快速添加" }, energy = kcal)) }
    }

    suspend fun clearMeal(target: MealTarget) = database.foodLogDao().deleteMeal(target.date, target.meal)

    fun observeDayDiary(date: String): Flow<DayDiaryUiState> = combine(
        observeFoodLogs(date), database.energyTargetDao().observeAll(), observeDaySessions(date)
    ) { rows, targets, workouts ->
        DayDiaryUiState(date, rows, DailyEnergySummary(
            effectiveEnergyTarget(date, targets),
            rows.sumOf { it.energy },
            workouts.filter { it.endedAt != null }.sumOf { estimateBurnKcal(it.durationSec) }
        ))
    }

    suspend fun trackEnergyTargets(): Unit = combine(
        settings.tdee, observeProfile(), observeLatestWeight()
    ) { override, profile, weight -> effectiveTdee(override, profile, weight?.weightKg).takeIf { it > 0 } }
        .collect { saveCurrentEnergyTarget(it) }

    suspend fun refreshEnergyTarget() {
        val kcal = effectiveTdee(settings.tdee.first(), observeProfile().first(), observeLatestWeight().first()?.weightKg)
        saveCurrentEnergyTarget(kcal.takeIf { it > 0 })
    }

    private suspend fun saveCurrentEnergyTarget(kcal: Int?) = database.withTransaction {
        val dao = database.energyTargetDao()
        val today = DateKeys.today()
        if (dao.effectiveOn(today)?.kcal != kcal) dao.upsert(EnergyTargetEntity(today, kcal))
    }

    /**
     * 「最近 / 最常吃」聚合：添加食物页的默认落地内容，全部来自本地已有记录。
     * 返回 (最近吃过, 最常吃) 两组食物（已去重、剔除快速添加与库中不存在的条目）。
     */
    suspend fun recentAndFrequentFoods(): Pair<List<Food>, List<Food>> {
        val rows = database.foodLogDao().recent(300)
            .filter { it.foodId != QUICK_ADD_FOOD_ID }
        val recent = rows.mapNotNull { foodById(it.foodId) }.distinctBy { it.id }.take(20)
        val frequent = rows.groupBy { it.foodId }
            .entries.sortedByDescending { it.value.size }
            .mapNotNull { foodById(it.key) }
            .take(20)
        return recent to frequent
    }

    /** 最近的原始日志行（添加页用来预填上次的克数）。 */
    suspend fun lastFoodAmount(foodId: String): Double? = database.foodLogDao().lastFoodAmount(foodId)

    suspend fun recentFoodEntries(limit: Int = 300): List<FoodLogEntity> =
        database.foodLogDao().recent(limit)

    suspend fun removeFoodLog(id: Long) = database.foodLogDao().remove(id)

    suspend fun clearFoodLogs(dateKey: String) = database.foodLogDao().clearDate(dateKey)

    // ---------- 常用餐模板 ----------
    fun observeMealTemplates(): Flow<List<MealTemplateWithItems>> =
        database.mealTemplateDao().observeAll()

    /** 把一组日志行存为常用餐（快照克数与营养）。 */
    suspend fun saveMealTemplate(name: String, logs: List<FoodLogEntity>, operationId: String): Long = database.withTransaction {
        require(name.isNotBlank() && logs.isNotEmpty())
        require(logs.map { it.dateKey to it.meal }.distinct().size == 1)
        val dao = database.mealTemplateDao()
        dao.getByOperation(operationId)?.let { return@withTransaction it }
        val templateId = dao.insertTemplate(MealTemplateEntity(name = name, operationId = operationId))
        logs.forEach { log ->
            dao.insertItem(
                MealTemplateItemEntity(
                    templateId = templateId,
                    foodId = log.foodId,
                    foodName = log.foodName,
                    amountGram = log.amountGram,
                    energy = log.energy,
                    protein = log.protein,
                    carbs = log.carbs,
                    fat = log.fat
                )
            )
        }
        templateId
    }

    /** 应用常用餐：把模板条目整组写成目标日期某餐的日志。返回写入条数。 */
    suspend fun applyMealTemplate(
        template: MealTemplateWithItems,
        target: MealTarget,
        operationId: String
    ): Int = mealBatch(operationId) {
        val now = System.currentTimeMillis()
        template.items.forEachIndexed { idx, item ->
            database.foodLogDao().insert(
                FoodLogEntity(
                    dateKey = target.date,
                    foodId = item.foodId,
                    foodName = item.foodName,
                    amountGram = item.amountGram,
                    energy = item.energy,
                    protein = item.protein,
                    carbs = item.carbs,
                    fat = item.fat,
                    meal = target.meal,
                    addedAt = now + idx,
                    batchId = operationId
                )
            )
        }
        template.items.size
    }

    suspend fun restoreMealTemplate(template: MealTemplateWithItems) = database.withTransaction {
        val dao = database.mealTemplateDao()
        dao.insertTemplate(template.template)
        template.items.forEach { dao.insertItem(it) }
    }

    suspend fun deleteMealTemplate(id: Long) {
        database.withTransaction {
            database.mealTemplateDao().deleteItems(id)
            database.mealTemplateDao().deleteTemplate(id)
        }
    }

    // ---------- 训练会话 ----------
    fun observeSessions(): Flow<List<WorkoutSessionEntity>> =
        database.workoutDao().observeSessions()

    fun observeActiveSession(): Flow<WorkoutSessionEntity?> =
        database.workoutDao().observeActiveSession()

    fun observeSets(sessionId: Long): Flow<List<WorkoutSetEntity>> =
        database.workoutDao().observeSets(sessionId)

    /**
     * 按计划开始一次训练：建会话并按计划项预生成组记录，
     * 每组的重量/次数预填该动作上一次训练的同组数值（Previous 机制）。
     */
    suspend fun startSessionFromPlan(plan: PlanWithItems, scheduleId: String? = null): Long =
        database.withTransaction {
            val dao = database.workoutDao()
            dao.getActiveSession()?.let { return@withTransaction it.id }
            val sessionId = dao.insertSession(
                WorkoutSessionEntity(
                    planId = plan.plan.id,
                    planName = plan.plan.name,
                    dateKey = DateKeys.today(),
                    startedAt = System.currentTimeMillis(),
                    scheduleId = scheduleId
                )
            )
            plan.items.sortedBy { it.sortOrder }.forEachIndexed { order, item ->
                val seconds = parseDurationSec(item.reps)
                val mode = if (seconds > 0) SetMode.DURATION else SetMode.REPS
                val prev = dao.previousSets(item.exerciseId, sessionId, mode.name)
                val reps = RecordingNumber.integer(item.reps, 1, 999) ?: 0
                repeat(item.sets.coerceIn(1, 30)) { idx ->
                    dao.insertSet(
                        WorkoutSetEntity(
                            sessionId = sessionId,
                            exerciseId = item.exerciseId,
                            exerciseName = byId(item.exerciseId)?.displayName() ?: "未知动作",
                            setIndex = idx,
                            weightKg = prev.getOrNull(idx)?.weightKg ?: 0.0,
                            reps = reps,
                            durationSec = seconds,
                            sortOrder = order,
                            mode = mode.name
                        )
                    )
                }
            }
            sessionId
        }

    suspend fun startFreeSession(): Long = database.withTransaction {
        val dao = database.workoutDao()
        dao.getActiveSession()?.id ?: dao.insertSession(
            WorkoutSessionEntity(planName = "自由训练", dateKey = DateKeys.today(),
                startedAt = System.currentTimeMillis())
        )
    }

    suspend fun resumeParkedSession(id: Long) = database.withTransaction {
        val dao = database.workoutDao()
        if (dao.getActiveSession() == null) {
            dao.getSession(id)?.takeIf { it.parked && it.endedAt == null }?.let {
                dao.updateSession(it.copy(parked = false, pausedAt = it.pausedAt ?: it.startedAt))
            }
        }
    }

    suspend fun addExerciseToSession(sessionId: Long, exerciseId: String, mode: SetMode = SetMode.REPS) =
        database.withTransaction {
            val dao = database.workoutDao()
            if (dao.getActiveSession()?.id != sessionId) return@withTransaction
            val order = (dao.getSets(sessionId).maxOfOrNull { it.sortOrder } ?: -1) + 1
            val prev = dao.previousSets(exerciseId, sessionId, mode.name)
            repeat(3) { idx ->
                val p = prev.getOrNull(idx) ?: prev.lastOrNull()
                dao.insertSet(
                    WorkoutSetEntity(
                        sessionId = sessionId,
                        exerciseId = exerciseId,
                        exerciseName = byId(exerciseId)?.displayName() ?: "未知动作",
                        setIndex = idx,
                        weightKg = p?.weightKg ?: 0.0,
                        reps = if (mode == SetMode.REPS) p?.reps ?: 12 else 0,
                        durationSec = if (mode == SetMode.DURATION) p?.durationSec ?: 30 else 0,
                        sortOrder = order, mode = mode.name
                    )
                )
            }
        }

    suspend fun addSetToExercise(sessionId: Long, instanceId: Int) = database.withTransaction {
        val dao = database.workoutDao()
        if (dao.getActiveSession()?.id != sessionId) return@withTransaction
        val sets = dao.getSets(sessionId).filter { it.exerciseInstanceId == instanceId }
        val last = sets.maxByOrNull { it.setIndex } ?: return@withTransaction
        if (sets.size < 30) dao.insertSet(
            last.copy(id = 0, setIndex = last.setIndex + 1, done = false, timerStartedAt = null)
        )
    }

    suspend fun editSet(sessionId: Long, id: Long, field: SetField, value: Double) = database.withTransaction {
        val dao = database.workoutDao()
        if (dao.getActiveSession()?.id != sessionId || dao.getSet(id)?.sessionId != sessionId) return@withTransaction
        when (field) {
            SetField.WEIGHT -> dao.updateWeight(id, value)
            SetField.REPS -> dao.updateReps(id, value.toInt())
            SetField.DURATION -> dao.updateDuration(id, value.toInt())
        }
    }

    suspend fun toggleSetTimer(sessionId: Long, id: Long) = database.withTransaction {
        val dao = database.workoutDao()
        val set = dao.getSet(id) ?: return@withTransaction
        if (dao.getActiveSession()?.id != sessionId || set.sessionId != sessionId ||
            set.mode != SetMode.DURATION.name || set.done) return@withTransaction
        val now = System.currentTimeMillis()
        val start = set.timerStartedAt
        if (start == null) dao.updateSetTimer(id, now)
        else {
            dao.updateDuration(id, ((now - start) / 1000).coerceIn(1, 3600).toInt())
            dao.updateSetTimer(id, null)
        }
    }

    suspend fun setDone(sessionId: Long, id: Long, done: Boolean, restSeconds: Int): Boolean =
        database.withTransaction {
            val dao = database.workoutDao()
            val session = dao.getActiveSession()?.takeIf { it.id == sessionId } ?: return@withTransaction false
            val set = dao.getSet(id)?.takeIf { it.sessionId == sessionId } ?: return@withTransaction false
            if (set.done == done) return@withTransaction true
            if (done && (!set.canComplete() || set.timerStartedAt != null)) return@withTransaction false
            dao.updateDone(id, done)
            if (done) dao.updateSession(session.copy(restEndAt = System.currentTimeMillis() + restSeconds * 1000L))
            true
        }

    suspend fun removeSet(sessionId: Long, id: Long) = database.withTransaction {
        val dao = database.workoutDao()
        if (dao.getActiveSession()?.id == sessionId && dao.getSet(id)?.sessionId == sessionId) dao.deleteSet(id)
    }

    suspend fun removeExerciseFromSession(sessionId: Long, instanceId: Int): List<WorkoutSetEntity> =
        database.withTransaction {
            val dao = database.workoutDao()
            if (dao.getActiveSession()?.id != sessionId) return@withTransaction emptyList()
            val rows = dao.getSets(sessionId).filter { it.exerciseInstanceId == instanceId }
            dao.deleteSetsByExercise(sessionId, instanceId)
            rows
        }

    suspend fun restoreExercise(sessionId: Long, rows: List<WorkoutSetEntity>) = database.withTransaction {
        val dao = database.workoutDao()
        if (dao.getActiveSession()?.id != sessionId || rows.isEmpty()) return@withTransaction
        val existing = dao.getSets(sessionId)
        val old = rows.first().exerciseInstanceId
        val instance = if (existing.none { it.exerciseInstanceId == old }) old
            else (existing.maxOfOrNull { it.exerciseInstanceId } ?: -1) + 1
        rows.forEach { dao.insertSet(it.copy(exerciseInstanceId = instance)) }
    }

    suspend fun previousSets(exerciseId: String, sessionId: Long, mode: String) =
        database.workoutDao().previousSets(exerciseId, sessionId, mode)

    suspend fun sessionSets(sessionId: Long): List<WorkoutSetEntity> =
        database.workoutDao().getSets(sessionId)

    suspend fun changeActiveSession(id: Long, edit: (WorkoutSessionEntity, Long) -> WorkoutSessionEntity) =
        database.withTransaction {
            val dao = database.workoutDao()
            dao.getActiveSession()?.takeIf { it.id == id }?.let {
                dao.updateSession(edit(it, System.currentTimeMillis()))
            }
        }

    data class FinishedWorkout(val session: WorkoutSessionEntity, val sets: List<WorkoutSetEntity>)

    suspend fun finishSession(id: Long): FinishedWorkout? = database.withTransaction {
        val dao = database.workoutDao()
        val session = dao.getActiveSession()?.takeIf { it.id == id } ?: return@withTransaction null
        val sets = dao.getSets(id)
        if (sets.none { it.done } || sets.any { it.done && !it.canComplete() }) return@withTransaction null
        val records = buildList {
            sets.filter { it.done && it.canComplete() }.groupBy { it.exerciseId to it.mode }
                .forEach { (key, rows) ->
                    val timed = key.second == SetMode.DURATION.name
                    val score = rows.maxOf { if (timed) it.durationSec.toDouble() else it.weightKg }
                    val old = if (timed) dao.bestDurationBefore(key.first, id)?.toDouble()
                        else dao.bestWeightBefore(key.first, id)
                    if (old == null || score > old) {
                        val kind = if (old == null) "首次基准" else "新 PR"
                        val value = if (timed) "${score.toInt()} 秒" else if (score == 0.0) "自重" else "${score} kg"
                        add("${rows.first().exerciseName} $kind $value")
                    }
                }
        }
        val now = System.currentTimeMillis()
        val finished = session.copy(
            endedAt = now, durationSec = session.elapsedSeconds(now),
            restEndAt = null, records = records.joinToString("\n")
        )
        dao.updateSession(finished)
        FinishedWorkout(finished, sets)
    }

    suspend fun discardActiveSession(id: Long): Boolean = database.withTransaction {
        if (database.workoutDao().getActiveSession()?.id != id) return@withTransaction false
        deleteSession(id)
        true
    }

    suspend fun deleteSession(id: Long) {
        database.withTransaction {
            database.workoutDao().deleteSetsBySession(id)
            database.workoutDao().deleteSession(id)
        }
    }

    suspend fun saveSessionAsPlan(session: WorkoutSessionEntity, name: String): Long =
        database.withTransaction {
            val rows = database.workoutDao().getSets(session.id).filter { it.done && it.canComplete() }
            require(rows.isNotEmpty())
            val planId = createPlan(name)
            var order = 0
            rows.groupBy { it.exerciseInstanceId }.values.forEach { sets ->
                sets.sortedBy { it.setIndex }.fold(mutableListOf<Pair<String, Int>>()) { targets, set ->
                    val target = if (set.mode == SetMode.DURATION.name) "${set.durationSec}秒" else set.reps.toString()
                    if (targets.lastOrNull()?.first == target) {
                        val last = targets.removeAt(targets.lastIndex)
                        targets.add(target to last.second + 1)
                    } else targets.add(target to 1)
                    targets
                }.forEach { (target, count) ->
                    addItem(PlanItemEntity(planId = planId, exerciseId = sets.first().exerciseId,
                        sets = count, reps = target, sortOrder = order++))
                }
            }
            planId
        }

    // ---------- 体重 ----------
    fun observeDaySessions(date: String) = database.workoutDao().observeDaySessions(date)

    fun observeCompletedSessions(from: String, through: String) =
        database.workoutDao().observeCompletedSessions(from, through)

    fun observeDailyIntake(from: String, through: String) =
        database.foodLogDao().observeDailyIntake(from, through)

    fun observeWeightWindow(from: String, through: String) =
        database.weightDao().observeWindow(from, through)

    fun observeLatestWeightPair() = database.weightDao().observeLatestPair()

    fun observeWeightOn(date: String) = database.weightDao().observeOn(date)

    fun observeWeights(): Flow<List<WeightLogEntity>> = database.weightDao().observeAll()

    fun observeLatestWeight(): Flow<WeightLogEntity?> = database.weightDao().observeLatest()

    suspend fun setWeight(dateKey: String, weightKg: Double) =
        database.weightDao().upsert(WeightLogEntity(dateKey = dateKey, weightKg = weightKg))

    suspend fun removeWeight(dateKey: String) = database.weightDao().remove(dateKey)

    // ---------- 个人档案 ----------
    fun observeProfile(): Flow<ProfileEntity?> = database.profileDao().observe()

    suspend fun saveProfile(profile: ProfileEntity) = database.profileDao().upsert(profile)

    // ---------- 计划模板 ----------

    fun planTemplates(): List<PlanTemplate> = planTemplates

    fun planTemplateById(id: String): PlanTemplate? = planTemplates.firstOrNull { it.id == id }

    /**
     * 套用计划模板：按训练日各新建一个计划（多日模板命名为「模板名 · 日名」），
     * 返回新建的计划数量。套用后是普通计划，可自由改名、改动作、排日历。
     */
    suspend fun applyPlanTemplate(template: PlanTemplate): Int = database.withTransaction {
        var created = 0
        for (day in template.days) {
            val planName = if (template.days.size > 1) {
                "${template.title} · ${day.name}"
            } else {
                template.title
            }
            val planId = createPlan(planName, template.desc)
            day.items.forEachIndexed { index, ti ->
                addItem(
                    PlanItemEntity(
                        planId = planId,
                        exerciseId = ti.exerciseId,
                        sets = ti.sets,
                        reps = ti.reps,
                        sortOrder = index
                    )
                )
            }
            created++
        }
        created
    }

    // ---------- 食谱 ----------

    fun recipes(): List<Recipe> = recipes

    fun recipeById(id: String): Recipe? = recipeByIdMap[id]

    /** 全部食谱（内置 + 用户自建）：UI 统一订阅这个流，自建增删改会实时刷新。 */
    fun observeAllRecipes(): Flow<List<Recipe>> =
        combine(database.userRecipeDao().observeAll(), catalogs) { userList, _ ->
            recipes + userList.map { it.toRecipe() }
        }

    internal fun observeRecipeSearch(): Flow<List<IndexedSearchRow<Recipe>>> =
        combine(
            database.userRecipeDao().observeAll().map { rows -> rows.map { it.toRecipe() }.recipeIndex() },
            catalogs.map { it[Catalog.Recipes] }.distinctUntilChanged()
        ) { user, _ -> recipeSearch + user }.flowOn(Dispatchers.Default)

    private fun UserRecipeWithItems.toRecipe(): Recipe = Recipe(
        id = "user_${recipe.id}",
        title = recipe.title,
        category = recipe.category,
        minutes = recipe.minutes,
        tags = recipe.tags.split(",").map { it.trim() }.filter { it.isNotEmpty() },
        ingredients = items.sortedBy { it.sortOrder }
            .map { RecipeIngredient(it.foodId, it.gram, it.note) },
        steps = recipe.steps.split("\n").map { it.trim() }.filter { it.isNotEmpty() },
        editable = true
    )

    /** 保存用户食谱：id 形如 user_N 时更新（含整表替换食材），否则新建。返回数据库 id。 */
    suspend fun saveUserRecipe(recipe: Recipe): RecipeSaveResult {
        if (recipe.title.isBlank() || recipe.ingredients.isEmpty() ||
            recipe.ingredients.any { it.gram !in 0.1..5000.0 || foodById(it.foodId) == null })
            return RecipeSaveResult.ValidationFailed
        return try {
            database.withTransaction { writeRecipe(recipe) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.e("FitnessRepository", "Recipe save failed", error)
            RecipeSaveResult.WriteFailed
        }
    }

    private suspend fun writeRecipe(recipe: Recipe): RecipeSaveResult {
        val dao = database.userRecipeDao()
        val tagsJoined = recipe.tags.joinToString(",")
        val stepsJoined = recipe.steps.joinToString("\n")
        val dbId = if (recipe.id.startsWith("user_")) {
            val id = recipe.id.removePrefix("user_").toLongOrNull() ?: return RecipeSaveResult.Missing
            val existing = dao.getRecipe(id) ?: return RecipeSaveResult.Missing
            dao.updateRecipe(
                existing.copy(
                    title = recipe.title,
                    category = recipe.category,
                    minutes = recipe.minutes,
                    tags = tagsJoined,
                    steps = stepsJoined
                )
            )
            dao.deleteItems(id)
            id
        } else {
            dao.insertRecipe(
                UserRecipeEntity(
                    title = recipe.title,
                    category = recipe.category,
                    minutes = recipe.minutes,
                    tags = tagsJoined,
                    steps = stepsJoined
                )
            )
        }
        recipe.ingredients.forEachIndexed { index, ing ->
            dao.insertItem(
                UserRecipeItemEntity(
                    recipeId = dbId,
                    foodId = ing.foodId,
                    gram = ing.gram,
                    note = ing.note,
                    sortOrder = index
                )
            )
        }
        return RecipeSaveResult.Saved(dbId)
    }

    /** 删除用户自建食谱（内置食谱 id 不以 user_ 开头，调用无副作用）。 */
    suspend fun deleteUserRecipe(recipe: Recipe) {
        if (!recipe.id.startsWith("user_")) return
        val dao = database.userRecipeDao()
        val id = recipe.id.removePrefix("user_").toLong()
        dao.deleteItems(id)
        dao.deleteRecipe(id)
    }

    /** 食谱营养汇总：逐食材查食物库，按克数与倍数加总（与食物日志同一口径）。 */
    fun recipeNutrition(recipe: Recipe, scale: Double = 1.0): NutritionTotals {
        var energy = 0.0
        var protein = 0.0
        var carbs = 0.0
        var fat = 0.0
        for (ing in recipe.ingredients) {
            val food = foodById(ing.foodId) ?: continue
            val f = ing.gram * scale / 100.0
            energy += food.energy * f
            protein += food.protein * f
            carbs += food.carbs * f
            fat += food.fat * f
        }
        return NutritionTotals(energy, protein, carbs, fat)
    }

    suspend fun addRecipeToDate(recipe: Recipe, scale: Double, target: MealTarget, operationId: String): Int =
        mealBatch(operationId) {
            require(recipe.ingredients.isNotEmpty()) { "食谱没有食材" }
            val rows = recipe.ingredients.map { ingredient ->
                val food = requireNotNull(foodById(ingredient.foodId)) { "缺少食材：${ingredient.foodId}" }
                val grams = ingredient.gram * scale
                require(grams in 0.1..5000.0) { "食材重量超出范围" }
                val factor = grams / 100
                FoodLogEntity(
                    dateKey = target.date, meal = target.meal, foodId = food.id, foodName = food.name,
                    amountGram = grams, energy = food.energy * factor, protein = food.protein * factor,
                    carbs = food.carbs * factor, fat = food.fat * factor, batchId = operationId
                )
            }
            val now = System.currentTimeMillis()
            rows.forEachIndexed { index, row -> database.foodLogDao().insert(row.copy(addedAt = now + index)) }
            rows.size
        }

    companion object {
        /** 快速添加（只填热量）记录的 foodId 标记，不对应食物库中的真实食物。 */
        const val QUICK_ADD_FOOD_ID = "quick_add"

        /** 计划项 reps 里的计时写法（「40秒」「2分钟」「1分30秒」）解析为秒；不是计时写法返回 0。 */
        fun parseDurationSec(reps: String): Int {
            val s = reps.trim()
            if (!s.contains('秒') && !s.contains('分')) return 0
            val min = Regex("""(\d+)\s*分""").find(s)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val sec = Regex("""(\d+)\s*秒""").find(s)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            return min * 60 + sec
        }
    }
}
