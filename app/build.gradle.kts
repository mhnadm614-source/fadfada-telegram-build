plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

import org.gradle.api.tasks.Copy

val androidKeystorePath = System.getenv("ANDROID_KEYSTORE_PATH")
val androidKeyAlias = System.getenv("ANDROID_KEY_ALIAS")
val androidKeyPassword = System.getenv("ANDROID_KEY_PASSWORD")
val androidStorePassword = System.getenv("ANDROID_STORE_PASSWORD")
val hasReleaseSigning = !androidKeystorePath.isNullOrBlank() &&
    !androidKeyAlias.isNullOrBlank() &&
    !androidKeyPassword.isNullOrBlank() &&
    !androidStorePassword.isNullOrBlank()

val tdlibArchive = layout.projectDirectory.file("libs/tdlib.zip")
val generatedTdlibJava = layout.buildDirectory.dir("generated/tdlib/java")
val generatedTdlibJni = layout.buildDirectory.dir("generated/tdlib/jniLibs")

val prepareTdlibJava by tasks.registering(Copy::class) {
    from(zipTree(tdlibArchive)) {
        include("tdlib/java/**/*.java")
        eachFile { path = path.removePrefix("tdlib/java/") }
        includeEmptyDirs = false
    }
    into(generatedTdlibJava)
}

val prepareTdlibNative by tasks.registering(Copy::class) {
    from(zipTree(tdlibArchive)) {
        include("tdlib/libs/**/*.so")
        eachFile { path = path.removePrefix("tdlib/libs/") }
        includeEmptyDirs = false
    }
    into(generatedTdlibJni)
}

android {
    namespace = "com.fadfada.telegram"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.fadfada.telegram"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "0.4"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(androidKeystorePath!!)
                storePassword = androidStorePassword
                keyAlias = androidKeyAlias
                keyPassword = androidKeyPassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    sourceSets {
        getByName("main") {
            java.srcDir(generatedTdlibJava)
            jniLibs.srcDir(generatedTdlibJni)
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }
}

if (tdlibArchive.asFile.exists()) {
    tasks.named("preBuild").configure {
        dependsOn(prepareTdlibJava, prepareTdlibNative)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
