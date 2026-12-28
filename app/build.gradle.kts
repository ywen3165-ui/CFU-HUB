plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.campushub.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.campushub.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0-alpha"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.koin.android)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)

    implementation(project(":core:common"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:network"))
    implementation(project(":core:data"))
    implementation(project(":service:contract"))
    implementation(project(":service:chaoxing"))
    implementation(project(":service:tmall"))
    implementation(project(":service:wanxiao"))
    implementation(project(":service:daomeng"))
    implementation(project(":service:pangguai"))
    implementation(project(":service:quzhi"))
    implementation(project(":service:shandong"))
    implementation(project(":feature:home"))
    implementation(project(":feature:today"))
    implementation(project(":feature:services"))
    implementation(project(":feature:me"))
    implementation(project(":feature:chaoxing"))
    implementation(project(":feature:quzhi"))
    implementation(project(":feature:tmall"))
    implementation(project(":feature:daomeng"))
    implementation(project(":feature:wanxiao"))
    implementation(project(":feature:shandong"))
}
