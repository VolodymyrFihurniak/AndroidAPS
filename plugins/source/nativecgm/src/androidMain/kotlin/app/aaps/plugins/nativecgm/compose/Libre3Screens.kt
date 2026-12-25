package app.aaps.plugins.nativecgm.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.aaps.core.ui.compose.GROUP_SHAPE
import app.aaps.core.ui.compose.ListRow
import app.aaps.plugins.nativecgm.R
import app.aaps.plugins.nativecgm.driver.libre3.Libre3KeySource
import app.aaps.plugins.nativecgm.driver.libre3.LibreViewLogin

/** What this phone has for a Libre 3. [keys]: how many, 0 for none. */
internal data class Libre3Setup(val keys: Int, val hasAccount: Boolean, val useAccount: Boolean)

/** Under the scan of a Libre 3, in the order of Glucy: the account, then the number and the keys, each with what it is now. */
@Composable
internal fun Libre3SetupRows(setup: Libre3Setup, onAccount: () -> Unit, onKeys: () -> Unit) {
    if (setup.keys == 0) StateCard(Tone.WARNING, Icons.Default.Warning, stringResource(R.string.native_cgm_keys_first), stringResource(R.string.native_cgm_keys_first_text))
    Rows {
        ListRow(
            title = stringResource(R.string.native_cgm_account), icon = Icons.Default.Cloud, onClick = onAccount,
            text = stringResource(if (setup.hasAccount) R.string.native_cgm_account_has else R.string.native_cgm_account_none)
        )
        ListRow(
            title = stringResource(R.string.native_cgm_libre3), icon = Icons.Default.Key, onClick = onKeys,
            text = stringResource(if (setup.keys > 0) R.string.native_cgm_keys_has else R.string.native_cgm_keys_none) + "\n" + numberText(setup)
        )
    }
}

@Composable
private fun numberText(setup: Libre3Setup): String = stringResource(if (setup.useAccount) R.string.native_cgm_number_account else R.string.native_cgm_number_phone)

/** What the account page shows and what the user has typed. The password is only here, and is gone with the page. */
internal data class AccountInput(
    val email: String = "", val password: String = "", val manual: Boolean = false, val id: String = "", val asking: Boolean = false,
    /** Why there is no account ID yet */
    val problem: LibreViewLogin.Result? = null
)

