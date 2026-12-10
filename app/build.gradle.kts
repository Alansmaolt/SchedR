import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.chaquopy)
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
            // 单 ABI 能省掉一整份 Python 运行时 + OpenSSL（约 20 MB）。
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
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // 私有签名凭据只从本机文件读取。
            signingConfig = signingConfigs.getByName("release")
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
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// 内嵌 Python 运行时 + new-school-sdk（OpenSSL TLS 指纹可通过教务系统登录）
// vendored MIT SDK 剔除了本校适配不使用的验证码识别模型，许可见 vendor/。
chaquopy {
    defaultConfig {
        // buildPython 属于 PythonExtension（即 defaultConfig），不能放在 chaquopy 根上。
        // 必须显式给出解释器路径，否则插件只按 version 去 PATH 找，找不到就报错。
        buildPython(
            System.getenv("CHAQUOPY_PYTHON")
                ?: "C:/Users/woshi/.dsh/dsh-runtimes/dsh-primary-runtime/dependencies/python/python.exe"
        )
        version = "3.12"
        // 不装任何第三方包：URP 适配层用同目录的 requests.py（标准库实现）
        // 和标准库 json/re/hashlib，构建期无需访问 PyPI。
    }
    // ★ flavors 与 Python 源码目录
    //   Chaquopy 按「source set」收集 .py：默认 src/main/python，并且自动把
    //   src/<flavorName>/python 也加进对应变体（官方行为，无需手写 sourceSets）。
    //   所以 public / priv 都打包 src/main/python，当前行为不变；
    //   将来私人功能要加 Python 代码，直接放 src/priv/python 就会只进 priv 变体。
    //   注意：defaultConfig 里的配置（buildPython / version）对两个变体都生效，
    //   这里不需要也不应该复制成两份。
}

// （若启用 splits.abi，需在此处用 androidComponents 区分各 ABI 的 versionCode，
//  避免相同 versionCode 跨 ABI 时包管理器报冲突。当前走"按 buildType 选 ABI"路线，
//  单 ABI 不需要 versionCode 偏移。）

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
    implementation(libs.kotlinx.serialization.json)
    // 扫码（座位签到 / U净 设备码共用）：CameraX 取景 + ML Kit 本地模型识别，
    // 界面在 ui/scan/ScannerActivity 里自绘，不再用第三方扫码 Activity
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    // 「快递」模块（码上取）用到的依赖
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

// TEMP-WORKAROUND：Chaquopy 的 pip_install.py 在本机会把 Python 依赖搬丢甚至卡死。
// 根因与修复都写在 scripts/patch_pip_install.py 的文件头注释里，这里只负责调用它 ——
// 替换串只有那一份，避免 Kotlin 字符串转义和 Python 源码两处维护走样。
//
// 挂载点说明：只在 install*PythonRequirements 的 doFirst 挂，是因为 env 里的
// pip_install.py 是 install 阶段才解压出来的；extract*PythonBuildPackages 跑完时
// 目标文件可能还不存在，doLast 会静默跳过。
tasks.matching { it.name.endsWith("PythonRequirements") }.configureEach {
    doFirst {
        val script = rootProject.file("scripts/patch_pip_install.py")
        if (!script.exists()) {
            throw org.gradle.api.GradleException("缺少 ${script.absolutePath}，Chaquopy 无法在本机构建")
        }
        // Chaquopy 的 venv 目录名就是「变体名」：没有 flavors 时是 debug / release，
        // 加了 flavors 后变成 publicDebug / publicRelease / privDebug / privRelease。
        // 所以这里不能只写死那两个名字：先按已知名单找，再扫一遍 env/ 下实际存在的
        // 子目录，谁里面有 chaquopy/pip_install.py 就修谁。
        //
        // Linux（CI）上 venv 用的是 lib/python3.x/site-packages（小写 lib），
        // 下面只认 Windows 布局的 Lib/site-packages，所以整段在 CI 上仍是空转 ——
        // 与引入变体前完全一致，不改变 CI 行为。
        val envRoot = file("build/python/env")
        val knownNames = listOf(
            "debug", "release",
            "publicDebug", "publicRelease", "privDebug", "privRelease",
        )
        val candidates = (knownNames + (envRoot.list()?.toList() ?: emptyList())).distinct()
        for (v in candidates) {
            val envDir = file(envRoot.resolve(v))
            val target = file(envDir.resolve("Lib/site-packages/chaquopy/pip_install.py"))
            if (!target.exists()) continue
            // 用同 env 自带的解释器跑，能找到 target 就说明它一定在。
            val py = file(envDir.resolve("Scripts/python.exe"))
            if (!py.exists()) continue
            project.exec {
                commandLine(py.absolutePath, script.absolutePath, target.absolutePath)
                isIgnoreExitValue = false
            }
        }
    }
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
            // 只有私人版加后缀；将来再加渠道也只在这里加一条
            val suffix = if (variant.flavorName == "priv") "-priv" else ""
            impl?.outputFileName?.set(
                "SchedR-$version-${variant.buildType}$suffix.apk"
            )
        }
    }
}
