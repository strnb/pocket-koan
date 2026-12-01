# OpenCode API — заметки (подписка)

> Проверено по документации 2026-12-01. Источник истины — <https://opencode.ai/docs/console/harnesses/>
> и <https://opencode.ai/docs/console/api/>. При расхождении верить докам.

---

## 1. Базовый URL

Приложение работает только с подпиской (Go, Go Plus, Go Teams):

```
https://opencode.ai/inference/go
```

Pay-as-you-go на кредитах не поддерживается: другой base URL, другие лимиты, другой
UI. Добавим отдельно, если появится спрос.

Пути:

| API | Path |
| --- | --- |
| OpenAI Chat Completions | `/openai/v1/chat/completions` |
| OpenAI Responses | `/openai/v1/responses` |
| Anthropic Messages | `/anthropic/v1/messages` |
| Gemini | `/google/v1beta/models/<model>:generateContent` |
| Модели | `/v1/models` |
| Лимиты | `/v1/usage` (подписка) |

---

## 2. Авторизация

```
Authorization: Bearer oc_sk_...
```

Ключ: OpenCode Console → Account → Personal API keys → Add API key → выбрать workspace →
Create. Показывается один раз. Для CI/общих машин есть service account-ключи.

Требования к клиенту:

1. Типичный агентский трафик.
2. Собственный User-Agent, не SDK/HTTP-библиотека.
3. Стабильный `x-opencode-session` на диалог.

Pocket Koan отправляет:

```
User-Agent: pocket-koan/0.1
x-opencode-session: ses_<session-uuid-без-дефисов>
```

`x-opencode-session` у подписки обязателен, у остальных планов помогает кэшировать промпты.
Отправляем всегда.

---

## 3. Модели

```
GET https://opencode.ai/inference/go/v1/models
Authorization: Bearer $KEY
User-Agent: pocket-koan/0.1
```

Клиент поддерживает оба вида ответа: массив `[...]` или объект с `data` / `models`.
Для каждой модели берётся `id` (или `model`) и `name` / `display_name`.

В конфиге opencode модель пишется как `opencode-go/<model-id>`, в прямом API — `<model-id>`.
Клиент нормализует: если пришло с префиксом, отправить без него. (TODO: реализовать.)

Бесплатные модели доступны только внутри opencode; сторонний клиент получает `403`.
Показываем только платные и подписочные модели — это ограничение провайдера, не наше.

Актуальный список: <https://opencode.ai/console>. Он меняется — не хардкодить.

---

## 4. Chat Completions

```http
POST https://opencode.ai/inference/go/openai/v1/chat/completions
Authorization: Bearer $KEY
Content-Type: application/json
Accept: text/event-stream
User-Agent: pocket-koan/0.1
x-opencode-session: ses_...
```

```json
{
  "model": "kimi-k3",
  "stream": true,
  "stream_options": { "include_usage": true },
  "messages": [
    { "role": "system", "content": "..." },
    { "role": "user", "content": "..." }
  ],
  "tools": [
    {
      "type": "function",
      "function": {
        "name": "read_file",
        "description": "...",
        "parameters": { "type": "object", "properties": {} }
      }
    }
  ]
}
```

Ответ — SSE, строки `data: {...}`, конец — `data: [DONE]`.

Чанк с текстом:

```
data: {"choices":[{"index":0,"delta":{"content":"Реше"}}]}
```

Чанк с tool call (аргументы приходят фрагментами, склеивать по `index`):

```
data: {"choices":[{"index":0,"delta":{"tool_calls":[{"index":0,"id":"call_1","function":{"name":"read_file","arguments":"{\"pa"}}]}}]}
```

Финальный чанк с usage:

```
data: {"choices":[{"index":0,"delta":{},"finish_reason":"stop"}],
       "usage":{"prompt_tokens":1200,"completion_tokens":80,
                "opencode":{"billing_source":"go","allowance":0.0004}}}
```

Замечания:

- `usage` приходит только при `stream_options.include_usage=true`.
- `usage.opencode.billing_source`: `go` (подписка) или `balance` (кредиты).
- `usage.opencode.allowance` — сколько запрос списал с лимита подписки.
- Неизвестные поля игнорировать (`ignoreUnknownKeys`).
- Reasoning-дельты в историю без необходимости не отправлять.

