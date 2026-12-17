# 异常跟踪

[![GitHub license](https://img.shields.io/github/license/KitsunePie/AppErrorTracker?color=blue&style=flat-square)](https://github.com/KitsunePie/AppErrorTracker/blob/master/LICENSE)
[![GitHub CI](https://img.shields.io/github/actions/workflow/status/KitsunePie/AppErrorTracker/commit_ci.yml?label=CI%20builds&style=flat-square)](https://github.com/KitsunePie/AppErrorTracker/actions/workflows/commit_ci.yml)
[![GitHub release](https://img.shields.io/github/v/release/KitsunePie/AppErrorTracker?display_name=release&logo=github&color=green&style=flat-square)](https://github.com/KitsunePie/AppErrorTracker/releases)
![GitHub all releases](https://img.shields.io/github/downloads/KitsunePie/AppErrorTracker/total?label=downloads&style=flat-square)
![GitHub all releases](https://img.shields.io/github/downloads/Xposed-Modules-Repo/com.fankes.apperrorstracking/total?label=LSPosed%20downloads&labelColor=F48FB1&style=flat-square)

[![Telegram CI](https://img.shields.io/badge/CI%20builds-Telegram-blue.svg?logo=telegram&style=flat-square)](https://t.me/AppErrorTracker_CI)
[![Telegram 官方频道](https://img.shields.io/badge/official%20channel-Telegram-blue.svg?logo=telegram&style=flat-square)](https://t.me/AppErrorTracker)
[![Telegram Channel](https://img.shields.io/badge/channel-Telegram-blue.svg?logo=telegram&style=flat-square)](https://t.me/XiaofangDaily)
[![Telegram](https://img.shields.io/badge/discussion-Telegram-blue.svg?logo=telegram&style=flat-square)](https://t.me/XiaofangInternet)
[![QQ](https://img.shields.io/badge/discussion-QQ-blue.svg?logo=tencent-qq&logoColor=red&style=flat-square)](https://qm.qq.com/cgi-bin/qm/qr?k=dp2h5YhWiga9WWb_Oh7kSHmx01X8I8ii&jump_from=webapi&authKey=Za5CaFP0lk7+Zgsk2KpoBD7sSaYbeXbsDgFjiWelOeH4VSionpxFJ7V0qQBSqvFM)
[![QQ 频道](https://img.shields.io/badge/discussion-QQ%20频道-blue.svg?logo=tencent-qq&logoColor=red&style=flat-square)](https://pd.qq.com/s/44gcy28h)

<img src="img-src/icon.png" width = "100" height = "100" alt="LOGO"/>

[English](README.md) |
[Português (Brasil)](README-pt-BR.md) |
简体中文 |
[繁體中文 (香港)](README-zh-HK.md) |
[繁體中文 (澳門)](README-zh-MO.md) |
[繁體中文 (台灣)](README-zh-TW.md) |
[日本語](README-ja-JP.md)

跟踪应用在系统中产生的异常。

## 这是什么

此项目为 Xposed 模块，可用在任何 Android 系统中，专为 Android 开发者而打造。

在无法连接电脑、不能进行 ADB 调试的时候，可通过此模块快速捕获任意已安装应用的任意异常，以便快速定位问题。

应用发生崩溃的错误日志对开发者来说是无价的财富，若你不是开发者，你依然可以安装此模块，以便为开发者提供更多异常信息，快速解决问题。

在模块激活后，异常跟踪会注入系统服务，默认通过系统原生的崩溃处理流程捕获应用异常，并按配置模板展示提醒。

## 适配说明

- 推荐使用 **LSPosed** (作用域 “系统框架”)
- 最低支持 Android 7.0

### 额外情况的说明

当应用通过 `Thread.UncaughtExceptionHandler` 或 **Bugly** 等工具自行拦截异常、且未抛给系统时，模块默认无法捕获。

在 Android 8.0+ 系统上，你可以启用 “记录应用未上报的异常” (默认关闭)，通过系统日志来补全这部分记录：

- 补记内容仅写入异常历史，不会触发提醒，崩溃界面仍由原应用接管
- 若同一异常随后进入了系统崩溃流程，记录会自动合并，并恢复正常的模板提醒

局限性：受限于系统日志机制，无法覆盖所有系统。已被代码内普通 `try-catch` 捕获的异常也不在记录范围内。

## 功能列表

- [x] 接管系统的应用崩溃对话框
- [x] 提供对话框、通知栏、Toast 等多种异常提醒方式
- [x] 展示应用不同进程的异常
- [x] 记录异常历史，可通过通知栏磁贴 “异常历史” 进入和主界面进入
- [x] 按问题聚合同类型异常
- [x] 应用配置模板，为每个应用提供独立的异常提醒方式
- [x] 复制、分享、导出错误报告

## 发行渠道

| <img src="https://avatars.githubusercontent.com/in/15368?s=64&v=4" width = "30" height = "30" alt="LOGO"/> | [GitHub CI](https://github.com/KitsunePie/AppErrorTracker/actions/workflows/commit_ci.yml) | CI 自动构建 (测试版) |
|------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------|----------------------|

| <img src="https://github.com/peter-iakovlev/Telegram/blob/public/Icon.png?raw=true" width = "30" height = "30" alt="LOGO"/> | [Telegram CI 频道](https://t.me/AppErrorTracker_CI) | CI 自动构建 (测试版) |
|-----------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------|----------------------|

| <img src="https://avatars.githubusercontent.com/in/15368?s=64&v=4" width = "30" height = "30" alt="LOGO"/> | [GitHub Releases](https://github.com/KitsunePie/AppErrorTracker/releases) | 正式版 (稳定版) |
|------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------|-----------------|

| <img src="https://avatars.githubusercontent.com/u/78217009?s=200&v=4?raw=true" width = "30" height = "30" alt="LOGO"/> | [Xposed-Modules-Repo](https://github.com/Xposed-Modules-Repo/com.fankes.apperrorstracking/releases) | 正式版 (稳定版) |
|------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------|-----------------|

| <img src="https://cdn.nlark.com/yuque/0/2023/png/39215739/1697095421529-avatar/0305d093-2687-4529-834f-505f11f1ac50.png" width = "30" height = "30" alt="LOGO"/> | [123 云盘](https://1857720810.share.123pan.cn/123pan/zdcUvd-XIh5d?pwd=aetr) | 正式版 (稳定版) |
|------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------|-----------------|

本模块发布地址仅限于上述所列出的地址，从其他非正规渠道下载到的版本或对您造成任何影响均与我们无关。

### 按场景选择模块版本

此项目的模块安装包采用双轨制，分为 **modern** 和 **legacy** 两个版本。

- 标有 **modern** 的版本适配支持 libxposed API 的 Xposed 框架，例如 LSPosed
- 标有 **legacy** 的版本适配支持 Xposed Framework API 的 Xposed 框架，例如旧版 LSPosed (≤ 1.9.0)、EdXposed 等

**modern** 版本的模块在 LSPosed 2.1.0+ 支持自动热重载功能，在首次安装后，接下来的版本中继续更新模块，不再需要重启系统即可生效。

## 翻译贡献

欢迎为此项目做出贡献，将其翻译为你所在国家或地区的语言。

支持的语言及译者名单见 [Translation Contributors](TRANSLATORS.md)。

## 注意事项

1. 本软件免费、由兴趣驱动开发，仅供学习交流使用。如果你是从其他非官方渠道付费获得本软件，可能已遭遇欺诈，欢迎向我们举报可疑行为。
2. 本软件采用 **GNU Affero General Public License (AGPL 3.0)** 许可证。根据该许可证的要求：
    1. 任何衍生作品必须采用相同的 AGPLv3 许可证
    2. 分发本软件或其修改版本时，必须提供完整的源代码
    3. 必须保留原始的版权声明及许可证信息
    4. 不得额外施加限制来限制他人对本软件的自由使用
3. 我们鼓励在遵守 AGPLv3 条款的前提下进行自由传播和改进，但请尊重作者署名权，勿冒用原作者名义

## 更多项目

<!--suppress HtmlDeprecatedAttribute -->
<div align="center">
    <h2>嘿，还请君留步！👋</h2>
    <h3>如果你觉得这个项目能给你提供帮助，不妨继续往下看看我的更多项目吧！</h3>
    <h3>如果这些项目能为你提供帮助，不妨为我点个关注或者 star ⭐️ 吧！</h3>
    <h1><a href="https://github.com/fankes/fankes/blob/main/project-promote/README-zh-CN.md">→ 查看更多关于我的项目，请点击这里 ←</a></h1>
</div>

## Star History

[![Star History Chart](https://api.star-history.com/chart?repos=KitsunePie/AppErrorTracker&type=date&legend=top-left&sealed_token=A1gr7fqoVkb_cfNVAqsP2-cUkQQasPJzx02KPDXmBQl1Kf6xFlVSa-6eBAT3-O86mJu6AbujmsQIxFrfXJGDno59vwhHTzCx7mFvKSWswYZkFRhiSDUACg)](https://www.star-history.com/?repos=KitsunePie%2FAppErrorTracker&type=date&legend=top-left)

## 许可证

- [AGPL-3.0](https://www.gnu.org/licenses/agpl-3.0.html)

```
Copyright (C) 2017 Fankes Studio(qzmmcn@163.com)

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU Affero General Public License as
published by the Free Software Foundation, either version 3 of the
License, or (at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU Affero General Public License for more details.

You should have received a copy of the GNU Affero General Public License
along with this program.  If not, see <https://www.gnu.org/licenses/>.
```

Powered by [YukiHook](https://github.com/HighCapable/YukiHook)

版权所有 © 2017 Fankes Studio(qzmmcn@163.com)