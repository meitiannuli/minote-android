import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "net.micode.notes"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "net.micode.notes"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            // 工程根目录是 src/，签名文件与 local.properties 仍在仓库根目录，这里做兼容回退
            val repoRoot = rootProject.projectDir.parentFile
            val localProps = Properties().apply {
                listOf(
                    File(repoRoot, "local.properties"),
                    rootProject.file("local.properties")
                ).filter { it.exists() }.forEach { file ->
                    file.inputStream().use { load(it) }
                }
            }
            storeFile = listOf(
                rootProject.file("keystore/micode-notes.jks"),
                File(repoRoot, "keystore/micode-notes.jks")
            ).firstOrNull { it.exists() }
            storePassword = localProps.getProperty("RELEASE_STORE_PASSWORD")
                ?: System.getenv("RELEASE_STORE_PASSWORD") ?: ""
            keyAlias = "micode"
            keyPassword = localProps.getProperty("RELEASE_KEY_PASSWORD")
                ?: System.getenv("RELEASE_KEY_PASSWORD") ?: ""
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    packaging {
        resources.excludes.add("META-INF/DEPENDENCIES");
        resources.excludes.add("META-INF/NOTICE");
        resources.excludes.add("META-INF/LICENSE");
        resources.excludes.add("META-INF/LICENSE.txt");
        resources.excludes.add("META-INF/NOTICE.txt");
    }
}

dependencies {
//    implementation(fileTree(mapOf(
//        "dir" to "D:\\Code\\AndroidCode\\Notesmaster\\httpcomponents-client-4.5.14-bin\\lib",
//        "include" to listOf("*.aar", "*.jar"),
//        "exclude" to listOf("")
//    )))
    //修改为如下代码：
    implementation(files("../httpcomponents-client-4.5.14-bin/lib/httpclient-osgi-4.5.14.jar"))
    implementation(files("../httpcomponents-client-4.5.14-bin/lib/httpclient-win-4.5.14.jar"))
    implementation(files("../httpcomponents-client-4.5.14-bin/lib/httpcore-4.4.16.jar"))
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.material)
    implementation(libs.recyclerview)
    implementation(libs.swiperefreshlayout)
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}