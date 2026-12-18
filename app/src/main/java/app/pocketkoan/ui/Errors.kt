package app.pocketkoan.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.pocketkoan.R
import app.pocketkoan.agent.LocalReason
import app.pocketkoan.agent.RunError
import app.pocketkoan.agent.RunFailure
import app.pocketkoan.api.ApiErrorKind
import app.pocketkoan.api.ApiException
import app.pocketkoan.api.kind
import java.io.IOException

@Composable
fun apiErrorText(error: Throwable): String {
    val base = when {
        error is ApiException -> when (error.kind()) {
            ApiErrorKind.AUTH -> stringResource(R.string.error_auth)
            ApiErrorKind.FORBIDDEN -> stringResource(R.string.error_forbidden)
            ApiErrorKind.NOT_FOUND -> stringResource(R.string.error_not_found)
            ApiErrorKind.RATE_LIMIT -> stringResource(R.string.error_rate_limited)
            ApiErrorKind.SERVER -> stringResource(R.string.error_server)
            ApiErrorKind.UNKNOWN -> stringResource(R.string.error_http, error.statusCode)
            ApiErrorKind.NETWORK -> stringResource(R.string.error_network)
        }
        error is IOException -> stringResource(R.string.error_network)
        else -> stringResource(R.string.error_unknown)
    }
    val detail = (error as? ApiException)?.serverDetail
    // The provider's own words help only when our message cannot be specific.
    val showDetail = error is ApiException && error.kind() in setOf(
        ApiErrorKind.UNKNOWN,
        ApiErrorKind.SERVER,
        ApiErrorKind.NOT_FOUND,
    )
    return if (!showDetail || detail.isNullOrBlank()) {
        base
    } else {
        "$base ${stringResource(R.string.error_detail, detail)}"
    }
}

@Composable
fun runErrorText(error: RunError): String = when (error) {
    is RunError.Api -> apiErrorText(error.exception)
    RunError.StepLimit -> stringResource(R.string.error_step_limit)
}

@Composable
fun chatFailureText(failure: RunFailure): String = when (failure) {
    is RunFailure.Api -> runErrorText(failure.error)
    is RunFailure.Unexpected -> apiErrorText(failure.throwable)
    is RunFailure.Local -> when (failure.reason) {
        LocalReason.NO_KEY -> stringResource(R.string.error_no_key)
        LocalReason.NO_MODEL -> stringResource(R.string.error_no_model)
        LocalReason.EMPTY_RESPONSE -> stringResource(R.string.error_empty_response)
        LocalReason.TOOLS_OFF_IN_CHAT -> stringResource(R.string.error_tools_off_in_chat)
    }
}
