import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.androidx.room)
    alias(libs.plugins.androidx.navigation.safeargs)
}

if (file("google-services.json").isFile) {
    apply(plugin = "com.google.gms.google-services")
}

val localProperties = Properties().apply {
    val localFile = rootProject.file("local.properties")
    if (localFile.isFile) localFile.inputStream().use { load(it) }
}

fun configValue(name: String): String = "\"" + (localProperties.getProperty(name) ?: "")
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")
    .replace("\r", "\\r")
    .replace("\n", "\\n") + "\""

android {
    namespace = "vn.edu.lwd7071.androidfinalproject"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "vn.edu.lwd7071.androidfinalproject"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "MESSAGE_API_BASE_URL", configValue("MESSAGE_API_BASE_URL"))
        buildConfigField("boolean", "USE_FIREBASE_EMULATORS", "false")
        buildConfigField("boolean", "PHASE2_LOCAL_API", "false")
        buildConfigField("boolean", "DEMO_INBOX", "false")
        buildConfigField("boolean", "PHOTO_WALLPAPERS", (localProperties.getProperty("PHOTO_WALLPAPERS") == "true").toString())
        val groupVideoCalls = providers.gradleProperty("groupVideoCalls").orNull
            ?: localProperties.getProperty("GROUP_VIDEO_CALLS")
        buildConfigField("boolean", "GROUP_VIDEO_CALLS", (groupVideoCalls == "true").toString())
    }

    buildTypes {
        debug {
            val useEmulators = providers.gradleProperty("useFirebaseEmulators").orNull == "true"
            buildConfigField("boolean", "USE_FIREBASE_EMULATORS", useEmulators.toString())
            val localApi = useEmulators && providers.gradleProperty("phase2LocalApi").orNull == "true"
            if (localApi) {
                buildConfigField("boolean", "PHASE2_LOCAL_API", "true")
                buildConfigField("String", "MESSAGE_API_BASE_URL", "\"http://10.0.2.2:8089\"")
            }
            val demoInbox = providers.gradleProperty("demoInbox").orNull == "true"
            buildConfigField("boolean", "DEMO_INBOX", demoInbox.toString())
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

room { schemaDirectory("$projectDir/schemas") }

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.lifecycle.livedata)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.navigation.fragment)
    implementation(libs.androidx.navigation.ui)
    implementation(libs.material)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.work.runtime)
    implementation(libs.guava.android)
    implementation(libs.androidx.swiperefresh)
    implementation(libs.androidx.slidingpane)
    implementation(libs.androidx.credentials.core)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)
    implementation(libs.glide)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.google.play.services.location)
    implementation(libs.maplibre.android)
    implementation(libs.androidx.biometric)
    implementation(libs.webrtc)
    implementation(libs.livekit)
    implementation(libs.timber)
    annotationProcessor(libs.androidx.room.compiler)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
