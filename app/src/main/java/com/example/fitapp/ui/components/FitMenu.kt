package com.example.fitapp.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.example.fitapp.ui.theme.FitTheme

/**
 * Popup menu in the app's own surface language: the elevated surface colour,
 * the same 1dp border as cards, the medium corner radius, and a soft shadow
 * instead of the stock Material tonal overlay.
 */
@Composable
fun FitDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = FitTheme.colors
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier.widthIn(min = 200.dp),
        shape = MaterialTheme.shapes.medium,
        containerColor = colors.surfaceElevated,
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, colors.border),
        content = content
    )
}

/** One row of a [FitDropdownMenu]. [destructive] tints it with the error colour. */
@Composable
fun FitMenuItem(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    destructive: Boolean = false
) {
    val colors = FitTheme.colors
    val textColor = if (destructive) MaterialTheme.colorScheme.error else colors.textPrimary
    val iconColor = if (destructive) MaterialTheme.colorScheme.error else colors.textSecondary
    DropdownMenuItem(
        text = { Text(text, style = MaterialTheme.typography.labelLarge) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
        onClick = onClick,
        colors = MenuDefaults.itemColors(
            textColor = textColor,
            leadingIconColor = iconColor
        ),
        modifier = modifier
    )
}
