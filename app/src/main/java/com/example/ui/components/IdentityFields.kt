package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.example.data.runtime.ShellIdentity
import com.example.ui.theme.MintMonoFontFamily

/**
 * System identifier input shared by the first-run wizard and the account dialog.
 * Editable only until the profile exists; afterwards it is shown read-only.
 */
@Composable
fun SystemUsernameField(
    username: String,
    onUsernameChange: (String) -> Unit,
    error: ShellIdentity.UsernameError?,
    readOnly: Boolean,
    modifier: Modifier = Modifier,
    testTag: String = "username_input"
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = username,
            onValueChange = onUsernameChange,
            label = { Text("Identifiant système") },
            leadingIcon = { Icon(Icons.Rounded.Terminal, contentDescription = null) },
            trailingIcon = if (readOnly) ({ Icon(Icons.Rounded.Lock, contentDescription = "Non modifiable") }) else null,
            readOnly = readOnly,
            isError = error != null,
            supportingText = {
                Text(
                    when {
                        error != null -> error.messageFr
                        readOnly -> "Identifiant non modifiable après la création du compte"
                        else -> "Définitif après la création du compte : minuscules, chiffres, - et _"
                    }
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Next
            ),
            modifier = Modifier.fillMaxWidth().testTag(testTag)
        )
        if (error == null && username.isNotEmpty()) {
            Text(
                text = "${ShellIdentity.promptLabel(username)}:~$  •  /home/$username",
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MintMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
