import io.gitlab.arturbosch.detekt.Detekt
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.app)
    alias(libs.plugins.kotlin.ksp)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.androidx.room)
    alias(libs.plugins.detekt)
    alias(libs.plugins.android.junit5)
}

detekt {
    buildUponDefaultConfig = true
    ignoreFailures = true
    config.setFrom(files("$rootDir/detekt.yaml"))
    parallel = true
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
        optIn.add("kotlin.RequiresOptIn")
    }
}

android {
    namespace = "org.jellyfin.mobile"
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        // Paquet distinct : la version TV s'installe à côté de l'appli mobile officielle
        applicationId = "org.jellyfin.mobile.tv"
        // Releases (tag vX.Y.Z ou vX.Y.Z.N + APK joint, toutes stables) vérifiées par la mise à jour intégrée
        buildConfigField("String", "UPDATE_REPO_API", "\"https://gitlab.bmeouchi.fr/api/v1/repos/Elie/jellyfin-web-tv\"")
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionName = project.getVersionName()
        versionCode = tvVersionCode(versionName!!)
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
        // Version TV : les box Android TV sont en ARM, les bibliothèques pour processeurs de PC sont inutiles
        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
        }
    }

    signingConfigs {
        val keystoreFile = getProperty("keystore.file")
        val keystorePassword = getProperty("keystore.password")
        val signingKeyAlias = getProperty("signing.key.alias")
        val signingKeyPassword = getProperty("signing.key.password")

        if (keystoreFile != null && keystorePassword != null && signingKeyAlias != null && signingKeyPassword != null) {
            create("release") {
                storeFile = file(keystoreFile)
                storePassword = keystorePassword
                keyAlias = signingKeyAlias
                keyPassword = signingKeyPassword
            }
        }
    }

    dependenciesInfo {
        includeInBundle = false
        includeInApk = false
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true

            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }

        getByName("debug") {
            applicationIdSuffix = ".debug"
            isDebuggable = true
        }
    }

    flavorDimensions += "variant"
    productFlavors {
        register("libre") {
            dimension = "variant"
            buildConfigField("boolean", "IS_PROPRIETARY", "false")
        }
        register("proprietary") {
            dimension = "variant"
            buildConfigField("boolean", "IS_PROPRIETARY", "true")
            isDefault = true
        }
    }

    bundle {
        language {
            enableSplit = false
        }
    }

    androidResources {
        generateLocaleConfig = true
        // Version TV : français, et l'anglais (textes par défaut) pour les autres langues
        localeFilters += listOf("en", "fr")
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
        isCoreLibraryDesugaringEnabled = true
    }

    lint {
        lintConfig = file("$rootDir/android-lint.xml")
        abortOnError = false
        sarifReport = true
        checkDependencies = true
    }

    room {
        schemaDirectory("$projectDir/schemas")
    }
}

base.archivesName.set("jellyfin-android-v${project.getVersionName()}")

dependencies {
    // Version TV : version minimale imposée à une bibliothèque tirée par media3
    constraints {
        implementation(libs.guava)
    }

    // Journal de la bibliothèque Jellyfin 1.8 (comme l’amont)
    implementation(libs.slf4j.timber)

    // Kotlin
    implementation(libs.bundles.coroutines)
    implementation(libs.kotlin.serialization.json)

    // Core
    implementation(libs.bundles.koin)
    implementation(libs.androidx.core)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.fragment)
    coreLibraryDesugaring(libs.androiddesugarlibs)

    // Lifecycle
    implementation(libs.bundles.androidx.lifecycle)

    // UI
    implementation(libs.google.material)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.webkit)
    implementation(libs.modernandroidpreferences)

    // Jetpack Compose
    implementation(libs.bundles.compose)

    // Network
    val sdkVersion = findProperty("sdk.version")?.toString()
    implementation(libs.jellyfin.sdk) {
        // Change version if desired
        when (sdkVersion) {
            "local" -> version { strictly(JellyfinSdk.LOCAL) }
            "snapshot" -> version { strictly(JellyfinSdk.SNAPSHOT) }
            "unstable-snapshot" -> version { strictly(JellyfinSdk.SNAPSHOT_UNSTABLE) }
        }
    }
    implementation(libs.bundles.coil)

    // Media
    implementation(libs.androidx.media)
    implementation(libs.bundles.androidx.media3)

    // Room
    implementation(libs.bundles.androidx.room)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Monitoring
    implementation(libs.timber)

    // Testing
    testImplementation(libs.junit.api)
    testRuntimeOnly(libs.junit.engine)
    testImplementation(libs.bundles.kotest)
    testImplementation(libs.mockk)
    androidTestImplementation(libs.bundles.androidx.test)

    // Formatting rules for detekt
    detektPlugins(libs.detekt.formatting)
}

tasks {
    withType<Detekt> {
        reports {
            sarif.required.set(true)
        }
    }

    // Testing
    withType<Test> {
        useJUnit()
        testLogging {
            events(
                org.gradle.api.tasks.testing.logging.TestLogEvent.FAILED,
                org.gradle.api.tasks.testing.logging.TestLogEvent.STANDARD_ERROR,
                org.gradle.api.tasks.testing.logging.TestLogEvent.SKIPPED
            )
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            showExceptions = true
            showCauses = true
            showStackTraces = true
        }
    }

    // Version publiée : refuser de construire sans la clé de release. Un APK non signé sortait sans
    // erreur et ne s'installe pas par-dessus les versions publiées (EXG-005)
    matching { it.name.matches(Regex("""(package|bundle)\w*Release""")) }.configureEach {
        doFirst {
            if (android.signingConfigs.findByName("release") == null) {
                throw GradleException(
                    "Version publiée sans signature : définir keystore.file, keystore.password, " +
                        "signing.key.alias et signing.key.password (propriétés ou variables KEYSTORE_FILE…)",
                )
            }
        }
    }

    register("versionTxt") {
        doLast {
            val path = layout.buildDirectory.file("version.txt").get().asFile

            val versionString = "v${android.defaultConfig.versionName}=${android.defaultConfig.versionCode}"
            println("Writing [$versionString] to $path")
            path.writeText("$versionString\n")
        }
    }
}

/**
 * Code de version de la version TV, X.Y.Z ou X.Y.Z.N (N = compteur de publication, 0 à 99), toutes stables :
 * 2.7.4 -> 2070400, 2.7.4.3 -> 2070403.
 * Doit rester identique à TvUpdateChecker.versionCodeOf (Gradle ne peut pas importer le code de l'appli) ;
 * verrouillé par TvUpdateCheckerTest.
 */
fun tvVersionCode(versionName: String): Int {
    val parts = versionName.split('.').map { it.toIntOrNull() ?: 0 }
    val (major, minor, patch, build) = (parts + listOf(0, 0, 0, 0)).take(4)
    return major * 1_000_000 + minor * 10_000 + patch * 100 + build.coerceIn(0, 99)
}