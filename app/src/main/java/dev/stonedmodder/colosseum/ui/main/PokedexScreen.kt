package dev.stonedmodder.colosseum.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.DiscBridge
import dev.stonedmodder.colosseum.pokedex.PokedexEntry
import dev.stonedmodder.colosseum.pokedex.PokedexStage
import dev.stonedmodder.colosseum.ui.theme.Dimens

/**
 * The Pokédex page: every Pokémon on the player's own disc, searchable, with the 3D stage beside it.
 *
 * The list is real disc data — the page reads the species table out of `common_rel` through the
 * WebView bridge and posts it back, so nothing here is a hard-coded national dex. When there is no
 * disc, the page explains that instead of showing an empty grid.
 */
@Composable
fun PokedexScreen(
    bridge: DiscBridge?,
    modifier: Modifier = Modifier,
    /** True when the window is wide enough for list-beside-stage. */
    twoPane: Boolean
) {
    var query by rememberSaveable { mutableStateOf("") }
    var national by rememberSaveable { mutableIntStateOf(196) }
    var entries by remember { mutableStateOf<List<PokedexEntry>>(emptyList()) }
    val listState = rememberLazyListState()

    val filtered = remember(entries, query) {
        val text = query.trim()
        when {
            text.isEmpty() -> entries
            else -> entries.filter { entry ->
                entry.name.contains(text, ignoreCase = true) ||
                    entry.national.toString() == text ||
                    entry.statusLabel.contains(text, ignoreCase = true)
            }
        }
    }

    if (bridge == null) {
        NoDiscPokedex(modifier)
        return
    }

    // Keep the selected row on screen when the page itself changes the selection (an evolution
    // link, or the Look selector).
    LaunchedEffect(national, filtered.size) {
        val index = filtered.indexOfFirst { it.national == national }
        if (index >= 0) listState.animateScrollToItem(index)
    }

    if (twoPane) {
        Row(modifier = modifier.fillMaxSize()) {
            PokedexList(
                query = query,
                onQuery = { query = it },
                entries = filtered,
                selected = national,
                onSelect = { national = it },
                state = listState,
                modifier = Modifier.width(360.dp).fillMaxHeight()
            )
            Spacer(Modifier.width(Dimens.sectionGap))
            PokedexStage(
                national = national,
                bridge = bridge,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onList = { entries = it }
            )
        }
    } else {
        Column(modifier = modifier.fillMaxSize()) {
            PokedexStage(
                national = national,
                bridge = bridge,
                modifier = Modifier.fillMaxWidth().weight(1f),
                onList = { entries = it }
            )
            Spacer(Modifier.height(Dimens.sectionGap))
            PokedexList(
                query = query,
                onQuery = { query = it },
                entries = filtered,
                selected = national,
                onSelect = { national = it },
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(0.8f)
            )
        }
    }
}

@Composable
private fun PokedexList(
    query: String,
    onQuery: (String) -> Unit,
    entries: List<PokedexEntry>,
    selected: Int,
    onSelect: (Int) -> Unit,
    state: androidx.compose.foundation.lazy.LazyListState,
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            label = { Text("Search by name or number") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {}),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = when {
                entries.isEmpty() -> "Reading your disc…"
                else -> "${entries.size} Pokémon"
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
            items(entries, key = { it.national }) { entry ->
                PokedexRow(entry, entry.national == selected, onSelect, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun PokedexRow(
    entry: PokedexEntry,
    selected: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val background = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
    Surface(
        modifier = modifier
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(Dimens.cardCorner))
            .clickable { onSelect(entry.national) },
        color = background
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "#%03d".format(entry.national),
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(46.dp)
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (entry.types.isNotEmpty()) {
                    Text(
                        text = entry.types.joinToString(" / "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (entry.statusLabel.isNotEmpty()) {
                Text(
                    text = entry.statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun NoDiscPokedex(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(Dimens.cardCorner)
        ) {
            Column(
                modifier = Modifier.padding(Dimens.cardPadding),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("No disc image yet", style = MaterialTheme.typography.titleMedium)
                Text(
                    "The Pokédex is built from your own disc: choose Pokémon Colosseum on the Play " +
                        "screen and every Pokémon on it, with its 3D model, appears here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
