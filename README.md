# App Error Tracker (русский перевод)

[![GitHub license](https://img.shields.io/github/license/KitsunePie/AppErrorTracker?color=blue&style=flat-square)](https://github.com/KitsunePie/AppErrorTracker/blob/master/LICENSE)
[![GitHub CI](https://img.shields.io/github/actions/workflow/status/KitsunePie/AppErrorTracker/commit_ci.yml?label=CI%20builds&style=flat-square)](https://github.com/KitsunePie/AppErrorTracker/actions/workflows/commit_ci.yml)
[![GitHub release](https://img.shields.io/github/v/release/KitsunePie/AppErrorTracker?display_name=release&logo=github&color=green&style=flat-square)](https://github.com/KitsunePie/AppErrorTracker/releases)

<img src="img-src/icon.png" width = "100" height = "100" alt="LOGO"/>

[English](README-en.md) |
Русский

Отслеживание ошибок приложений в системе.

## Что это

Этот проект — Xposed-модуль для систем Android, созданный для Android-разработчиков.

Когда нет возможности подключить компьютер и использовать ADB, модуль позволяет быстро перехватить любое исключение любого установленного приложения и быстро найти проблему.

Журналы падений бесценны для разработчиков. Если вы не разработчик, вы всё равно можете установить этот модуль, чтобы дать разработчикам больше сведений об исключении и помочь быстро исправить проблему.

После активации App Error Tracker внедряется в системные службы. По умолчанию он перехватывает ошибки приложений через штатный механизм обработки падений системы и показывает оповещения по шаблонам настроек приложений.

## Совместимость

- Рекомендуется **LSPosed** (область: «Системный фреймворк»)
- Минимальная поддержка: Android 7.0

### Особые случаи

Если приложение перехватывает ошибки через `Thread.UncaughtExceptionHandler` или средства вроде **Bugly** и не передаёт их системе, модуль по умолчанию их не поймает.

На Android 8.0+ можно включить «Записывать несообщённые ошибки» (по умолчанию выключено), чтобы дополнять записи по системным журналам:

- Дополнительные записи сохраняются только в истории ошибок и не вызывают оповещений. За интерфейс падения по-прежнему отвечает приложение
- Если та же ошибка позже попадает в системную обработку падений, записи автоматически объединяются и обычные оповещения по шаблонам возобновляются

Ограничения: механизмы системного журналирования не позволяют охватить все системы. Ошибки, перехваченные обычными блоками `try-catch` в коде приложения, тоже вне зоны действия модуля.

## Возможности

- [x] Перехватывает системные диалоги падений приложений
- [x] Несколько способов сообщения об ошибках: диалоги, уведомления и Toast
- [x] Показывает ошибки из разных процессов приложений
- [x] Ведёт историю ошибок, доступную из плитки «История ошибок» в шторке или с главного экрана
- [x] Группирует похожие ошибки по проблемам
- [x] Шаблоны настроек приложений: для каждого приложения можно задать свой способ оповещения об ошибке
- [x] Копирование, отправка и экспорт отчётов об ошибках

## Каналы выпуска

| [GitHub CI](https://github.com/KitsunePie/AppErrorTracker/actions/workflows/commit_ci.yml) | Автоматические CI-сборки (бета) |
|---|---|

| [GitHub Releases](https://github.com/KitsunePie/AppErrorTracker/releases) | Официальные релизы (стабильные) |
|---|---|

| [Xposed-Modules-Repo](https://github.com/Xposed-Modules-Repo/com.fankes.apperrorstracking/releases) | Официальные релизы (стабильные) |
|---|---|

Адреса выпуска этого модуля ограничены перечисленными выше. Мы не несём ответственности за последствия версий, скачанных из других неофициальных источников.

### Как выбрать версию модуля

Установочные пакеты проекта выпускаются в двух линейках: **modern** и **legacy**.

- Версии с пометкой **modern** предназначены для Xposed-фреймворков с поддержкой API libxposed, например LSPosed
- Версии с пометкой **legacy** предназначены для Xposed-фреймворков с поддержкой API Xposed Framework, например старого LSPosed (≤ 1.9.0), EdXposed и т. п.

Версия **modern** поддерживает автоматическую горячую перезагрузку на LSPosed 2.1.0+. После первой установки последующие обновления модуля вступают в силу без перезагрузки системы.

## Участие в переводе

Мы приветствуем вклад в перевод проекта на ваш язык.

Список переводчиков: [TRANSLATORS.md](TRANSLATORS.md).

## Примечания

1. Программа бесплатна и разрабатывается из интереса, только для обучения и общения. Если вы получили её из неофициального канала за деньги, возможно, вас обманули, и мы будем рады сообщению о подозрительных действиях.
2. Программа распространяется под лицензией **GNU Affero General Public License (AGPL 3.0)**. Согласно лицензии:
    1. Любая производная работа должна использовать ту же лицензию AGPLv3
    2. При распространении этой программы или её изменённых версий необходимо предоставить полный исходный код
    3. Необходимо сохранить исходное уведомление об авторских правах и сведения о лицензии
    4. Нельзя вводить дополнительные ограничения, мешающие свободно пользоваться программой другим людям
3. Мы поощряем свободное распространение и улучшение в рамках AGPLv3, но, пожалуйста, уважайте авторство и не выдавайте себя за исходного автора

## Лицензия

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

Работает на [YukiHook](https://github.com/HighCapable/YukiHook)

Copyright © 2017 Fankes Studio(qzmmcn@163.com)
