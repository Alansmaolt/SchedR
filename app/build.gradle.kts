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


    }

    // ── 渠道变体（public / priv）──────────────────────────────────────────────
    //
    // 两条线并存：
    //   public：公开版，给所有用户。applicationId、versionName、versionCode、
    //           产物文件名都与引入变体前完全一致 —— 已安装用户能覆盖升级，
    //           发布链路（Release / Gitee / update.json / ghwatch）一个字节都不用改。
    //   priv  ：私有版，只给自己用。applicationId 多一段 .priv 后缀，
    //           所以它和公开版是两个不同的 App，能同时装在一台手机上，
    //           互不覆盖、互不降级、互不抢桌面图标。
    //
    // ★ versionCode 两边都是 227（gradle.properties 里那一份）。
    //   包名不同，同一 versionCode 不会冲突；私有版也不需要跟着公开版涨号。
    flavorDimensions += "channel"
    productFlavors {
        create("public") {
            dimension = "channel"
            // 刻意什么都不加：任何 applicationIdSuffix / versionNameSuffix
            // 都会让公开版与现状不再等价。
            buildConfigField("boolean", "UPDATE_MANIFEST_ENABLED", "true")
            // 私有版独占功能总开关：公开版恒 false，R8 会删掉整段分支。
            // 见 docs/PRIV_ONLY.md 与 app/src/main/java/.../privonly/PrivBridge.kt
            buildConfigField("boolean", "PRIV_ONLY", "false")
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
            ndk { abiFilters.addAll(listOf("arm64-v8a", "x86_64")) }
            // 测试版使用独立数据目录，可与已安装的正式版共存。
            applicationIdSuffix = ".debug"
        }
        release {
            ndk { abiFilters.add("arm64-v8a") }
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
    // 银联云闪付 SDK Mini（哈啰支付 1201 渠道用；官方 open.unionpay.com 发布）
    implementation(files("libs/unionpay-sdk-mini-3.5.16.jar"))
    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.json.test)
}

// ── APK 文件名 ────────────────────────────────────────────────────────────
//
// 默认产物是 app-release.apk，分发时看不出是什么 App。
// 这里统一重命名为 SchedR-<version>-<buildType>[-priv].apk。
//
// ★ 加 flavors 后两个变体默认会撞名（都是 SchedR-2.1.71-release.apk），
//   所以 priv 额外加 -priv 后缀；public 的文件名必须与引入变体前逐字符一致，
//   发布链路、update.json 里的下载地址、用户手里的旧 APK 都绑定着它。
//
// ★ 版本号取 gradle.properties 里的 appVersionName（不加 -p），
//   否则 priv 会变成 SchedR-2.1.71-p-release.apk 这种双后缀。
//
// ★ 只改文件名，不动 applicationId —— 否则已安装用户无法覆盖升级。
//
// 用 androidComponents.onVariants 而不是已废弃的 archivesBaseName：
// AGP 8 起 archivesBaseName 不再影响 APK 输出名，只对 AAR 有效。
androidComponents {
    onVariants { variant ->
        val baseVersion = (project.findProperty("appVersionName") as String?)
        variant.outputs.forEach { output ->
            val impl = output as? com.android.build.api.variant.impl.VariantOutputImpl
            val version = baseVersion ?: output.versionName.get() ?: "0"
            // 只有私有版加后缀；将来再加渠道也只在这里加一条
            val suffix = if (variant.flavorName == "priv") "-priv" else ""
            impl?.outputFileName?.set(
                "SchedR-$version-${variant.buildType}$suffix.apk"
            )
        }
    }
}