/** The LibreView account: signed in for its ID, or the ID typed by hand. */
@Composable
internal fun Libre3AccountScreen(
    hasAccount: Boolean, input: AccountInput, onInput: (AccountInput) -> Unit, onSignIn: () -> Unit, onNumber: (Long) -> Unit, onForget: () -> Unit, onDone: () -> Unit
) {
    val number = LibreViewLogin.numberOf(input.id)
    SensorPage(
        buttons = {
            when {
                hasAccount                                                        -> MainButton(stringResource(R.string.native_cgm_to_scan), onDone)
                input.asking                                                      -> Unit
                input.manual                                                      -> if (number != null) MainButton(stringResource(R.string.native_cgm_account_save)) { onNumber(number) }
                input.email.isNotBlank() && input.password.isNotEmpty()           -> MainButton(stringResource(R.string.native_cgm_account_get), onSignIn)
            }
            if (!hasAccount) OtherButton(stringResource(R.string.native_cgm_cancel), onDone)
        }
    ) {
        val problem = input.problem
        when {
            hasAccount      -> StateCard(Tone.INFO, Icons.Default.Check, stringResource(R.string.native_cgm_account_has), stringResource(R.string.native_cgm_account_has_text))
            input.asking    -> StateCard(Tone.INFO, null, stringResource(R.string.native_cgm_account_asking), "") { CircularProgressIndicator(modifier = Modifier.size(PROGRESS)) }
            problem != null -> StateCard(Tone.WARNING, Icons.Default.Warning, stringResource(R.string.native_cgm_account_no), problemText(problem))
            else            -> StateCard(Tone.INFO, Icons.Default.Cloud, stringResource(R.string.native_cgm_account), stringResource(R.string.native_cgm_account_text))
        }
        if (hasAccount) Rows { ListRow(title = stringResource(R.string.native_cgm_account_forget), text = stringResource(R.string.native_cgm_account_forget_text), opensPage = false, onClick = onForget) }
        else {
            SensorCard {
                if (input.manual) Field(
                    input.id, stringResource(R.string.native_cgm_account_id), KeyboardType.Ascii, last = true, enabled = true,
                    hint = stringResource(if (input.id.isNotBlank() && number == null) R.string.native_cgm_account_id_not_yet else R.string.native_cgm_account_id_text)
                ) { onInput(input.copy(id = it, problem = null)) }
                else {
                    Field(input.email, stringResource(R.string.native_cgm_account_email), KeyboardType.Email, last = false, enabled = !input.asking) { onInput(input.copy(email = it, problem = null)) }
                    Password(input.password, enabled = !input.asking) { onInput(input.copy(password = it, problem = null)) }
                    Text(text = stringResource(R.string.native_cgm_account_password_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Rows {
                val change = { onInput(input.copy(manual = !input.manual, password = "", problem = null)) }
                ListRow(
                    title = stringResource(R.string.native_cgm_account_manual), text = stringResource(R.string.native_cgm_account_manual_text), enabled = !input.asking, onClick = change,
                    trailing = { Switch(checked = input.manual, onCheckedChange = null, enabled = !input.asking) }
                )
            }
        }
    }
}

@Composable
private fun problemText(result: LibreViewLogin.Result): String = when (result) {
    is LibreViewLogin.Result.Locked   -> stringResource(R.string.native_cgm_account_locked, (result.seconds + 59) / 60)
    is LibreViewLogin.Result.Refused  -> stringResource(R.string.native_cgm_account_refused, result.reason)
    is LibreViewLogin.Result.NoAnswer -> stringResource(R.string.native_cgm_account_no_answer, result.detail)
    LibreViewLogin.Result.OtherPhone  -> stringResource(R.string.native_cgm_account_other_text)
    is LibreViewLogin.Result.Account  -> ""
}

internal enum class KeyProblem(val title: Int, val text: Int) {
    NO_KEYS(R.string.native_cgm_identity_no, R.string.native_cgm_identity_no_text),
    OTHER_FILE(R.string.native_cgm_keys_other_file, R.string.native_cgm_keys_other_file_text),
    NO_ANSWER(R.string.native_cgm_keys_no_answer, R.string.native_cgm_keys_no_answer_text)
}

internal data class KeyInput(val open: Boolean = false, val url: String = "", val sha256: String = "", val loading: Boolean = false, val problem: KeyProblem? = null)

/** The number sensors are connected with, and the keys: from a file, or from an address the user types. */
@Composable
internal fun Libre3KeysScreen(
    setup: Libre3Setup, input: KeyInput, onInput: (KeyInput) -> Unit, onUseAccount: (Boolean) -> Unit, onFile: () -> Unit, onDownload: (Libre3KeySource) -> Unit, onRemove: () -> Unit, onDone: () -> Unit
) {
    val source = Libre3KeySource.of(input.url, input.sha256)
    SensorPage(
        buttons = {
            if (input.open && !input.loading && source != null) MainButton(stringResource(R.string.native_cgm_keys_download)) { onDownload(source) }
            else if (setup.keys > 0) MainButton(stringResource(R.string.native_cgm_to_scan), onDone)
            else if (!input.open) MainButton(stringResource(R.string.native_cgm_identity_choose), onFile)
            if (setup.keys == 0) OtherButton(stringResource(R.string.native_cgm_cancel), onDone)
        }
    ) {
        val problem = input.problem
        when {
            input.loading   -> StateCard(Tone.INFO, null, stringResource(R.string.native_cgm_keys_loading), "") { CircularProgressIndicator(modifier = Modifier.size(PROGRESS)) }
            problem != null -> StateCard(Tone.WARNING, Icons.Default.Warning, stringResource(problem.title), stringResource(problem.text))
            setup.keys > 0  -> StateCard(Tone.INFO, Icons.Default.Check, stringResource(R.string.native_cgm_keys_has), stringResource(R.string.native_cgm_keys_has_text, setup.keys))
            else            -> StateCard(Tone.INFO, Icons.Default.Key, stringResource(R.string.native_cgm_keys_none), stringResource(R.string.native_cgm_identity_text))
        }
        Rows {
            ListRow(
                title = stringResource(R.string.native_cgm_use_account), enabled = setup.hasAccount, onClick = { onUseAccount(!setup.useAccount) },
                text = stringResource(if (setup.hasAccount) R.string.native_cgm_use_account_text else R.string.native_cgm_use_account_none),
                trailing = { Switch(checked = setup.useAccount, onCheckedChange = null, enabled = setup.hasAccount) }
            )
        }
        Rows {
            ListRow(title = stringResource(R.string.native_cgm_identity_choose), text = stringResource(R.string.native_cgm_identity_what_text), enabled = !input.loading, opensPage = false, onClick = onFile)
            ListRow(
                title = stringResource(R.string.native_cgm_keys_address), text = stringResource(R.string.native_cgm_keys_address_text), enabled = !input.loading, onClick = { onInput(input.copy(open = !input.open)) },
                trailing = { Switch(checked = input.open, onCheckedChange = null, enabled = !input.loading) }
            )
        }
        if (input.open) SensorCard {
            Field(input.url, stringResource(R.string.native_cgm_keys_url), KeyboardType.Uri, last = false, enabled = !input.loading) { onInput(input.copy(url = it, problem = null)) }
            Field(
                input.sha256, stringResource(R.string.native_cgm_keys_sha256), KeyboardType.Ascii, last = true, enabled = !input.loading,
                hint = if (source == null && input.url.isNotBlank() && input.sha256.isNotBlank()) stringResource(R.string.native_cgm_keys_not_yet) else null
            ) { onInput(input.copy(sha256 = it, problem = null)) }
        }
        if (setup.keys > 0) Rows { ListRow(title = stringResource(R.string.native_cgm_keys_remove), opensPage = false, enabled = !input.loading, onClick = onRemove) }
    }
}

/** Rows that belong together, on one card. */
@Composable
private fun Rows(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = Tone.PLAIN.container(), shape = GROUP_SHAPE) { Column(content = content) }
}

@Composable
private fun Field(value: String, label: String, keyboard: KeyboardType, last: Boolean, enabled: Boolean, hint: String? = null, onValue: (String) -> Unit) = OutlinedTextField(
    value = value, onValueChange = onValue, label = { Text(label) }, singleLine = true, enabled = enabled, supportingText = hint?.let { { Text(it) } },
    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = keyboard, imeAction = if (last) ImeAction.Done else ImeAction.Next), modifier = Modifier.fillMaxWidth()
)

@Composable
private fun Password(value: String, enabled: Boolean, onValue: (String) -> Unit) {
    var shown by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value, onValueChange = onValue, label = { Text(stringResource(R.string.native_cgm_account_password)) }, singleLine = true, enabled = enabled,
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { shown = !shown }) {
                Icon(if (shown) Icons.Default.Visibility else Icons.Default.VisibilityOff, contentDescription = stringResource(if (shown) R.string.native_cgm_password_hide else R.string.native_cgm_password_show))
            }
        },
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), modifier = Modifier.fillMaxWidth()
    )
}

private val PROGRESS = 28.dp
