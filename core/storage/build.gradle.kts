plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.fileflow.core.storage"
    compileSdk = 37

    defaultConfig {
        minSdk = 23
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":core:model"))
    api(project(":core:transport"))
    implementation(libs.coroutines.core)
    implementation(libs.androidx.documentfile)
    testImplementation(libs.junit)
}
