package dev.phonecloud.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.phonecloud.data.ProjectDao
import dev.phonecloud.data.ProjectDatabase
import dev.phonecloud.data.ProjectRepository
import dev.phonecloud.data.PythonBridge
import dev.phonecloud.data.SettingsStore
import dev.phonecloud.worker.WorkerSupervisor
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): ProjectDatabase =
        Room.databaseBuilder(context, ProjectDatabase::class.java, "phonecloud.db")
            .fallbackToDestructiveMigration(dropAllTables = false)
            .build()

    @Provides
    fun provideProjectDao(database: ProjectDatabase): ProjectDao = database.projectDao()

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder().build()

    @Provides
    @Singleton
    fun provideSettingsStore(@ApplicationContext context: Context): SettingsStore =
        SettingsStore(context)

    @Provides
    @Singleton
    fun providePythonBridge(@ApplicationContext context: Context): PythonBridge =
        PythonBridge(context)

    @Provides
    @Singleton
    fun provideProjectRepository(
        @ApplicationContext context: Context,
        dao: ProjectDao,
        pythonBridge: PythonBridge
    ): ProjectRepository = ProjectRepository(context, dao, pythonBridge)

    @Provides
    @Singleton
    fun provideWorkerSupervisor(
        @ApplicationContext context: Context,
        repository: ProjectRepository,
        okHttpClient: OkHttpClient
    ): WorkerSupervisor = WorkerSupervisor(context, repository, okHttpClient)
}
