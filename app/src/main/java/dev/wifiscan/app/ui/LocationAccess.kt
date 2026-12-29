package dev.wifiscan.app.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.wifiscan.app.wifi.WifiMonitor

enum class LocationNeed(val explanation: String, val action: String) {
    Permission(
        "Android only reveals Wi-Fi names and nearby networks to apps with precise location access. Your location is never stored or sent.",
        "Allow location",
    ),
    AppSettings(
        "Precise location is blocked for this app. Turn it on under Permissions to see Wi-Fi names and nearby networks.",
        "Open app settings",
    ),
    Services(
        "Location is switched off on this phone, which also hides Wi-Fi names and nearby networks.",
        "Open location settings",
    ),
}

class LocationAccess(val need: LocationNeed?, val resolve: () -> Unit)

@Composable
fun rememberLocationAccess(monitor: WifiMonitor): LocationAccess {
    val activity = LocalActivity.current
    var blocked by remember { mutableStateOf(false) }
    fun current(): LocationNeed? = when {
        !monitor.hasLocationPermission() -> if (blocked) LocationNeed.AppSettings else LocationNeed.Permission
        !monitor.isLocationOn() -> LocationNeed.Services
        else -> null
    }
    var need by remember { mutableStateOf(current()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        blocked = !monitor.hasLocationPermission() &&
            activity?.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) == false
        need = current()
    }
    LifecycleResumeEffect(Unit) {
        need = current()
        onPauseOrDispose { }
    }
    return LocationAccess(need) {
        when (need) {
            LocationNeed.Permission -> launcher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            )
            LocationNeed.AppSettings -> activity?.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", activity.packageName, null),
                ),
            )
            LocationNeed.Services -> activity?.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            null -> Unit
        }
    }
}
