buildscript {
    repositories { mavenCentral() }
    dependencies { classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.20") }
}
plugins {
    id("com.android.application") version "9.2.1"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20"
}

val embedded = providers.gradleProperty("wetypeEmbedded").orNull == "true"
if (embedded) layout.buildDirectory.set(rootProject.layout.projectDirectory.dir(".work/60201-embedded/module-build"))

android {
    namespace = "local.wetype.couiglass"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    buildFeatures.compose = true
    buildFeatures.buildConfig = true

    // Only the standalone settings app checks GitHub for module releases.
    if (!embedded) {
        for (type in listOf("debug", "release")) {
            sourceSets.getByName(type).manifest.srcFile("src/normal/AndroidManifest.xml")
        }
    }

    defaultConfig {
        applicationId = "local.wetype.couiglass"
        minSdk = 31
        targetSdk = 37
        versionCode = 39
        versionName = "0.7.0"
        buildConfigField("boolean", "EMBEDDED", embedded.toString())
    }

    buildTypes {
        debug {
            // The locally distributed APK uses this signing config. Debuggable Compose disables R8 optimizations.
            isDebuggable = embedded || providers.gradleProperty("wetypeDebuggable").orNull == "true"
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging.resources.merges += "META-INF/xposed/*"
}

dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("io.github.libxposed:service:102.0.0")
    implementation("io.github.itoseo:coui:17.0.2")
    implementation("com.caverock:androidsvg-aar:1.4")
    implementation("com.materialkolor:material-color-utilities-jvm:4.1.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.dynamicanimation:dynamicanimation:1.1.0")
    testImplementation("junit:junit:4.13.2")
}
