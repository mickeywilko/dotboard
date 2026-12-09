package uk.dotboard.phone

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import uk.dotboard.BuildConfig
import uk.dotboard.data.model.Station

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    vm: MainViewModel,
    hasLocationPermission: Boolean,
    onPermissionResult: () -> Unit,
    onAbout: () -> Unit,
    bottomBar: @Composable () -> Unit = {},
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(query) { vm.onQueryChange(query) }
    val favouriteCodes = state.favourites.map { it.crs }.toSet()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Stations") },
                actions = { TextButton(onClick = onAbout) { Text("About") } },
            )
        },
        bottomBar = bottomBar,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!hasLocationPermission) {
                item { PermissionCard(onPermissionResult) }
            }

            item {
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(16.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Show favourites", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Favourites appear first in the car, before the nearest stations. " +
                                    "Same as the ★ button on the car screen.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Switch(checked = state.showFavourites, onCheckedChange = vm::setShowFavourites)
                    }
                }
            }

            item { SectionHeader("Favourites") }
            if (!state.loading && state.favourites.isEmpty()) {
                item { Text("No favourites yet. Search below to add one.", style = MaterialTheme.typography.bodyMedium) }
            }
            items(state.favourites, key = { "fav-" + it.crs }) { station ->
                StationRow(station) {
                    TextButton(onClick = { vm.removeFavourite(station) }) { Text("Remove") }
                }
            }

            item { SectionHeader("Add a favourite") }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Station name or code") },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Search,
                    ),
                )
            }
            if (query.isNotBlank() && state.query == query && state.results.isEmpty()) {
                item { Text("No stations match \"$query\".", style = MaterialTheme.typography.bodyMedium) }
            }
            items(state.results, key = { "res-" + it.crs }) { station ->
                StationRow(station) {
                    if (station.crs in favouriteCodes) {
                        TextButton(onClick = {}, enabled = false) { Text("Added") }
                    } else {
                        TextButton(onClick = { vm.addFavourite(station) }) { Text("Add") }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionCard(onResult: () -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onResult() }
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Location needed", style = MaterialTheme.typography.titleMedium)
            Text(
                "The car screen shows the stations nearest to you, so the app needs your location. " +
                    "Favourites still work without it.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { launcher.launch(MainActivity.LOCATION_PERMISSIONS) }) { Text("Allow location") }
                OutlinedButton(onClick = {
                    // If the user previously chose "Don't allow", Android won't ask again; send them to settings.
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                    )
                }) { Text("App settings") }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Spacer(Modifier.height(8.dp))
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun StationRow(station: Station, action: @Composable () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(station.name, style = MaterialTheme.typography.bodyLarge)
                Text(station.crs, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            action()
        }
        HorizontalDivider()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("About") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Dotboard ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.headlineMedium)
            Text("UK live train departures for your phone and Android Auto.", style = MaterialTheme.typography.bodyMedium)
            Text("Powered by National Rail Enquiries", style = MaterialTheme.typography.titleLarge)
            Text(
                "Live departures and service details come from National Rail Enquiries' Darwin data, " +
                    "via the Rail Data Marketplace.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Station locations: NaPTAN, Department for Transport. Contains public sector information " +
                    "licensed under the Open Government Licence v3.0.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Times shown may change. Always check station information before you travel.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
