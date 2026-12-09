package com.example.sostavslova.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.example.sostavslova.core.Alphabet
import com.example.sostavslova.ui.theme.LocalWordsPalette
import com.example.sostavslova.ui.theme.WordsControlShape

@Composable
fun WordInputRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    buttonText: String,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Done,
    enabled: Boolean = true,
    inputEnabled: Boolean = enabled,
    maxLength: Int? = Alphabet.MAX_WORD_LENGTH,
    onLengthExceeded: ((String) -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    inputModifier: Modifier = Modifier,
    submitModifier: Modifier = Modifier,
    forceStacked: Boolean = false,
    showLabel: Boolean = true,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
) {
    val submit = { if (enabled) onSubmit() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showLabel) Text(label, style = MaterialTheme.typography.bodyLarge)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stacked = forceStacked || maxWidth < 280.dp || LocalDensity.current.fontScale > 1.3f
            val field: @Composable (Modifier) -> Unit = { fieldModifier ->
                OutlinedTextField(
                    value = value,
                    onValueChange = {
                        if (maxLength != null && it.length > maxLength) {
                            if (onLengthExceeded != null) onLengthExceeded(it)
                            else onValueChange(it.take(maxLength))
                        } else {
                            onValueChange(it)
                        }
                    },
                    modifier = fieldModifier.then(inputModifier).then(if (focusRequester == null) Modifier else Modifier.focusRequester(focusRequester))
                        .semantics { contentDescription = label },
                    enabled = inputEnabled,
                    singleLine = true,
                    textStyle = textStyle,
                    shape = WordsControlShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LocalWordsPalette.current.inputFocusBorder,
                        unfocusedBorderColor = LocalWordsPalette.current.defaultButtonBorder,
                        focusedContainerColor = LocalWordsPalette.current.background,
                        unfocusedContainerColor = LocalWordsPalette.current.background,
                    ),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        imeAction = imeAction,
                        hintLocales = LocaleList("ru"),
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { submit() }, onGo = { submit() }, onSearch = { submit() },
                        onSend = { submit() }, onNext = { submit() },
                    ),
                )
            }
            if (stacked) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    field(Modifier.fillMaxWidth())
                    InputButton(buttonText, enabled, submit, Modifier.fillMaxWidth().then(submitModifier))
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    field(Modifier.weight(1f))
                    InputButton(buttonText, enabled, submit, submitModifier)
                }
            }
        }
    }
}

@Composable
private fun InputButton(text: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = WordsControlShape,
        interactionSource = interaction,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (pressed) LocalWordsPalette.current.primaryPressed else LocalWordsPalette.current.primary,
            contentColor = LocalWordsPalette.current.background,
        ),
    ) { Text(text, style = MaterialTheme.typography.bodyLarge) }
}
