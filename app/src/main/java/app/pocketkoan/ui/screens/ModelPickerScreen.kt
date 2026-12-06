package app.pocketkoan.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.pocketkoan.AppContainer
import app.pocketkoan.ui.components.ScreenHeader
import app.pocketkoan.R
import app.pocketkoan.api.ModelInfo
import app.pocketkoan.ui.apiErrorText
import app.pocketkoan.ui.components.providerLabel
import app.pocketkoan.ui.models.ModelPickerViewModel
import app.pocketkoan.ui.viewModelFactoryFor

/**
 * Model picker modelled on OpenCode's dialog: search on top, Recent and provider
 * sections, a checkmark on the current model, and unusable models kept apart.
 */
@Composable
fun ModelPickerScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val vm: ModelPickerViewModel = viewModel(
        factory = remember { viewModelFactoryFor<ModelPickerViewModel> { ModelPickerViewModel(container) } },
    )
    val ui = vm.ui
    var preset by remember { mutableStateOf(container.settings.preset) }
    var showProviderSheet by remember { mutableStateOf(false) }
    val hasKey = remember(preset) { container.hasCredentials() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
    ) {
        ScreenHeader(
            title = stringResource(R.string.models_title),
            onBack = onBack,
            actions = {
                IconButton(onClick = { vm.refresh() }, enabled = !ui.loading) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.settings_refresh_models),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )

        OutlinedTextField(
            value = ui.query,
            onValueChange = vm::onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            placeholder = { Text(stringResource(R.string.models_search)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (ui.query.isNotEmpty()) {
                    IconButton(onClick = { vm.onQueryChange("") }) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.models_clear))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )

        // The catalog belongs to one provider; say which, and allow switching without
        // leaving the screen — the key still lives in Settings.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = providerLabel(preset),
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = if (hasKey) {
                        stringResource(R.string.settings_key_present)
                    } else {
                        stringResource(R.string.settings_key_missing)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hasKey) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
            }
            TextButton(onClick = { showProviderSheet = true }) {
                Text(stringResource(R.string.provider_change))
            }
        }
        if (showProviderSheet) {
            app.pocketkoan.ui.components.ProviderPickerSheet(
                current = preset,
                onDismiss = { showProviderSheet = false },
                onSelect = { next ->
                    if (next != preset) {
                        container.settings.selectProvider(next)
                        preset = next
                        container.forgetModels()
                        vm.onProviderChanged()
                    }
                },
            )
        }

        when {
            ui.loading && ui.models.isEmpty() -> CenteredBox {
                CircularProgressIndicator(strokeWidth = 2.dp)
            }

            ui.error != null && ui.models.isEmpty() -> CenteredBox {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = apiErrorText(ui.error!!),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { vm.refresh() }) {
                        Text(stringResource(R.string.models_retry))
                    }
                }
            }

            ui.sections.isEmpty() -> CenteredBox {
                Text(
                    text = stringResource(R.string.models_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            else -> {
                CatalogStatus(
                    loading = ui.loading,
                    fetchedAt = ui.fetchedAt,
                    error = ui.error,
                    onRetry = { vm.refresh() },
                )
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    ui.sections.forEach { section ->
                        section.title?.let { title ->
                            item(key = "header-$title") {
                                SectionHeader(title)
                            }
                        }
                        items(section.models, key = { "${section.title}:${it.id}" }) { model ->
                            ModelRow(
                                model = model,
                                selected = model.id == ui.selected,
                                enabled = section.selectable,
                                favorite = container.settings.isFavorite(model.id),
                                onClick = {
                                    vm.select(model)
                                    onBack()
                                },
                                onToggleFavorite = {
                                    container.settings.setFavorite(
                                        model.id,
                                        !container.settings.isFavorite(model.id),
                                    )
                                    vm.refreshSections()
                                },
                            )
                        }
                    }
                    if (ui.sections.any { !it.selectable }) {
                        item(key = "footer-other-apis") {
                            Text(
                                text = stringResource(R.string.models_other_apis_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * "Updated 5 min ago" plus a quiet refresh indicator. The catalog changes with the
 * plan, so the screen always says how fresh the list is.
 */
@Composable
private fun CatalogStatus(
    loading: Boolean,
    fetchedAt: Long,
    error: Throwable?,
    onRetry: () -> Unit,
) {
    val ageMinutes = if (fetchedAt == 0L) null else ((System.currentTimeMillis() - fetchedAt) / 60_000).toInt()
    val updated = when {
        ageMinutes == null -> stringResource(R.string.models_updated_never)
        ageMinutes < 1 -> stringResource(R.string.models_updated_now)
        ageMinutes < 60 -> stringResource(R.string.models_updated_minutes, ageMinutes)
        ageMinutes < 60 * 24 -> stringResource(R.string.models_updated_hours, ageMinutes / 60)
        else -> stringResource(R.string.models_updated_days, ageMinutes / (60 * 24))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = updated,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (loading) {
            Spacer(Modifier.padding(horizontal = 4.dp))
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.height(10.dp))
        }
        Spacer(Modifier.weight(1f))
        if (error != null) {
            TextButton(onClick = onRetry) {
                Text(
                    text = stringResource(R.string.models_refresh_failed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.CenteredBox(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun SectionHeader(title: String) {
    val label = when (title) {
        "Favourites" -> stringResource(R.string.models_favourites)
        "Recent" -> stringResource(R.string.models_recent)
        "All models" -> stringResource(R.string.models_all)
        "Other APIs, not supported yet" -> stringResource(R.string.models_unsupported)
        else -> title
    }
    Text(
        text = label.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
    )
}

@Composable
private fun ModelRow(
    model: ModelInfo,
    selected: Boolean,
    enabled: Boolean,
    favorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val meta = buildList {
        add(model.id)
        model.contextLabel?.let { add("$it context") }
    }.joinToString(" · ")

    val hint = if (!enabled) {
        model.otherProtocolLabel?.let { stringResource(R.string.models_requires, it) }
    } else {
        null
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                } else {
                    MaterialTheme.colorScheme.background
                },
            )
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = model.name,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (enabled) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (model.isFree) {
                        Spacer(Modifier.padding(horizontal = 3.dp))
                        Badge(stringResource(R.string.models_badge_free))
                    }
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            painter = painterResource(
                                if (favorite) {
                                    R.drawable.ic_star_filled
                                } else {
                                    R.drawable.ic_star_outline
                                },
                            ),
                            contentDescription = stringResource(
                                if (favorite) {
                                    R.string.chat_favorite_remove
                                } else {
                                    R.string.chat_favorite_add
                                },
                            ),
                            tint = if (favorite) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        if (hint != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.models_requires_protocol, hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    HorizontalDivider(
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
        modifier = Modifier.padding(start = 16.dp),
    )
}

@Composable
private fun Badge(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .background(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(4.dp),
            )
            .padding(horizontal = 4.dp, vertical = 1.dp),
    )
}
