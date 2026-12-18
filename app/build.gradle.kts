import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.schedule.rachelding"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.schedule.rachelding"
        minSdk = 26
        targetSdk = 36
        // 版本号来自 gradle.properties，别写死在这里，否则每改一次版本
        // workflow 的 Gradle 缓存 key 就跟着变（它 hash 了所有 *.gradle* 文件）。
        versionCode = (project.findProperty("appVersionCode") as String?)?.toInt() ?: 1
        versionName = (project.findProperty("appVersionName") as String?) ?: "1.0"
        // 更新清单开关：公开版读远端 update.json（见 MainViewModel.checkUpdate）
        buildConfigField("boolean", "UPDATE_MANIFEST_ENABLED", "true")


        ndk {
            // debug 保留 x86_64 以便跑模拟器；release 只发 arm64-v8a 真机包。
            // （不能和 splits.abi 同时配置，AGP 会直接报冲突，所以这里按 task 名动态选。）
            val isRelease = gradle.startParameter.taskNames.any { it.contains("Release") }
            abiFilters.addAll(
                if (isRelease) listOf("arm64-v8a")
                else listOf("arm64-v8a", "x86_64")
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
        debug {
            // 测试版使用独立数据目录，可与已安装的正式版共存。
            applicationIdSuffix = ".debug"
        }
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
    }

    // 注：ABI 分包（splits.abi）与 defaultConfig.ndk.abiFilters 互斥，不能并存。
    // 这里走更直接的"按 buildType 选 ABI"路线：debug 双 ABI，release 只 arm64-v8a。
    // 如果日后需要给模拟器出 release，把上面 defaultConfig.ndk 改成 isRelease 时仍含两个 ABI，
    // 并解除这行注释启用 splits + androidComponents 的 versionCode 偏移。

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            // JVM 单测没有 Android 运行时：android.jar 里未实现的方法改为返回默认值，
            // 而不是抛「Method ... not mocked」。例如 ClassAlarm.plan 里那两句
            // android.util.Log.d 只在用户删过闹钟时才会走到，不应该把 CI 闸门弄红。
            isReturnDefaultValues = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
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
    implementation(libs.kyant.shapes)

    // 网络与序列化
    implementation(libs.okhttp)
    implementation("org.jsoup:jsoup:1.18.3")
    implementation(libs.kotlinx.serialization.json)
    // 扫码（座位签到 / U净 设备码共用）：CameraX 取景 + 复用 ZXing 离线识别，
    // 界面在 ui/scan/ScannerActivity 里自绘，不再用第三方扫码 Activity
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    // 「快递」模块（码上取）用到的依赖
    implementation("javax.inject:javax.inject:1") // RyllAdapter 的注解不再依赖扫码库间接引入
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("androidx.browser:browser:1.8.0")
    implementation("io.coil-kt:coil-compose:2.6.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // 定位：FusedLocationProvider 室内靠 WiFi/基站融合，比 LocationManager 准得多
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation(libs.alipaysdk.android)
    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.json.test)
}

// ── APK 文件名 ────────────────────────────────────────────────────────────
//
// 默认产物是 app-release.apk，分发时看不出是什么 App。
// 这里统一重命名为 SchedR-<version>-<buildType>.apk。
// 用 androidComponents.onVariants 而不是已废弃的 archivesBaseName：
// AGP 8 起 archivesBaseName 不再影响 APK 输出名，只对 AAR 有效。
androidComponents {
    onVariants { variant ->
        val baseVersion = (project.findProperty("appVersionName") as String?)
        variant.outputs.forEach { output ->
            val impl = output as? com.android.build.api.variant.impl.VariantOutputImpl
            val version = baseVersion ?: output.versionName.get() ?: "0"
            impl?.outputFileName?.set(
                "SchedR-$version-${variant.buildType}.apk"
            )
        }
    }
}
