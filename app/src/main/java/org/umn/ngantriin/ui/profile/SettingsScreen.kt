package org.umn.ngantriin.ui.profile

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.umn.ngantriin.R
import org.umn.ngantriin.core.LanguageManager
import org.umn.ngantriin.di.LocalAppContainer
import org.umn.ngantriin.di.containerViewModel
import org.umn.ngantriin.ui.components.ConfirmDialog
import org.umn.ngantriin.ui.components.LocationRationaleDialog
import org.umn.ngantriin.ui.components.SecondaryButton
import org.umn.ngantriin.ui.components.rememberLocationPermissionState
import org.umn.ngantriin.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    /** Null berarti dibuka sebagai tab akun staf atau admin. */
    onBack: (() -> Unit)?,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier,
    onRegisterRestaurant: (() -> Unit)? = null
) {
    val container = LocalAppContainer.current
    val viewModel = containerViewModel { c ->
        ProfileViewModel(
            authRepository = c.authRepository,
            queueRepository = c.queueRepository,
            notificationRepository = c.notificationRepository,
            preferences = c.userPreferencesRepository
        )
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val permissionState = rememberLocationPermissionState {
        container.locationTracker.onPermissionResult(it)
    }
    val activity = LocalActivity.current
    val context = LocalContext.current
    var language by remember { mutableStateOf(LanguageManager.current(context)) }

    LocationRationaleDialog(permissionState)

    val isAccountTab = onBack == null
    var confirmSignOut by remember { mutableStateOf(false) }
    if (confirmSignOut) {
        ConfirmDialog(
            title = stringResource(R.string.staff_sign_out_title),
            message = stringResource(R.string.profile_sign_out_message),
            confirmLabel = stringResource(R.string.profile_sign_out),
            dismissLabel = stringResource(R.string.action_cancel),
            destructive = true,
            onConfirm = {
                confirmSignOut = false
                viewModel.signOut()
            },
            onDismiss = { confirmSignOut = false }
        )
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(if (isAccountTab) R.string.nav_account else R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screenGutter)
        ) {
            if (!isAccountTab) {
                Spacer(Modifier.height(Spacing.lg))

                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        SettingToggle(
                            icon = Icons.Filled.Notifications,
                            title = stringResource(R.string.settings_queue_notifications),
                            subtitle = stringResource(R.string.settings_queue_notifications_subtitle),
                            checked = state.notificationsEnabled,
                            onCheckedChange = viewModel::setNotificationsEnabled
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SettingToggle(
                            icon = Icons.Filled.LocationOn,
                            title = stringResource(R.string.settings_location_access),
                            subtitle = when {
                                permissionState.isGranted ->
                                    stringResource(R.string.settings_location_subtitle_granted)
                                // Dialog sistem sudah tidak terjangkau, jadi beri tahu
                                // ke mana tombol ini sebenarnya akan membawa mereka.
                                permissionState.isBlocked ->
                                    stringResource(R.string.settings_location_subtitle_blocked)
                                else -> stringResource(R.string.settings_location_subtitle_default)
                            },
                            checked = permissionState.isGranted,
                            // Android tidak punya API untuk mencabut izin dari
                            // dalam aplikasi, jadi tombol ini hanya bisa memberi izin.
                            enabled = !permissionState.isGranted,
                            onCheckedChange = { permissionState.request() }
                        )
                    }
                }
            } else {
                Spacer(Modifier.height(Spacing.lg))
                Text(
                    text = container.authRepository.currentUserOrNull()?.email.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            Spacer(Modifier.height(Spacing.xl))

            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(Spacing.lg)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Language,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(Spacing.md))
                        Text(
                            text = stringResource(R.string.settings_language),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(Modifier.height(Spacing.md))
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        FilterChip(
                            selected = language == LanguageManager.ENGLISH,
                            onClick = {
                                language = LanguageManager.ENGLISH
                                LanguageManager.setLanguage(LanguageManager.ENGLISH, context, activity)
                            },
                            label = { Text("English") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                        FilterChip(
                            selected = language == LanguageManager.INDONESIAN,
                            onClick = {
                                language = LanguageManager.INDONESIAN
                                LanguageManager.setLanguage(LanguageManager.INDONESIAN, context, activity)
                            },
                            label = { Text("Bahasa Indonesia") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                    }
                }
            }

            Spacer(Modifier.height(Spacing.xl))

            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(Spacing.lg),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudQueue,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(Spacing.md))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_backend),
                            // Bobot sama dengan judul baris lainnya.
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (container.isDemoMode) {
                                stringResource(R.string.settings_backend_demo)
                            } else {
                                stringResource(R.string.settings_backend_connected)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(Spacing.xl))

            Surface(
                onClick = onOpenAbout,
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(Spacing.lg),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.HelpOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(Spacing.md))
                    Text(
                        text = stringResource(R.string.settings_about),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(Spacing.xl))

            if (isAccountTab) {
                if (onRegisterRestaurant != null) {
                    SecondaryButton(
                        text = stringResource(R.string.staff_register_restaurant),
                        onClick = onRegisterRestaurant
                    )
                    Spacer(Modifier.height(Spacing.md))
                }
                SecondaryButton(
                    text = stringResource(R.string.profile_sign_out),
                    onClick = { confirmSignOut = true }
                )
                Spacer(Modifier.height(Spacing.xl))
            }

            Text(
                text = stringResource(R.string.settings_version),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(Spacing.xxxl))
        }
    }
}

@Composable
private fun SettingToggle(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}
