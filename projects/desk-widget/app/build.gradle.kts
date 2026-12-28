buildscript {
    configurations.named("classpath") {
        resolutionStrategy.activateDependencyLocking()
    }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
}

dependencyLocking {
    lockAllConfigurations()
}

// The catalog holds the platform as "<major>.<minor>" because that is the SDK package's name.
// Not named compileSdkMinor: inside android { } that is the plugin's own property, still empty, so the minor was lost.
val (platformMajor, platformMinor) =
    libs.versions.compileSdk
        .get()
        .split(".")
        .map(String::toInt)

val buildNumber =
    providers
        .environmentVariable("DESK_WIDGET_BUILD_NUMBER")
        .map(String::toInt)
        .getOrElse(1)

val signingPrefixes = mapOf("release" to "DESK_WIDGET")
val signingKeyParts = listOf("KEYSTORE_FILE", "KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")

/** The variable's value. An empty one, as .env.example has them, counts as unset. */
fun setting(name: String): String? = providers.environmentVariable(name).orNull?.takeIf(String::isNotBlank)

val missingSigningVariables =
    signingPrefixes.mapValues { (_, prefix) ->
        signingKeyParts.map { part -> "${prefix}_$part" }.filter { setting(it) == null }
    }

android {
    namespace = "com.rickphobia.deskwidget"
    compileSdk {
        version = release(platformMajor) { minorApiLevel = platformMinor }
    }
    buildToolsVersion = libs.versions.buildTools.get()

    defaultConfig {
        applicationId = "com.rickphobia.deskwidget"
        minSdk =
            libs.versions.minSdk
                .get()
                .toInt()
        targetSdk =
            libs.versions.targetSdk
                .get()
                .toInt()
        versionCode = buildNumber
        val addresses =
            mapOf(
                "DOOR_URL" to "https://door.invalid/door/",
                "PAGE_URL" to "https://page.invalid/desk/queue",
            )
        addresses.forEach { (name, fallback) ->
            val address = setting("DESK_WIDGET_$name") ?: fallback
            require(address.none { it == '"' || it == 92.toChar() || it.isWhitespace() })
            buildConfigField("String", name, "\"$address\"")
        }
        versionName = buildNumber.toString()
    }

    // Code under test may log: android.util.Log's stub then does nothing instead of throwing.
    testOptions { unitTests.isReturnDefaultValues = true }

    signingConfigs {
        signingPrefixes.filterKeys { missingSigningVariables.getValue(it).isEmpty() }.forEach { (buildType, prefix) ->
            create(buildType) {
                storeFile = file(setting("${prefix}_KEYSTORE_FILE")!!)
                storePassword = setting("${prefix}_KEYSTORE_PASSWORD")
                keyAlias = setting("${prefix}_KEY_ALIAS")
                keyPassword = setting("${prefix}_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        // Version bumps are a deliberate change in libs.versions.toml, not something a new
        // release upstream should turn into a red build overnight.
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable", "OldTargetApi")
    }
}

kotlin {
    jvmToolchain(
        libs.versions.jdk
            .get()
            .toInt(),
    )
}

dependencies {
    implementation(project(":core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.work)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.unifiedpush.connector)

    testImplementation(libs.junit)
}

// Without this, a release build with no key would quietly produce an unsigned APK.
missingSigningVariables.forEach { (buildType, missing) ->
    val buildTypeName = buildType.replaceFirstChar(Char::uppercase)
    val checkSigning =
        tasks.register("check${buildTypeName}Signing") {
            description = "Fails, naming the missing variables, when the $buildType signing key is not configured."
            doLast {
                if (missing.isNotEmpty()) {
                    throw GradleException(
                        "$buildTypeName signing is not configured: set ${missing.joinToString()} " +
                            "(see .env.example and the README's \"Signing key\" section).",
                    )
                }
            }
        }
    tasks.matching { it.name == "package$buildTypeName" }.configureEach { dependsOn(checkSigning) }
}

ktlint {
    version.set(libs.versions.ktlint)
    android.set(true)
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt.yml"))
}
