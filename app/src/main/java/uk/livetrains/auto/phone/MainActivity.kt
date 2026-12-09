package uk.livetrains.auto.phone

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.ui.graphics.Color
import uk.livetrains.auto.phone.dotmatrix.BoardColors
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import uk.livetrains.auto.R
import uk.livetrains.auto.appContainer
import uk.livetrains.auto.phone.boards.BoardsScreen
import uk.livetrains.auto.phone.boards.BoardsViewModel

class MainActivity : ComponentActivity() {

    private var hasLocation by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = appContainer
        val factory = viewModelFactory {
            initializer { MainViewModel(container.stations, container.settings) }
            initializer { BoardsViewModel(container) }
        }

        setContent {
            AppTheme {
                val vm: MainViewModel = viewModel(factory = factory)
                val boardsVm: BoardsViewModel = viewModel(factory = factory)
                LaunchedEffect(hasLocation) { boardsVm.onPermissionChanged(hasLocation) }
                var showAbout by rememberSaveable { mutableStateOf(false) }
                var tab by rememberSaveable { mutableStateOf(Tab.Boards) }
                val bottomBar = @Composable { TabBar(tab) { tab = it } }
                when {
                    showAbout -> AboutScreen(onBack = { showAbout = false })
                    tab == Tab.Boards -> BoardsScreen(boardsVm, onAbout = { showAbout = true }, bottomBar = bottomBar)
                    else -> MainScreen(
                        vm = vm,
                        hasLocationPermission = hasLocation,
                        onPermissionResult = { refreshPermission() },
                        onAbout = { showAbout = true },
                        bottomBar = bottomBar,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermission() // the user may have changed it in system settings
    }

    private fun refreshPermission() {
        hasLocation = LOCATION_PERMISSIONS.any { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }

    companion object {
        val LOCATION_PERMISSIONS = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
    }
}

private enum class Tab(val label: String, val icon: Int) {
    Boards("Boards", R.drawable.ic_board),
    Stations("Stations", R.drawable.ic_star),
}

@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit) {
    NavigationBar(containerColor = Color.Black) {
        Tab.entries.forEach { t ->
            NavigationBarItem(
                selected = t == selected,
                onClick = { onSelect(t) },
                icon = { Icon(painterResource(t.icon), contentDescription = null) },
                label = { Text(t.label) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Color.Black,
                    indicatorColor = BoardColors.Amber,
                    selectedTextColor = BoardColors.Amber,
                    unselectedIconColor = BoardColors.Amber.copy(alpha = 0.6f),
                    unselectedTextColor = BoardColors.Amber.copy(alpha = 0.6f),
                ),
            )
        }
    }
}

@Composable
private fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}
