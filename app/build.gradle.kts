import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.chaquopy)
}

android {
    namespace = "app.pocketkoan"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.pocketkoan"
        minSdk = 26
        targetSdk = 36
        versionCode = (System.getenv("POCKETKOAN_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("POCKETKOAN_VERSION_NAME") ?: "0.7.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }
        // Release builds for a single ABI are much smaller: ./gradlew assembleRelease -Pabi=arm64-v8a
        val singleAbi = (project.findProperty("abi") as String?)?.trim()
        ndk {
            abiFilters += if (singleAbi.isNullOrBlank()) {
                listOf("arm64-v8a", "x86_64")
            } else {
                listOf(singleAbi)
            }
        }
    }

    val releaseKeystore = System.getenv("POCKETKOAN_KEYSTORE")
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = rootProject.file(releaseKeystore)
                storePassword = System.getenv("POCKETKOAN_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("POCKETKOAN_KEY_ALIAS")
                keyPassword = System.getenv("POCKETKOAN_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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

    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

// MigrationTestHelper reads the exported schemas from the test assets, not from the disk
// path above; without this line the tests fail with "Cannot find the schema file".
android {
    sourceSets {
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }
}

// A numpy wheel for CPython 3.13 / arm64 comes only from chaquo.com, which drops the
// connection here. The runner already allows numpy, so installing it later needs only
// one line: install("numpy==1.26.2").
chaquopy {
    defaultConfig {
        version = "3.13"
        pip {
            // Pure-Python math stack: no native wheels, no extra ABI size.
            install("sympy==1.14.0")
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.jsoup)
    implementation(libs.pdfbox.android)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.exifinterface)
    implementation(libs.mlkit.text.recognition)

    implementation(libs.markwon.core)
    implementation(libs.markwon.latex)
    implementation(libs.markwon.tables)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kxml2)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.truth)
    androidTestImplementation(libs.androidx.room.testing)
    debugImplementation(libs.compose.ui.test.manifest)
}
