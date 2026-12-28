package com.henriquesebastiao.downtify.di

import android.content.Context
import com.henriquesebastiao.downtify.core.data.di.ApplicationScope
import com.henriquesebastiao.downtify.feature.diagnostics.ActivityManagerProcessExitSource
import com.henriquesebastiao.downtify.feature.diagnostics.ProcessExitInfoCollector
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope

@Module
@InstallIn(SingletonComponent::class)
object DiagnosticsModule {
    @Provides
    @Singleton
    fun processExitInfoCollector(
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope,
    ): ProcessExitInfoCollector = ProcessExitInfoCollector(
        logsDir = context.filesDir,
        scope = scope,
        source = ActivityManagerProcessExitSource(context),
    )
}
