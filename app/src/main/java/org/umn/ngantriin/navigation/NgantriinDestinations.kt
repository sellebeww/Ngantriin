package org.umn.ngantriin.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.graphics.vector.ImageVector
import org.umn.ngantriin.R

/**
 * Semua route di satu tempat (tidak ada string route yang tersebar di
 * composable). Route yang punya argumen menyediakan helper `create(...)`
 * supaya pemanggil tidak bisa membuat path yang salah.
 */
object Routes {
    const val SPLASH = "splash"
    const val ONBOARDING = "onboarding"
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val RESET_PASSWORD = "reset_password"

    const val HOME = "home"
    const val SEARCH = "search"
    const val ACTIVE_QUEUE = "active_queue"
    const val HISTORY = "history"
    const val PROFILE = "profile"

    const val SETTINGS = "settings"
    const val ABOUT = "about"
    const val NOTIFICATIONS = "notifications"

    const val ARG_RESTAURANT_ID = "restaurantId"
    const val ARG_QUEUE_ID = "queueId"

    const val RESTAURANT_DETAIL = "restaurant/{$ARG_RESTAURANT_ID}"
    fun restaurantDetail(restaurantId: String) = "restaurant/$restaurantId"

    const val QUEUE_CONFIRMATION = "queue_confirmation/{$ARG_QUEUE_ID}"
    fun queueConfirmation(queueId: String) = "queue_confirmation/$queueId"

    const val CHECK_IN = "check_in/{$ARG_QUEUE_ID}"
    fun checkIn(queueId: String) = "check_in/$queueId"

    const val QUEUE_COMPLETED = "queue_completed/{$ARG_QUEUE_ID}"
    fun queueCompleted(queueId: String) = "queue_completed/$queueId"

    const val HISTORY_DETAIL = "history_detail/{$ARG_QUEUE_ID}"
    fun historyDetail(queueId: String) = "history_detail/$queueId"

    const val REVIEW = "review/{$ARG_QUEUE_ID}"
    fun review(queueId: String) = "review/$queueId"

    /** Area khusus reviewer, diarahkan berdasarkan role (lihat NgantriinApp.resolveArea). */
    const val ADMIN_REVIEW = "admin_review"

    const val ARG_STATUS = "status"
    const val ADMIN_APPLICATION = "admin_application/{$ARG_RESTAURANT_ID}/{$ARG_STATUS}"
    fun adminApplication(restaurantId: String, status: String) = "admin_application/$restaurantId/$status"

    const val STAFF_DASHBOARD = "staff_dashboard"
    const val STAFF_RESTAURANT = "staff_restaurant"
    const val STAFF_ACCOUNT = "staff_account"

    const val ADMIN_RESTAURANTS = "admin_restaurants"
    const val ADMIN_ACCOUNT = "admin_account"
    const val ADMIN_RESTAURANT_SETTINGS = "admin_restaurant_settings/{$ARG_RESTAURANT_ID}"
    fun adminRestaurantSettings(restaurantId: String) = "admin_restaurant_settings/$restaurantId"

    /** Bisa dibuka dari profil (pelanggan) dan dashboard (staf). */
    const val REGISTER_RESTAURANT = "register_restaurant"

    const val STAFF_QUEUE = "staff_queue/{$ARG_RESTAURANT_ID}"
    fun staffQueue(restaurantId: String) = "staff_queue/$restaurantId"

    const val STAFF_CUSTOMER = "staff_customer/{$ARG_QUEUE_ID}"
    fun staffCustomer(queueId: String) = "staff_customer/$queueId"
}

/**
 * Tab semua role, berurutan per role. [area] adalah beranda role itu (lihat
 * NgantriinApp.resolveArea). Tab terakhir tiap role selalu akunnya.
 */
enum class BottomTab(
    val area: String,
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val icon: ImageVector
) {
    HOME(Routes.HOME, Routes.HOME, R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home),
    SEARCH(Routes.HOME, Routes.SEARCH, R.string.nav_search, Icons.Filled.Search, Icons.Outlined.Search),
    QUEUE(
        Routes.HOME, Routes.ACTIVE_QUEUE, R.string.nav_queue,
        Icons.Filled.ConfirmationNumber, Icons.Outlined.ConfirmationNumber
    ),
    HISTORY(Routes.HOME, Routes.HISTORY, R.string.nav_history, Icons.Filled.History, Icons.Outlined.History),
    PROFILE(Routes.HOME, Routes.PROFILE, R.string.nav_account, Icons.Filled.Person, Icons.Outlined.Person),

    STAFF_QUEUE(
        Routes.STAFF_DASHBOARD, Routes.STAFF_DASHBOARD, R.string.nav_queue,
        Icons.Filled.ConfirmationNumber, Icons.Outlined.ConfirmationNumber
    ),
    STAFF_RESTAURANT(
        Routes.STAFF_DASHBOARD, Routes.STAFF_RESTAURANT, R.string.nav_restaurant,
        Icons.Filled.Storefront, Icons.Outlined.Storefront
    ),
    STAFF_ACCOUNT(
        Routes.STAFF_DASHBOARD, Routes.STAFF_ACCOUNT, R.string.nav_account,
        Icons.Filled.Person, Icons.Outlined.Person
    ),

    ADMIN_APPLICATIONS(
        Routes.ADMIN_REVIEW, Routes.ADMIN_REVIEW, R.string.nav_applications,
        Icons.Filled.Inbox, Icons.Outlined.Inbox
    ),
    ADMIN_RESTAURANTS(
        Routes.ADMIN_REVIEW, Routes.ADMIN_RESTAURANTS, R.string.nav_restaurant,
        Icons.Filled.Storefront, Icons.Outlined.Storefront
    ),
    ADMIN_ACCOUNT(
        Routes.ADMIN_REVIEW, Routes.ADMIN_ACCOUNT, R.string.nav_account,
        Icons.Filled.Person, Icons.Outlined.Person
    );

    companion object {
        fun forArea(area: String): List<BottomTab> = entries.filter { it.area == area }
    }
}
