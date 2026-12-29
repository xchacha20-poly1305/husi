package fr.husi.ui.vpn

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import fr.husi.compose.BoxedVerticalScrollbar
import fr.husi.compose.CapsuleTopBar
import fr.husi.compose.IconMaskColors
import fr.husi.compose.LocalSnackbarEmitter
import fr.husi.compose.ProvidePreferenceLocals
import fr.husi.compose.SimpleIconButton
import fr.husi.compose.fadingEdge
import fr.husi.compose.material3.Text
import fr.husi.compose.safeDrawingInsets
import fr.husi.compose.scaffoldContentWindowInsets
import fr.husi.compose.theme.HusiScrollbarDefaults
import fr.husi.compose.withNavigation
import fr.husi.proto.daemon.NetBirdExitNodeSelection
import fr.husi.resources.Res
import fr.husi.resources.arrow_back
import fr.husi.resources.back
import fr.husi.resources.connected
import fr.husi.resources.connecting
import fr.husi.resources.netbird_idle
import fr.husi.resources.not_connected
import fr.husi.ui.StringOrRes
import fr.husi.vpn.NETBIRD_CONNECTION_CONNECTED
import fr.husi.vpn.NETBIRD_CONNECTION_CONNECTING
import fr.husi.vpn.NETBIRD_CONNECTION_IDLE
import fr.husi.vpn.NETBIRD_CONNECTION_SUSPENDED
import fr.husi.vpn.NetBirdStatusState
import io.github.oikvpqya.compose.fastscroller.rememberScrollbarAdapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Stable
internal class NetBirdStatusHolder(
    private val endpointTag: String,
    private val control: NetBirdControl,
    private val scope: CoroutineScope,
    private val onError: (String) -> Unit,
) {
    var state by mutableStateOf(NetBirdStatusState())
        private set

    var revision by mutableIntStateOf(0)
        private set

    fun reload() {
        revision++
    }

    suspend fun collectStatus() {
        state = NetBirdStatusState()
        try {
            control.status(endpointTag).collect { update ->
                state = state.applyStatus(update)
            }
            state = state.copy(subscriptionEnded = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            state = state.copy(subscriptionError = e.message ?: e.toString())
        }
    }

    fun login() {
        scope.launch {
            val _ = runControlAction { control.login(endpointTag) }
        }
    }

    fun logout() {
        scope.launch {
            val _ = runControlAction {
                control.logout(endpointTag)
            }
        }
    }

    fun setExitNode(selection: NetBirdExitNodeSelection, onSuccess: () -> Unit) {
        scope.launch {
            if (runControlAction { control.selectExitNode(endpointTag, selection) }) {
                onSuccess()
            }
        }
    }

    fun setNetwork(id: String, enabled: Boolean) {
        state = state.withPendingNetwork(id, enabled)
        scope.launch {
            if (!runControlAction { control.setNetworkEnabled(endpointTag, id, enabled) }) {
                state = state.withoutPendingNetwork(id)
            }
        }
    }

    private suspend fun runControlAction(action: suspend () -> Unit): Boolean = try {
        action()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        onError(e.message ?: e.toString())
        false
    }
}

@Composable
internal fun rememberNetBirdStatusHolder(
    endpointTag: String,
    control: NetBirdControl,
): NetBirdStatusHolder {
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbarEmitter.current
    val holder = remember(endpointTag, control) {
        NetBirdStatusHolder(
            endpointTag = endpointTag,
            control = control,
            scope = scope,
            onError = { message ->
                snackbar.show(StringOrRes.Direct(message))
            },
        )
    }
    LaunchedEffect(holder, holder.revision) {
        holder.collectStatus()
    }
    return holder
}

@Composable
internal fun NetBirdScreenScaffold(
    title: String,
    onBackPress: () -> Unit,
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val hazeState = rememberHazeState()
    val windowInsets = safeDrawingInsets()
    val listState = rememberLazyListState()

    Scaffold(
        modifier = modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = scaffoldContentWindowInsets(),
        topBar = {
            CapsuleTopBar(
                hazeState = hazeState,
                navigationIcon = {
                    SimpleIconButton(
                        imageVector = vectorResource(Res.drawable.arrow_back),
                        contentDescription = stringResource(Res.string.back),
                        onClick = onBackPress,
                    )
                },
                title = { Text(title) },
                windowInsets = windowInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        ProvidePreferenceLocals {
            val contentPadding = innerPadding.withNavigation()
            Row(modifier = Modifier.fillMaxSize().hazeSource(hazeState)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxHeight().fadingEdge(listState),
                    contentPadding = contentPadding,
                    content = content,
                )
                BoxedVerticalScrollbar(
                    modifier = Modifier.padding(contentPadding).fillMaxHeight(),
                    adapter = rememberScrollbarAdapter(scrollState = listState),
                    style = HusiScrollbarDefaults.style(),
                )
            }
        }
    }
}

internal fun netBirdConnectionIconColor(connection: String) = when (connection) {
    NETBIRD_CONNECTION_CONNECTED -> IconMaskColors.IconLightGreen
    NETBIRD_CONNECTION_CONNECTING -> IconMaskColors.IconLightOrange
    NETBIRD_CONNECTION_IDLE -> IconMaskColors.IconCyan
    else -> IconMaskColors.IconWarmGray
}

@Composable
internal fun netBirdConnectionLabel(connection: String, stateText: String): String = when (connection) {
    NETBIRD_CONNECTION_CONNECTED -> stringResource(Res.string.connected)
    NETBIRD_CONNECTION_CONNECTING -> stringResource(Res.string.connecting)
    NETBIRD_CONNECTION_IDLE -> stringResource(Res.string.netbird_idle)
    NETBIRD_CONNECTION_SUSPENDED -> stateText.ifEmpty { stringResource(Res.string.not_connected) }
    else -> stringResource(Res.string.not_connected)
}
