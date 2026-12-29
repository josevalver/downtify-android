package com.henriquesebastiao.downtify.di

import android.content.Context
import com.henriquesebastiao.downtify.core.data.di.ApplicationScope
import com.henriquesebastiao.downtify.feature.diagnostics.ActivityManagerProcessExitSource
import com.henriquesebastiao.downtify.feature.diagnostics.BreadcrumbCollector
import com.henriquesebastiao.downtify.feature.diagnostics.BreadcrumbStore
import com.henriquesebastiao.downtify.feature.diagnostics.MemoryInfoProvider
import com.henriquesebastiao.downtify.feature.diagnostics.ProcessExitInfoCollector
import com.henriquesebastiao.downtify.feature.diagnostics.RuntimeMemoryInfoProvider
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
    fun breadcrumbStore(@ApplicationContext context: Context): BreadcrumbStore =
        BreadcrumbStore.create(context.filesDir)

    @Provides
    @Singleton
    fun memoryInfoProvider(@ApplicationContext context: Context): MemoryInfoProvider =
        RuntimeMemoryInfoProvider(context)

    @Provides
    @Singleton
    fun breadcrumbCollector(
        store: BreadcrumbStore,
        memoryInfoProvider: MemoryInfoProvider,
        @ApplicationScope scope: CoroutineScope,
    ): BreadcrumbCollector = BreadcrumbCollector(
        store = store,
        memoryInfo = memoryInfoProvider,
        scope = scope,
    )

    @Provides
    @Singleton
    fun processExitInfoCollector(
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope,
        breadcrumbStore: BreadcrumbStore,
    ): ProcessExitInfoCollector = ProcessExitInfoCollector(
        logsDir = context.filesDir,
        scope = scope,
        source = ActivityManagerProcessExitSource(context),
        breadcrumbStore = breadcrumbStore,
    )
}
