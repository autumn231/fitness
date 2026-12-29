package com.fitness.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        FavoriteEntity::class,
        RecentEntity::class,
        PlanEntity::class,
        PlanItemEntity::class,
        CalendarPlanEntity::class,
        FoodLogEntity::class,
        MealTemplateEntity::class,
        MealTemplateItemEntity::class,
        WorkoutSessionEntity::class,
        WorkoutSetEntity::class,
        WeightLogEntity::class,
        ProfileEntity::class,
        UserRecipeEntity::class,
        UserRecipeItemEntity::class,
        EnergyTargetEntity::class,
        MealOperationEntity::class
    ],
    version = 8,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun favoriteDao(): FavoriteDao
    abstract fun recentDao(): RecentDao
    abstract fun planDao(): PlanDao
    abstract fun calendarDao(): CalendarDao
    abstract fun foodLogDao(): FoodLogDao
    abstract fun mealTemplateDao(): MealTemplateDao
    abstract fun workoutDao(): WorkoutDao
    abstract fun weightDao(): WeightDao
    abstract fun profileDao(): ProfileDao
    abstract fun userRecipeDao(): UserRecipeDao

    abstract fun energyTargetDao(): EnergyTargetDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * v3 → v4：食物日志加餐次列；新增常用餐、训练会话/组记录、体重、个人档案五张表。
         * 全部为加列/建新表，用户已有的计划与记录原样保留。
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `food_logs` ADD COLUMN `meal` TEXT NOT NULL DEFAULT '加餐'")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `meal_templates` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `meal_template_items` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`templateId` INTEGER NOT NULL, " +
                        "`foodId` TEXT NOT NULL, " +
                        "`foodName` TEXT NOT NULL, " +
                        "`amountGram` REAL NOT NULL, " +
                        "`energy` REAL NOT NULL, " +
                        "`protein` REAL NOT NULL, " +
                        "`carbs` REAL NOT NULL, " +
                        "`fat` REAL NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `workout_sessions` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`planId` INTEGER, " +
                        "`planName` TEXT NOT NULL, " +
                        "`dateKey` TEXT NOT NULL, " +
                        "`startedAt` INTEGER NOT NULL, " +
                        "`endedAt` INTEGER, " +
                        "`durationSec` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `workout_sets` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`sessionId` INTEGER NOT NULL, " +
                        "`exerciseId` TEXT NOT NULL, " +
                        "`exerciseName` TEXT NOT NULL, " +
                        "`setIndex` INTEGER NOT NULL, " +
                        "`weightKg` REAL NOT NULL, " +
                        "`reps` INTEGER NOT NULL, " +
                        "`done` INTEGER NOT NULL, " +
                        "`sortOrder` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `weight_logs` (" +
                        "`dateKey` TEXT NOT NULL, " +
                        "`weightKg` REAL NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`dateKey`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `user_profile` (" +
                        "`id` INTEGER NOT NULL, " +
                        "`sex` TEXT NOT NULL, " +
                        "`birthYear` INTEGER NOT NULL, " +
                        "`heightCm` REAL NOT NULL, " +
                        "`activityFactor` REAL NOT NULL, " +
                        "PRIMARY KEY(`id`))"
                )
            }
        }

        /** v4 → v5：新增用户自建食谱两张表，其余数据不动。 */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `user_recipes` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`category` TEXT NOT NULL, " +
                        "`minutes` INTEGER NOT NULL, " +
                        "`tags` TEXT NOT NULL, " +
                        "`steps` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `user_recipe_items` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`recipeId` INTEGER NOT NULL, " +
                        "`foodId` TEXT NOT NULL, " +
                        "`gram` REAL NOT NULL, " +
                        "`note` TEXT NOT NULL, " +
                        "`sortOrder` INTEGER NOT NULL)"
                )
            }
        }

        /** v5 → v6：训练组加 durationSec 列（计时类动作的目标秒数），其余数据不动。 */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `workout_sets` ADD COLUMN `durationSec` INTEGER NOT NULL DEFAULT 0")
            }
        }

        // Room validates the indexed column and uniqueness. The predicate is
        // installed explicitly because Room 2.6 does not model partial indexes.
        private fun installActiveIndex(db: SupportSQLiteDatabase) {
            db.execSQL("DROP INDEX IF EXISTS index_workout_sessions_activeGuard")
            db.execSQL(
                "CREATE UNIQUE INDEX index_workout_sessions_activeGuard " +
                    "ON workout_sessions(activeGuard) WHERE endedAt IS NULL AND parked = 0"
            )
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE food_logs ADD COLUMN batchId TEXT")
                db.execSQL("ALTER TABLE meal_templates ADD COLUMN operationId TEXT")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN scheduleId TEXT")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN pausedAt INTEGER")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN pausedMillis INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN restEndAt INTEGER")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN parked INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN activeGuard INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN records TEXT NOT NULL DEFAULT ''")
                db.execSQL("""
                    UPDATE workout_sessions SET parked = 1
                    WHERE endedAt IS NULL AND id != (
                      SELECT id FROM workout_sessions WHERE endedAt IS NULL
                      ORDER BY startedAt DESC, id DESC LIMIT 1
                    )
                """.trimIndent())
                installActiveIndex(db)
                db.execSQL("ALTER TABLE workout_sets ADD COLUMN exerciseInstanceId INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE workout_sets ADD COLUMN mode TEXT NOT NULL DEFAULT 'REPS'")
                db.execSQL("ALTER TABLE workout_sets ADD COLUMN timerStartedAt INTEGER")
                db.execSQL("UPDATE workout_sets SET exerciseInstanceId = sortOrder, mode = CASE WHEN durationSec > 0 THEN 'DURATION' ELSE 'REPS' END")
                db.execSQL("CREATE TABLE energy_targets (effectiveDate TEXT NOT NULL PRIMARY KEY, kcal INTEGER)")
                db.execSQL("CREATE TABLE meal_operations (id TEXT NOT NULL PRIMARY KEY, count INTEGER NOT NULL)")
            }
        }

        // Unsupported versions fail closed and leave the original database intact.
        internal fun builder(context: Context, name: String) = Room.databaseBuilder(
            context.applicationContext, AppDatabase::class.java, name
        )
            .addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
            .addCallback(object : Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) = installActiveIndex(db)
            })

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_food_logs_dateKey_addedAt` ON `food_logs` (`dateKey`, `addedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_food_logs_dateKey_meal_addedAt` ON `food_logs` (`dateKey`, `meal`, `addedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_food_logs_foodId_addedAt_id` ON `food_logs` (`foodId`, `addedAt`, `id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_food_logs_batchId` ON `food_logs` (`batchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sessions_dateKey_endedAt` ON `workout_sessions` (`dateKey`, `endedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sessions_endedAt_parked_startedAt` ON `workout_sessions` (`endedAt`, `parked`, `startedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sessions_startedAt` ON `workout_sessions` (`startedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sets_sessionId_sortOrder_setIndex` ON `workout_sets` (`sessionId`, `sortOrder`, `setIndex`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sets_sessionId_exerciseInstanceId` ON `workout_sets` (`sessionId`, `exerciseInstanceId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sets_exerciseId_mode_done_sessionId_setIndex` ON `workout_sets` (`exerciseId`, `mode`, `done`, `sessionId`, `setIndex`)")
            }
        }

        fun get(context: Context): AppDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: builder(context, "fitness.db").build().also { INSTANCE = it }
        }
    }
}
