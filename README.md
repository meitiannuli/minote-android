# Xiaomi-notes

## 用 Android Studio 打开

直接打开仓库根目录即可：

1. Android Studio → `File` → `Open`，选择：
   `D:\desktop\Xiaomi-notes\MiNotes\git-Notes`
2. `Gradle JDK` 选 21：
   `File` → `Settings` → `Build, Execution, Deployment` → `Build Tools` → `Gradle` → `Gradle JDK`
3. 等待 Gradle Sync，运行 `app`。

根目录的 `settings.gradle.kts` 只是工程入口，`app` 模块映射到 `src/app`；代码仍在 `src/`，文档在 `doc/`，目录结构没有被破坏。

## 命令行构建

```bat
cd D:\desktop\Xiaomi-notes\MiNotes\git-Notes
gradlew.bat assembleDebug
```

APK 输出：`src/app/build/outputs/apk/debug/app-debug.apk`

签名文件 `keystore/` 与 `local.properties` 在仓库根目录；`src/app/build.gradle.kts` 会自动向上查找，release 构建可直接使用。

## 目录说明

```
doc/                报告、PPT、自评表等文档
src/                Android 工程与源码
  app/              app 模块
  gradle/           wrapper 与版本目录
settings.gradle.kts 根目录入口（映射 :app → src/app）
```
