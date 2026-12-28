plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

/**
 * The Android system image the screenshot tests draw with. Robolectric would download it by itself
 * at test time, with no retries and no cache, which made the Screenshots job fail at random. Gradle
 * fetches it like any other dependency instead. When updating Robolectric or the tests' SDK, the
 * version here must be the one Robolectric asks for: a mismatch fails with that version in the error.
 */
val robolectricAndroid = "org.robolectric:android-all-instrumented:15-robolectric-13954326-i7"

/** True when screenshot tests were asked for: ./gradlew testDebugUnitTest -Pscreens */
val screens = project.hasProperty("screens")

/** The code style checker. ktlint reads its few settings from .editorconfig. */
val ktlint: Configuration by configurations.creating

tasks.register<JavaExec>("styleCheck") {
    group = "verification"
    description = "Checks the code style. Fix most problems with styleFix."
    classpath = ktlint
    mainClass.set("com.pinterest.ktlint.Main")
    args("src/**/*.kt")
}
tasks.register<JavaExec>("styleFix") {
    group = "formatting"
    description = "Fixes the code style where it can, and lists what's left."
    classpath = ktlint
    mainClass.set("com.pinterest.ktlint.Main")
    jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED")
    args("-F", "src/**/*.kt")
}

val robolectricSdk: Configuration by configurations.creating { isTransitive = false }
val copyRobolectricAndroid by tasks.registering(Copy::class) {
    from(robolectricSdk)
    into(layout.buildDirectory.dir("robolectric"))
}

android {
    namespace = "io.github.lionblaze55.vigil"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.lionblaze55.vigil"
        minSdk = 26
        targetSdk = 35
        versionCode = 9
        versionName = "0.1.8"
    }

    // Release signing. CI passes the keystore through environment variables (repo secrets);
    // without them, release builds fall back to the debug key so they still install.
    // See docs/Releasing.md.
    val ksFile = System.getenv("VIGIL_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (ksFile != null) create("release") {
            storeFile = ksFile
            storePassword = System.getenv("VIGIL_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("VIGIL_KEY_ALIAS")
            keyPassword = System.getenv("VIGIL_KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            // Its own id and name (src/debug/res), so a test build sits next to the real app on your
            // phone instead of refusing to install over it.
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.isReturnDefaultValues = true
        unitTests.all {
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            it.maxHeapSize = "3g"
            if (screens) {
                it.dependsOn(copyRobolectricAndroid)
                it.systemProperty("robolectric.offline", "true")
                it.systemProperty("robolectric.dependency.dir", copyRobolectricAndroid.get().destinationDir.path)
            }
        }
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    if (screens) {
        sourceSets["test"].java.srcDir("src/screens/java")
        sourceSets["test"].resources.srcDir("src/screens/resources")
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    val media3 = "1.5.1"
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // Live view and listening: ExoPlayer with its RTSP module, run inside a MediaSessionService
    // so audio keeps playing with the screen off.
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-rtsp:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.media3:media3-ui:$media3")

    ktlint("com.pinterest.ktlint:ktlint-cli:1.5.0") {
        attributes { attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL)) }
    }

    testImplementation("junit:junit:4.13.2")
    // Android's own JSON classes are empty stubs in unit tests; this is the same code, working.
    testImplementation("org.json:json:20240303")
    // Screenshot tests (src/screens/) render every screen with Robolectric. They need large
    // downloads from Maven Central, so they only run with -Pscreens (CI does this).
    if (screens) {
        robolectricSdk(robolectricAndroid)
        testImplementation("org.robolectric:robolectric:4.17")
        testImplementation("org.robolectric:nativeruntime-dist-compat:1.0.17")
        testImplementation("androidx.compose.ui:ui-test-junit4")
        testImplementation("androidx.test:core:1.6.1")
    }
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
