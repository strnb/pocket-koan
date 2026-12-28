package app.pocketkoan.ui.components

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
    /** Makes the whole header a button, for a chat's info sheet. */
    onTitleClick: (() -> Unit)? = null,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val headerShape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
    val infoLabel = if (onTitleClick != null) stringResource(R.string.chat_open_info) else null
    Column(
        modifier = modifier
            .fillMaxWidth()
            // Compact when there is no subtitle: a chat header keeps only the title row,
            // so it does not eat a strip of the conversation for an always-blank line.
            .heightIn(min = if (subtitle == null) 56.dp else 72.dp)
            // The tap area covers the full free part of the header: the title, the
            // subtitle line and the empty space on both sides up to the icons, not just
            // the letters of the title. Icon buttons are children with their own click,
            // so menu, search and files keep working. Padding stays after the click so
            // the hit area reaches the true edges, symmetrically around the content.
            .then(
                if (onTitleClick != null) {
                    Modifier
                        .clip(headerShape)
                        .clickable(onClickLabel = infoLabel, onClick = onTitleClick)
                } else {
                    Modifier
                },
            )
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

            // The weight keeps the actions pinned to the right edge. The click itself is
            // handled by the header column above; keep only the visual inset so a titled
            // header lines up exactly as it did when just the title text was the button.
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .then(
                            if (onTitleClick != null) {
                                Modifier.padding(horizontal = 8.dp)
                            } else {
                                Modifier
                            },
                        ),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                content = actions,
            )
        }

        // The subtitle line exists only when there is a subtitle. Screens with one keep the
        // same height as before; screens without (chat, project files, model picker) lose
        // the reserved blank line and the header gets shorter.
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 50.dp, end = 8.dp),
            )
        }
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
