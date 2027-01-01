package com.linknest.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.linknest.core.designsystem.R
import com.linknest.core.designsystem.categoryColorOptions
import com.linknest.core.designsystem.categoryIconOptions

/** Creates or edits a category. A null icon means none was chosen; the category then shows its first letter. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryEditorSheet(
    title: String,
    submitLabel: String,
    initialName: String = "",
    initialColorHex: String = categoryColorOptions.first().first,
    initialIcon: String? = null,
    takenNames: Set<String> = emptySet(),
    onDismiss: () -> Unit,
    onSubmit: (name: String, colorHex: String, iconValue: String?) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var colorHex by rememberSaveable { mutableStateOf(initialColorHex) }
    var iconValue by rememberSaveable { mutableStateOf(initialIcon) }
    val taken = name.trim() in takenNames

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberFullyExpandedSheetState(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.ui_category_name)) },
                isError = taken,
                supportingText = if (taken) { { Text(stringResource(R.string.ui_category_name_taken)) } } else null,
                singleLine = true,
            )
            Text(stringResource(R.string.ui_category_color), fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                categoryColorOptions.forEach { (candidate, labelResource) ->
                    val label = stringResource(labelResource)
                    val isSelected = candidate == colorHex
                    // The gap between ring and fill keeps the selected mark visible on light colours too.
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .selectable(selected = isSelected, role = Role.RadioButton, onClick = { colorHex = candidate })
                            .semantics { contentDescription = label }
                            .then(if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                            .padding(6.dp)
                            .background(Color(candidate.toColorInt()), CircleShape),
                    )
                }
            }
            Text(stringResource(R.string.ui_category_icon), fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                categoryIconOptions.forEach { (candidate, labelResource) ->
                    val label = stringResource(labelResource)
                    FilterChip(
                        selected = candidate == iconValue,
                        onClick = { iconValue = candidate },
                        modifier = Modifier.semantics { contentDescription = label },
                        label = { Text(candidate, modifier = Modifier.clearAndSetSemantics {}) },
                    )
                }
            }
            Button(
                onClick = { onSubmit(name.trim(), colorHex, iconValue) },
                enabled = name.isNotBlank() && !taken,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(submitLabel)
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
