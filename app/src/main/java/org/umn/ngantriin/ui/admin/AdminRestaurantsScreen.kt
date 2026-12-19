package org.umn.ngantriin.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.umn.ngantriin.R
import org.umn.ngantriin.di.LocalAppContainer
import org.umn.ngantriin.domain.model.RestaurantFilters
import org.umn.ngantriin.ui.components.operatingHoursText
import org.umn.ngantriin.ui.theme.Spacing

/** Restoran yang tayang. Ketuk untuk melihat dan mengubah aturannya. */
@Composable
fun AdminRestaurantsScreen(onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val flow = remember(container) {
        container.restaurantRepository.observeRestaurants(null, RestaurantFilters())
    }
    val listings by flow.collectAsStateWithLifecycle(emptyList())

    Column(modifier.fillMaxSize().padding(horizontal = Spacing.screenGutter)) {
        Spacer(Modifier.height(Spacing.lg))
        Text(
            text = stringResource(R.string.admin_restaurants_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(Spacing.md))
        LazyColumn(
            contentPadding = PaddingValues(bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            items(listings.sortedBy { it.restaurant.name }, key = { it.id }) { listing ->
                val r = listing.restaurant
                Surface(
                    onClick = { onOpen(r.id) },
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(Spacing.lg)) {
                        Text(r.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            stringResource(
                                R.string.admin_restaurant_rules_summary,
                                operatingHoursText(r), r.checkInWindowMinutes, r.maxPartySize
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
