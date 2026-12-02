# Xiaomi-notes（源码工程）

## 用 Android Studio 打开

Android 工程根目录是**本目录 `src/`**，不是仓库根目录。

1. Android Studio → `File` → `Open`，选择：
   `D:\desktop\Xiaomi-notes\MiNotes\git-Notes\src`
2. `Gradle JDK` 选 21：
   `File` → `Settings` → `Build, Execution, Deployment` → `Build Tools` → `Gradle` → `Gradle JDK`
3. 等待 Sync，运行 `app`。

## 命令行构建

```bat
cd src
gradlew.bat assembleDebug
```

APK：`src/app/build/outputs/apk/debug/app-debug.apk`

签名文件 `keystore/` 与 `local.properties` 位于仓库根目录；`app/build.gradle.kts` 会自动向上查找，release 构建可直接使用。