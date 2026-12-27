# Citrus 浏览器

轻快浏览器，底部网格菜单，无统计无追踪，干净好用。

Citrus 是个人维护的 Android 浏览器，基于 Yuzu Browser 继续开发。装上即中文，日常使用简单直接。

## 下载

去 [Releases](https://github.com/yunzdh/Citrus_Browser/releases) 下载最新正式版 APK 安装。

注意：测试版与正式版签名不同，不能互相覆盖安装。由测试版换正式版需先卸载测试版，浏览器数据会一并删除，请先备份书签。

## 特色

- Via 风格底部网格菜单，底栏、搜索框与菜单带磨砂效果
- 主页圆形快捷方式，书签可直接添加到主页，长按删除
- 自定义主页背景，底栏中间一键回主页
- 搜索引擎在底部展开菜单里快速切换
- 广告拦截规则可选择自动更新订阅
- 下载支持断点续传
- 书签、历史、阅读模式、稍后阅读齐全
- 已移除 Firebase 统计，不收集使用数据
- 自定义工具栏、菜单、手势与主题

## 与上游的区别

上游 Yuzu Browser 已停止维护。Citrus 在其基础上修复安全与稳定性问题，汉化界面与帮助，改底部网格菜单和主页，补下载续传、广告规则更新与搜索引擎切换，并移除统计服务。

## 运行环境

- Android 6.0（API 23）及以上
- 包名：`com.yunjuzi.wm`

## 构建

需要 JDK 17 和 Android SDK。

    $ git clone https://github.com/yunzdh/Citrus_Browser.git
    $ cd Citrus_Browser
    $ ./gradlew assembleRelease

测试版使用 `./gradlew assembleDebug`。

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
