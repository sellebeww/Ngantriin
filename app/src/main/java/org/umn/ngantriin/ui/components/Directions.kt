package org.umn.ngantriin.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import org.umn.ngantriin.R
import org.umn.ngantriin.domain.model.Restaurant

/** Membuka rute di aplikasi peta (atau browser). Pakai nama + alamat: koordinat contoh masih perkiraan. */
fun Context.openDirections(restaurant: Restaurant) {
    val destination = Uri.encode("${restaurant.name}, ${restaurant.address}")
    try {
        startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$destination"))
        )
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.directions_unavailable, Toast.LENGTH_SHORT).show()
    }
}
