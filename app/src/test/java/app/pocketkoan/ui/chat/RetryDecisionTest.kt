package app.pocketkoan.ui.chat

import app.pocketkoan.agent.LocalReason
import app.pocketkoan.agent.RunFailure
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Retry must resend the kept draft only when the previous run never started. */
class RetryDecisionTest {

    @Test
    fun missingKeyOrModelMeansTheDraftMustBeResent() {
        assertThat(isRetryOfUnstartedRun(RunFailure.Local(LocalReason.NO_KEY))).isTrue()
        assertThat(isRetryOfUnstartedRun(RunFailure.Local(LocalReason.NO_MODEL))).isTrue()
    }

    @Test
    fun answersThatFailedAfterStartingReplayHistoryInstead() {
        assertThat(isRetryOfUnstartedRun(RunFailure.Local(LocalReason.EMPTY_RESPONSE))).isFalse()
        assertThat(
            isRetryOfUnstartedRun(RunFailure.Unexpected(IllegalStateException("crash"))),
        ).isFalse()
        assertThat(isRetryOfUnstartedRun(null)).isFalse()
    }
}