---

## 5. Лимиты

```
GET https://opencode.ai/inference/go/v1/usage
Authorization: Bearer $KEY
```

```json
{
  "usage": {
    "rolling": { "status": "ok", "percent": 30, "resetsAt": "2026-11-21T15:00:00.000Z" },
    "weekly":  { "status": "rate-limited", "percent": 100, "resetsAt": "2026-11-23T00:00:00.000Z" },
    "monthly": { "status": "ok", "percent": 50, "resetsAt": "2026-12-01T00:00:00.000Z" }
  }
}
```

- `rolling` — 5-часовое окно (20% месячного лимита).
- `weekly` — 50% месячного, сброс в понедельник 00:00 UTC.
- `monthly` — с началом оплаченного периода.
- `percent` — целое 0–100.
- `resetsAt` — ISO 8601 UTC.

### 5.1. Проверено на живом ключе (2026-12-01)

Реальные значения с подписочного ключа:

- `/v1/models` вернул 35 моделей.
- В финальном чанке `usage.opencode` содержит `billing_source`, `list_cost`,
  `allowance` и разбивку токенов (`input`, `output`, `reasoning`, `cache_read`).
- Для `deepseek-v4.1-flash` ответ пришёл с `"billing_source":"go"`, `"cost":0` и
  ненулевым `allowance`: модель входит в подписку и списывается с лимита, а не с
  баланса. Это подтверждает, что приложение на подписке не тратит кредиты.

Если endpoint недоступен, UI показывает «Лимиты недоступны» вместо ошибки.

При исчерпании — `429`. Без активной подписки — `403`.

---

## 6. Ошибки
| Код | Причина | Поведение приложения |
| --- | --- | --- |
| 401 | Неверный/отозванный ключ | «Ключ не принят», предложить заменить |
| 403 | Нет подписки, модель недоступна, free-модель | Объяснить условие, не ретраить |
| 404 | Устаревший ID модели или endpoint | Обновить список моделей |
| 429 | Лимит | Показать `resetsAt`, не ретраить |
| 5xx | Сбой провайдера | 3 ретрая с backoff (до 1.0) |
| timeout | Сеть/модель | 1 ретрай, сохранить ввод |

Тело ошибки разбирается (`error.message` или `message`), обрезается до 200 символов и
показывается как данные. Сырой JSON в UI не выводится.

---

## 7. Модель по умолчанию

Не хардкодить. При онбординге:

1. `GET /v1/models`.
2. Взять первый доступный (или сохранённый выбор, если он есть в списке).
3. Дать выбор в настройках.

Если список пуст — не сохранять ключ и показать понятную ошибку.

---

## 8. Приватность

- Retention зависит от модели (0–55 дней); смотреть таблицу в доках.
- Приложение отправляет только промпты, историю и содержимое выбранных инструментами файлов.
- Ключ не попадает в промпты и не передаётся инструментам.
- В README/настройках — ссылка на политику провайдера.

---

## 9. Проверка клиента (smoke test)

```bash
KEY=oc_sk_...

curl -s https://opencode.ai/inference/go/v1/models \
  -H "Authorization: Bearer $KEY" -H "User-Agent: pocket-koan/0.1" | head

# чат
curl -N https://opencode.ai/inference/go/openai/v1/chat/completions \
  -H "Authorization: Bearer $KEY" \
  -H "Content-Type: application/json" \
  -H "x-opencode-session: ses_smoke" \
  -H "User-Agent: pocket-koan/0.1" \
  -d '{"model":"<model-id>","stream":true,
       "messages":[{"role":"user","content":"Reply with ok"}]}'
```

Ожидаемо: 200, поток `data:`, затем `[DONE]`.

---

## 10. Ссылки

- Планы: <https://opencode.ai/docs/console/go/>
- Harnesses и base URLs: <https://opencode.ai/docs/console/harnesses/>
- Inference API: <https://opencode.ai/docs/console/api/inference/>
- Console: <https://opencode.ai/console>
- SDK: <https://opencode.ai/docs/build/sdk/>
