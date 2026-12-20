# 网页翻译 Android 应用（WebPageTranslator）

一个基于 **Kotlin + Material 3 + WebView** 的轻量级安卓网页翻译浏览器，支持双语对照、仅译文替换、三种翻译引擎切换，以及从其他浏览器「分享链接」直接打开翻译。

## 核心功能

- **内置浏览器**：支持网址直达、关键词搜索、前进/后退/刷新、加载进度条。
- **原位 DOM 翻译（`assets/translator.js`）**：
  - 自动跳过 `<script>`、`<style>`、`<code>`、`<pre>`、输入框及纯数字/URL 节点。
  - 支持 **双语对照**（在原文下方插入蓝线译文）与 **仅译文** 两种模式，可 **一键恢复原文**。
  - 通过 `@JavascriptInterface` 原生桥接请求翻译 API，绕过网页 CORS 限制。
- **三种翻译引擎（可在「设置」中随时切换）**：
  1. **免费在线翻译（MyMemory）**：默认启用，无需 API Key，开箱即用。
  2. **Google 整页代理翻译**：一键跳转到 `translate.google.com/translate` 整页翻译，稳定且零配置。
  3. **自定义 OpenAI 兼容 API**：可填入 OpenAI、DeepSeek 或任意兼容 `/chat/completions` 接口的 `Base URL`、`API Key` 与模型名，支持批量上下文翻译，质量最高。
- **系统分享集成**：支持 `ACTION_SEND` 与 `ACTION_VIEW`，在 Chrome 等浏览器中可将网页链接直接分享到本应用进行翻译。
- **内存缓存 & 自动翻译开关**：避免重复请求同一段落，可选打开网页后自动触发翻译。

## 项目结构

```text
WebPageTranslatorAndroid/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── README.md
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── assets/
        │   └── translator.js
        ├── java/com/example/webpagetranslator/
        │   ├── MainActivity.kt
        │   ├── SettingsStore.kt
        │   └── TranslationEngine.kt
        └── res/
            ├── drawable/ic_launcher_foreground.xml
            ├── layout/
            │   ├── activity_main.xml
            │   └── dialog_settings.xml
            ├── mipmap-anydpi-v26/
            │   ├── ic_launcher.xml
            │   └── ic_launcher_round.xml
            └── values/
                ├── colors.xml
                ├── strings.xml
                └── themes.xml
```

## 如何在 Android Studio 中运行与打包 APK

1. 解压 `WebPageTranslatorAndroid.zip`。
2. 打开 **Android Studio**（建议 Hedgehog / Iguana / Jellyfish 或更新版本），选择 **Open** 并选中 `WebPageTranslatorAndroid` 目录。
3. 等待 Gradle 同步完成（首次打开会自动下载 Gradle Wrapper 与 AndroidX 依赖）。
4. 连接安卓手机（开启 USB 调试）或启动模拟器，点击 **Run ▶** 即可安装运行。
5. 如需导出 APK：点击菜单 **Build → Build Bundle(s) / APK(s) → Build APK(s)**。

## 后续可扩展方向

- 集成 **Google ML Kit On-Device Translation** 实现完全离线翻译。
- 增加书签、历史记录及站点级「总是翻译 / 从不翻译」黑白名单。
- 配合 `MutationObserver` 实现无限滚动页面的增量自动翻译。
