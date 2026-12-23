@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)

import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)

    // A plain JVM target: the protocol and crypto run (and are tested) on
    // the desktop JVM too, which keeps the tests fast and needs no device.
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    android {
        namespace = "org.radiotube.ghvisualize.shared"
        compileSdk = libs.versions.compileSdk.get().toInt()
        minSdk = libs.versions.minSdk.get().toInt()
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        withHostTest {}
    }

    // jvmShared: code for both JVM-based targets (Android and the JVM), where
    // the cryptography comes from BouncyCastle.
    applyDefaultHierarchyTemplate {
        common {
            group("jvmShared") {
                withJvm()
                withCompilations { it.platformType == KotlinPlatformType.androidJvm }
            }
        }
    }

    sourceSets {
        all {
            languageSettings.optIn("kotlin.io.encoding.ExperimentalEncodingApi")
        }
        commonMain.dependencies {
            api(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        getByName("jvmSharedMain").dependencies {
            implementation(libs.bouncycastle.prov)
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.test.junit)
            implementation(libs.junit)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.kotlin.test.junit)
            implementation(libs.junit)
        }
    }
}

// The interop steps (InteropStepTest) read these; without them they are skipped.
tasks.withType<Test>().configureEach {
    listOf("GHV_INTEROP_STEP", "GHV_INTEROP_STORE", "GHV_INTEROP_WORK").forEach { name ->
        System.getenv(name)?.let { environment(name, it) }
    }
    testLogging { events("failed", "skipped"); showStandardStreams = System.getenv("GHV_INTEROP_STEP") != null }
}
