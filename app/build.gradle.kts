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
    val explicitGoogleOAuthClientId = (
        providers.environmentVariable("GOOGLE_OAUTH_CLIENT_ID").orNull
            ?: providers.gradleProperty("GOOGLE_OAUTH_CLIENT_ID").orNull
            ?: localProperties.getProperty("google.oauthClientId")
    )?.trim()
    val googleReleaseOAuthClientId = explicitGoogleOAuthClientId
        ?: "1046992832918-9lvpiqbbu0nbspgjfvcust3a0b4o4i9q.apps.googleusercontent.com"
    val googleDebugOAuthClientId = (
        providers.environmentVariable("GOOGLE_OAUTH_CLIENT_ID_DEBUG").orNull
            ?: providers.gradleProperty("GOOGLE_OAUTH_CLIENT_ID_DEBUG").orNull
            ?: localProperties.getProperty("google.oauthClientId.debug")
            ?: explicitGoogleOAuthClientId
            ?: "1046992832918-i2cuaau8r5fnl5rmqm29pfbmk3me35di.apps.googleusercontent.com"
    ).trim()
    val googleNightlyOAuthClientId = (
        providers.environmentVariable("GOOGLE_OAUTH_CLIENT_ID_NIGHTLY").orNull
            ?: providers.gradleProperty("GOOGLE_OAUTH_CLIENT_ID_NIGHTLY").orNull
            ?: localProperties.getProperty("google.oauthClientId.nightly")
            ?: explicitGoogleOAuthClientId
            ?: "1046992832918-psf10hf0d83ivv46hiio8ib0uj8remc2.apps.googleusercontent.com"
    ).trim()
    fun googleAuthSchemeFor(clientId: String, fallbackSuffix: String): String {
        val suffix = ".apps.googleusercontent.com"
        return if (clientId.endsWith(suffix) && clientId.length > suffix.length) {
            "com.googleusercontent.apps.${clientId.removeSuffix(suffix)}"
        } else {
            "aperire-google-$fallbackSuffix"
        }
    }
    fun googleRedirectUriFor(clientId: String, fallbackSuffix: String): String =
        if (clientId.isBlank()) "" else "${googleAuthSchemeFor(clientId, fallbackSuffix)}:/oauth2redirect"
    val googleDriveReadOnlyEnabled = (
        providers.environmentVariable("GOOGLE_DRIVE_READONLY_ENABLED").orNull
            ?: providers.gradleProperty("GOOGLE_DRIVE_READONLY_ENABLED").orNull
            ?: localProperties.getProperty("google.driveReadOnlyEnabled")
            ?: "false"
    ).trim().equals("true", ignoreCase = true)
    val updateGithubRepo = (
        providers.environmentVariable("UPDATE_GITHUB_REPO").orNull
            ?: providers.gradleProperty("UPDATE_GITHUB_REPO").orNull
            ?: localProperties.getProperty("update.githubRepo")
            ?: "sayakaho/Aperire"
    ).trim().ifBlank { "sayakaho/Aperire" }
    val updateGithubToken = (
        providers.environmentVariable("UPDATE_GITHUB_TOKEN").orNull
            ?: providers.gradleProperty("UPDATE_GITHUB_TOKEN").orNull
            ?: localProperties.getProperty("update.githubToken")
            ?: ""
    ).trim()

    defaultConfig {
        applicationId = "com.dollchestra.aperire"
        minSdk = 31
        targetSdk = 36
        versionCode = providers.gradleProperty("aperireVersionCode").orNull?.toIntOrNull() ?: 1
        versionName = providers.gradleProperty("aperireVersionName").orNull?.takeIf { it.isNotBlank() }
            ?: "0.1.1" // x-release-please-version
        manifestPlaceholders["appName"] = "@string/app_name"
        manifestPlaceholders["oneDriveAuthScheme"] = "aperire"
        manifestPlaceholders["googleAuthScheme"] = googleAuthSchemeFor(googleReleaseOAuthClientId, "release")
        buildConfigField("String", "ONEDRIVE_CLIENT_ID", "\"${oneDriveClientId.replace("\"", "\\\"")}\"")
        buildConfigField("String", "ONEDRIVE_REDIRECT_URI", "\"aperire://auth/onedrive\"")
        buildConfigField(
            "String",
            "GOOGLE_OAUTH_CLIENT_ID",
            "\"${googleReleaseOAuthClientId.replace("\"", "\\\"")}\""
        )
        buildConfigField(
            "String",
            "GOOGLE_OAUTH_REDIRECT_URI",
            "\"${googleRedirectUriFor(googleReleaseOAuthClientId, "release").replace("\"", "\\\"")}\""
        )
        buildConfigField("boolean", "GOOGLE_DRIVE_READONLY_ENABLED", googleDriveReadOnlyEnabled.toString())
        buildConfigField(
            "String",
            "UPDATE_GITHUB_REPO",
            "\"${updateGithubRepo.replace("\"", "\\\"")}\""
        )
        buildConfigField(
            "String",
            "UPDATE_GITHUB_TOKEN",
            "\"${updateGithubToken.replace("\"", "\\\"")}\""
        )

        buildConfigField("boolean", "IS_NIGHTLY", "false")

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

    val nightlyStorePath = providers.environmentVariable("NIGHTLY_SIGNING_KEYSTORE_PATH").orNull
        ?: keystoreProperties.getProperty("nightlyStoreFile")
    val nightlyStorePassword = providers.environmentVariable("NIGHTLY_SIGNING_STORE_PASSWORD").orNull
        ?: keystoreProperties.getProperty("nightlyStorePassword")
    val nightlyKeyAlias = providers.environmentVariable("NIGHTLY_SIGNING_KEY_ALIAS").orNull
        ?: keystoreProperties.getProperty("nightlyKeyAlias")
    val nightlyKeyPassword = providers.environmentVariable("NIGHTLY_SIGNING_KEY_PASSWORD").orNull
        ?: keystoreProperties.getProperty("nightlyKeyPassword")
    val hasNightlySigning = !nightlyStorePath.isNullOrBlank() &&
        !nightlyStorePassword.isNullOrBlank() &&
        !nightlyKeyAlias.isNullOrBlank() &&
        !nightlyKeyPassword.isNullOrBlank()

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
        if (hasNightlySigning) {
            create("nightly") {
                storeFile = file(nightlyStorePath!!)
                storePassword = nightlyStorePassword
                keyAlias = nightlyKeyAlias
                keyPassword = nightlyKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            manifestPlaceholders["appName"] = "Aperire Debug"
            manifestPlaceholders["oneDriveAuthScheme"] = "aperire-debug"
            manifestPlaceholders["googleAuthScheme"] = googleAuthSchemeFor(googleDebugOAuthClientId, "debug")
            buildConfigField("String", "ONEDRIVE_REDIRECT_URI", "\"aperire-debug://auth/onedrive\"")
            buildConfigField(
                "String",
                "GOOGLE_OAUTH_CLIENT_ID",
                "\"${googleDebugOAuthClientId.replace("\"", "\\\"")}\""
            )
            buildConfigField(
                "String",
                "GOOGLE_OAUTH_REDIRECT_URI",
                "\"${googleRedirectUriFor(googleDebugOAuthClientId, "debug").replace("\"", "\\\"")}\""
            )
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
        create("nightly") {
            initWith(getByName("release"))
            applicationIdSuffix = ".nightly"
            manifestPlaceholders["appName"] = "Aperire Nightly"
            manifestPlaceholders["oneDriveAuthScheme"] = "aperire-nightly"
            manifestPlaceholders["googleAuthScheme"] = googleAuthSchemeFor(googleNightlyOAuthClientId, "nightly")
            buildConfigField("String", "ONEDRIVE_REDIRECT_URI", "\"aperire-nightly://auth/onedrive\"")
            buildConfigField(
                "String",
                "GOOGLE_OAUTH_CLIENT_ID",
                "\"${googleNightlyOAuthClientId.replace("\"", "\\\"")}\""
            )
            buildConfigField(
                "String",
                "GOOGLE_OAUTH_REDIRECT_URI",
                "\"${googleRedirectUriFor(googleNightlyOAuthClientId, "nightly").replace("\"", "\\\"")}\""
            )
            buildConfigField("boolean", "IS_NIGHTLY", "true")
            matchingFallbacks += listOf("release")
            // Explicitly override release signing so nightly never falls back to the production key.
            signingConfig = if (hasNightlySigning) signingConfigs.getByName("nightly") else null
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
        checkReleaseBuilds = false
        ignoreTestSources = true
        checkDependencies = false
        abortOnError = true
        warningsAsErrors = false
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable")
        error += setOf("NewApi", "MissingTranslation")
        warning += setOf("ExtraTranslation", "UnusedResources")
    }
    bundle {
        language {
            enableSplit = false
        }
    }
}

