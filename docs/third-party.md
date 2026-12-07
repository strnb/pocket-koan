# Сторонние компоненты и лицензии

> Версия: 2026-12-01. Список отражает `gradle/libs.versions.toml`. Перед релизом проверять
> актуальность и отсутствие GPL/AGPL.

## Runtime

| Компонент | Версия | Лицензия | Назначение |
| --- | --- | --- | --- |
| Kotlin stdlib | 2.4.21 | Apache-2.0 | язык |
| kotlinx.coroutines | 1.10.2 | Apache-2.0 | асинхронность |
| kotlinx.serialization | 1.9.0 | Apache-2.0 | JSON |
| AndroidX Core KTX | 1.17.0 | Apache-2.0 | базовые API |
| AndroidX Activity Compose | 1.11.0 | Apache-2.0 | Activity + Compose |
| AndroidX Lifecycle | 2.9.4 | Apache-2.0 | ViewModel, Flow |
| AndroidX Navigation Compose | 2.9.4 | Apache-2.0 | навигация |
| Compose BOM | 2025.10.01 | Apache-2.0 | UI-набор |
| Compose Material 3 | BOM | Apache-2.0 | компоненты |
| Compose Material Icons Core | BOM | Apache-2.0 | иконки |
| AndroidX Room | 2.8.3 | Apache-2.0 | SQLite-обёртка |
| OkHttp | 5.2.3 | Apache-2.0 | HTTP/SSE |
| AndroidX DocumentFile | 1.1.0 | Apache-2.0 | SAF-доступ к выбранной папке |
| Markwon (core, ext-latex, ext-tables) | 4.6.2 | Apache-2.0 | Markdown и LaTeX в чате |

## Bundle

| Компонент | Версия | Лицензия | Примечание |
| --- | --- | --- | --- |
| Chaquopy | 17.2.0 | MIT (плагин), CPython — PSF-2.0 | Python на Android |
| CPython | 3.13 | PSF-2.0 | интерпретатор в APK |
| SymPy | 1.14.0 | BSD-3-Clause | символьная математика |
| mpmath | 1.3.x (зависимость SymPy) | BSD-3-Clause | произвольная точность |

## Build

| Компонент | Версия | Лицензия |
| --- | --- | --- |
| Android Gradle Plugin | 8.13.2 | Apache-2.0 |
| Kotlin Gradle Plugin | 2.4.21 | Apache-2.0 |
| KSP | 2.3.14 | Apache-2.0 |
| Gradle Wrapper | 8.13 | Apache-2.0 |

## Test

| Компонент | Версия | Лицензия |
| --- | --- | --- |
| JUnit 4 | 4.13.2 | EPL-1.0 |
| Truth | 1.4.4 | Apache-2.0 |
| kotlinx-coroutines-test | 1.10.2 | Apache-2.0 |
| Turbine | 1.2.1 | Apache-2.0 |
| Robolectric (план) | 4.16 | Apache-2.0 |
| AndroidX Test | 1.7.0 / 1.3.0 | Apache-2.0 |

JUnit 4 (EPL-1.0) используется только в тестах и не попадает в APK. При переходе на JUnit 5
пересмотреть.

## Планируемые

| Компонент | Лицензия | Этап | Примечание |
| --- | --- | --- | --- |
| Chaquopy | MIT | 0.2 | Python на Android |
| CPython | PSF-2.0 | 0.2 | через Chaquopy |
| SymPy | BSD-3-Clause | 0.2 | математика |
| mpmath | BSD-3-Clause | 0.2 | численные методы |
| Markwon | Apache-2.0 | 0.2 | Markdown |
| jlatexmath-android | Apache-2.0 | 0.2 | LaTeX |
| PdfBox-Android | Apache-2.0 | 0.3 | чтение PDF (спайк) |
| ML Kit Text Recognition | Условия Google ML Kit | 0.2.0 | OCR с фото |

## Правила

1. Новая зависимость — только с лицензией Apache-2.0, MIT, BSD или аналогичной permissive.
2. GPL/AGPL/SSPL — не добавлять без явного решения и записи в ADR.
3. Зависимости с неизвестной лицензией — не добавлять.
4. Версии фиксируются в каталоге; обновления — отдельным PR.
5. Перед релизом: `./gradlew :app:dependencies` и проверка advisory для критичных CVE.
6. Этот файл обновляется вместе с изменением зависимостей.

## Ресурсы

- Шрифты: системные (Roboto), не распространяются в APK.
- Иконка приложения: собственная векторная графика, MIT вместе с проектом.
- Логотипы OpenCode не используются.
