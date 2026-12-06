package com.lolaspeak.tutor.di

import android.content.Context
import androidx.room.Room
import com.lolaspeak.tutor.data.SystemTimeSource
import com.lolaspeak.tutor.data.TimeSource
import com.lolaspeak.tutor.data.db.AppDatabase
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME).build()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {
    @Binds
    abstract fun timeSource(impl: SystemTimeSource): TimeSource
}
