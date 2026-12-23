package com.dotroo.delete.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.dotroo.delete.ui.theme.Dotroo

data class NavItem(val route: String, val label: String, val icon: ImageVector)

/**
 * The floating pill navigation from the reference: icons with tiny labels, the selected tab lifted into a purple
 * gradient pill, and a black circular action button in the middle (starts the recommended cleanup).
 */
@Composable
fun FloatingNavBar(
    left: List<NavItem>,
    right: List<NavItem>,
    selected: String?,
    onSelect: (String) -> Unit,
    onCenter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Dotroo.colors
    Row(
        modifier.fillMaxWidth().height(78.dp).softCard(39.dp, elevation = 22.dp).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        left.forEach { NavTab(it, it.route == selected, Modifier.weight(1f)) { onSelect(it.route) } }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(58.dp)
                    .shadow(14.dp, CircleShape, clip = false, ambientColor = Color(0x33000000), spotColor = Color(0x55000000))
                    .clip(CircleShape)
                    .background(c.accent)
                    .clickable(onClick = onCenter)
                    .semantics { contentDescription = "Start cleaning" },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.AutoAwesome, null, tint = c.onAccent, modifier = Modifier.size(26.dp)) }
        }
        right.forEach { NavTab(it, it.route == selected, Modifier.weight(1f)) { onSelect(it.route) } }
    }
}

@Composable
private fun NavTab(item: NavItem, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Dotroo.colors
    val t by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.75f, stiffness = 500f), label = "tab")
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier.height(78.dp).clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = item.label },
        contentAlignment = Alignment.Center,
    ) {
        // Selected: a purple pill carrying the icon.
        Box(
            Modifier
                .size(width = 60.dp, height = 52.dp)
                .graphicsLayer { alpha = t; scaleX = 0.7f + 0.3f * t; scaleY = 0.7f + 0.3f * t }
                .shadow(10.dp, RoundedCornerShape(26.dp), clip = false, ambientColor = c.brand.copy(alpha = 0.25f), spotColor = c.brand.copy(alpha = 0.45f))
                .clip(RoundedCornerShape(26.dp))
                .background(Brush.linearGradient(listOf(c.brand, c.brandEnd))),
            contentAlignment = Alignment.Center,
        ) { Icon(item.icon, null, tint = Color.White, modifier = Modifier.size(24.dp)) }
        // Unselected: icon over a tiny label.
        Column(
            Modifier.graphicsLayer { alpha = 1f - t },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(item.icon, null, tint = c.muted, modifier = Modifier.size(24.dp))
            FixedSpaceText(1.15f) { Text(item.label, style = MaterialTheme.typography.labelMedium.copy(fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp)), color = c.muted, maxLines = 1) }
        }
    }
}
