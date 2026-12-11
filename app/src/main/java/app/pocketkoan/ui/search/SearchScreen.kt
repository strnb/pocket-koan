package app.pocketkoan.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.pocketkoan.AppContainer
import app.pocketkoan.R
import app.pocketkoan.data.db.SearchHit
import app.pocketkoan.ui.Dates
import app.pocketkoan.ui.components.ScreenHeader
import app.pocketkoan.ui.viewModelFactoryFor
import kotlinx.coroutines.delay

/** Message search across every chat, with each query term highlighted in the results. */
@Composable
fun SearchScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenHit: (SearchHit) -> Unit,
) {
    val vm: SearchViewModel = viewModel(
        factory = remember { viewModelFactoryFor<SearchViewModel> { SearchViewModel(container) } },
    )
    val query by vm.query.collectAsState()
    val hits by vm.hits.collectAsState()
    val focusRequester = remember { FocusRequester() }
    // The view model waits 250 ms before searching, so an empty list right after a
    // keystroke means "not searched yet", not "nothing found".
    var searching by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
    LaunchedEffect(query) {
        searching = query.isNotBlank()
        if (searching) {
            delay(SEARCH_SETTLE_MS)
            searching = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding(),
    ) {
        ScreenHeader(
            title = stringResource(R.string.search_title),
            onBack = onBack,
        )

        OutlinedTextField(
            value = query,
            onValueChange = vm::onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .focusRequester(focusRequester),
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                )
            },
            trailingIcon = {
                if (query.isNotBlank()) {
                    IconButton(onClick = { vm.onQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.models_clear),
                        )
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )

        when {
            query.isBlank() -> CenteredHint(
                text = stringResource(R.string.search_hint),
                modifier = Modifier.weight(1f),
            )

            hits.isEmpty() && !searching -> CenteredHint(
                text = stringResource(R.string.search_nothing),
                modifier = Modifier.weight(1f),
            )

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(hits, key = { it.messageId }) { hit ->
                    HitCard(
                        hit = hit,
                        query = query,
                        onClick = { onOpenHit(hit) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HitCard(
    hit: SearchHit,
    query: String,
    onClick: () -> Unit,
) {
    val project = hit.projectName.ifBlank { stringResource(R.string.projects_untitled) }

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = hit.sessionTitle.ifBlank { stringResource(R.string.sessions_untitled) },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.search_in_project, project) +
                    " · " +
                    Dates.short(hit.createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = highlightedContent(app.pocketkoan.data.plainSnippet(hit.content), query),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CenteredHint(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun highlightedContent(content: String, query: String): AnnotatedString {
    val style = SpanStyle(
        background = MaterialTheme.colorScheme.primaryContainer,
        fontWeight = FontWeight.SemiBold,
    )
    return remember(content, query, style) { highlight(content, query, style) }
}

private fun highlight(content: String, query: String, style: SpanStyle): AnnotatedString {
    val terms = query
        .lowercase()
        .split(TERM_SEPARATOR)
        .filter { it.length >= MIN_TERM_LENGTH }
        .distinct()
        .take(MAX_TERMS)

    return buildAnnotatedString {
        append(content)
        if (terms.isNotEmpty()) {
            var from = 0
            var spans = 0
            while (spans < MAX_HIGHLIGHTS) {
                var start = -1
                var length = 0
                terms.forEach { term ->
                    val found = content.indexOf(term, from, ignoreCase = true)
                    val earlier = start < 0 || found < start
                    val longerTie = found == start && term.length > length
                    if (found >= 0 && (earlier || longerTie)) {
                        start = found
                        length = term.length
                    }
                }
                if (start < 0) break
                addStyle(style, start, start + length)
                from = start + length
                spans++
            }
        }
    }
}

/** Same term split as `ftsExpression`: any letter or digit run of two or more characters. */
private val TERM_SEPARATOR = Regex("[^\\p{L}\\p{N}]+")

private const val MIN_TERM_LENGTH = 2
private const val MAX_TERMS = 8
private const val MAX_HIGHLIGHTS = 20

/** Debounce in the view model plus the time a result usually takes to arrive. */
private const val SEARCH_SETTLE_MS = 350L