val privacyLastUpdated = providers.exec {
    workingDir = rootProject.projectDir
    isIgnoreExitValue = true
    commandLine("git", "log", "-1", "--format=%cs", "--", "PRIVACY.md")
}.standardOutput.asText.map { it.trim() }

val syncLegalDocuments = tasks.register<Sync>("syncLegalDocuments") {
    val updatedDate = privacyLastUpdated.get()
    inputs.property("privacyLastUpdated", updatedDate)
    from(rootProject.file("LICENSE"))
    from(rootProject.file("PRIVACY.md")) {
        filter { line ->
            if (line == "<!-- LAST_UPDATED -->") {
                if (updatedDate.isNotEmpty()) "*Last updated: $updatedDate*" else ""
            } else {
                line
            }
        }
    }
    into(layout.buildDirectory.dir("generated/legalAssets/legal"))
}

android.sourceSets.named("main") {
    assets.directories.add(layout.buildDirectory.dir("generated/legalAssets").get().asFile.absolutePath)
}

detekt {
    buildUponDefaultConfig.set(true)
    allRules.set(false)
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    baseline.set(rootProject.file("config/detekt/detekt-baseline.xml"))
    parallel.set(true)
}

tasks.named<dev.detekt.gradle.Detekt>("detekt").configure {
    val detektTarget = providers.gradleProperty("detektTarget").orNull
    if (!detektTarget.isNullOrBlank()) {
        val targets = detektTarget
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { rootProject.file(it) }
        setSource(files(targets))
    }
}

