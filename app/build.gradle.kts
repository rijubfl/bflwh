import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// DB bootstrap credentials live in local.properties (not committed) and are exposed via BuildConfig.
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

fun localProp(key: String): String {
    val value = localProps.getProperty(key).orEmpty()
    return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}

android {
    namespace = "com.bfl.bflwh"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.bflgroup.bflwh"
        minSdk = 26
        targetSdk = 36
        versionCode = 14
        versionName = "1.13"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"


        // Warehouse SQL Server login (server IP comes from the selected country)
        buildConfigField("String", "WH_DB_USER", localProp("wh.db.user"))
        buildConfigField("String", "WH_DB_PASSWORD", localProp("wh.db.password"))
        // Robot / sorter API tokens
        buildConfigField("String", "ROBO_CHUTE_STATUS_TOKEN", localProp("wh.robo.chute.status.token"))
        buildConfigField("String", "ROBO_JAFZA_MAPPING_TOKEN", localProp("wh.robo.jafza.mapping.token"))
        buildConfigField("String", "ROBO_KSA_MAPPING_TOKEN", localProp("wh.robo.ksa.mapping.token"))

        // Robot SQL Server per site (TechnoRobo / JafzaRobo / KsaRobo); host blank = the site's robo server IP
        for (site in listOf("techno", "jafza", "ksa")) {
            val p = "ROBO_${site.uppercase()}_DB"
            buildConfigField("String", "${p}_HOST", localProp("wh.robo.$site.db.host"))
            buildConfigField("String", "${p}_NAME", localProp("wh.robo.$site.db.name"))
            buildConfigField("String", "${p}_USER", localProp("wh.robo.$site.db.user"))
            buildConfigField("String", "${p}_PASSWORD", localProp("wh.robo.$site.db.password"))
        }

        // AWS RDS SQL Server (cloud): appversion check at login
        buildConfigField("String", "DB_CLOUD_HOST", localProp("db.cloud.host"))
        buildConfigField("String", "DB_CLOUD_USER", localProp("db.cloud.user"))
        buildConfigField("String", "DB_CLOUD_PASSWORD", localProp("db.cloud.password"))
        // Cloud database the app works in (e.g. BFLDATA); queries use plain table names on it
        buildConfigField("String", "DB_CLOUD_NAME", localProp("db.cloud.name"))

        buildConfigField("String", "API_BASE_URL", localProp("api.base.url"))
        buildConfigField("String", "API_TOKEN_URL", localProp("api.token.url"))
        buildConfigField("String", "API_CLIENT_ID", localProp("api.client.id"))
        buildConfigField("String", "API_CLIENT_SECRET", localProp("api.client.secret"))
        buildConfigField("String", "API_SCOPE", localProp("api.scope"))

        // Self-update: URL of version.json written by publish-update.ps1 (blank = updates off)
        buildConfigField("String", "UPDATE_URL", localProp("update.url"))
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.jtds)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
