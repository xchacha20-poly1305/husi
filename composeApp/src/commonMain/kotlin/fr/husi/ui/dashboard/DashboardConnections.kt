package fr.husi.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ElevatedCard
import fr.husi.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import fr.husi.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.husi.compose.BoxedVerticalScrollbar
import fr.husi.compose.fadingEdge
import fr.husi.compose.rememberSwipeToDismissBoxStateUnsaveable
import fr.husi.compose.theme.HusiScrollbarDefaults
import fr.husi.compose.theme.LogColors
import fr.husi.ktx.formatBytes
import fr.husi.resources.Res
import fr.husi.resources.active
import fr.husi.resources.connection_empty_active
import fr.husi.resources.connection_empty_all
import fr.husi.resources.connection_empty_closed
import fr.husi.resources.connection_empty_no_status
import fr.husi.resources.connection_empty_search
import fr.husi.resources.connection_speed
import fr.husi.resources.connection_status_closed
import fr.husi.resources.delete_forever
import fr.husi.resources.smart_status
import fr.husi.resources.traffic
import io.github.oikvpqya.compose.fastscroller.rememberScrollbarAdapter
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
internal fun DashboardConnectionsScreen(
    modifier: Modifier = Modifier,
    uiState: DashboardState,
    contentPadding: PaddingValues,
    resolveProcessInfo: suspend (String?, Int) -> ProcessInfo?,
    closeConnection: (uuid: String) -> Unit,
    onConnectionClick: (uuid: String) -> Unit,
) {
    // The list can be empty while the browser tab resubscribes to connections.
    val listState = rememberLazyListState()
    if (uiState.connections.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(uiState.emptyConnectionsReason.message),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    val itemSpacing = 12.dp

    Box(
        modifier = modifier.fillMaxSize(),
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .fadingEdge(listState),
                state = listState,
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(itemSpacing),
            ) {
                items(
                    items = uiState.connections,
                    key = { it.uuid },
                    contentType = { 0 },
                ) { connection ->
                    val swipState = rememberSwipeToDismissBoxStateUnsaveable(connection.uuid)
                    SwipeToDismissBox(
                        state = swipState,
                        backgroundContent = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                Icon(
                                    imageVector = vectorResource(Res.drawable.delete_forever),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onError,
                                )
                            }
                        },
                        enableDismissFromStartToEnd = false,
                        modifier = Modifier.fillMaxWidth(),
                        onDismiss = { swipeToDismissBoxValue ->
                            if (swipeToDismissBoxValue == SwipeToDismissBoxValue.EndToStart) {
                                closeConnection(connection.uuid)
                            }
                        },
                    ) {
                        ConnectionCard(
                            connection = connection,
                            resolveProcessInfo = resolveProcessInfo,
                            onConnectionClick = onConnectionClick,
                        )
                    }
                }
            }

            BoxedVerticalScrollbar(
                modifier = Modifier
                    .padding(contentPadding)
                    .fillMaxHeight(),
                adapter = rememberScrollbarAdapter(scrollState = listState),
                style = HusiScrollbarDefaults.style(),
            )
        }
    }
}

private val EmptyConnectionsReason.message: StringResource
    get() = when (this) {
        EmptyConnectionsReason.NO_CONNECTIONS -> Res.string.connection_empty_all
        EmptyConnectionsReason.NO_ACTIVE -> Res.string.connection_empty_active
        EmptyConnectionsReason.NO_CLOSED -> Res.string.connection_empty_closed
        EmptyConnectionsReason.NO_MATCH -> Res.string.connection_empty_search
        EmptyConnectionsReason.NO_STATUS_SELECTED -> Res.string.connection_empty_no_status
    }

@Composable
private fun ConnectionCard(
    modifier: Modifier = Modifier,
    connection: ConnectionDetailState,
    resolveProcessInfo: suspend (String?, Int) -> ProcessInfo?,
    onConnectionClick: (uuid: String) -> Unit,
) {
    val process = connection.processes?.firstOrNull()
    val uid = connection.uid
    var processInfo by remember { mutableStateOf<ProcessInfo?>(null) }
    // No keys because LazyColumn's item keys handle it
    LaunchedEffect(Unit) {
        processInfo = resolveProcessInfo(process, uid)
    }

    ElevatedCard(
        onClick = { onConnectionClick(connection.uuid) },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = if (connection.protocol == null) {
                        connection.network
                    } else {
                        "${connection.network}/${connection.protocol}"
                    },
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = LogColors.green,
                )
                Text(
                    text = connection.dst,
                    fontSize = 16.sp,
                    color = Color(0xFFFB7299), // Pink
                )
                val host = connection.host
                val showHost = host.isNotBlank() && !connection.dst.startsWith(host)
                if (showHost) Text(
                    text = host,
                    fontSize = 16.sp,
                    color = LogColors.redLight,
                )
                Text(
                    text = connection.inbound,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.secondaryFixed,
                )

                Text(
                    text = connection.chain,
                    fontSize = 14.sp,
                    color = LogColors.blue,
                )

                Text(
                    text = stringResource(
                        Res.string.traffic,
                        connection.uploadTotal.formatBytes(),
                        connection.downloadTotal.formatBytes(),
                    ),
                    fontSize = 14.sp,
                )

                Text(
                    text = stringResource(
                        Res.string.connection_speed,
                        connection.uploadSpeed.formatBytes(),
                        connection.downloadSpeed.formatBytes(),
                    ),
                    fontSize = 14.sp,
                )

                Text(
                    text = stringResource(
                        if (connection.isClosed) {
                            Res.string.connection_status_closed
                        } else {
                            Res.string.active
                        },
                    ),
                    fontSize = 14.sp,
                    color = if (connection.isClosed) {
                        Color.Red
                    } else {
                        Color.Green
                    },
                )
                val smart = connection.smart
                if (smart != null && smart.blockState.isNotBlank() && smart.blockState != SmartConnectionInfo.SMART_BLOCK_NORMAL) {
                    Text(
                        text = "${stringResource(Res.string.smart_status)}: ${smartBlockStateLabel(smart.blockState)}",
                        fontSize = 14.sp,
                        color = if (smart.blockState == SmartConnectionInfo.SMART_BLOCK_BLOCKED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                    )
                }
            }
            processInfo?.icon?.let { icon ->
                ProcessIcon(
                    icon = icon,
                    contentDescription = processInfo?.label,
                    modifier = Modifier.size(48.dp),
                )
            }
        }
    }
}
