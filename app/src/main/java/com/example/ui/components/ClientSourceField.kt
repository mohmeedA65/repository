@file:OptIn(ExperimentalLayoutApi::class)

package com.example.ui.components

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AdRecords
import com.example.data.SourceKind
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.LocalStudioTheme

/** A choice that is one of a few, in the app's gold when it is on. */
@Composable
internal fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val studioTheme = LocalStudioTheme.current
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = studioTheme.accent, selectedLabelColor = studioTheme.onAccent),
        modifier = modifier
    )
}

/** One of a list that may be long. [options] are pairs of a value and its name; null is the first, empty choice. */
@Composable
internal fun <T : Any> DropdownField(empty: String, options: List<Pair<T, String>>, selected: T?, tag: String, onSelect: (T?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { open = true },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag)
        ) {
            Text(
                text = options.find { it.first == selected }?.second ?: empty,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(empty) }, onClick = { open = false; onSelect(null) })
            options.forEach { (value, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { open = false; onSelect(value) })
            }
        }
    }
}

/** "How did they find you?" in one tap, and for an ad which campaign it was when the reports are known. */
@Composable
fun ClientSourceField(
    kind: SourceKind?,
    campaign: String,
    campaigns: List<String>,
    onChange: (SourceKind?, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val language = LocalAppLanguage.current
    val key = AdRecords.campaignKey(campaign)
    // A campaign chosen before stays in the list even when its report was deleted.
    val names = if (campaign.isNotBlank() && campaigns.none { AdRecords.campaignKey(it) == key }) listOf(campaign) + campaigns else campaigns
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SourceKind.entries.forEach { k ->
                ChoiceChip(
                    label = k.label(language),
                    selected = kind == k,
                    onClick = { onChange(if (kind == k) null else k, if (kind == k || k != SourceKind.AD) "" else campaign) },
                    modifier = Modifier.testTag("source_${k.name}")
                )
            }
        }
        if (kind == SourceKind.AD && names.isNotEmpty()) {
            DropdownField(
                empty = tr("أنهي حملة؟ (مش متأكد)", "Which campaign? (not sure)"),
                options = names.map { it to it },
                selected = names.find { campaign.isNotBlank() && AdRecords.campaignKey(it) == key },
                tag = "source_campaign",
                onSelect = { onChange(SourceKind.AD, it.orEmpty()) }
            )
        }
    }
}
