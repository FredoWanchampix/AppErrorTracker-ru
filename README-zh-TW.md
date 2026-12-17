# 異常追蹤

[![GitHub license](https://img.shields.io/github/license/KitsunePie/AppErrorTracker?color=blue&style=flat-square)](https://github.com/KitsunePie/AppErrorTracker/blob/master/LICENSE)
[![GitHub CI](https://img.shields.io/github/actions/workflow/status/KitsunePie/AppErrorTracker/commit_ci.yml?label=CI%20builds&style=flat-square)](https://github.com/KitsunePie/AppErrorTracker/actions/workflows/commit_ci.yml)
[![GitHub release](https://img.shields.io/github/v/release/KitsunePie/AppErrorTracker?display_name=release&logo=github&color=green&style=flat-square)](https://github.com/KitsunePie/AppErrorTracker/releases)
![GitHub all releases](https://img.shields.io/github/downloads/KitsunePie/AppErrorTracker/total?label=downloads&style=flat-square)
![GitHub all releases](https://img.shields.io/github/downloads/Xposed-Modules-Repo/com.fankes.apperrorstracking/total?label=LSPosed%20downloads&labelColor=F48FB1&style=flat-square)

[![Telegram CI](https://img.shields.io/badge/CI%20builds-Telegram-blue.svg?logo=telegram&style=flat-square)](https://t.me/AppErrorTracker_CI)
[![Telegram Official Channel](https://img.shields.io/badge/official%20channel-Telegram-blue.svg?logo=telegram&style=flat-square)](https://t.me/AppErrorTracker)
[![Telegram Channel](https://img.shields.io/badge/channel-Telegram-blue.svg?logo=telegram&style=flat-square)](https://t.me/XiaofangDaily)
[![Telegram](https://img.shields.io/badge/discussion-Telegram-blue.svg?logo=telegram&style=flat-square)](https://t.me/XiaofangInternet)
[![QQ](https://img.shields.io/badge/discussion-QQ-blue.svg?logo=tencent-qq&logoColor=red&style=flat-square)](https://qm.qq.com/cgi-bin/qm/qr?k=dp2h5YhWiga9WWb_Oh7kSHmx01X8I8ii&jump_from=webapi&authKey=Za5CaFP0lk7+Zgsk2KpoBD7sSaYbeXbsDgFjiWelOeH4VSionpxFJ7V0qQBSqvFM)
[![QQ Channel](https://img.shields.io/badge/discussion-QQ%20频道-blue.svg?logo=tencent-qq&logoColor=red&style=flat-square)](https://pd.qq.com/s/44gcy28h)

<img src="img-src/icon.png" width = "100" height = "100" alt="LOGO"/>

[English](README.md) |
[Português (Brasil)](README-pt-BR.md) |
[简体中文](README-zh-CN.md) |
[繁體中文 (香港)](README-zh-HK.md) |
[繁體中文 (澳門)](README-zh-MO.md) |
繁體中文 (台灣) |
[日本語](README-ja-JP.md)

追蹤應用在系統中發生的異常。

## 這是什麼

這是專為 Android 開發者打造的 Xposed 模組，可在 Android 系統上使用。

無法連接電腦進行 ADB 除錯時，可以透過這個模組快速擷取已安裝應用發生的異常，找出問題所在。

應用當機的記錄對開發者十分重要。即使你不是開發者，也可以使用這個模組提供更多異常資訊，協助開發者更快解決問題。

啟用模組後，異常追蹤會注入系統服務，預設透過系統原生的當機處理流程擷取應用異常，並依照應用設定範本顯示提醒。

## 相容性說明

- 建議使用 **LSPosed** (作用域為「系統框架」)
- 最低支援 Android 7.0

### 特殊情況說明

如果應用透過 `Thread.UncaughtExceptionHandler` 或 **Bugly** 等工具自行攔截異常，沒有將異常交給系統處理，模組預設無法擷取。

在 Android 8.0 或以上版本，可以啟用「記錄應用未回報的異常」 (預設關閉)，透過系統記錄補記這類異常。

- 補記只會儲存到異常歷史，不會發出提醒。當機畫面仍由應用自行處理
- 如果同一異常之後進入系統的當機處理流程，記錄會自動合併，並依範本設定照常發出提醒

這項功能受系統記錄機制限制，無法涵蓋所有系統。應用程式碼內由一般 `try-catch` 捕捉的異常也不在記錄範圍內。

## 功能列表

- [x] 接管系統的應用當機對話方塊
- [x] 提供對話方塊、通知、Toast 等多種異常提醒方式
- [x] 顯示應用程式各處理程序發生的異常
- [x] 記錄異常歷史，可從快速設定的「異常歷史」圖塊或主畫面開啟
- [x] 依問題將同類異常分組
- [x] 透過應用設定範本，為每個應用設定獨立的異常提醒方式
- [x] 複製、分享及匯出錯誤報告

## 發行管道

| <img src="https://avatars.githubusercontent.com/in/15368?s=64&v=4" width = "30" height = "30" alt="LOGO"/> | [GitHub CI](https://github.com/KitsunePie/AppErrorTracker/actions/workflows/commit_ci.yml) | CI 自動建置 (測試版) |
|------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------|----------------------|

| <img src="https://github.com/peter-iakovlev/Telegram/blob/public/Icon.png?raw=true" width = "30" height = "30" alt="LOGO"/> | [Telegram CI 頻道](https://t.me/AppErrorTracker_CI) | CI 自動建置 (測試版) |
|-----------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------|----------------------|

| <img src="https://avatars.githubusercontent.com/in/15368?s=64&v=4" width = "30" height = "30" alt="LOGO"/> | [GitHub Releases](https://github.com/KitsunePie/AppErrorTracker/releases) | 正式版 (穩定版) |
|------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------|-----------------|

| <img src="https://avatars.githubusercontent.com/u/78217009?s=200&v=4?raw=true" width = "30" height = "30" alt="LOGO"/> | [Xposed-Modules-Repo](https://github.com/Xposed-Modules-Repo/com.fankes.apperrorstracking/releases) | 正式版 (穩定版) |
|------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------|-----------------|

本模組只透過上述管道發行。從其他非官方管道下載的版本及其造成的影響，均與我們無關。

### 選擇適合的模組版本

此專案提供 **modern** 和 **legacy** 兩種模組安裝套件。

- 標有 **modern** 的版本適用於支援 libxposed API 的 Xposed 框架，例如 LSPosed
- 標有 **legacy** 的版本適用於支援 Xposed Framework API 的 Xposed 框架，例如舊版 LSPosed (≤ 1.9.0)、EdXposed 等

**modern** 版模組在 LSPosed 2.1.0 或以上版本支援自動熱重載。首次安裝後，日後更新模組無須重新啟動系統，變更即可生效。

## 翻譯貢獻

歡迎參與這個專案，將模組翻譯成你所在國家或地區的語言。

支援的語言及譯者請見 [Translation Contributors](TRANSLATORS.md)。

## 注意事項

1. 本軟體為基於興趣開發的免費軟體，僅供學習及交流。如果你從非官方管道付費取得本軟體，可能已遭遇詐騙，歡迎向我們檢舉可疑行為。
2. 本軟體採用 **GNU Affero General Public License (AGPL 3.0)** 授權條款。根據授權條款的要求：
    1. 任何衍生作品均須採用相同的 AGPLv3 授權條款
    2. 散佈本軟體或其修改版本時，必須提供完整的原始碼
    3. 必須保留原有的版權聲明及授權資訊
    4. 不得加設限制，妨礙他人自由使用本軟體
3. 我們鼓勵在遵守 AGPLv3 條款的前提下自由散佈及改進本軟體，亦請尊重作者的署名權，切勿冒用原作者名義。

## 更多專案

<!--suppress HtmlDeprecatedAttribute -->
<div align="center">
    <h2>嘿，請留步！👋</h2>
    <h3>如果這個專案對你有幫助，不妨看看我其他的專案！</h3>
    <h3>如果你覺得這些專案有用，歡迎追蹤我或加個星標 ⭐️！</h3>
    <h1><a href="https://github.com/fankes/fankes/blob/main/project-promote/README-zh-CN.md">→ 點此查看我的更多專案 ←</a></h1>
</div>

## Star History

[![Star History Chart](https://api.star-history.com/chart?repos=KitsunePie/AppErrorTracker&type=date&legend=top-left&sealed_token=A1gr7fqoVkb_cfNVAqsP2-cUkQQasPJzx02KPDXmBQl1Kf6xFlVSa-6eBAT3-O86mJu6AbujmsQIxFrfXJGDno59vwhHTzCx7mFvKSWswYZkFRhiSDUACg)](https://www.star-history.com/?repos=KitsunePie%2FAppErrorTracker&type=date&legend=top-left)

## 授權條款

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

版權所有 © 2017 Fankes Studio(qzmmcn@163.com)