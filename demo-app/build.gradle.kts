import com.android.build.api.variant.impl.VariantOutputImpl

plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = gropify.project.demo.app.packageName
    compileSdk = gropify.project.android.compileSdk
    ndkVersion = gropify.project.android.ndk.version

    signingConfigs {
        create("universal") {
            keyAlias = gropify.project.demo.app.signing.keyAlias
            keyPassword = gropify.project.demo.app.signing.keyPassword
            storeFile = rootProject.file(gropify.project.demo.app.signing.storeFilePath)
            storePassword = gropify.project.demo.app.signing.storePassword
            enableV1Signing = true
            enableV2Signing = true
        }
    }
    defaultConfig {
        applicationId = gropify.project.demo.app.packageName
        minSdk = gropify.project.android.legacy.minSdk
        targetSdk = gropify.project.android.targetSdk
        versionName = gropify.project.demo.app.versionName +
            gropify.github.ci.commit.id.let { if (it.isNotBlank()) "-$it" else "" }
        versionCode = gropify.project.demo.app.versionCode
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        externalNativeBuild {
            cmake { arguments += "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON" }
        }
    }
    buildTypes {
        all { signingConfig = signingConfigs.getByName("universal") }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    externalNativeBuild {
        cmake {
            path("src/main/cpp/CMakeLists.txt")
            version = gropify.project.android.cmake.version
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        buildConfig = true
        viewBinding = true
    }
    lint { checkReleaseBuilds = false }
    androidResources.additionalParameters += listOf("--allow-reserved-package-id", "--package-id", "0x37")
}

androidComponents {
    onVariants(selector().all()) {
        it.outputs.forEach { output ->
            val currentType = it.buildType
            val currentVersion = "${output.versionName.get()}(${output.versionCode.get()})"
            if (output is VariantOutputImpl)
                output.outputFileName.set("${gropify.project.name}-demo-v$currentVersion-$currentType.apk")
        }
    }
}

dependencies {
    implementation(libs.project.promote)
    implementation(platform(libs.kavaref.bom))
    implementation(libs.kavaref.core)
    implementation(libs.kavaref.android)
    implementation(libs.kavaref.extension)
    implementation(libs.betterandroid.ui.component)
    implementation(libs.betterandroid.ui.extension)
    implementation(libs.betterandroid.system.extension)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
}