plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Resolve each pinned SDK separately (Gradle would otherwise select only the highest
// version of the same module). These are test-only artifacts, never APK dependencies.
val robolectricSdkVersions = listOf(
    "12-robolectric-7732740-i7",
    "13-robolectric-9030017-i7",
    "15-robolectric-12650502-i7"
)
val robolectricRuntimes = robolectricSdkVersions.map { version ->
    configurations.detachedConfiguration(
        dependencies.create("org.robolectric:android-all-instrumented:$version")
    ).apply { isTransitive = false }
}
val robolectricDir = layout.buildDirectory.dir("robolectric-runtimes")
val prepareRobolectricRuntimes = tasks.register<Sync>("prepareRobolectricRuntimes") {
    from(robolectricRuntimes)
    into(robolectricDir)
}

android {
    namespace = "com.personal.sotwidget"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.personal.sotwidget"
        minSdk = 31
        targetSdk = 35
        versionCode = providers.gradleProperty("appVersionCode").orElse("1").get().toInt()
        versionName = providers.gradleProperty("appVersionName").orElse("1.0.0").get()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    signingConfigs {
        create("release") {
            storeFile = file(System.getenv("ANDROID_KEYSTORE_PATH") ?: "release-keystore.jks")
            storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD") ?: ""
            keyAlias = System.getenv("ANDROID_KEY_ALIAS") ?: ""
            keyPassword = System.getenv("ANDROID_KEY_PASSWORD") ?: ""
        }
    }

    buildTypes {
        create("launcherPreview") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-preview"
            matchingFallbacks += "debug"
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    testOptions.unitTests.isIncludeAndroidResources = true
    // Gradle resolves and caches the runtime jars before tests, instead of
    // allowing every test sandbox to retry Maven Central independently.
    testOptions.unitTests.all {
        it.dependsOn(prepareRobolectricRuntimes)
        it.systemProperty("robolectric.dependency.dir", robolectricDir.get().asFile.absolutePath)
        it.systemProperty("robolectric.offline", "true")
    }

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    testImplementation("androidx.work:work-testing:2.10.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
}
