package uk.dotboard.phone.boards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import uk.dotboard.R
import uk.dotboard.domain.DepartureFormatter
import uk.dotboard.phone.dotmatrix.BoardColors
import uk.dotboard.phone.dotmatrix.DotLine
import uk.dotboard.phone.dotmatrix.DotLineCentered
import uk.dotboard.phone.dotmatrix.DotMarquee
import uk.dotboard.phone.dotmatrix.DotPanel
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val HH_MM = DateTimeFormatter.ofPattern("HH:mm")

/** Live station signs in the style of UK dot-matrix departure boards. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoardsScreen(
    vm: BoardsViewModel,
    onAbout: () -> Unit,
    bottomBar: @Composable () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    // The clock button switches the time column between departure times and minutes to go.
    var showCountdown by rememberSaveable { mutableStateOf(false) }
    var now by remember { mutableStateOf(LocalTime.now().format(HH_MM)) }
    LaunchedEffect(showCountdown) {
        while (showCountdown) {
            now = LocalTime.now().format(HH_MM)
            delay(60_000L - System.currentTimeMillis() % 60_000L) // tick on the minute
        }
    }
    val countdownAt = if (showCountdown) now else null
    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black,
                    titleContentColor = BoardColors.Amber,
                    actionIconContentColor = BoardColors.Amber,
                ),
                actions = {
                    IconToggleButton(
                        checked = showCountdown,
                        onCheckedChange = { showCountdown = it },
                        colors = IconButtonDefaults.iconToggleButtonColors(
                            contentColor = BoardColors.Amber,
                            checkedContentColor = Color.Black,
                            checkedContainerColor = BoardColors.Amber,
                        ),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_clock),
                            contentDescription = if (showCountdown) "Show departure times" else "Show minutes to go",
                        )
                    }
                    IconButton(onClick = vm::refresh) { Icon(painterResource(R.drawable.ic_refresh), contentDescription = "Refresh") }
                    TextButton(onClick = onAbout) { Text("About", color = BoardColors.Amber) }
                },
            )
        },
        bottomBar = bottomBar,
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().background(Color.Black).padding(padding),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                state.loading -> item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = BoardColors.Amber)
                    }
                }
                state.message != null -> item {
                    Text(
                        state.message!!,
                        color = BoardColors.Amber,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                    )
                }
                else -> items(state.boards, key = { it.display.station.crs }) { StationSign(it, countdownAt) }
            }
            item {
                Text(
                    "Powered by National Rail Enquiries",
                    color = BoardColors.Amber.copy(alpha = 0.6f),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun StationSign(board: PhoneBoard, countdownAt: String?) {
    val d = board.display
    val cols = BoardLines.COLUMNS
    DotPanel(Modifier.fillMaxWidth()) {
        DotLine(
            BoardLines.header(d.station.name, d.isFavourite, d.distanceMetres?.let(DepartureFormatter::distance))
                .map { it.copy(color = BoardColors.White) },
            cols,
        )
        val trains = d.board?.trains.orEmpty()
        when {
            d.board == null -> DotLineCentered("Departures unavailable", cols, BoardColors.Red)
            trains.isEmpty() -> DotLineCentered("No departures", cols)
            else -> trains.forEachIndexed { i, train ->
                DotLine(BoardLines.train(train, countdownAt), cols)
                if (i == 0 && board.callingAt.isNotEmpty()) {
                    DotMarquee(board.callingAt, cols, prefix = "Calling at:")
                }
            }
        }
        d.board?.messages?.firstOrNull()?.let { msg ->
            DotMarquee(msg, cols, color = BoardColors.Red, dotsPerSecond = 24f)
        }
    }
}
