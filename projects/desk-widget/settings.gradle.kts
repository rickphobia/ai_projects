pluginManagement {
    repositories {
        google()
        // Set only on a retry, after a server refused (scripts/retry-on-download-error.sh).
        providers.environmentVariable("MAVEN_CENTRAL_COPY").orNull?.let { maven(it) { name = "MavenCentralCopy" } }
        mavenCentral()
        gradlePluginPortal()
    }
}

buildscript {
    configurations.named("classpath") {
        resolutionStrategy.activateDependencyLocking()
    }
}

plugins {
    // Downloads the pinned JDK when this machine lacks it. The version catalog cannot be used in
    // this block, so this one version lives here.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        providers.environmentVariable("MAVEN_CENTRAL_COPY").orNull?.let { maven(it) { name = "MavenCentralCopy" } }
        mavenCentral()
    }
}

rootProject.name = "desk-widget"

include(":core", ":app")
