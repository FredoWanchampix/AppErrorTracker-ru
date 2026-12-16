# エラー追跡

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
[繁體中文 (台灣)](README-zh-TW.md) |
日本語

システム内で発生したアプリのエラーを追跡します。

## このモジュールについて

このプロジェクトは、さまざまな Android システムで使用できる、Android 開発者向けの Xposed モジュールです。

PC に接続できず、ADB でデバッグできないときでも、インストール済みのアプリで発生したエラーをすばやく取得し、問題の特定に役立てることができます。

アプリのクラッシュログは、開発者にとって貴重な情報です。開発者でなくても、このモジュールを使ってエラーの情報を提供することで、問題の早期解決に協力できます。

エラー追跡は、有効化するとシステムサービスにフックします。標準ではシステム本来のクラッシュ処理を通じてアプリのエラーを取得し、アプリ構成テンプレートの設定に従って通知します。

## 対応環境

- **LSPosed** の使用を推奨 (スコープは「システムフレームワーク」)
- Android 7.0 以降に対応

### 特殊な場合について

アプリが `Thread.UncaughtExceptionHandler` や **Bugly** などのツールでエラーを独自に捕捉し、システムに渡さない場合、標準ではモジュールが取得できません。

Android 8.0+ では、「アプリが報告しなかったエラーを記録」 (標準では無効) を有効にすると、システムログからこれらの記録を補完できます。

- 追加記録はエラー履歴にのみ保存され、通知は行いません。クラッシュ画面の表示は引き続きアプリ自身に任せます
- 同じエラーが後からシステムのクラッシュ処理に渡された場合は、記録を自動的に統合し、通常どおりテンプレートの設定に従って通知します

制限事項：システムのログ機構に依存するため、すべてのシステムには対応できません。アプリのコード内で通常の `try-catch` によって捕捉されたエラーも記録対象外です。

## 機能一覧

- [x] システムのアプリクラッシュダイアログを置き換え
- [x] ダイアログ、通知、Toast など、複数の方法でエラーを通知
- [x] アプリの各プロセスで発生したエラーを表示
- [x] エラー履歴を記録。クイック設定の「エラー履歴」タイル、またはメイン画面から確認可能
- [x] 同種のエラーを問題ごとにまとめて表示
- [x] アプリ構成テンプレートで、アプリごとにエラーの通知方法を設定
- [x] エラーレポートのコピー、共有、エクスポート

## リリースチャンネル

| <img src="https://avatars.githubusercontent.com/in/15368?s=64&v=4" width = "30" height = "30" alt="LOGO"/> | [GitHub CI](https://github.com/KitsunePie/AppErrorTracker/actions/workflows/commit_ci.yml) | CI 自動ビルド (テスト版) |
|------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------|--------------------------|

| <img src="https://github.com/peter-iakovlev/Telegram/blob/public/Icon.png?raw=true" width = "30" height = "30" alt="LOGO"/> | [Telegram CI チャンネル](https://t.me/AppErrorTracker_CI) | CI 自動ビルド (テスト版) |
|-----------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------|--------------------------|

| <img src="https://avatars.githubusercontent.com/in/15368?s=64&v=4" width = "30" height = "30" alt="LOGO"/> | [GitHub リリース](https://github.com/KitsunePie/AppErrorTracker/releases) | 正式版 (安定版) |
|------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------|-----------------|

| <img src="https://avatars.githubusercontent.com/u/78217009?s=200&v=4?raw=true" width = "30" height = "30" alt="LOGO"/> | [Xposed モジュールのリポジトリ](https://github.com/Xposed-Modules-Repo/com.fankes.apperrorstracking/releases) | 正式版 (安定版) |
|------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------|-----------------|

このモジュールの配布先は、上記に記載したものに限られます。それ以外の非公式な配布元からダウンロードしたバージョンや、それによって生じた問題について、私たちは責任を負いません。

### 用途に応じたモジュールの選び方

このプロジェクトのモジュールは、 **modern** と **legacy** の 2 種類のインストールパッケージで提供しています。

- **modern** と記載されたバージョンは、LSPosed などの libxposed API に対応した Xposed フレームワーク向けです
- **legacy** と記載されたバージョンは、旧版 LSPosed (≤ 1.9.0) や EdXposed などの Xposed Framework API に対応した Xposed フレームワーク向けです

**modern** 版は LSPosed 2.1.0+ で自動ホットリロードに対応しています。初回インストール後は、モジュールを更新してもシステムを再起動せずに変更が反映されます。

## 翻訳の貢献

このプロジェクトは、あなたの国や地域の言語に翻訳することで、貢献していただけることを歓迎します。

対応言語と翻訳者は、[Translation Contributors](TRANSLATORS.md) に掲載しています。

## 利用にあたって

1. このソフトウェアは趣味で開発している無料のソフトウェアで、学習・交流を目的としています。非公式な配布元で代金を支払って入手した場合、詐欺の被害に遭っている可能性があります。不審な行為を見かけたらお知らせください。
2. このソフトウェアは **GNU Affero General Public License (AGPL 3.0)** のもとで公開されています。このライセンスには、以下の要件があります。
    1. 派生作品にも同じ AGPLv3 ライセンスを適用すること
    2. このソフトウェアやその改変版を配布する際は、完全なソースコードを提供すること
    3. 元の著作権表示とライセンス情報を保持すること
    4. 他者による自由な利用を妨げる追加の制限を課さないこと
3. AGPLv3 の条件を守った自由な配布や改良を歓迎します。ただし、作者のクレジットを尊重し、元の作者を名乗らないでください。

## その他のプロジェクト

<!--suppress HtmlDeprecatedAttribute -->
<div align="center">
    <h2>ちょっと待ってください！👋</h2>
    <h3>このプロジェクトが役に立ったら、ほかのプロジェクトも見てみませんか？</h3>
    <h3>気に入ったら、フォローや Star ⭐️ で応援していただけるとうれしいです！</h3>
    <h1><a href="https://github.com/fankes/fankes/blob/main/project-promote/README.md">→ ほかのプロジェクトはこちら ←</a></h1>
</div>

## Star History

[![Star History Chart](https://api.star-history.com/chart?repos=KitsunePie/AppErrorTracker&type=date&legend=top-left&sealed_token=A1gr7fqoVkb_cfNVAqsP2-cUkQQasPJzx02KPDXmBQl1Kf6xFlVSa-6eBAT3-O86mJu6AbujmsQIxFrfXJGDno59vwhHTzCx7mFvKSWswYZkFRhiSDUACg)](https://www.star-history.com/?repos=KitsunePie%2FAppErrorTracker&type=date&legend=top-left)

## ライセンス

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

Copyright © 2017 Fankes Studio(qzmmcn@163.com)