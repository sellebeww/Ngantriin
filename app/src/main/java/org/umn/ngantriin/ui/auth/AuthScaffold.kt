package org.umn.ngantriin.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import org.umn.ngantriin.data.remote.demo.DemoSeed
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.umn.ngantriin.R
import org.umn.ngantriin.ui.components.NgantriinLogo
import org.umn.ngantriin.ui.theme.Spacing
import org.umn.ngantriin.ui.theme.balanced

/** Kerangka bersama untuk layar masuk dan daftar. */
@Composable
fun AuthScaffold(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.screenGutter)
    ) {
        Spacer(Modifier.height(Spacing.lg))

        if (onBack != null) {
            Box(modifier = Modifier.fillMaxWidth().height(Spacing.touchTarget)) {
                IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back)
                    )
                }
            }
        }

        Spacer(Modifier.height(Spacing.sm))

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            NgantriinLogo(modifier = Modifier.width(164.dp).height(132.dp))

            Spacer(Modifier.height(Spacing.lg))

            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium.balanced(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = Spacing.lg)
            )
        }

        Spacer(Modifier.height(Spacing.xxl))

        content()

        Spacer(Modifier.height(Spacing.xxxl))
    }
}

/** Masuk sekali ketuk per peran; daftar staf yang panjang ada di lembar terpisah. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DemoAccounts(onPick: (String) -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    var pickingStaff by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HorizontalDivider(Modifier.weight(1f))
            Text(
                text = stringResource(R.string.auth_demo_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.md)
            )
            HorizontalDivider(Modifier.weight(1f))
        }
        DemoOption(
            icon = Icons.Filled.Person,
            title = stringResource(R.string.auth_demo_customer),
            subtitle = stringResource(R.string.auth_demo_customer_hint),
            enabled = enabled
        ) { onPick(DEMO_CUSTOMER_EMAIL) }
        DemoOption(
            icon = Icons.Filled.Storefront,
            title = stringResource(R.string.auth_demo_staff),
            subtitle = stringResource(R.string.auth_demo_staff_hint, DemoSeed.STAFF_ACCOUNTS.size),
            enabled = enabled
        ) { pickingStaff = true }
        DemoOption(
            icon = Icons.Filled.AdminPanelSettings,
            title = stringResource(R.string.auth_demo_admin),
            subtitle = stringResource(R.string.auth_demo_admin_hint),
            enabled = enabled
        ) { onPick(DemoSeed.ADMIN_EMAILS.first()) }
        Text(
            text = stringResource(R.string.auth_demo_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }

    if (pickingStaff) {
        val names = remember { DemoSeed.RESTAURANTS.associate { it.id to it.name } }
        ModalBottomSheet(onDismissRequest = { pickingStaff = false }) {
            Text(
                text = stringResource(R.string.auth_demo_pick_restaurant),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = Spacing.screenGutter, vertical = Spacing.sm)
            )
            LazyColumn(
                contentPadding = PaddingValues(horizontal = Spacing.screenGutter, vertical = Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                items(DemoSeed.STAFF_ACCOUNTS.toList(), key = { it.first }) { (email, restaurantId) ->
                    DemoOption(Icons.Filled.Storefront, names[restaurantId].orEmpty(), email, enabled) {
                        pickingStaff = false
                        onPick(email)
                    }
                }
            }
        }
    }
}

private const val DEMO_CUSTOMER_EMAIL = "pelanggan@ngantriin.id"

@Composable
private fun DemoOption(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
