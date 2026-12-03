package dev.stonedmodder.colosseum.ui.glass

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.semantics.Role

/**
 * `Modifier.clickable` with the ripple turned off.
 *
 * Fulldex has no ripple: a press changes the card's border and nothing else. Compose's default
 * indicator would paint a Material ripple across the frosted card and break the look on every tap,
 * so the launcher uses this everywhere instead.
 */
fun Modifier.glassClickable(
    role: Role? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    clickable(
        interactionSource = interaction,
        indication = null,
        enabled = enabled,
        role = role,
        onClick = onClick
    )
}
