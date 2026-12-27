plugins { id("com.android.application") version "9.2.1" }

android {
    namespace = "com.klee.updater"
    compileSdk = 37
    compileSdkMinor = 1
    defaultConfig {
        applicationId = "com.klee.updater"
        minSdk = 33
        targetSdk = 33
        versionCode = 1
        versionName = "1.0"
    }
    androidResources {
        localeFilters += listOf("en", "tr")
    }
    sourceSets["main"].apply {
        manifest.srcFile("AndroidManifest.xml")
        java.directories.apply { clear(); add("src") }
        res.directories.apply { clear(); add("res") }
    }
    packaging {
        resources.excludes += listOf("META-INF/*.version", "META-INF/*.kotlin_module", "kotlin/**", "DebugProbesKt.bin")
    }
    signingConfigs.create("klee") {
        storeFile = file("klee.jks"); storePassword = System.getenv("KS_PASS"); keyAlias = "k"; keyPassword = System.getenv("KS_PASS")
    }
    buildTypes["release"].apply {
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard.pro")
        signingConfig = signingConfigs["klee"]
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    lint { checkReleaseBuilds = false }
}

dependencies {
    implementation("io.github.tribalfs:oneui-design:0.9.20+oneui8") {
        // Karekod/kamera/ML bagimliliklari kullanilmiyor
        exclude(group = "com.google.mlkit"); exclude(group = "com.google.android.gms")
        exclude(group = "androidx.camera"); exclude(group = "com.google.zxing")
    }
}

// SESL, ayni adli AndroidX modullerinin yerine gecer; ikisi birden gelirse siniflar cakisir
configurations.configureEach {
    for (m in listOf("core", "core-ktx", "fragment", "fragment-ktx", "customview", "coordinatorlayout", "drawerlayout", "viewpager",
        "viewpager2", "appcompat", "preference", "recyclerview", "slidingpanelayout", "swiperefreshlayout"))
        exclude(group = "androidx." + m.removeSuffix("-ktx"), module = m)
    exclude(group = "com.google.android.material", module = "material")
}
