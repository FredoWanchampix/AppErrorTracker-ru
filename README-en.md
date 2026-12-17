# App Error Tracker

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

English |
[Português (Brasil)](README-pt-BR.md) |
[简体中文](README-zh-CN.md) |
[繁體中文 (香港)](README-zh-HK.md) |
[繁體中文 (澳門)](README-zh-MO.md) |
[繁體中文 (台灣)](README-zh-TW.md) |
[日本語](README-ja-JP.md)

Track app errors in the system.

## What's this

This project is an Xposed module for Android systems, designed for Android developers.

When you cannot connect to a computer and cannot use ADB, you can use this module to quickly capture any exception from any installed app and locate
the problem fast.

Crash logs are invaluable for developers. If you are not a developer, you can still install this module to give developers more exception information
so they can fix problems quickly.

Once activated, App Error Tracker hooks into system services. By default, it captures app errors through the system's native crash handling process
and displays alerts according to the app config templates.

## Compatibility Notes

- **LSPosed** (scope: "System Framework") is recommended
- Minimum support Android 7.0

### Additional Cases

When an app intercepts errors through `Thread.UncaughtExceptionHandler` or tools such as **Bugly** without passing them to the system, the module
cannot capture them by default.

On Android 8.0+, you can enable "Record unreported errors" (off by default) to supplement these records through system logs:

- Supplemental records are only saved in Error History and do not trigger alerts. The app remains responsible for its crash UI
- If the same error later enters the system's crash handling process, the records are automatically merged and normal template-based alerts resume

Limitations: System logging mechanisms prevent this feature from covering every system. Errors caught by ordinary `try-catch` blocks in app code
are also outside its scope.

## Features List

- [x] Takes over the system's app crash dialogs
- [x] Provides multiple ways to report errors, including dialogs, notifications and Toasts
- [x] Displays errors from different app processes
- [x] Records error history, accessible from the "Error History" Quick Settings tile or the main screen
- [x] Groups similar errors by issue
- [x] App config templates let you set a separate error alert method for each app
- [x] Copies, shares and exports error reports

## Release Channels

| <img src="https://avatars.githubusercontent.com/in/15368?s=64&v=4" width = "30" height = "30" alt="LOGO"/> | [GitHub CI](https://github.com/KitsunePie/AppErrorTracker/actions/workflows/commit_ci.yml) | CI automatic builds (beta) |
|------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------|----------------------------|

| <img src="https://github.com/peter-iakovlev/Telegram/blob/public/Icon.png?raw=true" width = "30" height = "30" alt="LOGO"/> | [Telegram CI Channel](https://t.me/AppErrorTracker_CI) | CI automatic builds (beta) |
|-----------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------|----------------------------|

| <img src="https://avatars.githubusercontent.com/in/15368?s=64&v=4" width = "30" height = "30" alt="LOGO"/> | [GitHub Releases](https://github.com/KitsunePie/AppErrorTracker/releases) | Official releases (stable) |
|------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------|----------------------------|

| <img src="https://avatars.githubusercontent.com/u/78217009?s=200&v=4?raw=true" width = "30" height = "30" alt="LOGO"/> | [Xposed-Modules-Repo](https://github.com/Xposed-Modules-Repo/com.fankes.apperrorstracking/releases) | Official releases (stable) |
|------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------|----------------------------|

The release addresses of this module are limited to those listed above. We are not responsible for any impact caused by versions downloaded from other
unofficial channels.

### Choose a Module Version by Scenario

The installation packages of this project come in two tracks: **modern** and **legacy**.

- Versions marked **modern** are for Xposed frameworks that support the libxposed API, such as LSPosed
- Versions marked **legacy** are for Xposed frameworks that support the Xposed Framework API, such as old LSPosed (≤ 1.9.0), EdXposed, etc.

The **modern** version supports automatic hot reload on LSPosed 2.1.0+. After the first installation, later module updates take effect without
restarting system.

## Translation Contribution

Contributions to this project are welcome to translate it into your country's language.

See the [Translation Contributors](TRANSLATORS.md).

## Notes

1. This software is free and developed out of interest, for learning and communication only. If you obtained it from an unofficial channel by paying
   for it, you may have been defrauded, and you are welcome to report suspicious behavior to us.
2. This software is licensed under the **GNU Affero General Public License (AGPL 3.0)**. According to the license:
    1. Any derivative work must use the same AGPLv3 license
    2. The complete source code must be provided when distributing this software or its modified versions
    3. The original copyright notice and license information must be retained
    4. No additional restrictions may be imposed to limit others' free use of this software
3. We encourage free distribution and improvement under the terms of AGPLv3, but please respect the author's attribution and do not impersonate the
   original author

## More Projects

<!--suppress HtmlDeprecatedAttribute -->
<div align="center">
    <h2>Hey, wait a second! 👋</h2>
    <h3>If this project was helpful, why not stick around and check out more of my work below?</h3>
    <h3>Feel free to leave a follow or a star ⭐️ if they bring you value!</h3>
    <h1><a href="https://github.com/fankes/fankes/blob/main/project-promote/README.md">→ Click here to discover more of my projects ←</a></h1>
</div>

## Star History

[![Star History Chart](https://api.star-history.com/chart?repos=KitsunePie/AppErrorTracker&type=date&legend=top-left&sealed_token=A1gr7fqoVkb_cfNVAqsP2-cUkQQasPJzx02KPDXmBQl1Kf6xFlVSa-6eBAT3-O86mJu6AbujmsQIxFrfXJGDno59vwhHTzCx7mFvKSWswYZkFRhiSDUACg)](https://www.star-history.com/?repos=KitsunePie%2FAppErrorTracker&type=date&legend=top-left)

## License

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