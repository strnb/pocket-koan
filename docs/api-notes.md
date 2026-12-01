# OpenCode Go — заметки по API

> Проверено по документации 2026-12-01. Источник истины — <https://opencode.ai/docs/console/go/>
> и <https://opencode.ai/docs/console/harnesses/>. При расхождении верить докам.

---

## 1. Базовый URL

| План | Base URL |
| --- | --- |
| Go | `https://opencode.ai/inference/go` |
| Pay-as-you-go | `https://opencode.ai/inference` |

Pocket Koan использует только Go.

Пути:

| API | Path |
| --- | --- |
| OpenAI Chat Completions | `/openai/v1/chat/completions` |
| OpenAI Responses | `/openai/v1/responses` |
| Anthropic Messages | `/anthropic/v1/messages` |
| Gemini | `/google/v1beta/models/<model>:generateContent` |
| Модели | `/v1/models` |
| Лимиты | `/v1/usage` |

---

## 2. Авторизация

```
Authorization: Bearer oc_sk_...
```

Ключ: OpenCode Console → Account → Personal API keys → Add API key → выбрать workspace →
Create. Показывается один раз.

Требования Go к клиенту:

1. Типичный агентский трафик.
2. Собственный User-Agent, не SDK/HTTP-библиотека.
3. Стабильный `x-opencode-session` на диалог.

Pocket Koan отправляет:

```
User-Agent: pocket-koan/0.1
x-opencode-session: ses_<session-uuid-без-дефисов>
```

`x-opencode-session` обязателен для Go. Для decision/embedding не нужен.

---

## 3. Модели

```
GET https://opencode.ai/inference/go/v1/models
Authorization: Bearer $KEY
User-Agent: pocket-koan/0.1
```

Клиент поддерживает оба вида ответа:

- массив `[...]`;
- объект с `data` или `models`.

Для каждой модели берётся `id` (или `model`) и `name` / `display_name`.

В конфиге opencode модель пишется как `opencode-go/<model-id>`, в прямом API — `<model-id>`.
Клиент должен нормализовать: если пришло с префиксом `opencode-go/`, отправить без него.

Бесплатные модели доступны только внутри OpenCode; сторонний клиент получает `403`.
Поэтому в UI показываем только платные/Go-модели.

Актуальный список: <https://opencode.ai/console/go#models>. Он меняется — не хардкодить.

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
- `usage.opencode.billing_source`: `go`, `balance`, ...
- `usage.opencode.allowance` — сколько запрос списал с лимита Go.
- Неизвестные поля игнорировать (`ignoreUnknownKeys`).
- Reasoning-дельты, если появятся, не отправлять обратно в историю без необходимости.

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

При исчерпании — `429`. При отсутствии Go — `403` с `EntitlementError`.

---

## 6. Ошибки

| Код | Причина | Поведение приложения |
| --- | --- | --- |
| 401 | Неверный/отозванный ключ | «Ключ не принят», предложить заменить |
| 403 | Нет Go / модель недоступна / free-модель | Объяснить условие, не ретраить |
| 404 | Устаревший ID модели или endpoint | Обновить список моделей |
| 429 | Лимит | Показать `resetsAt`, не ретраить |
| 5xx | Сбой провайдера | 3 ретрая с backoff (до 1.0) |
| timeout | Сеть/модель | 1 ретрай, сохранить ввод |

Тело ошибки обрезается до 300 символов и не логируется в release.

---

## 7. Модели по умолчанию

Не хардкодить. При онбординге:

1. `GET /v1/models`.
2. Взять первый доступный (либо последний выбранный пользователем, если он есть в списке).
3. Дать выбор в настройках.

Если список пуст — показать ошибку и не сохранять ключ.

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

curl -s https://opencode.ai/inference/go/v1/usage \
  -H "Authorization: Bearer $KEY"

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

- Go: <https://opencode.ai/docs/console/go/>
- Harnesses и base URLs: <https://opencode.ai/docs/console/harnesses/>
- Inference API: <https://opencode.ai/docs/console/api/inference/>
- Модели: <https://opencode.ai/console/go#models>
- OpenAPI/SDK: <https://opencode.ai/docs/api/>
