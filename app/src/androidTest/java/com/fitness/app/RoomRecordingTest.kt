package com.fitness.app

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fitness.app.data.*
import com.fitness.app.data.local.*
import com.fitness.app.data.prefs.SettingsDataStore
import com.fitness.app.data.model.Recipe
import com.fitness.app.data.model.RecipeIngredient
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RoomRecordingTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun upgradeV3() = verifyMigration(3)
    @Test fun upgradeV4() = verifyMigration(4)
    @Test fun upgradeV5() = verifyMigration(5)
    @Test fun upgradeV6() = verifyMigration(6)
    @Test fun upgradeV7() = verifyMigration(7)

    @Test fun migration7To8PreservesEveryTableAndUsesIndexes() = runBlocking {
        withDatabase { name ->
            val before = fixture(name, 7).use { snapshot(it.readableDatabase) }
            assertTrue("Every v7 application table should contain fixture data",
                before.filterKeys { !it.startsWith("sqlite_") }.values.all { it.isNotEmpty() })
            AppDatabase.builder(context, name).build().useDatabase { room ->
                withContext(Dispatchers.IO) {
                    val db = room.openHelper.writableDatabase
                    assertEquals(8, db.version)
                    assertEquals(before, snapshot(db))
                    assertIndexUsed(db, "index_food_logs_dateKey_meal_addedAt",
                        "SELECT * FROM food_logs WHERE dateKey = '2026-01-01' AND meal = '加餐' ORDER BY addedAt")
                    assertIndexUsed(db, "index_workout_sessions_dateKey_endedAt",
                        "SELECT * FROM workout_sessions WHERE dateKey = '2026-01-01' AND endedAt IS NOT NULL")
                    assertIndexUsed(db, "index_workout_sets_sessionId_sortOrder_setIndex",
                        "SELECT * FROM workout_sets WHERE sessionId = 1 ORDER BY sortOrder, setIndex")
                }
                assertEquals(listOf(DailyIntake("2026-01-01", 42.5)),
                    room.foodLogDao().observeDailyIntake("2026-01-01", "2026-06-29").first())
                assertEquals(71.25, room.weightDao().observeOn("2026-01-01").first()!!.weightKg, 0.0)
                assertEquals(2L, room.workoutDao().getActiveSession()!!.id)
            }
        }
    }

    private fun snapshot(db: SupportSQLiteDatabase): Map<String, List<List<String?>>> {
        val tables = db.query("""
            SELECT name FROM sqlite_master
            WHERE type = 'table' AND name NOT IN ('room_master_table', 'android_metadata')
            ORDER BY name
        """.trimIndent()).use { rows ->
            buildList { while (rows.moveToNext()) add(rows.getString(0)) }
        }
        return tables.associateWith { table ->
            db.query("SELECT * FROM `$table` ORDER BY rowid").use { rows ->
                buildList {
                    while (rows.moveToNext()) add((0 until rows.columnCount).map { rows.getString(it) })
                }
            }
        }
    }

    private fun assertIndexUsed(db: SupportSQLiteDatabase, index: String, sql: String) {
        val plan = db.query("EXPLAIN QUERY PLAN $sql").use { rows ->
            buildList { while (rows.moveToNext()) add(rows.getString(3)) }
        }
        assertTrue("$index was not used: $plan", plan.any { index in it })
    }

    private fun verifyMigration(version: Int) = runBlocking {
        withDatabase { name ->
            fixture(name, version).close()
            AppDatabase.builder(context, name).build().useDatabase { db ->
                val log = db.foodLogDao().observeByDate("2026-01-01").first().single { it.id == 1L }
                assertEquals(40.0, log.energy, 0.0)
                assertEquals("加餐", log.meal)
                assertEquals(7L, db.planDao().observePlans().first().single().plan.id)
                if (version >= 4) {
                    val sessions = db.workoutDao().observeSessions().first()
                    assertEquals(setOf(1L, 2L), sessions.map { it.id }.toSet())
                    assertTrue(sessions.single { it.id == 1L }.parked)
                    assertEquals(2L, db.workoutDao().getActiveSession()!!.id)
                    val old = db.workoutDao().getSets(1).single()
                    assertEquals(42.0, old.weightKg, 0.0)
                    assertEquals(3, old.exerciseInstanceId)
                    assertEquals(if (version >= 6) SetMode.DURATION.name else SetMode.REPS.name, old.mode)
                }
            }
        }
    }

    @Test fun unsupportedVersionPreservesOriginalDatabase() = runBlocking<Unit> {
        withDatabase { name ->
            fixture(name, 2).close()
            withContext(Dispatchers.IO) {
                AppDatabase.builder(context, name).build().useDatabase { db ->
                    assertThrows(IllegalStateException::class.java) { db.openHelper.writableDatabase }
                }
            }
            fixture(name, 2).use { helper ->
                helper.readableDatabase.query("SELECT foodName, energy FROM food_logs").use {
                    assertTrue(it.moveToFirst())
                    assertEquals("原始记录", it.getString(0))
                    assertEquals(40.0, it.getDouble(1), 0.0)
                }
            }
        }
    }

    @Test fun concurrentStartFieldWritesAndCompletionAreConsistent() = runBlocking {
        withDatabase { name ->
            AppDatabase.builder(context, name).build().useDatabase { db ->
                val repo = ExerciseRepository(context, db, SettingsDataStore(context))
                val id = coroutineScope { List(12) { async(Dispatchers.IO) { repo.startFreeSession() } }.awaitAll().distinct().single() }
                assertNull(repo.finishSession(id))
                val dao = db.workoutDao()
                try {
                    dao.insertSession(WorkoutSessionEntity(dateKey = "2026-01-01", startedAt = 20))
                    fail("数据库必须拒绝第二个活跃会话")
                } catch (expected: SQLiteConstraintException) {
                    assertEquals(id, dao.getActiveSession()!!.id)
                }
                val set = dao.insertSet(WorkoutSetEntity(sessionId = id, exerciseId = "a", exerciseName = "划船", setIndex = 0))
                val sameExercise = dao.insertSet(WorkoutSetEntity(sessionId = id, exerciseId = "a", exerciseName = "划船",
                    setIndex = 0, exerciseInstanceId = 10, mode = SetMode.DURATION.name))
                coroutineScope {
                    launch { repo.editSet(id, set, SetField.WEIGHT, 37.5) }
                    launch { repo.editSet(id, set, SetField.REPS, 8.0) }
                    launch { repo.editSet(id, sameExercise, SetField.DURATION, 60.0) }
                }
                assertTrue(repo.setDone(id, set, true, 90))
                assertTrue(repo.setDone(id, set, true, 90))
                val done = repo.finishSession(id)!!
                assertEquals(37.5, done.sets.single { it.id == set }.weightKg, 0.0)
                assertEquals(8, done.sets.single { it.id == set }.reps)
                assertEquals(60, done.sets.single { it.id == sameExercise }.durationSec)
                assertEquals(1, done.sets.count { it.done })
                assertNull(dao.getActiveSession())
            }
        }
    }

    @Test fun mealCopyRollsBackAndRetryIsIdempotentOnExplicitDate() = runBlocking {
        withDatabase { name ->
            AppDatabase.builder(context, name).build().useDatabase { db ->
                val repo = ExerciseRepository(context, db, SettingsDataStore(context))
                val target = MealTarget("2026-02-01", "午餐")
                repo.quickAddFoodLog(220.0, "第一条", "2026-01-31", target.meal)
                repo.quickAddFoodLog(350.0, "第二条", "2026-01-31", target.meal)
                db.withTransaction {
                    db.openHelper.writableDatabase.execSQL("""
                        CREATE TRIGGER fail_second BEFORE INSERT ON food_logs
                        WHEN NEW.dateKey = '2026-02-01' AND NEW.foodName = '第二条'
                        BEGIN SELECT RAISE(ABORT, 'fixture failure'); END
                    """.trimIndent())
                }
                try {
                    repo.copyMeal("2026-01-31", target, "copy")
                    fail("故障注入必须使整批失败")
                } catch (expected: SQLiteConstraintException) {
                    assertTrue(db.foodLogDao().getByDateAndMeal(target.date, target.meal).isEmpty())
                    assertNull(db.foodLogDao().getOperation("copy"))
                }
                db.withTransaction { db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_second") }
                val counts = coroutineScope {
                    List(4) { async { repo.copyMeal("2026-01-31", target, "copy") } }.awaitAll()
                }
                assertEquals(listOf(2, 2, 2, 2), counts)
                val rows = db.foodLogDao().getByDateAndMeal(target.date, target.meal)
                assertEquals(2, rows.size)
                assertTrue(rows.all { it.kind == FoodEntryKind.EnergyOnly && it.batchId == "copy" })
                assertEquals(2, repo.undoMealBatch("copy"))
                assertEquals(0, repo.copyMeal("2026-01-31", target, "copy"))
                assertTrue(db.foodLogDao().getByDateAndMeal(target.date, target.meal).isEmpty())
            }
        }
    }

    @Test fun templatesReplayOnceAndMissingRecipeDoesNotWrite() = runBlocking {
        withDatabase { name ->
            AppDatabase.builder(context, name).build().useDatabase { db ->
                val repo = ExerciseRepository(context, db, SettingsDataStore(context))
                val source = MealTarget("2026-03-01", "早餐")
                val target = MealTarget("2026-02-28", "晚餐")
                repo.quickAddFoodLog(200.0, "仅热量", source.date, source.meal)
                val rows = db.foodLogDao().getByDateAndMeal(source.date, source.meal)
                val first = repo.saveMealTemplate("保存早餐", rows, "save-template")
                assertEquals(first, repo.saveMealTemplate("保存早餐", rows, "save-template"))
                val template = repo.observeMealTemplates().first().single()
                assertEquals(1, repo.applyMealTemplate(template, target, "apply-template"))
                assertEquals(1, repo.applyMealTemplate(template, target, "apply-template"))
                assertEquals(FoodEntryKind.EnergyOnly,
                    db.foodLogDao().getByDateAndMeal(target.date, target.meal).single().kind)
                val missing = Recipe(id = "fixture", title = "缺少食材",
                    ingredients = listOf(RecipeIngredient("missing-fixture", 100.0)))
                try {
                    repo.addRecipeToDate(missing, 1.0, target, "missing-recipe")
                    fail("缺少食材时必须明确失败")
                } catch (expected: IllegalArgumentException) {
                    assertTrue(expected.message.orEmpty().contains("missing-fixture"))
                }
                assertNull(db.foodLogDao().getOperation("missing-recipe"))
                assertEquals(1, db.foodLogDao().getByDateAndMeal(target.date, target.meal).size)
                assertEquals(1, repo.undoMealBatch("apply-template"))
                assertTrue(db.foodLogDao().getByDateAndMeal(target.date, target.meal).isEmpty())
            }
        }
    }

    private inline fun <T> AppDatabase.useDatabase(block: (AppDatabase) -> T): T =
        try {
            block(this)
        } finally {
            close()
        }

    private suspend fun withDatabase(test: suspend (String) -> Unit) {
        val name = "audit-${UUID.randomUUID()}.db"
        try {
            test(name)
        } finally {
            context.deleteDatabase(name)
        }
    }

    // Layout of the version 3 tables, before meal and training were introduced.
    private fun fixture(name: String, version: Int): SupportSQLiteOpenHelper {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE favorites (exerciseId TEXT NOT NULL PRIMARY KEY, addedAt INTEGER NOT NULL)")
                        db.execSQL("CREATE TABLE recents (exerciseId TEXT NOT NULL PRIMARY KEY, viewedAt INTEGER NOT NULL)")
                        db.execSQL("CREATE TABLE plans (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, note TEXT NOT NULL, createdAt INTEGER NOT NULL)")
                        db.execSQL("CREATE TABLE plan_items (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, planId INTEGER NOT NULL, exerciseId TEXT NOT NULL, sets INTEGER NOT NULL, reps TEXT NOT NULL, sortOrder INTEGER NOT NULL)")
                        db.execSQL("CREATE TABLE calendar_plans (dateKey TEXT NOT NULL PRIMARY KEY, planId INTEGER NOT NULL, createdAt INTEGER NOT NULL)")
                        db.execSQL("CREATE TABLE food_logs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, dateKey TEXT NOT NULL, foodId TEXT NOT NULL, foodName TEXT NOT NULL, amountGram REAL NOT NULL, energy REAL NOT NULL, protein REAL NOT NULL, carbs REAL NOT NULL, fat REAL NOT NULL, addedAt INTEGER NOT NULL)")
                        db.execSQL("INSERT INTO plans VALUES (7, '旧计划', '', 1)")
                        db.execSQL("INSERT INTO food_logs VALUES (1, '2026-01-01', 'apple', '原始记录', 60, 40, 0, 10, 0, 1)")
                        if (version >= 4) {
                            AppDatabase.MIGRATION_3_4.migrate(db)
                            if (version >= 5) AppDatabase.MIGRATION_4_5.migrate(db)
                            db.execSQL("INSERT INTO workout_sessions VALUES (1, 7, '旧计划', '2026-01-01', 1000, NULL, 0)")
                            db.execSQL("INSERT INTO workout_sessions VALUES (2, NULL, '', '2026-01-02', 2000, NULL, 0)")
                            db.execSQL("INSERT INTO workout_sets VALUES (1, 1, 'row', '划船', 0, 42, 8, 1, 3)")
                        }
                        if (version >= 6) {
                            AppDatabase.MIGRATION_5_6.migrate(db)
                            db.execSQL("UPDATE workout_sets SET durationSec = 60")
                        }
                        if (version >= 7) {
                            AppDatabase.MIGRATION_6_7.migrate(db)
                            db.execSQL("INSERT INTO weight_logs VALUES ('2026-01-01', 71.25, 42)")
                            db.execSQL("INSERT INTO user_profile VALUES (1, 'F', 1990, 170, 1.375)")
                            db.execSQL("INSERT INTO energy_targets VALUES ('2026-01-01', 1850)")
                            db.execSQL("INSERT INTO meal_operations VALUES ('batch', 1)")
                            db.execSQL("INSERT INTO meal_templates (id, name, createdAt, operationId) VALUES (1, '常用加餐', 4, 'batch')")
                            db.execSQL("""
                                INSERT INTO meal_template_items (id, templateId, foodId, foodName,
                                    amountGram, energy, protein, carbs, fat)
                                VALUES (1, 1, 'apple', '苹果', 60, 40, 0, 10, 0)
                            """.trimIndent())
                            db.execSQL("INSERT INTO favorites VALUES ('row', 2)")
                            db.execSQL("INSERT INTO recents VALUES ('row', 3)")
                            db.execSQL("INSERT INTO plan_items VALUES (1, 7, 'row', 3, '8', 0)")
                            db.execSQL("INSERT INTO calendar_plans VALUES ('2026-01-02', 7, 2)")
                            db.execSQL("INSERT INTO user_recipes VALUES (1, '苹果', '', 1, '', '', 2)")
                            db.execSQL("INSERT INTO user_recipe_items VALUES (1, 1, 'apple', 33, '', 0)")
                            db.execSQL("""
                                INSERT INTO food_logs (dateKey, foodId, foodName, amountGram, energy,
                                    protein, carbs, fat, addedAt, meal, batchId)
                                VALUES ('2026-01-01', 'quick_add', '今日追加', 0, 2.5, 0, 0, 0, 2, '加餐', 'batch'),
                                       ('2025-12-31', 'quick_add', '窗口外', 0, 90, 0, 0, 0, 3, '加餐', NULL),
                                       ('2026-06-30', 'quick_add', '未来', 0, 90, 0, 0, 0, 4, '加餐', NULL)
                            """.trimIndent())
                        }
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                        error("Fixture version changed unexpectedly")
                    }
                }).build()
        )
        helper.writableDatabase
        return helper
    }
}
