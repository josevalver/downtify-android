package com.henriquesebastiao.downtify.di

import android.content.Context
import com.henriquesebastiao.downtify.BuildConfig
import com.henriquesebastiao.downtify.core.data.update.UpdateDownloader
import com.henriquesebastiao.downtify.core.data.update.UpdatePreferences
import com.henriquesebastiao.downtify.core.data.update.UpdateRepository
import com.henriquesebastiao.downtify.core.network.github.GitHubReleasesApi
import com.henriquesebastiao.downtify.core.network.github.HostAllowlistInterceptor
import com.henriquesebastiao.downtify.core.network.github.UpdateSecurity
import com.henriquesebastiao.downtify.feature.update.AndroidApkInstaller
import com.henriquesebastiao.downtify.feature.update.AndroidApkSignatureVerifier
import com.henriquesebastiao.downtify.feature.update.ApkInstaller
import com.henriquesebastiao.downtify.feature.update.ApkSignatureVerifier
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton
import okhttp3.OkHttpClient

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class UpdateClient

@Module
@InstallIn(SingletonComponent::class)
internal object UpdateModule {

    @Provides
    @Singleton
    @UpdateClient
    fun updateClient(): OkHttpClient = UpdateSecurity.applyTo(
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .addNetworkInterceptor(HostAllowlistInterceptor(ALLOWED_HOSTS)),
    ).build()

    @Provides
    @Singleton
    fun gitHubReleasesApi(@UpdateClient client: OkHttpClient): GitHubReleasesApi = GitHubReleasesApi(
        client = client,
        repo = BuildConfig.UPDATE_REPO,
        userAgent = "Downtify-Android/${BuildConfig.VERSION_NAME} (${BuildConfig.GIT_SHA})",
    )

    @Provides
    @Singleton
    fun updateDownloader(@UpdateClient client: OkHttpClient): UpdateDownloader = UpdateDownloader(client)

    @Provides
    @Singleton
    fun apkInstaller(@ApplicationContext context: Context): ApkInstaller = AndroidApkInstaller(context)

    @Provides
    @Singleton
    fun apkSignatureVerifier(@ApplicationContext context: Context): ApkSignatureVerifier =
        AndroidApkSignatureVerifier(context)

    @Provides
    @Singleton
    fun updateRepository(
        @ApplicationContext context: Context,
        api: GitHubReleasesApi,
        downloader: UpdateDownloader,
        prefs: UpdatePreferences,
    ): UpdateRepository = UpdateRepository(
        context = context,
        api = api,
        downloader = downloader,
        prefs = prefs,
        enabled = BuildConfig.FORK_UPDATES && BuildConfig.GIT_SHA != "unknown",
        gitSha = BuildConfig.GIT_SHA,
    )

    private val ALLOWED_HOSTS = setOf(
        "api.github.com",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )
}