tasks.register<dev.detekt.gradle.Detekt>("detektDiff") {
    group = "verification"
    description = "Run Detekt only on git-modified/untracked Kotlin files under app/src (optional -PdetektBase=<git-ref>)."
    buildUponDefaultConfig.set(true)
    allRules.set(false)
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    baseline.set(rootProject.file("config/detekt/detekt-baseline.xml"))
    parallel.set(true)

    val repoRoot = rootProject.projectDir
    val detektBase = providers.gradleProperty("detektBase").orNull?.trim().orEmpty()
    val workingTreeKtFiles = providers.exec {
        workingDir = repoRoot
        isIgnoreExitValue = true
        commandLine(
            "git",
            "status",
            "--porcelain=v1",
            "-z",
            "--untracked-files=all",
            "--",
            "app/src"
        )
    }.standardOutput.asText.map { raw ->
        val tokens = raw.split('\u0000')
        val paths = linkedSetOf<String>()
        var i = 0
        while (i < tokens.size) {
            val entry = tokens[i]
            i++
            if (entry.length < 4) continue
            val status = entry.substring(0, 2)
            val path = entry.substring(3)
            // Renamed/copied entries emit the original path as the next NUL-separated token
            if (status[0] == 'R' || status[0] == 'C') {
                i++
            }
            if (status[0] == 'D' || status[1] == 'D') continue
            if (path.endsWith(".kt")) {
                paths.add(path)
            }
        }
        paths
    }

    val modifiedKtFiles = if (detektBase.isNotEmpty()) {
        val committedKtFiles = providers.exec {
            workingDir = repoRoot
            isIgnoreExitValue = true
            commandLine(
                "git",
                "diff",
                "--name-only",
                "--diff-filter=ACMR",
                "$detektBase...HEAD",
                "--",
                "app/src"
            )
        }.standardOutput.asText.map { raw ->
            raw.lineSequence()
                .map { it.trim() }
                .filter { it.endsWith(".kt") }
                .toCollection(linkedSetOf())
        }
        workingTreeKtFiles.zip(committedKtFiles) { dirty, committed ->
            (dirty + committed).map { repoRoot.resolve(it) }.filter { it.isFile }
        }
    } else {
        workingTreeKtFiles.map { dirty ->
            dirty.map { repoRoot.resolve(it) }.filter { it.isFile }
        }
    }
    setSource(files(modifiedKtFiles))
}

