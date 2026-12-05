package app.pocketkoan.ui.files

import android.content.Context
import androidx.annotation.StringRes
import app.pocketkoan.R
import app.pocketkoan.data.ImportResult

/** One place that turns an import failure into a sentence the user can act on. */
object ImportMessages {

    @StringRes
    fun reasonOf(result: ImportResult): Int? = when (result) {
        is ImportResult.Ok -> null
        is ImportResult.Invalid -> when (result.reason) {
            ImportResult.Reason.NOT_JSON -> R.string.import_not_json
            ImportResult.Reason.WRONG_SCHEMA -> R.string.import_wrong_schema
            ImportResult.Reason.TOO_LARGE -> R.string.import_too_large
            ImportResult.Reason.TOO_MANY_MESSAGES -> R.string.import_too_many
            ImportResult.Reason.EMPTY -> R.string.import_empty
            ImportResult.Reason.BAD_MESSAGE -> R.string.import_bad_message
        }
    }

    fun text(context: Context, result: ImportResult): String? =
        reasonOf(result)?.let(context::getString)
}
