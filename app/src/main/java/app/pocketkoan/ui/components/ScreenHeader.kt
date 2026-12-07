package app.pocketkoan.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pocketkoan.R

/**
 * One header for every screen, so titles sit in the same place and do not jump between
 * destinations.
 *
 * The leading glyph and the title share one centred row, so they stay aligned at any font
 * scale. The subtitle always occupies its own line, with a non-breaking space when there is
 * none, so a screen with a subtitle is exactly as tall as one without.
 */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    /** Shown instead of the back arrow: opens a navigation drawer. */
    onMenu: (() -> Unit)? = null,
    /** Makes the title itself a button, for a chat's info sheet. */
    onTitleClick: (() -> Unit)? = null,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .padding(top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    onMenu != null -> IconButton(onClick = onMenu) {
                        Icon(
                            painter = painterResource(R.drawable.ic_menu),
                            contentDescription = stringResource(R.string.chat_open_menu),
                        )
                    }
                    onBack != null -> IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                    else -> Icon(
                        painter = painterResource(R.drawable.ic_koan_mark),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }

            val titleShape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (onTitleClick != null) {
                            // A rounded, padded hit area: without it the press ripple is a
                            // bare rectangle with sharp corners that reads as a broken panel.
                            Modifier
                                .clip(titleShape)
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    titleShape,
                                )
                                .clickable(onClick = onTitleClick)
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        } else {
                            Modifier
                        },
                    ),
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                content = actions,
            )
        }

        // A non-breaking space keeps the line height identical when there is no subtitle.
        Text(
            text = subtitle ?: "\u00A0",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 50.dp, end = 8.dp),
        )
    }
}

/** A compact text action that matches header height and alignment. */
@Composable
fun HeaderAction(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    androidx.compose.material3.TextButton(onClick = onClick, enabled = enabled) {
        Text(text = text, style = MaterialTheme.typography.labelLarge)
    }
}

/** Fixed-size icon action, for a folder or settings glyph. */
@Composable
fun HeaderIcon(
    resource: Int,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            painter = painterResource(resource),
            contentDescription = description,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
    }
}
