import java.util.Properties
import java.io.FileInputStream

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.aboutlibraries)
    alias(libs.plugins.detekt)
}

android {
    namespace = "com.dollchestra.aperire"
    compileSdk = 37

    val localPropertiesFile = rootProject.file("local.properties")
    val localProperties = Properties()
    if (localPropertiesFile.exists()) {
        FileInputStream(localPropertiesFile).use { localProperties.load(it) }
    }
    val oneDriveClientId = (
        providers.environmentVariable("ONEDRIVE_CLIENT_ID").orNull
            ?: providers.gradleProperty("ONEDRIVE_CLIENT_ID").orNull
            ?: localProperties.getProperty("onedrive.clientId")
            ?: "1d54159e-a1fe-4bdb-a6ba-0f2270f4c543"
    ).trim()

    defaultConfig {
        applicationId = "com.dollchestra.aperire"
        minSdk = 31
        targetSdk = 36
        versionCode = providers.gradleProperty("aperireVersionCode").orNull?.toIntOrNull() ?: 1
        versionName = providers.gradleProperty("aperireVersionName").orNull?.takeIf { it.isNotBlank() } ?: "0.1.0"
        manifestPlaceholders["appName"] = "@string/app_name"
        manifestPlaceholders["oneDriveAuthScheme"] = "aperire"
        buildConfigField("String", "ONEDRIVE_CLIENT_ID", "\"${oneDriveClientId.replace("\"", "\\\"")}\"")
        buildConfigField("String", "ONEDRIVE_REDIRECT_URI", "\"aperire://auth/onedrive\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val keystorePropertiesFile = rootProject.file("keystore.properties")
    val keystoreProperties = Properties()
    if (keystorePropertiesFile.exists()) {
        FileInputStream(keystorePropertiesFile).use { keystoreProperties.load(it) }
    }

    val releaseStorePath = providers.environmentVariable("SIGNING_KEYSTORE_PATH").orNull
        ?: keystoreProperties.getProperty("storeFile")
    val releaseStorePassword = providers.environmentVariable("SIGNING_STORE_PASSWORD").orNull
        ?: keystoreProperties.getProperty("storePassword")
    val releaseKeyAlias = providers.environmentVariable("SIGNING_KEY_ALIAS").orNull
        ?: keystoreProperties.getProperty("keyAlias")
    val releaseKeyPassword = providers.environmentVariable("SIGNING_KEY_PASSWORD").orNull
        ?: keystoreProperties.getProperty("keyPassword")
    val hasReleaseSigning = !releaseStorePath.isNullOrBlank() &&
        !releaseStorePassword.isNullOrBlank() &&
        !releaseKeyAlias.isNullOrBlank() &&
        !releaseKeyPassword.isNullOrBlank()

    signingConfigs {
        getByName("debug") {
            val sharedDebugKey = rootProject.file("keystore/debug.keystore")
            if (sharedDebugKey.exists()) {
                storeFile = sharedDebugKey
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStorePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            manifestPlaceholders["appName"] = "Aperire Debug"
            manifestPlaceholders["oneDriveAuthScheme"] = "aperire-debug"
            buildConfigField("String", "ONEDRIVE_REDIRECT_URI", "\"aperire-debug://auth/onedrive\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
    lint {
        checkDependencies = false
        abortOnError = true
        warningsAsErrors = false
        error += setOf("NewApi", "MissingTranslation")
        warning += setOf("ExtraTranslation", "UnusedResources")
    }
    bundle {
        language {
            enableSplit = false
        }
    }
}

val syncLegalDocuments = tasks.register<Sync>("syncLegalDocuments") {
    from(rootProject.file("LICENSE"))
    from(rootProject.file("PRIVACY.md"))
    into(layout.buildDirectory.dir("generated/legalAssets/legal"))
}

android.sourceSets.named("main") {
    assets.directories.add(layout.buildDirectory.dir("generated/legalAssets").get().asFile.absolutePath)
}

tasks.named("preBuild").configure {
    dependsOn(syncLegalDocuments)
}

detekt {
    buildUponDefaultConfig.set(true)
    allRules.set(false)
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    baseline.set(rootProject.file("config/detekt/detekt-baseline.xml"))
    parallel.set(true)
}

val detektTarget = providers.gradleProperty("detektTarget").orNull
if (!detektTarget.isNullOrBlank()) {
    val targets = detektTarget
        .split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { rootProject.file(it) }
    tasks.withType<dev.detekt.gradle.Detekt>().configureEach {
        setSource(files(targets))
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose_compiler_config.conf"))
}

ksp {
    arg("room.generateKotlin", "true")
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.work.runtime.ktx)

    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigationevent)
    implementation(libs.androidx.navigationevent.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.collections.immutable)
    implementation(libs.material.kolor.material3)
    implementation(libs.jsoup)
    implementation(libs.sora.editor)
    implementation(libs.commons.compress)
    implementation(libs.androidsvg)
    implementation(libs.coil.compose)
    implementation(libs.okhttp)
    implementation(libs.aboutlibraries.compose.m3)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.google.identity.googleid)
    implementation(libs.play.services.auth)
    implementation(libs.androidx.profileinstaller)

    testImplementation(libs.junit)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    detektPlugins(libs.compose.rules.detekt)
}