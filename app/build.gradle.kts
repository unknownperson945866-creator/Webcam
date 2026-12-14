import org.gradle.api.tasks.Exec
import org.gradle.api.tasks.Copy

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val prepareOriginalWebEngine by tasks.registering(Exec::class) {
    group = "build setup"
    description = "Installs the upstream Three.js/MediaPipe runtime and downloads the pinned upstream task models."
    workingDir(rootProject.projectDir)
    commandLine("npm", "ci")
    onlyIf {
        val required = listOf(
            rootProject.file("node_modules/three"),
            rootProject.file("node_modules/lil-gui"),
            rootProject.file("node_modules/@mediapipe/tasks-vision"),
            rootProject.file("models/face_landmarker.task"),
            rootProject.file("models/pose_landmarker_lite.task"),
            rootProject.file("models/pose_landmarker_full.task")
        )
        required.any { !it.exists() }
    }
}

val bundleOriginalWebEngine by tasks.registering(Copy::class) {
    group = "build setup"
    description = "Packages the upstream web engine, vendor runtime and MediaPipe model files into Android assets."
    dependsOn(prepareOriginalWebEngine)
    into(layout.projectDirectory.dir("src/main/assets/www"))
    from(rootProject.file("index.html"))
    from(rootProject.file("src")) { into("src") }
    from(rootProject.file("models")) { into("models") }
    from(rootProject.file("node_modules/three")) { into("vendor/three") }
    from(rootProject.file("node_modules/lil-gui")) { into("vendor/lil-gui") }
    from(rootProject.file("node_modules/@mediapipe/tasks-vision")) { into("vendor/@mediapipe/tasks-vision") }
}

tasks.named("preBuild").configure { dependsOn(bundleOriginalWebEngine) }

android {
    namespace = "com.minecraftvtuber.studio"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.minecraftvtuber.studio"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources { noCompress += listOf("task", "wasm") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES")
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.03.00")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    implementation("io.ktor:ktor-server-core-jvm:3.1.3")
    implementation("io.ktor:ktor-server-cio-jvm:3.1.3")
    implementation("io.ktor:ktor-server-websockets-jvm:3.1.3")
    implementation("com.google.zxing:core:3.5.3")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
}
