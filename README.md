# Pocket Koan

[![ci](https://github.com/strnb/pocket-koan/actions/workflows/ci.yml/badge.svg)](https://github.com/strnb/pocket-koan/actions/workflows/ci.yml)
[![release](https://img.shields.io/github/v/release/strnb/pocket-koan)](https://github.com/strnb/pocket-koan/releases/latest)
[![license: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3ddc84)](https://github.com/strnb/pocket-koan/releases/latest)

**Русский** · [English](README.en.md)

<img src="docs/brand/cover-ru.png" alt="Pocket Koan: агент на Android, который читает фото и документы, пишет файлы и считает в Python — без сервера">

**Агент для Android, который живёт на телефоне.**
Фото доски, PDF, Word, Python, файлы проекта — всё на устройстве, без компьютера, сервера и удалённого воркспейса.

> **Неофициально.** Проект не связан с OpenCode и Anomaly. Нужен собственный аккаунт OpenCode
> с подпиской Go, Go Plus или Go Teams. Бесплатные модели сторонним клиентам недоступны.

<p>
  <img src="docs/screenshots/ru/attachments.png" width="200" alt="Фото доски и график в сообщении">
  <img src="docs/screenshots/ru/chat.png" width="200" alt="Таблица с формулами и карточка созданного файла">
  <img src="docs/screenshots/ru/vision.png" width="200" alt="Диалог: модель не видит изображения">
  <img src="docs/screenshots/ru/settings.png" width="200" alt="Настройки: уровни доступа агента">
</p>

---

## Скачать

**[Последний релиз →](https://github.com/strnb/pocket-koan/releases/latest)** ·
`PocketKoan-0.6.0-arm64.apk` — 56,1 МБ, подписан, SHA-256 рядом с файлом.

[![Get it on Obtainium](docs/brand/badge_obtainium.png)](obtainium://add/https://github.com/strnb/pocket-koan)

Obtainium ставит APK прямо из GitHub Releases и обновляет его сам. Вручную: скачать на
телефоне, открыть, разрешить установку из источника.

Требования: **Android 8.0+ (API 26)**, **arm64-v8a**, без root. Для эмулятора x86_64 соберите
с `-Pabi=x86_64`.

<details>
<summary>Почему Android предупреждает при установке</summary>

Chrome предупреждает при скачивании любого `.apk`, а Play Protect — при установке приложения,
которого Google не видел в Play. Это не признак проблемы с файлом. Проверяемость важнее тишины:
APK собирается из тега в этом репозитории, все релизы подписаны одним ключом
`CN=Pocket Koan`, а SHA-256 публикуется рядом. Сверка: `sha256sum PocketKoan-0.6.0-arm64.apk`.

</details>

---

## Что это

Обычный чат-агент ломается о телефон в двух местах: у него нет ваших файлов и он не умеет
считать. Pocket Koan решает оба: весь проект живёт в папке приложения, а вычисления идут в
настоящем Python на устройстве.

- **Один процесс.** Никакого локального HTTP-сервера, никакого ПК в схеме.
- **Ничего не теряется.** Сообщение, результат инструмента и черновик лежат в базе; уход из
  чата, поворот и убийство процесса их не стирают.
- **Файлы только внутри проекта.** Любой путь от модели канонизируется и обязан остаться в
  папке проекта.
- **Вывод инструментов — данные, а не команды.** Содержимое страницы или файла не может
  переписать правила агента.

### Принципиально в 0.6.0

- **Вложения принадлежат сообщению.** Фото и документы — часть строки сообщения, поэтому
  vision работает не только на последнем ходе, но и на повторе, при правке и после
  перезапуска. Модель видит всю историю снимков в пределах бюджета.
- **Черновики и очередь — в базе.** Неотправленный текст и файлы, а также сообщения,
  отправленные во время ответа, переживают смерть процесса.
- **Модель без зрения спрашивает.** Другая модель, распознавание текста на устройстве или
  отправка как есть — решение за вами, фото остаются в черновике.
- **Редактор фото.** Кроп, поворот, отражение. Результат — новый файл без GPS и EXIF.

---

## Возможности

| Что | Как |
| --- | --- |
| **Модели** OpenCode, Claude, Gemini, GPT через подписку; стриминг, выбор усилия, лимиты подписки | **Python 3.13 + SymPy** на устройстве, сессии с переменными, таймаут, `cwd` = проект |
| **Файлы проекта**: список, чтение, запись, точечная правка, поиск, перемещение, копирование, удаление | **Уровни доступа**: только чтение · файлы проекта · полный. Одно правило решает, что предложить модели и что разрешено выполнить |
| **Документы**: `.docx`, `.pdf`, Markdown, XLSX, ODT, PPTX — чтение и создание; встроенный просмотр | **Фото**: галерея, камера, редактор кропа, превью в чате, полноэкранный просмотр с зумом |
| **Вложения**: 10 фото, 12 файлов, 20 МБ на файл; единый лимит для галереи, очереди и запроса | **Diff и отмена**: «Изменения» и «Вернуть» у каждой правки файла, с бэкапом |
| **Память между чатами**: `MEMORY.md` проекта в начале каждого прогона, выключатель на проект и на чат | **Правила проекта**: `AGENTS.md`; AGENTS главнее памяти |
| **Поиск**: по всем чатам (FTS) и внутри чата, с переходом к сообщению | **Таблицы и формулы**: широкие таблицы прокручиваются вбок, LaTeX рендерится, формула копируется одним тапом |
| **Экспорт**: JSON, Markdown, PDF, `.tex`, `.docx`; проект в ZIP и обратно | **Долгие ответы** сворачиваются, стрим не дёргается |
| **Сеть по явной команде**: `fetch_url`, `web_search`; локальные адреса и редиректы заблокированы | **Голосовой ввод**, OCR (латиница), виджет «Новый чат» |
| **Фон**: ответ приходит после выхода из приложения, прогресс и «Стоп» в уведомлении | **Тема** системная/тёмная/светлая, язык системный/EN/RU |

Подробная матрица «сделано / дальше»: [`docs/plan.md`](docs/plan.md).

---

## Как это работает

```
Compose UI
   │ состояние + события
ChatViewModel ── AgentLoop ── OpenCodeClient (OkHttp, SSE) ── провайдер модели
                     │
                 ToolRegistry ── PathGuard → папка проекта
                     │            ├─ файлы: list / read / write / edit / search / move / copy / delete
                     │            ├─ run_python (Chaquopy + SymPy, сессия, таймаут)
                     │            ├─ документы: read_document, create_docx, create_pdf
                     │            └─ сеть: fetch_url, web_search
                     │
                 Room (проекты, чаты, сообщения, вложения, черновики) + filesDir/projects/<id>/
```

- История обрезается целыми ходами, когда перестаёт помещаться в окно модели.
- Прерванный tool call чинится перед следующим запросом, поэтому «Стоп» не ломает историю.
- Изображения один раз сжимаются в `.koan/api/` и дальше переиспользуются.
- Пути считаются от корня проекта; бэкапы правок лежат в `.koan/backup` и не попадают в экспорт.

Больше: [`docs/design.md`](docs/design.md), [`docs/api-notes.md`](docs/api-notes.md),
[`docs/security-plan.md`](docs/security-plan.md).

---

## Скриншоты

| Файлы и группы | Просмотр фото | Настройки: чат | Шторка чата |
| --- | --- | --- | --- |
| <img src="docs/screenshots/ru/files.png" width="170"> | <img src="docs/screenshots/ru/viewer.png" width="170"> | <img src="docs/screenshots/ru/settings-chat.png" width="170"> | <img src="docs/screenshots/ru/info.png" width="170"> |

| Проекты | Боковое меню | Модели | Поиск |
| --- | --- | --- | --- |
| <img src="docs/screenshots/ru/projects.png" width="170"> | <img src="docs/screenshots/ru/drawer.png" width="170"> | <img src="docs/screenshots/ru/models.png" width="170"> | <img src="docs/screenshots/ru/search.png" width="170"> |

---

## Приватность и безопасность

- Проекты, чаты и файлы — в приватном хранилище приложения. Нет облака, аналитики и сторонних SDK.
- Сеть — только API модели и явно вызванные `fetch_url` / `web_search`. Локальные и служебные
  адреса блокируются до открытия сокета, в том числе при редиректах; POST не повторяется.
- Ключ API хранится в Android Keystore (AES-GCM, неизвлекаемый ключ), используется только в
  заголовке `Authorization` и не передаётся инструментам и Python.
- `allowBackup="false"` и `dataExtractionRules`: ключ, проекты и чаты не попадают ни в облачный
  бэкап, ни в перенос на новое устройство.
- **База не шифруется на диске.** Приватная папка недоступна другим приложениям, но root или
  forensic-дамп её прочтёт. Блокировка приложения (экранный замок) скрывает чат, но не шифрует
  диск — так и написано в настройках.
- Чат скрыт из превью недавних приложений и скриншотов по умолчанию; есть переключатель.
- Python исполняется с правами приложения: это не песочница. Компромисс описан в
  [`docs/security-plan.md`](docs/security-plan.md).

Об уязвимостях — приватно, по [`SECURITY.md`](SECURITY.md).

---

## Сборка

```bash
git clone https://github.com/strnb/pocket-koan.git
cd pocket-koan
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
JAVA_HOME=/path/to/jdk-17 ./gradlew :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

Релизная сборка минифицирована, требует Python 3.13 на машине (Chaquopy собирает SymPy через
pip) и keystore через переменные окружения:

```bash
export POCKETKOAN_KEYSTORE=keystore.jks
export POCKETKOAN_KEYSTORE_PASSWORD=...
export POCKETKOAN_KEY_ALIAS=...
export POCKETKOAN_KEY_PASSWORD=...
./gradlew :app:assembleRelease -Pabi=arm64-v8a
```

Гейты перед PR: `./gradlew lintDebug testDebugUnitTest assembleDebug`.

---

## Дорожная карта

- **Сделано:** Python и SymPy; документы Word/PDF с просмотром; вложения и vision по истории;
  черновики и очередь, переживающие перезапуск; diff и отмена правок; память между чатами;
  уровни доступа; блокировка приложения.
- **Дальше:** шаблоны документов, формулы как объекты Word, матрица устройств и доступность,
  baseline profile и магазины.

---

## Лицензия

MIT — см. [`LICENSE`](LICENSE). Сторонние компоненты: [`docs/third-party.md`](docs/third-party.md).

Имя «Pocket Koan» и иконка — ассеты проекта.
