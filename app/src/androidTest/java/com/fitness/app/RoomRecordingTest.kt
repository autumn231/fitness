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

    private fun verifyMigration(version: Int) = runBlocking {
        withDatabase { name ->
            fixture(name, version).close()
            AppDatabase.builder(context, name).build().useDatabase { db ->
                val log = db.foodLogDao().observeByDate("2026-01-01").first().single()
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
                    assertEquals(if (version == 6) SetMode.DURATION.name else SetMode.REPS.name, old.mode)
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
