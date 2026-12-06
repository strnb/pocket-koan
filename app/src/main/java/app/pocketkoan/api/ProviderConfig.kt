package app.pocketkoan.api

import java.net.URI

/** How a provider is paid for; the settings screen groups the picker by this. */
enum class ProviderGroup {
    /** An OpenCode subscription: one key, models included in the plan. */
    OPENCODE,

    /** A vendor API key, billed per token by that vendor. */
    DIRECT,

    /** Any other OpenAI-compatible endpoint the user runs or pays for. */
    CUSTOM,
}

/**
 * One selectable backend.
 *
 * The OpenCode plans share a gateway and a key: Go, Go Plus and Go Teams differ only
 * in the account's limits, so switching between them keeps the same stored key. Zen is
 * a separate pay-as-you-go gateway with its own key.
 */
enum class ProviderPreset(
    val id: String,
    val group: ProviderGroup,
    val baseUrl: String,
    val chatPath: String = "/chat/completions",
    val modelsPath: String = "/models",
    /** Only the subscription gateway exposes plan usage. */
    val usagePath: String? = null,
    val keySlot: String = "",
) {
    OPENCODE_GO(
        id = "go",
        group = ProviderGroup.OPENCODE,
        baseUrl = "https://opencode.ai/inference/go",
        chatPath = "/openai/v1/chat/completions",
        modelsPath = "/v1/models",
        usagePath = "/v1/usage",
        // All three subscription plans use the same account key.
        keySlot = "opencode",
    ),
    OPENCODE_PLUS(
        id = "plus",
        group = ProviderGroup.OPENCODE,
        baseUrl = "https://opencode.ai/inference/go",
        chatPath = "/openai/v1/chat/completions",
        modelsPath = "/v1/models",
        usagePath = "/v1/usage",
        keySlot = "opencode",
    ),
    OPENCODE_TEAMS(
        id = "teams",
        group = ProviderGroup.OPENCODE,
        baseUrl = "https://opencode.ai/inference/go",
        chatPath = "/openai/v1/chat/completions",
        modelsPath = "/v1/models",
        usagePath = "/v1/usage",
        keySlot = "opencode",
    ),
    OPENCODE_ZEN(
        id = "zen",
        group = ProviderGroup.OPENCODE,
        baseUrl = "https://opencode.ai/zen/v1",
        keySlot = "zen",
    ),
    OPENAI(
        id = "openai",
        group = ProviderGroup.DIRECT,
        baseUrl = "https://api.openai.com/v1",
        keySlot = "openai",
    ),
    ANTHROPIC(
        id = "anthropic",
        group = ProviderGroup.DIRECT,
        baseUrl = "https://api.anthropic.com/v1",
        keySlot = "anthropic",
    ),
    XAI(
        id = "xai",
        group = ProviderGroup.DIRECT,
        baseUrl = "https://api.x.ai/v1",
        keySlot = "xai",
    ),
    OPENROUTER(
        id = "openrouter",
        group = ProviderGroup.DIRECT,
        baseUrl = "https://openrouter.ai/api/v1",
        keySlot = "openrouter",
    ),
    DEEPSEEK(
        id = "deepseek",
        group = ProviderGroup.DIRECT,
        baseUrl = "https://api.deepseek.com/v1",
        keySlot = "deepseek",
    ),
    GROQ(
        id = "groq",
        group = ProviderGroup.DIRECT,
        baseUrl = "https://api.groq.com/openai/v1",
        keySlot = "groq",
    ),
    CUSTOM(
        id = "custom",
        group = ProviderGroup.CUSTOM,
        baseUrl = "",
        keySlot = "custom",
    ),
    ;

    val isSubscription: Boolean get() = group == ProviderGroup.OPENCODE

    val isCustom: Boolean get() = this == CUSTOM

    companion object {
        const val OPENCODE_BASE_URL = "https://opencode.ai/inference/go"

        /** Shown as the field placeholder; not a default, so an empty field is visibly empty. */
        const val CUSTOM_EXAMPLE = "https://api.openai.com/v1"

        fun from(value: String?): ProviderPreset =
            entries.firstOrNull { it.id == value } ?: OPENCODE_GO

        /** Maps the pre-0.2 setting ("opencode" / "custom") onto a preset. */
        fun fromLegacy(value: String?): ProviderPreset =
            if (value == "custom") CUSTOM else OPENCODE_GO
    }
}

/** Where one provider lives on the network. Pure, so the URL rules are unit-testable. */
data class ProviderConfig(
    val preset: ProviderPreset = ProviderPreset.OPENCODE_GO,
    /** Normalized base URL, used only for [ProviderPreset.CUSTOM]. */
    val customBaseUrl: String = "",
) {
    private val base: String
        get() = if (preset.isCustom) customBaseUrl else preset.baseUrl

    val chatUrl: String
        get() = base + preset.chatPath

    val modelsUrl: String
        get() = base + preset.modelsPath

    val usageUrl: String?
        get() = preset.usagePath?.let { base + it }

    val isCustom: Boolean
        get() = preset.isCustom

    companion object {
        /** Shown as the field placeholder; not a default, so an empty field is visibly empty. */
        const val CUSTOM_EXAMPLE = "https://api.openai.com/v1"

        /**
         * Turns user input into a base URL:
         * - adds `https://` when only a host is given;
         * - cuts a pasted `/chat/completions` or `/models` suffix back to the base;
         * - appends `/v1` when the URL has no path at all.
         *
         * `http` is allowed on purpose: a local LLM server is the main reason to use it.
         * Null means the text cannot be a base URL.
         */
        fun normalizeBaseUrl(input: String): String? {
            val trimmed = input.trim()
            if (trimmed.isEmpty()) return null
            val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
            val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host?.lowercase() ?: return null
            // Plain http is only for a server on the same machine or network. Sending a
            // bearer token over the open internet must not be one typo away.
            if (scheme == "http" && !isLocalHost(host)) return null
            if (host.isBlank()) return null
            if (uri.userInfo != null) return null
            if (uri.query != null || uri.fragment != null) return null

            var path = uri.path.orEmpty().trimEnd('/')
            path = path.removeSuffix("/chat/completions").removeSuffix("/models").trimEnd('/')
            if (path.isBlank()) path = "/v1"
            val port = if (uri.port > 0) ":${uri.port}" else ""
            return "$scheme://$host$port$path"
        }

        /** Loopback, private ranges and mDNS names: a LAN server, not the open internet. */
        private fun isLocalHost(host: String): Boolean {
            if (host == "localhost" || host.endsWith(".local")) return true
            val parts = host.split('.')
            if (parts.size != 4) return false
            val octets = parts.map { it.toIntOrNull() ?: return false }
            if (octets.any { it !in 0..255 }) return false
            return when {
                octets[0] == 127 -> true
                octets[0] == 10 -> true
                octets[0] == 192 && octets[1] == 168 -> true
                octets[0] == 172 && octets[1] in 16..31 -> true
                else -> false
            }
        }
    }
}
