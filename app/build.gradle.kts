import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

/**
 * Configuración local de desarrollo que no se sube al repositorio.
 * `local.properties` ya está en `.gitignore`; aquí solo se leen claves
 * opcionales (nunca se imprimen).
 */
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.reader().use { load(it) }
}

/**
 * Credenciales de la keystore de release. Viven en `local.properties`
 * (ignorado por git) y nunca se imprimen. Si faltan, `assembleDebug` y las
 * pruebas siguen funcionando; `assembleRelease` produce un APK sin firmar.
 */
val releaseStoreFile = localProperties.getProperty("secureup.storeFile")
val releaseStorePassword = localProperties.getProperty("secureup.storePassword")
val releaseKeyAlias = localProperties.getProperty("secureup.keyAlias")
val releaseKeyPassword = localProperties.getProperty("secureup.keyPassword")
val hasReleaseSigning = !releaseStoreFile.isNullOrBlank() &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()

android {
    namespace = "com.secureup.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.secureup.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "26.3.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            // Por defecto, emulador -> backend de Docker en el host (10.0.2.2).
            // Teléfono físico: `adb reverse tcp:8080 tcp:8080` y definir
            // secureup.debugApiBaseUrl=http://127.0.0.1:8080/ en local.properties
            // (o pasarla con -Psecureup.debugApiBaseUrl=...).
            val configuredUrl = (project.findProperty("secureup.debugApiBaseUrl") as String?)
                ?: localProperties.getProperty("secureup.debugApiBaseUrl")
                ?: "http://10.0.2.2:8080/"
            require(configuredUrl.startsWith("http://") || configuredUrl.startsWith("https://")) {
                "secureup.debugApiBaseUrl debe empezar por http:// o https:// (valor actual: $configuredUrl)"
            }
            val baseUrl = if (configuredUrl.endsWith("/")) configuredUrl else "$configuredUrl/"
            buildConfigField("String", "API_BASE_URL", "\"$baseUrl\"")
        }
        release {
            // El default es el backend desplegado en AWS; -Psecureup.apiBaseUrl
            // existe para apuntar a otro entorno al publicar (por ejemplo, uno local).
            val configuredUrl = (project.findProperty("secureup.apiBaseUrl") as String?)
                ?: "https://secureup-api.ddns.net/"
            require(configuredUrl.startsWith("https://")) {
                "secureup.apiBaseUrl debe usar HTTPS en release (valor actual: $configuredUrl)"
            }
            val baseUrl = if (configuredUrl.endsWith("/")) configuredUrl else "$configuredUrl/"
            buildConfigField("String", "API_BASE_URL", "\"$baseUrl\"")
            // Sin credenciales locales el APK sale sin firmar (solo para CI o
            // compilaciones de verificación), nunca para distribuir.
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.retrofit)
    implementation(libs.retrofit.scalars)
    implementation(libs.retrofit.gson)

    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.mlkit.barcode)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
