import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// The campus shell stays in Compose. Build the Flutter data engine and its WebView
// plugins against this Android project, with no second Gradle wrapper or launcher.
val parcelModule = rootProject.file("parcly")
val parcelOutput = parcelModule.resolve("build/android_host")
val prepareParcly by tasks.registering(Exec::class) {
    workingDir(parcelModule)
    inputs.files(fileTree(parcelModule) {
        include("lib/**", "plugins/**", "tool/**", "pubspec.yaml", "pubspec.lock", "LICENSE", ".metadata")
        exclude("**/build/**", "**/.dart_tool/**")
    })
    outputs.dir(parcelOutput)
    val python = providers.gradleProperty("pythonExe").orNull
        ?: if (System.getProperty("os.name").startsWith("Windows")) "python" else "python3"
    commandLine(python, "-X", "utf8", "tool/prepare_android.py")
    if (gradle.startParameter.isOffline) args("--offline")
}

tasks.named("preBuild").configure { dependsOn(prepareParcly) }

// The private host is an intermediate. The full, signed local APK is produced
// by tools/life/build.py with the exact user-supplied module as a build input.
// This variant never adds an installer or a downloadable code path.
val personalLife = providers.gradleProperty("campusLifeModule").orNull == "true"
android {
    sourceSets["main"].apply {
        assets.srcDir(parcelOutput.resolve("assets"))
        jniLibs.srcDir(parcelOutput.resolve("jniLibs"))
        java.srcDir(parcelOutput.resolve("java"))
    }
    namespace = "com.schedule.rachelding"
    compileSdk = 36
    ndkVersion = "28.2.13676358" // strip per-ABI Flutter libraries when installed
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.schedule.rachelding.campus.pro"
        minSdk = 26
        targetSdk = 36
        // 版本号来自 gradle.properties，别写死在这里，否则每改一次版本
        // workflow 的 Gradle 缓存 key 就跟着变（它 hash 了所有 *.gradle* 文件）。
        versionCode = (project.findProperty("appVersionCode") as String?)?.toInt() ?: 1
        versionName = (project.findProperty("appVersionName") as String?) ?: "1.0"
        buildConfigField("boolean", "UPDATE_MANIFEST_ENABLED", "false")
        buildConfigField("boolean", "LIFE_LINKED", "false")

        ndk {
            // 常规调试保留 x86_64。个人集成预览包与发行包默认只发 arm64-v8a。
            // （不能和 splits.abi 同时配置，AGP 会直接报冲突，所以这里按 task 名动态选。）
            val phoneBuild = gradle.startParameter.taskNames.any {
                it.contains("Release") || (personalLife && it.contains("Preview"))
            }
            val campusUniversal = providers.gradleProperty("campusUniversal").orNull == "true"
            val campusAllAbis = providers.gradleProperty("campusAllAbis").orNull == "true"
            abiFilters.addAll(
                when {
                    campusAllAbis -> listOf("arm64-v8a", "armeabi-v7a", "x86_64")
                    phoneBuild && !campusUniversal -> listOf("arm64-v8a")
                    campusUniversal -> listOf("arm64-v8a", "armeabi-v7a")
                    else -> listOf("arm64-v8a", "x86_64")
                }
            )
        }
    }

    // 签名：正式密钥库放在项目根的 timetable-release.jks，凭据在 keystore.properties。
    // 未提供密钥时生成未签名 release，绝不使用调试签名冒充正式发布。
    signingConfigs {
        create("release") {
            val propsFile = rootProject.file(
                providers.gradleProperty("releaseSigningProperties").getOrElse("keystore.properties")
            )
            val props = Properties()
            if (propsFile.exists()) {
                propsFile.inputStream().use { props.load(it) }
            }
            val sf = props.getProperty("storeFile")?.let { p -> rootProject.file(p) }
            if (sf != null && sf.exists()) {
                storeFile = sf
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            } else {
                logger.lifecycle("未找到 release 密钥库，将生成未签名 release 包")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // 私有签名凭据只从本机文件读取。
            signingConfig = signingConfigs.getByName("release").takeIf { it.storeFile?.isFile == true }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }

        // Opt-in local performance build: release optimizations, never a production key.
        // Install over a debug build signed on this machine to compare the same timetable.
        create("preview") {
            initWith(getByName("release"))
            if (personalLife) buildConfigField("boolean", "LIFE_LINKED", "true")
            signingConfig = if (personalLife) null else signingConfigs.getByName("debug")
            isDebuggable = false
            matchingFallbacks += listOf("release")
        }
    }

    if (personalLife) {
        // Match the manifest to the JNI payload. Compact APKs extract libraries on
        // install. Direct-load APKs keep one aligned copy, trading download for disk.
        packaging.jniLibs.useLegacyPackaging =
            providers.gradleProperty("campusDirectLoad").orNull != "true"
        sourceSets.getByName("preview").apply {
            manifest.srcFile("src/life/AndroidManifest.xml")
            java.srcDir("src/life/java")
            res.srcDir("src/life/res")
        }
        // The linked Android library retains its compiled resource package 0x7f.
        androidResources.additionalParameters.addAll(listOf("--package-id", "0x80"))
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    sourceSets.getByName("main").kotlin.srcDir(parcelOutput.resolve("java"))
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // Parcly 7f38825e: Android embedding, platform views, workers and notifications.
    implementation(files(parcelOutput.resolve("flutter-embedding.jar")).builtBy(prepareParcly))
    implementation("androidx.webkit:webkit:1.15.0")
    implementation("androidx.browser:browser:1.9.0")
    implementation("androidx.window:window-java:1.5.0")
    implementation("androidx.concurrent:concurrent-futures:1.1.0")
    implementation("androidx.fragment:fragment:1.7.1")
    implementation("androidx.exifinterface:exifinterface:1.4.1")
    implementation("androidx.media:media:1.1.0")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("com.google.errorprone:error_prone_annotations:2.30.0")
    implementation("com.getkeepsafe.relinker:relinker:1.4.5")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.material.icons.extended)

    // 常用应用拖动排序：直接抄 Calvin-LL/Reorderable（KMP，LazyGrid 版）
    implementation("sh.calvin.reorderable:reorderable:3.1.0")
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)

    // 液态玻璃：SDF 折射 + 色散 + 高光（参考 QWEA0/Liquid-Glass-Android，其 Compose 版为 Kyant0/backdrop）
    implementation(libs.backdrop)
    // 仅用于宿主的主导航及快递子导航，生活模块仍由原组件自行绘制。
    implementation("io.github.feice11:mochi-compose:0.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-collections-immutable:0.5.2")
    implementation(libs.kyant.shapes)

    // 网络与序列化
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    // 「快递」模块（码上取）用到的依赖
    implementation("javax.inject:javax.inject:1") // RyllAdapter 的注解不再依赖扫码库间接引入
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("io.coil-kt:coil-compose:2.6.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // 定位：FusedLocationProvider 室内靠 WiFi/基站融合，比 LocationManager 准得多
    implementation("com.google.android.gms:play-services-location:21.3.0")
    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.json.test)
}

// ── APK 文件名 ────────────────────────────────────────────────────────────
//
androidComponents {
    onVariants { variant ->
        val baseVersion = (project.findProperty("appVersionName") as String?)
        variant.outputs.forEach { output ->
            val impl = output as? com.android.build.api.variant.impl.VariantOutputImpl
            val version = baseVersion ?: output.versionName.get() ?: "0"
            impl?.outputFileName?.set(
                "SchedR-v$version-${variant.buildType}.apk"
            )
        }
    }
}
