package com.datazone.tooth.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.datazone.tooth.R
import com.datazone.tooth.domain.Clinic
import com.datazone.tooth.domain.Field
import com.datazone.tooth.domain.digits
import com.datazone.tooth.domain.errors

// IME edits may arrive without a touch or hardware key event on this Activity.
val LocalTextInteraction = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
internal fun LabeledSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
fun GlassTextField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    error: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    lines: Int = 1,
    trailing: (@Composable () -> Unit)? = null,
    done: (() -> Unit)? = null,
    hint: String? = null,
) {
    val interaction = LocalTextInteraction.current
    val password = keyboard == KeyboardType.NumberPassword
    val maximum = when {
        password -> 12
        keyboard == KeyboardType.Password -> 256
        else -> 8192
    }
    OutlinedTextField(
        value = value, onValueChange = {
            interaction()
            if (it.length <= maximum && (!password || it.digits() == it)) onChange(it)
        },
        label = { Text(label) }, modifier = modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = colors.surfaceContainerHigh,
            focusedContainerColor = colors.surface,
            unfocusedBorderColor = colors.outline,
        ),
        singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else 8,
        isError = error != null, shape = MaterialTheme.shapes.medium,
        leadingIcon = icon?.let { { Glyph(it, 19.dp) } },
        trailingIcon = trailing,
        supportingText = (error ?: hint)?.let { { Text(it) } },
        visualTransformation = if (password || keyboard == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardActions = KeyboardActions(onDone = { done?.invoke() ?: defaultKeyboardAction(ImeAction.Done) }),
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboard,
            autoCorrectEnabled = false,
            capitalization = when {
                keyboard != KeyboardType.Text -> KeyboardCapitalization.None
                lines > 1 -> KeyboardCapitalization.Sentences
                else -> KeyboardCapitalization.Words
            },
            imeAction = when {
                done != null -> ImeAction.Done
                lines > 1 -> ImeAction.Default
                else -> ImeAction.Next
            },
        ),
    )
}

@Composable
fun PinInput(
    label: String, value: String, change: (String) -> Unit,
    error: String? = null, done: (() -> Unit)? = null,
) = GlassTextField(
    label, value, change, icon = R.drawable.ic_lock_keyhole, error = error,
    keyboard = KeyboardType.NumberPassword, done = done,
)

@Composable
fun ClinicInputs(clinic: Clinic, tried: Boolean, update: (Clinic) -> Unit) {
    val errors = if (tried) clinic.errors() else emptyMap()
    GlassTextField("Clinic name", clinic.name, { update(clinic.copy(name = it)) },
        icon = R.drawable.ic_building_2, error = errors[Field.NAME])
    GlassTextField("Dentist’s full name", clinic.dentist, { update(clinic.copy(dentist = it)) },
        icon = R.drawable.ic_user_round, error = errors[Field.DENTIST])
    GlassTextField("Clinic phone number", clinic.phone, { update(clinic.copy(phone = it)) },
        icon = R.drawable.ic_phone, keyboard = KeyboardType.Phone, error = errors[Field.PHONE])
    GlassTextField("Clinic address", clinic.address, { update(clinic.copy(address = it)) },
        icon = R.drawable.ic_map_pin, error = errors[Field.ADDRESS], lines = 2)
}

@Composable
fun Paired(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 540.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.weight(1f)) { first() }
                Box(Modifier.weight(1f)) { second() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                first()
                second()
            }
        }
    }
}
