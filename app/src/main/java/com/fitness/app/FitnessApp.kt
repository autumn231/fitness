package com.fitness.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.ImageDecoderDecoder
import com.fitness.app.data.ExerciseRepository
import com.fitness.app.data.local.AppDatabase
import com.fitness.app.data.prefs.SettingsDataStore

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FitnessApp : Application(), ImageLoaderFactory {

    lateinit var repository: ExerciseRepository
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val db = AppDatabase.get(this)
        repository = ExerciseRepository(this, db, SettingsDataStore(this))
        appScope.launch {
            try {
                repository.trackEnergyTargets()
            } catch (exception: kotlinx.coroutines.CancellationException) {
                throw exception
            } catch (exception: Exception) {
                android.util.Log.e("FitnessApp", "Cannot track energy targets", exception)
            }
        }
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components {
                // minSdk 31，ImageDecoder 一定可用，GIF 动图直接走系统解码器
                add(ImageDecoderDecoder.Factory())
            }
            .build()
}
