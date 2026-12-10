package com.example.ui.components

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class KeypadKey(
    val digit: String,
    val letters: String
)

private val KeypadRows = listOf(
    listOf(KeypadKey("1", "SPD 1"), KeypadKey("2", "ABC"), KeypadKey("3", "DEF")),
    listOf(KeypadKey("4", "GHI"), KeypadKey("5", "JKL"), KeypadKey("6", "MNO")),
    listOf(KeypadKey("7", "PQRS"), KeypadKey("8", "TUV"), KeypadKey("9", "WXYZ")),
    listOf(KeypadKey("*", "MUTE"), KeypadKey("0", "+"), KeypadKey("#", "JOIN"))
)

@Composable
fun DialerKeypad(
    codeValue: String,
    onDigitPressed: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onSubmit: () -> Unit,
    onStarAction: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Zero, Key.NumPad0 -> { onDigitPressed("0"); true }
                    Key.One, Key.NumPad1 -> { onDigitPressed("1"); true }
                    Key.Two, Key.NumPad2 -> { onDigitPressed("2"); true }
                    Key.Three, Key.NumPad3 -> { onDigitPressed("3"); true }
                    Key.Four, Key.NumPad4 -> { onDigitPressed("4"); true }
                    Key.Five, Key.NumPad5 -> { onDigitPressed("5"); true }
                    Key.Six, Key.NumPad6 -> { onDigitPressed("6"); true }
                    Key.Seven, Key.NumPad7 -> { onDigitPressed("7"); true }
                    Key.Eight, Key.NumPad8 -> { onDigitPressed("8"); true }
                    Key.Nine, Key.NumPad9 -> { onDigitPressed("9"); true }
                    Key.Backspace -> { onBackspace(); true }
                    Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Pound -> { onSubmit(); true }
                    Key.NumPadMultiply, Key(android.view.KeyEvent.KEYCODE_STAR) -> { onStarAction(); true }
                    else -> false
                }
            },
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Number / Code Display Pill
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val formattedDisplay = when {
                    codeValue.isEmpty() -> "Enter number or 6-digit code"
                    codeValue.length <= 6 -> codeValue.chunked(3).joinToString(" ")
                    else -> codeValue
                }
                Text(
                    text = formattedDisplay,
                    style = if (codeValue.isEmpty()) {
                        MaterialTheme.typography.titleMedium.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = com.example.ui.theme.JetBrainsMonoFontFamily,
                            letterSpacing = 1.5.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                if (codeValue.isNotEmpty()) {
                    IconButton(
                        onClick = onBackspace,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("keypad_backspace_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Backspace,
                            contentDescription = "Delete last digit"
                        )
                    }
                }
            }
        }

        // 4x3 Tactile Keypad Grid
        KeypadRows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                row.forEach { keyItem ->
                    FilledTonalButton(
                        onClick = {
                            when (keyItem.digit) {
                                "*" -> onStarAction()
                                "#" -> onSubmit()
                                else -> onDigitPressed(keyItem.digit)
                            }
                        },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(64.dp)
                            .testTag("keypad_key_${keyItem.digit}")
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = keyItem.digit,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = keyItem.letters,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        if (codeValue.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                androidx.compose.material3.TextButton(
                    onClick = onClear,
                    modifier = Modifier.testTag("keypad_clear_button")
                ) {
                    Text("Clear Code")
                }
            }
        }
    }
}
