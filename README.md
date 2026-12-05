# Pocket Koan

[![ci](https://github.com/strnb/pocket-koan/actions/workflows/ci.yml/badge.svg)](https://github.com/strnb/pocket-koan/actions/workflows/ci.yml)
[![license: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
[![release](https://img.shields.io/github/v/release/strnb/pocket-koan)](https://github.com/strnb/pocket-koan/releases/latest)

**Агент для Android, который работает прямо на телефоне и использует вашу подписку OpenCode.
Без компьютера, без сервера, без удалённого воркспейса.**

Pocket Koan крутит весь агентский цикл на телефоне: общается с OpenCode, хранит проекты и чаты
локально, читает и пишет файлы только внутри папки проекта. Ничего не выполняется на ПК,
потому что ПК в этой схеме нет.

> **Неофициально.** Pocket Koan не связан с OpenCode и Anomaly, не одобрен и не поддерживается
> ими. «OpenCode» — товарный знак правообладателя. Нужен собственный аккаунт OpenCode с активной
> подпиской (Go, Go Plus или Go Teams).

---

## Скачать

**[Последний релиз →](https://github.com/strnb/pocket-koan/releases/latest)**

`PocketKoan-0.1.0-arm64.apk` — 36,5 МБ, подписан, SHA-256 рядом с файлом.

Установка на телефон:

1. Откройте страницу релиза на телефоне и скачайте APK.
2. Chrome предупредит про файлы такого типа — это стандартно для любого APK.
3. Откройте файл и разрешите установку из этого источника.
4. Если Play Protect предупредит — «Всё равно установить».

Требования: **Android 8.0+**, **ARM64** (все современные телефоны). Для эмулятора x86_64
соберите из исходников с `-Pabi=x86_64`.

---

## Что уже умеет

Версия `0.1.1` плюс работа в ветке: основной цикл, математика, документы и вложения работают и покрыты тестами.

| Возможность | Сейчас | Дальше |
| --- | --- | --- |
| Чат с моделями OpenCode, стриминг ответа | ✅ | повторные попытки при сбоях |
| **Ответ не теряется при уходе из чата** | ✅ | — |
| **Вложения: картинки и документы в чате** | ✅ | съёмка камерой |
| **Ссылки: `fetch_url` по явной ссылке** | ✅ | — |
| **Поиск без ключа: Bing RSS + Wikipedia** | ✅ | ключ Tavily/Brave как опция |
| **Дата и правила честности в промпте** | ✅ | — |
| **«Поделиться» из браузера в Pocket Koan** | ✅ | — |
| Ключ API в Android Keystore | ✅ | блокировка по биометрии |
| Проекты, чаты, история в Room | ✅ | поиск, экспорт/импорт |
| Файловые инструменты (`list`, `read`, `write`) | ✅ | `edit`, подтверждения записи |
| **Python 3 + SymPy на устройстве** | ✅ | NumPy/Matplotlib по необходимости |
| **Word `.docx`: заголовки, таблицы, код, картинки** | ✅ | шаблоны, формулы |
| **PDF: тот же набор блоков, постранично** | ✅ | оглавление |
| **Встроенный просмотр: Word, PDF, картинки, текст** | ✅ | поиск по документу |
| **Боковое меню чатов** | ✅ | закрепление |
| **Экспорт и импорт чата (JSON)** | ✅ | пакетный экспорт проекта |
| **Тема: системная / тёмная / светлая** | ✅ | — |
| **Язык: системный / English / Русский** | ✅ | — |
| **Галерея фото внутри приложения** | ✅ | камера |
| **Выбор reasoning effort (low/high/max)** | ✅ | — |
| **Таймер «Работаю… 1:24»** | ✅ | — |
| Лимиты подписки (5 часов / неделя / месяц) | ✅ | предупреждение при 80% |
| Выбор модели: поиск, недавние, контекст, бейдж Free | ✅ | избранное |
| Кэш каталога моделей с TTL и тихим обновлением | ✅ | — |
| Чаты внутри проекта: список, переименование, удаление | ✅ | поиск, закрепление |
| Экран файлов: сохранить на телефон, поделиться | ✅ | превью, папки |
| Карточка созданного файла прямо в чате (Open / Share / Save) | ✅ | превью документа |
| Куда сохранять — `Download/PocketKoan` или своя папка | ✅ | цель на проект |
| Markdown и формулы LaTeX в чате | ✅ | — |
| Фоновая работа (foreground service) | ✅ | — |
| Готовый APK в GitHub Releases | ✅ v0.1.2 | Play Store |

Полный план: [`docs/plan.md`](docs/plan.md).

---

## Требования

- Android 8.0+ (API 26), arm64-v8a или x86_64, без root.
- Personal API key из [OpenCode Console](https://opencode.ai/console), созданный в workspace
  с активной подпиской.
- Доступны только модели вашей подписки. Бесплатные модели OpenCode сторонним клиентам
  недоступны (HTTP 403). Оплата по факту (pay-as-you-go) пока не поддерживается.
- Go и Go Plus работают одинаково: оба идут через один шлюз `/inference/go`.
- APK содержит Python и SymPy: **36,5 МБ** для arm64 в release-сборке (`-Pabi=arm64-v8a`),
  51 МБ для двух ABI. Это плата за точные вычисления на устройстве без сервера.

---

## Установка

1. Скачайте `PocketKoan-0.1.0-arm64.apk` из раздела **Releases** на GitHub.
2. Разрешите установку из источника (браузер или файловый менеджер).
3. Откройте приложение, вставьте ключ, дождитесь списка моделей, выберите модель.

Ключ шифруется ключом Android Keystore, который нельзя экспортировать, и не покидает
устройство. Резервное копирование для приложения отключено.

### Сборка из исходников

```bash
git clone https://github.com/strnb/pocket-koan.git
cd pocket-koan
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
JAVA_HOME=/path/to/jdk-17 ./gradlew :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

Релизная сборка минифицирована, требует keystore через переменные окружения и Python 3.13
на машине (Chaquopy собирает SymPy через pip):

```bash
export POCKETKOAN_KEYSTORE=keystore.jks
export POCKETKOAN_KEYSTORE_PASSWORD=...
export POCKETKOAN_KEY_ALIAS=...
export POCKETKOAN_KEY_PASSWORD=...
./gradlew :app:assembleRelease -Pabi=arm64-v8a   # без -Pabi соберутся две ABI
```

---

## Как это устроено

```
Compose UI
   │  состояние + события
ChatViewModel ── AgentLoop ── OpenCodeClient (OkHttp, SSE) ── opencode.ai/inference/go
                     │
                 ToolRegistry
                     ├── PathGuard → папка проекта
                     ├── list / read / write
                     ├── run_python (Chaquopy + SymPy)
                     └── create_docx / create_pdf
                     │
                 Room + filesDir/projects/<id>/
```

- Один процесс, никакого локального HTTP-сервера.
- Агент сохраняет каждое сообщение и результат инструмента; убийство процесса не стирает чат.
- Прерванный tool call чинится перед следующим запросом, поэтому «Стоп» не ломает историю.
- История обрезается целыми ходами, когда перестаёт помещаться в окно модели.
- Любой путь от модели канонизируется и обязан остаться внутри папки проекта.
- Вывод инструментов — недоверенные данные, а не инструкции.

Подробности: [`docs/plan.md`](docs/plan.md), [`docs/api-notes.md`](docs/api-notes.md),
[`docs/design.md`](docs/design.md), [`docs/brand/`](docs/brand/).

### Где лежат файлы

- Рабочая папка проекта — внутри приложения, туда пишет агент.
- Готовые документы копируются наружу по кнопке «Сохранить» на экране «Файлы»:
  по умолчанию в `Download/PocketKoan`, либо в папку, выбранную в настройках.
- На Android 10+ используется MediaStore, разрешений не требуется. На Android 8–9
  приложение запросит доступ к хранилищу при первом сохранении.
- «Поделиться» отдаёт файл через FileProvider, без копирования во внешнее хранилище.

---

## Приватность и безопасность

- Проекты, чаты и файлы хранятся в приватном хранилище приложения. Нет облачной синхронизации,
  аналитики и сторонних SDK.
- Сеть — только API моделей и (позже) явно запрошенные ссылки.
- Ключ API используется исключительно в заголовке `Authorization` сетевого слоя и не передаётся
  инструментам и Python.
- На Android 12+ включены `dataExtractionRules`: ключ, проекты и чаты не попадают ни в облачный
  бэкап, ни в перенос на новое устройство.
- Приложение — не песочница: Python (v0.2) будет исполняться с правами приложения. Компромисс
  описан в [`docs/security-plan.md`](docs/security-plan.md).

Об уязвимостях сообщайте приватно по [`SECURITY.md`](SECURITY.md).

---

## Дорожная карта

1. **0.2 — Математика:** ✅ Chaquopy + SymPy, `run_python` с таймаутом и блокировкой сети.
2. **0.3 — Документы:** ✅ `.docx` и PDF, встроенный просмотр, сохранение в выбранную папку.
   Осталось: шаблоны документов и формулы как объекты Word.
3. **0.4 — Ежедневный инструмент:** подтверждения записи, сжатие контекста, vision,
   шаблоны документов.
4. **1.0 — Релиз:** проверка на матрице устройств, доступность, R8/baseline profile,
   подписанный релиз на GitHub, полная документация.

---

## Участие

См. [`CONTRIBUTING.md`](CONTRIBUTING.md). Issues и pull request'ы приветствуются; крупные
изменения лучше сначала обсудить в issue.

Перед PR:

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug
```

---

## Лицензия

MIT — см. [`LICENSE`](LICENSE). Сторонние компоненты и их лицензии перечислены в
[`docs/third-party.md`](docs/third-party.md).

Название «Pocket Koan» и иконка — ассеты проекта. Имя проверялось по GitHub и Google Play
2026-12-01: конфликтов не найдено. Перед публикацией в магазин проверьте снова.

---

## English summary

**Pocket Koan** is an on-device agent for Android that runs on your OpenCode subscription
(Go, Go Plus or Go Teams). No computer and no extra server: the app calls the model API
directly, keeps projects and chats locally in Room, and reads or writes files only inside the
project folder. The API key is stored in Android Keystore, excluded from backups, and never
given to tools. Requires Android 8.0+, a personal API key from
[OpenCode Console](https://opencode.ai/console), and an active subscription. Free models are
not available to third-party clients (HTTP 403); pay-as-you-go is out of scope for now.

Unofficial project, not affiliated with OpenCode or Anomaly. MIT licensed. Full plan:
[`docs/plan.md`](docs/plan.md).
