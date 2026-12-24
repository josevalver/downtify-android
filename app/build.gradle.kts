import java.util.Properties

plugins {
    alias(libs.plugins.downtify.android.application)
    alias(libs.plugins.downtify.android.compose)
    alias(libs.plugins.downtify.hilt)
    alias(libs.plugins.kotlin.serialization)
}

// The update feature needs the short sha of the commit being built. With the configuration cache
// on, the value can be reused across builds. For real releases pass --no-configuration-cache or set
// DOWNTIFY_GIT_SHA so the APK always carries the correct sha.
fun resolveGitSha(project: Project): String {
    val property = project.providers.gradleProperty("downtify.gitSha").orNull
    if (!property.isNullOrBlank()) return property
    val env = project.providers.environmentVariable("DOWNTIFY_GIT_SHA").orNull
    if (!env.isNullOrBlank()) return env
    return try {
        project.providers.exec {
            commandLine("git", "-C", project.rootDir.absolutePath, "rev-parse", "--short=7", "HEAD")
        }.standardOutput.asText.get().trim().takeIf { it.isNotBlank() } ?: "unknown"
    } catch (_: Exception) {
        "unknown"
    }
}

android {
    namespace = "com.henriquesebastiao.downtify"

    defaultConfig {
        applicationId = "com.josevalver.downtify"
        versionCode = 8
        versionName = "0.4.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "UPDATE_REPO", "\"josevalver/downtify-android\"")
        buildConfigField("boolean", "FORK_UPDATES", "true")
        buildConfigField("String", "GIT_SHA", "\"${resolveGitSha(project)}\"")
        // Updates are signed with the fork's private key kept outside this repository. The pinned
        // fingerprint is that key's certificate; the running-app certificate check is defence in depth.
        buildConfigField(
            "String",
            "UPDATE_PINNED_CERTIFICATE_SHA256",
            "\"43e16e419c8aaeec69fa2fa573d7bf094b649793d66ae1f837ad9bacb3355303\"",
        )
    }

    // The release key comes from the environment (the GitHub Actions release workflow sets these;
    // see .github/workflows/release.yml). Without it — a local `assembleRelease` — the APK is signed
    // with the debug key: it installs, but can't be updated by a release signed with the real key.
    val releaseKeystore = providers.environmentVariable("DOWNTIFY_KEYSTORE_FILE").orNull

    // A private signing key can be supplied outside the repo for the builds the updater installs.
    // When DOWNTIFY_SIGNING_PROPERTIES is set, both debug and release use that key; otherwise the
    // existing behaviour is preserved.
    val privateSigningProperties = providers.environmentVariable("DOWNTIFY_SIGNING_PROPERTIES").orNull
    val usePrivateSigning = !privateSigningProperties.isNullOrBlank()

    signingConfigs {
        // Debug builds sign with a stable key committed in the fork: the default
        // ~/.android/debug.keystore differs per machine, and an APK signed elsewhere
        // can't replace an installed build (INSTALL_FAILED_UPDATE_INCOMPATIBLE).
        create("debugStable") {
            storeFile = rootProject.file("keystores/debug.keystore")
            storePassword = "android"
            keyAlias = "downtifydebug"
            keyPassword = "android"
        }
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = providers.environmentVariable("DOWNTIFY_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("DOWNTIFY_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("DOWNTIFY_KEY_PASSWORD").get()
            }
        }
        if (usePrivateSigning) {
            create("private") {
                val props = Properties().apply {
                    file(privateSigningProperties).inputStream().use { load(it) }
                }
                storeFile = file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            signingConfig = if (usePrivateSigning) {
                signingConfigs.getByName("private")
            } else {
                signingConfigs.getByName("debugStable")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = when {
                usePrivateSigning -> signingConfigs.getByName("private")
                signingConfigs.findByName("release") != null -> signingConfigs.getByName("release")
                else -> signingConfigs.getByName("debug")
            }
        }
    }

    buildFeatures {
        buildConfig = true
    }

    androidResources {
        // The languages of the Downtify web app. Keep this and the values-* folders in step; the list also
        // feeds the per-app language picker in Android 13+ (res/resources.properties names the default).
        localeFilters += listOf("bg", "el", "en", "es", "fr", "hu", "pt-rBR", "tr")
        generateLocaleConfig = true
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }
}

dependencies {
    implementation(projects.core.designsystem)
    implementation(projects.core.data)
    implementation(projects.core.player)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.work.runtime)
    implementation(libs.androidx.palette)
    implementation(libs.compose.material3.navigation.suite)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.camera.mlkit.vision)
    implementation(libs.mlkit.barcode)
    implementation(libs.mlkit.translate)
    implementation(libs.mlkit.language.id)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.kotlinx.coroutines.play.services)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.mockk)
    testImplementation(libs.media3.exoplayer)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
    debugImplementation(libs.compose.ui.test.manifest)

    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.compose.ui.test.junit4)
}
