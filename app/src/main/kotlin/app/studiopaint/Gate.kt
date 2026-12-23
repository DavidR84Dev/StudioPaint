// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/** A small multiplication question that keeps young children out of settings, deletion and the like. */
@Composable
fun AdultGate(onPass: () -> Unit, onDismiss: () -> Unit) {
    val a = remember { (6..9).random() }
    val b = remember { (6..9).random() }
    var text by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.gate_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.gate_body, a, b))
                OutlinedTextField(
                    value = text, onValueChange = { text = it.filter(Char::isDigit).take(3); wrong = false },
                    label = { Text(stringResource(R.string.gate_answer)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (wrong) Text(stringResource(R.string.gate_wrong), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(onClick = { if (text.toIntOrNull() == a * b) onPass() else { wrong = true; text = "" } }) {
                Text(stringResource(R.string.continue_label))
            }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
