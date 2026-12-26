import groovy.json.JsonSlurper
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

/**
 * La dirección del backend sale de `dev.json` y `prod.json`, en la raíz del
 * repositorio y fuera de git porque es público.
 * Para una prueba puntual: `-PapiBaseUrl=http://10.0.2.2:8010`.
 */
fun apiBaseUrl(file: String, fallback: String): String {
    (findProperty("apiBaseUrl") as String?)?.let { return it.trimEnd('/') }
    val json = rootDir.resolve("../$file")
    if (!json.exists()) return fallback
    val url = (JsonSlurper().parse(json) as Map<*, *>)["API_BASE_URL"] as String?
    return (url ?: fallback).trimEnd('/')
}

fun properties(name: String) = Properties().apply {
    val file = rootDir.resolve(name)
    if (file.exists()) file.inputStream().use(::load)
}

val signing = properties("keystore.properties")
val version = properties("version.properties")

android {
    namespace = "gt.lavaliente.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "gt.lavaliente.app"
        minSdk = 26
        targetSdk = 36
        versionCode = version.getProperty("code").trim().toInt()
        versionName = version.getProperty("name").trim()
        androidResources.localeFilters += "es"
        ksp { arg("room.schemaLocation", "$projectDir/schemas") }
    }

    signingConfigs {
        if (signing.isNotEmpty()) {
            create("release") {
                storeFile = rootDir.resolve(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".dev"
            resValue("string", "app_name", "Valiente Dev")
            buildConfigField("String", "API_BASE_URL", "\"${apiBaseUrl("dev.json", "http://10.0.2.2:8000")}\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            resValue("string", "app_name", "La Valiente")
            // Sin prod.json la compilación sale apuntando a una dirección que no
            // existe, y eso se nota en el primer inicio de sesión: mejor que
            // publicar en silencio contra el backend de desarrollo.
            buildConfigField("String", "API_BASE_URL", "\"${apiBaseUrl("prod.json", "https://falta-prod-json.invalid")}\"")
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            // Con -Pemulador también corre en el emulador, que con lo de arriba se cierra al abrir.
            if (providers.gradleProperty("emulador").isPresent) ndk { abiFilters += "x86_64" }
            // Sin llave propia se firma con la de depuración, para poder instalar
            // y probar. Ver README: hay que crear la definitiva antes de repartirla.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        create("prueba") {
            initWith(getByName("release"))
            // La misma compilación optimizada, apuntada al backend de desarrollo y
            // con soporte de emulador: para medir y revisar lo que se va a entregar.
            applicationIdSuffix = ".prueba"
            resValue("string", "app_name", "Valiente Prueba")
            buildConfigField("String", "API_BASE_URL", "\"${apiBaseUrl("dev.json", "http://10.0.2.2:8000")}\"")
            ndk { abiFilters += "x86_64" }
            matchingFallbacks += "release"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }

    packaging.resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "DebugProbesKt.bin", "kotlin/**")
    testOptions.unitTests.isReturnDefaultValues = true
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        optIn.addAll(
            "androidx.compose.material3.ExperimentalMaterial3Api",
            "androidx.compose.foundation.ExperimentalFoundationApi",
            "androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "kotlinx.coroutines.ExperimentalCoroutinesApi",
            "kotlinx.coroutines.FlowPreview",
        )
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.process)
    implementation(libs.navigation.compose)
    implementation(libs.core.ktx)
    implementation(libs.core.splashscreen)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.work.runtime)
    implementation(libs.sqlcipher)
    implementation(libs.okhttp)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)
    implementation(libs.profileinstaller)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
