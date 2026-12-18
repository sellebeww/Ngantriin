package org.umn.ngantriin.ui.staff

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.umn.ngantriin.R
import org.umn.ngantriin.di.containerViewModel
import org.umn.ngantriin.ui.components.EmptyState
import org.umn.ngantriin.ui.components.FullScreenLoader
import org.umn.ngantriin.ui.components.NgantriinTextField
import org.umn.ngantriin.ui.components.PrimaryButton
import org.umn.ngantriin.ui.components.RestaurantImage
import org.umn.ngantriin.ui.search.ChoiceChip
import org.umn.ngantriin.ui.theme.Spacing

/**
 * Foto dan aturan yang dilihat pelanggan. Staf membukanya dari tab Restoran
 * ([restaurantId] null), admin dari daftar restoran.
 */
@Composable
fun RestaurantSettingsScreen(
    restaurantId: String?,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val viewModel = containerViewModel { c ->
        RestaurantSettingsViewModel(c.authRepository, c.restaurantRepository, restaurantId)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch { readPhoto(context, uri)?.let { viewModel.onPhoto(uri.toString(), it) } }
    }

    if (state.isLoading) {
        FullScreenLoader(modifier.fillMaxSize())
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.screenGutter)
    ) {
        Spacer(Modifier.height(Spacing.lg))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                }
            }
            Text(
                text = stringResource(R.string.restaurant_settings_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        Spacer(Modifier.height(Spacing.md))

        val restaurant = state.restaurant
        if (restaurant == null) {
            EmptyState(
                icon = Icons.Outlined.Inbox,
                title = stringResource(R.string.restaurant_settings_empty_title),
                message = state.error?.let { stringResource(it.messageRes, *it.formatArgs.toTypedArray()) }
                    ?: stringResource(R.string.restaurant_settings_empty_message)
            )
            Spacer(Modifier.height(Spacing.lg))
            PrimaryButton(text = stringResource(R.string.action_retry), onClick = viewModel::load)
            return@Column
        }

        if (state.managed.size > 1) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                state.managed.forEach {
                    ChoiceChip(label = it.name, selected = it.id == restaurant.id, onClick = { viewModel.select(it) })
                }
            }
            Spacer(Modifier.height(Spacing.md))
        }

        Text(restaurant.name, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        Hint(restaurant.address)
        Hint(stringResource(R.string.restaurant_settings_locked))
        Spacer(Modifier.height(Spacing.lg))

        val form = state.form
        val busy = state.isSaving

        Section(R.string.restaurant_settings_section_customer)
        RestaurantImage(
            imageUrl = state.photoUri ?: restaurant.imageUrl,
            contentDescription = stringResource(R.string.cd_restaurant_photo, restaurant.name),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(MaterialTheme.shapes.large)
                .clickable(enabled = !busy) {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
        )
        Hint(stringResource(R.string.restaurant_settings_photo_hint))
        Spacer(Modifier.height(Spacing.md))
        NgantriinTextField(
            value = form.description,
            onValueChange = { viewModel.edit(form.copy(description = it)) },
            label = stringResource(R.string.register_restaurant_description_label),
            singleLine = false,
            enabled = !busy
        )
        Spacer(Modifier.height(Spacing.md))
        NgantriinTextField(
            value = form.houseRules,
            onValueChange = { viewModel.edit(form.copy(houseRules = it)) },
            label = stringResource(R.string.restaurant_rules_title),
            placeholder = stringResource(R.string.restaurant_settings_rules_placeholder),
            singleLine = false,
            enabled = !busy
        )
        Spacer(Modifier.height(Spacing.xl))

        Section(R.string.restaurant_opening_hours)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = form.open24Hours,
                onCheckedChange = { viewModel.edit(form.copy(open24Hours = it)) },
                enabled = !busy
            )
            Text(stringResource(R.string.register_restaurant_open_24h), color = MaterialTheme.colorScheme.onBackground)
        }
        if (!form.open24Hours) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                NgantriinTextField(
                    value = form.openingTime,
                    onValueChange = { viewModel.edit(form.copy(openingTime = it)) },
                    label = stringResource(R.string.register_restaurant_opens_label),
                    placeholder = "10:00",
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                )
                NgantriinTextField(
                    value = form.closingTime,
                    onValueChange = { viewModel.edit(form.copy(closingTime = it)) },
                    label = stringResource(R.string.register_restaurant_closes_label),
                    placeholder = "22:00",
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(Modifier.height(Spacing.xl))

        Section(R.string.restaurant_settings_section_queue)
        NumberField(R.string.register_restaurant_service_label, form.serviceMinutes, !busy) {
            viewModel.edit(form.copy(serviceMinutes = it))
        }
        NumberField(R.string.restaurant_settings_capacity, form.capacity, !busy) {
            viewModel.edit(form.copy(capacity = it))
        }
        NumberField(R.string.restaurant_settings_checkin_window, form.checkInWindow, !busy) {
            viewModel.edit(form.copy(checkInWindow = it))
        }
        NumberField(R.string.restaurant_settings_max_party, form.maxParty, !busy) {
            viewModel.edit(form.copy(maxParty = it))
        }

        Spacer(Modifier.height(Spacing.md))
        state.error?.let {
            Text(
                stringResource(it.messageRes, *it.formatArgs.toTypedArray()),
                color = MaterialTheme.colorScheme.error
            )
        }
        if (state.invalid) {
            Text(stringResource(R.string.restaurant_settings_invalid), color = MaterialTheme.colorScheme.error)
        }
        if (state.saved) {
            Text(stringResource(R.string.restaurant_settings_saved), color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(Spacing.sm))
        PrimaryButton(
            text = stringResource(R.string.restaurant_settings_save),
            onClick = viewModel::save,
            loading = busy
        )
        Spacer(Modifier.height(Spacing.xxxl))
    }
}

@Composable
private fun Section(titleRes: Int) {
    Text(
        text = stringResource(titleRes),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground
    )
    Spacer(Modifier.height(Spacing.sm))
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun NumberField(labelRes: Int, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    NgantriinTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit).take(3)) },
        label = stringResource(labelRes),
        keyboardType = KeyboardType.Number,
        enabled = enabled
    )
    Spacer(Modifier.height(Spacing.sm))
}