val printLintDebugReport = tasks.register("printLintDebugReport") {
    val reportFile = layout.buildDirectory.file("reports/lint-results-debug.txt")
    doLast {
        val file = reportFile.get().asFile
        if (file.isFile) {
            logger.lifecycle(file.readText())
        }
    }
}

tasks.matching { it.name == "lintDebug" }.configureEach {
    finalizedBy(printLintDebugReport)
}

val webReaderDir = rootProject.file("web-reader")
val generatedWebReaderAssetsDir = layout.buildDirectory.dir("generated/webReaderAssets")
val webReaderBundle = generatedWebReaderAssetsDir.map { it.file("reader/reader-bridge.js") }

tasks.register<Exec>("checkWebReader") {
    group = "verification"
    description = "Run TypeScript static typecheck for web-reader."
    workingDir = webReaderDir
    inputs.dir(webReaderDir.resolve("src")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(webReaderDir.resolve("package.json")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(webReaderDir.resolve("tsconfig.json")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(webReaderDir.resolve("bun.lock")).withPathSensitivity(PathSensitivity.RELATIVE)
    val stampFile = layout.buildDirectory.file("verification/checkWebReader.stamp")
    outputs.file(stampFile)
    outputs.cacheIf { true }
    commandLine("bun", "run", "typecheck")
    doLast {
        stampFile.get().asFile.apply {
            parentFile.mkdirs()
            writeText("ok\n")
        }
    }
}

tasks.register<Exec>("testWebReader") {
    group = "verification"
    description = "Run Bun unit tests for web-reader."
    workingDir = webReaderDir
    inputs.dir(webReaderDir.resolve("src")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(webReaderDir.resolve("package.json")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(webReaderDir.resolve("tsconfig.json")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(webReaderDir.resolve("bun.lock")).withPathSensitivity(PathSensitivity.RELATIVE)
    val stampFile = layout.buildDirectory.file("verification/testWebReader.stamp")
    outputs.file(stampFile)
    outputs.cacheIf { true }
    commandLine("bun", "test")
    doLast {
        stampFile.get().asFile.apply {
            parentFile.mkdirs()
            writeText("ok\n")
        }
    }
}

val buildWebReader = tasks.register<Exec>("buildWebReader") {
    group = "build"
    description = "Bundle web-reader into generated APK assets (reader/reader-bridge.js)."
    workingDir = webReaderDir
    inputs.files(
        fileTree(webReaderDir.resolve("src")) {
            exclude("**/*.test.ts")
        }
    ).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(webReaderDir.resolve("package.json")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(webReaderDir.resolve("tsconfig.json")).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.file(webReaderBundle)
    outputs.cacheIf { true }
    val outputFile = webReaderBundle.get().asFile
    commandLine(
        "bun",
        "build",
        "src/index.ts",
        "--outfile=${outputFile.absolutePath}",
        "--target=browser",
        "--format=iife",
        "--minify",
    )
}

android.sourceSets.named("main") {
    assets.directories.add(generatedWebReaderAssetsDir.get().asFile.absolutePath)
}

val extensionsDir = rootProject.file("extensions")
val generatedExtensionAssetsDir = layout.buildDirectory.dir("generated/extensionAssets")

tasks.register<Exec>("checkExtensions") {
    group = "verification"
    description = "Run TypeScript static typecheck for extensions."
    workingDir = extensionsDir
    inputs.files(
        fileTree(extensionsDir) {
            include("sdk/src/**/*.ts", "*/src/**/*.ts", "*/manifest.json", "package.json", "tsconfig.json", "bun.lock")
            exclude("**/node_modules/**", "**/*.test.ts")
        }
    ).withPathSensitivity(PathSensitivity.RELATIVE)
    val stampFile = layout.buildDirectory.file("verification/checkExtensions.stamp")
    outputs.file(stampFile)
    outputs.cacheIf { true }
    commandLine("bun", "run", "typecheck")
    doLast {
        stampFile.get().asFile.apply {
            parentFile.mkdirs()
            writeText("ok\n")
        }
    }
}

tasks.register<Exec>("testExtensions") {
    group = "verification"
    description = "Run Bun unit tests for extensions."
    workingDir = extensionsDir
    inputs.files(
        fileTree(extensionsDir) {
            include("sdk/src/**/*.ts", "*/src/**/*.ts", "*/manifest.json", "package.json", "tsconfig.json", "bun.lock")
            exclude("**/node_modules/**")
        }
    ).withPathSensitivity(PathSensitivity.RELATIVE)
    val stampFile = layout.buildDirectory.file("verification/testExtensions.stamp")
    outputs.file(stampFile)
    outputs.cacheIf { true }
    commandLine("bun", "test")
    doLast {
        stampFile.get().asFile.apply {
            parentFile.mkdirs()
            writeText("ok\n")
        }
    }
}

val buildExtensions = tasks.register<Exec>("buildExtensions") {
    group = "build"
    description = "Bundle official extensions into generated APK assets (extensions/*)."
    workingDir = extensionsDir
    inputs.files(
        fileTree(extensionsDir) {
            include("build.ts", "sdk/src/**/*.ts", "*/src/**/*.ts", "*/manifest.json", "package.json", "tsconfig.json")
            exclude("**/node_modules/**", "**/*.test.ts")
        }
    ).withPathSensitivity(PathSensitivity.RELATIVE)
    val outDir = generatedExtensionAssetsDir.map { it.dir("extensions") }
    outputs.dir(outDir)
    outputs.cacheIf { true }
    commandLine(
        "bun",
        "run",
        "build.ts",
        "--out-dir=${outDir.get().asFile.absolutePath}",
    )
}

android.sourceSets.named("main") {
    assets.directories.add(generatedExtensionAssetsDir.get().asFile.absolutePath)
}

// Asset-merging and Lint model/analysis/report tasks consume generated asset directories via main.assets.directories.
tasks.matching {
    (it.name.startsWith("merge") && it.name.endsWith("Assets")) ||
        (it.name.startsWith("generate") && it.name.contains("Lint") && it.name.endsWith("Model")) ||
        (it.name.startsWith("lint") && (it.name.contains("Analyze") || it.name.contains("Report")))
}.configureEach {
    dependsOn(syncLegalDocuments, buildWebReader, buildExtensions)
}

tasks.register<Exec>("checkIcons") {
    group = "verification"
    description = "Verify scripts/icons-manifest.json, generated AperireIcons, and call-site references stay in sync."
    workingDir = rootProject.projectDir
    inputs.file(rootProject.file("scripts/icons-manifest.json")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(rootProject.file("scripts/icons.ts")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(
        fileTree(projectDir.resolve("src")) {
            include("**/*.kt")
        }
    ).withPathSensitivity(PathSensitivity.RELATIVE)
    val stampFile = layout.buildDirectory.file("verification/checkIcons.stamp")
    outputs.file(stampFile)
    outputs.cacheIf { true }
    commandLine("bun", "run", "scripts/icons.ts", "check")
    doLast {
        stampFile.get().asFile.apply {
            parentFile.mkdirs()
            writeText("ok\n")
        }
    }
}

tasks.register("staticCheckDiff") {
    group = "verification"
    description = "Run incremental Kotlin compilation, icon check, and diff-scoped Detekt."
    dependsOn("compileDebugKotlin", "checkIcons", "detektDiff")
}

tasks.register("staticCheck") {
    group = "verification"
    description = "Run Kotlin compilation, icon check, full Detekt, and Android Lint."
    dependsOn("compileDebugKotlin", "checkIcons", "detekt", "lintDebug")
}

tasks.register<Exec>("runDebug") {
    group = "install"
    description = "Build web-reader and debug APK, then delta-install and launch via Android CLI."
    dependsOn("assembleDebug")
    val debugApk = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk")
    doFirst {
        commandLine("android", "run", debugApk.get().asFile.absolutePath)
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
    implementation(libs.quickjs.kt)
    implementation(libs.aboutlibraries.compose.m3)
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