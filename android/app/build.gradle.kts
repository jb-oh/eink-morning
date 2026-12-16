plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.einkmorning"
    compileSdk = 37
    defaultConfig {
        applicationId = "app.einkmorning"
        minSdk = 29
        targetSdk = 28
        versionCode = 1
        versionName = "1.0"
        val baseUrl = providers.gradleProperty("dashboardBaseUrl")
            .getOrElse("https://jb-oh.github.io/eink-morning/")
        require(baseUrl.startsWith("https://") && !baseUrl.contains('"') && !baseUrl.contains('\\'))
        buildConfigField("String", "DASHBOARD_BASE_URL", "\"${baseUrl.trimEnd('/')}/\"")
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        // Target API 28 permits Wi-Fi radio control on the sideloaded Onyx app.
        warning += "ExpiredTargetSdkVersion"
    }
}

androidComponents {
    beforeVariants(selector().withBuildType("debug")) { variant ->
        variant.hostTests[com.android.build.api.variant.HostTestBuilder.UNIT_TEST_TYPE]?.enable = true
    }
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.dadb)
    testImplementation(libs.junit)
}
