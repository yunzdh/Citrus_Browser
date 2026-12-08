# Citrus 浏览器

<img src="app/src/main/ic_launcher-web.png" width="192" height="192">

Citrus 浏览器是一款开源、功能强大的 Android 网页浏览器，支持自定义界面和自定义按钮，可以按自己的习惯打造专属浏览器。

## 特色

- 默认使用百度搜索，搜索建议使用 Bing，也可在设置中切换 Google、DuckDuckGo 等
- 自定义工具栏、菜单、手势和快速控制，所有操作都可以组合成「行为」
- 支持自定义主题
- 内置广告拦截
- 支持阅读模式、稍后阅读、书签、历史记录、下载管理
- 支持一键设为默认浏览器

## 运行环境

- Android 6.0（API 23）及以上
- 当前版本：6.0.2
- 包名：`com.yunjuzi.wm`（debug 版为 `com.yunjuzi.wm.debug`）

## 构建

需要 JDK 17 和 Android SDK。

    $ git clone <你的仓库地址>
    $ cd cloudBrowser
    $ ./gradlew assembleRelease

debug 版本使用 `./gradlew assembleDebug`，生成的 APK 文件名格式为 `包名_v版本名_版本号.apk`。

## 项目结构

| 目录 | 说明 |
| --- | --- |
| `app` | 应用入口、清单文件、签名与打包配置 |
| `browser` | 浏览器主界面与标签页逻辑 |
| `legacy` | 设置、行为（Action）、主页（Speed Dial）等功能 |
| `module` | 通用模块（UI、搜索、广告拦截、WebView 等） |
| `languages` | 多语言字符串 |
| `libraries` | 内置第三方库 |

## 隐私

隐私政策见 [Privacy.md](Privacy.md)。

## 致谢与许可

本项目基于开源项目 [Yuzu Browser](https://github.com/hazuki0x0/YuzuBrowser)（作者 Hazuki）修改而来，Yuzu Browser 又基于 Mikan Browser。感谢原作者的工作。

本项目沿用 Apache License 2.0 协议，详见 [LICENSE](LICENSE)。

    Copyright (C) 2017-2021 Hazuki

    Licensed under the Apache License, Version 2.0 (the "License");
    you may not use this file except in compliance with the License.
    You may obtain a copy of the License at

        http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing, software
    distributed under the License is distributed on an "AS IS" BASIS,
    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
    See the License for the specific language governing permissions and
    limitations under the License.
