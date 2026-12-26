package com.example.darkweb.tor

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.example.core.SafeUtils
import com.example.darkweb.DarkWebPolicy
import com.example.darkweb.DarkWebStore
import com.example.darkweb.TorBridgeConfig
import com.example.darkweb.TorConnectionState
import com.example.darkweb.TorPhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import net.freehaven.tor.control.EventHandler
import net.freehaven.tor.control.RawEventListener
import net.freehaven.tor.control.TorControlCommands
import net.freehaven.tor.control.TorControlConnection
import org.torproject.jni.TorService
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Single owner of the embedded TorService lifecycle inside the isolated :darkweb process.
 * Reads real bootstrap progress, real circuit status, and real SOCKS5 port from TorService
 * and TorControlConnection. Never fakes progress or falls back to direct internet.
 */
object LumaTorController {

    private const val TAG = "LumaTorController"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(TorConnectionState())
    val state: StateFlow<TorConnectionState> = _state.asStateFlow()

    private var appContext: Context? = null
    private var torService: TorService? = null
    private var controlConnection: TorControlConnection? = null
    private var serviceBound = false
    private var receiverRegistered = false
    private var networkCallbackRegistered = false
    private var pollJob: Job? = null
    private var activeBridgeConfig: TorBridgeConfig = TorBridgeConfig()
    private val startingGuard = AtomicBoolean(false)
    private val listenersAttached = AtomicBoolean(false)
    private var wasConnectedBeforeNetworkLoss = false

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            when (intent.action) {
                TorService.ACTION_STATUS -> {
                    val status = intent.getStringExtra(TorService.EXTRA_STATUS).orEmpty()
                    handleTorServiceStatus(status)
                }
                TorService.ACTION_ERROR -> {
                    val msg = intent.getStringExtra(TorService.EXTRA_STATUS)
                        ?: "Embedded Tor engine reported an error."
                    updateState {
                        DarkWebPolicy.onTorFailure(it, msg)
                    }
                    notifyForegroundService()
                }
            }
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val localBinder = binder as? TorService.LocalBinder ?: return
            val service = localBinder.service ?: return
            torService = service
            serviceBound = true
            SafeUtils.safeLog(TAG, "Bound to embedded TorService")
            scope.launch {
                attachToControlConnection(service)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            torService = null
            controlConnection = null
            serviceBound = false
            listenersAttached.set(false)
            if (_state.value.phase != TorPhase.DISCONNECTED) {
                updateState {
                    DarkWebPolicy.onTorFailure(it, "Tor service stopped unexpectedly.")
                }
                notifyForegroundService()
            }
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onLost(network: Network) {
            if (_state.value.phase == TorPhase.CONNECTED) {
                wasConnectedBeforeNetworkLoss = true
                updateState {
                    it.copy(
                        phase = TorPhase.RECONNECTING,
                        circuitReady = false,
                        bootstrapSummary = "Network changed, waiting for connectivity...",
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }
                notifyForegroundService()
            }
        }

        override fun onAvailable(network: Network) {
            if (wasConnectedBeforeNetworkLoss && _state.value.phase == TorPhase.RECONNECTING) {
                wasConnectedBeforeNetworkLoss = false
                scope.launch {
                    SafeUtils.safeRun(TAG) {
                        val conn = controlConnection
                        if (conn != null) {
                            conn.signal(TorControlCommands.SIGNAL_NEWNYM)
                            verifyCircuitLoop()
                        } else {
                            appContext?.let { reconnect(it) }
                        }
                    }
                }
            }
        }
    }

    fun startOrEnsureConnected(context: Context, bridgeConfig: TorBridgeConfig = DarkWebStore.loadBridgeConfig(context)) {
        val ctx = context.applicationContext
        appContext = ctx
        activeBridgeConfig = bridgeConfig

        registerStatusReceiverIfNeeded(ctx)
        registerNetworkCallbackIfNeeded(ctx)

        val current = _state.value
        if (current.isReadyForTraffic && torService != null) {
            scope.launch { verifyCircuitQuickly() }
            return
        }
        if (current.isConnecting && !startingGuard.compareAndSet(false, true)) {
            return
        }
        startingGuard.set(true)

        val bridgeValidation = if (bridgeConfig.enabled && bridgeConfig.customLines.isNotBlank()) {
            DarkWebPolicy.validateBridgeLines(bridgeConfig.customLines)
        } else {
            null
        }

        updateState {
            it.copy(
                phase = TorPhase.STARTING,
                bootstrapPercent = 0,
                bootstrapSummary = "Starting embedded Tor engine",
                bootstrapTag = "starting",
                socksPort = 0,
                circuitReady = false,
                errorMessage = null,
                usingBridges = bridgeValidation?.isValid == true,
                bridgeNotice = bridgeValidation?.summaryMessage,
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
        startForegroundService(ctx)

        SafeUtils.safeRun(TAG) {
            val startIntent = Intent(ctx, TorService::class.java).apply {
                action = TorService.ACTION_START
            }
            ctx.startService(startIntent)
            if (!serviceBound) {
                ctx.bindService(
                    Intent(ctx, TorService::class.java),
                    serviceConnection,
                    Context.BIND_AUTO_CREATE
                )
            } else {
                torService?.let { svc ->
                    scope.launch { attachToControlConnection(svc) }
                }
            }
        }

        startStatusPollLoop()
    }

    fun reconnect(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        scope.launch {
            updateState {
                it.copy(
                    phase = TorPhase.RECONNECTING,
                    bootstrapPercent = 0,
                    bootstrapSummary = "Reconnecting to Tor...",
                    circuitReady = false,
                    socksPort = 0,
                    errorMessage = null,
                    lastUpdatedMs = System.currentTimeMillis()
                )
            }
            notifyForegroundService()
            val conn = controlConnection
            if (conn != null && torService != null) {
                SafeUtils.safeRun(TAG) {
                    conn.signal(TorControlCommands.SIGNAL_RELOAD)
                    applyBridgesIfConfigured(conn)
                    verifyCircuitLoop()
                }
            } else {
                disconnect(ctx, keepNotificationState = true)
                delay(350L)
                startingGuard.set(false)
                startOrEnsureConnected(ctx, DarkWebStore.loadBridgeConfig(ctx))
            }
        }
    }

    fun requestNewCircuit(onResult: ((Boolean, String) -> Unit)? = null) {
        val now = System.currentTimeMillis()
        val current = _state.value
        if (now < current.newNymCooldownUntilMs) {
            val waitSec = ((current.newNymCooldownUntilMs - now) / 1000L).coerceAtLeast(1L)
            onResult?.invoke(false, "Please wait ${waitSec}s before requesting another circuit.")
            return
        }
        val conn = controlConnection
        val svc = torService
        if (conn == null || svc == null || current.socksPort !in 1..65535) {
            onResult?.invoke(false, "Tor is not connected yet.")
            return
        }
        scope.launch {
            val ok = SafeUtils.safeCall(TAG, false) {
                conn.signal(TorControlCommands.SIGNAL_NEWNYM)
                true
            }
            if (ok) {
                updateState {
                    it.copy(
                        newNymCooldownUntilMs = System.currentTimeMillis() + DarkWebPolicy.TOR_NEWNYM_COOLDOWN_MS,
                        bootstrapSummary = "Circuit rotated via Tor NEWNYM",
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }
                verifyCircuitQuickly()
                onResult?.invoke(true, "New Tor circuit requested.")
            } else {
                updateState {
                    DarkWebPolicy.onTorFailure(it, "Could not request a new circuit.")
                }
                onResult?.invoke(false, "Could not request a new circuit.")
            }
        }
    }

    fun applyBridgeConfigLive(context: Context, config: TorBridgeConfig): String {
        activeBridgeConfig = config
        DarkWebStore.saveBridgeConfig(context, config)
        if (!config.enabled || config.customLines.isBlank()) {
            scope.launch {
                SafeUtils.safeRun(TAG) {
                    controlConnection?.resetConf(listOf("UseBridges", "Bridge"))
                }
            }
            updateState { it.copy(usingBridges = false, bridgeNotice = "Bridges disabled.") }
            return "Bridges disabled."
        }
        val validation = DarkWebPolicy.validateBridgeLines(config.customLines)
        updateState {
            it.copy(
                usingBridges = validation.isValid,
                bridgeNotice = validation.summaryMessage
            )
        }
        val conn = controlConnection
        if (conn != null && validation.isValid) {
            scope.launch {
                applyBridgesIfConfigured(conn)
            }
        }
        return validation.summaryMessage
    }

    fun disconnect(context: Context, keepNotificationState: Boolean = false) {
        val ctx = context.applicationContext
        pollJob?.cancel()
        pollJob = null
        startingGuard.set(false)
        listenersAttached.set(false)
        wasConnectedBeforeNetworkLoss = false

        val conn = controlConnection
        controlConnection = null
        if (conn != null) {
            scope.launch {
                SafeUtils.safeRun(TAG) { conn.shutdownTor(TorControlCommands.SIGNAL_SHUTDOWN) }
            }
        }

        SafeUtils.safeRun(TAG) {
            if (serviceBound) {
                ctx.unbindService(serviceConnection)
                serviceBound = false
            }
        }
        torService = null
        SafeUtils.safeRun(TAG) {
            ctx.stopService(Intent(ctx, TorService::class.java))
        }
        if (!keepNotificationState) {
            stopForegroundService(ctx)
            updateState { DarkWebPolicy.onTorDisconnected() }
            unregisterNetworkCallbackIfNeeded(ctx)
        }
    }

    private fun handleTorServiceStatus(status: String) {
        when (status) {
            TorService.STATUS_STARTING -> {
                updateState {
                    if (it.phase == TorPhase.CONNECTED) it
                    else it.copy(
                        phase = TorPhase.STARTING,
                        bootstrapSummary = "Starting embedded Tor daemon",
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }
            }
            TorService.STATUS_ON -> {
                torService?.let { svc ->
                    scope.launch { attachToControlConnection(svc) }
                }
            }
            TorService.STATUS_STOPPING -> {
                updateState {
                    it.copy(
                        phase = TorPhase.DISCONNECTED,
                        circuitReady = false,
                        socksPort = 0,
                        bootstrapSummary = "Stopping Tor",
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }
            }
            TorService.STATUS_OFF -> {
                startingGuard.set(false)
                updateState {
                    if (it.phase == TorPhase.RECONNECTING) it else DarkWebPolicy.onTorDisconnected()
                }
            }
        }
        notifyForegroundService()
    }

    private suspend fun attachToControlConnection(service: TorService) {
        var attempts = 0
        while (attempts < 40 && torService === service) {
            val conn = SafeUtils.safeCall(TAG, null) { service.torControlConnection }
            if (conn != null) {
                controlConnection = conn
                if (listenersAttached.compareAndSet(false, true)) {
                    SafeUtils.safeRun(TAG) {
                        conn.setEventHandler(object : EventHandler {
                            override fun circuitStatus(status: String?, circID: String?, path: String?) {
                                if (status.equals("BUILT", ignoreCase = true) && !circID.isNullOrBlank()) {
                                    val port = SafeUtils.safeCall(TAG, 0) { service.socksPort }
                                    updateState {
                                        DarkWebPolicy.onCircuitBuilt(it, circID, port)
                                    }
                                    notifyForegroundService()
                                }
                            }

                            override fun streamStatus(status: String?, streamID: String?, target: String?) = Unit
                            override fun orConnStatus(status: String?, orName: String?) = Unit
                            override fun bandwidthUsed(read: Long, written: Long) = Unit
                            override fun newDescriptors(orList: MutableList<String>?) = Unit

                            override fun message(severity: String?, msg: String?) {
                                if (!msg.isNullOrBlank()) {
                                    updateState { DarkWebPolicy.applyBootstrapEvent(it, msg) }
                                    notifyForegroundService()
                                }
                            }

                            override fun unrecognized(type: String?, msg: String?) = Unit
                        })
                        conn.addRawEventListener(RawEventListener { keyword, data ->
                            if (keyword.equals("STATUS_CLIENT", ignoreCase = true) && !data.isNullOrBlank()) {
                                updateState { DarkWebPolicy.applyBootstrapEvent(it, data) }
                                notifyForegroundService()
                            }
                        })
                        conn.setEvents(listOf("CIRC", "STATUS_CLIENT", "NOTICE", "WARN", "ERR"))
                    }
                    applyBridgesIfConfigured(conn)
                }
                verifyCircuitLoop()
                return
            }
            attempts++
            delay(250L)
        }
    }

    private fun applyBridgesIfConfigured(conn: TorControlConnection) {
        if (!activeBridgeConfig.enabled || activeBridgeConfig.customLines.isBlank()) return
        val validation = DarkWebPolicy.validateBridgeLines(activeBridgeConfig.customLines)
        if (!validation.isValid) return
        SafeUtils.safeRun(TAG) {
            val conf = mutableListOf("UseBridges 1")
            validation.vanillaLines.forEach { line ->
                conf.add("Bridge $line")
            }
            conn.setConf(conf)
        }
    }

    private suspend fun verifyCircuitLoop() {
        val svc = torService ?: return
        val conn = controlConnection ?: return
        var checks = 0
        while (checks < 180 && torService === svc) {
            val bootstrapInfo = SafeUtils.safeCall(TAG, "") {
                conn.getInfo("status/bootstrap-phase").orEmpty()
            }
            if (bootstrapInfo.isNotBlank()) {
                updateState { DarkWebPolicy.applyBootstrapEvent(it, bootstrapInfo) }
            }
            val port = SafeUtils.safeCall(TAG, 0) { svc.socksPort }
            val circEstablished = SafeUtils.safeCall(TAG, "") {
                conn.getInfo("status/circuit-established").orEmpty()
            }
            val builtCircuitId = SafeUtils.safeCall(TAG, null) {
                conn.getInfo("circuit-status").orEmpty()
                    .lineSequence()
                    .firstOrNull { it.contains(" BUILT ") }
                    ?.substringBefore(' ')
            }
            val isBuilt = circEstablished == "1" || !builtCircuitId.isNullOrBlank()
            if (port in 1..65535 && _state.value.socksPort != port) {
                updateState { it.copy(socksPort = port, lastUpdatedMs = System.currentTimeMillis()) }
            }
            if (isBuilt) {
                updateState {
                    DarkWebPolicy.onCircuitBuilt(it, builtCircuitId ?: "built", port)
                }
            }
            notifyForegroundService()
            if (_state.value.isReadyForTraffic) {
                startingGuard.set(false)
                return
            }
            checks++
            delay(500L)
        }
        if (!_state.value.isReadyForTraffic && _state.value.isConnecting) {
            startingGuard.set(false)
            updateState {
                DarkWebPolicy.onTorFailure(it, "Tor bootstrap timed out. Check network or try Reconnect.")
            }
            notifyForegroundService()
        }
    }

    private suspend fun verifyCircuitQuickly() {
        val svc = torService ?: return
        val conn = controlConnection ?: return
        val port = SafeUtils.safeCall(TAG, 0) { svc.socksPort }
        val est = SafeUtils.safeCall(TAG, "") { conn.getInfo("status/circuit-established").orEmpty() }
        val builtId = SafeUtils.safeCall(TAG, null) {
            conn.getInfo("circuit-status").orEmpty()
                .lineSequence()
                .firstOrNull { it.contains(" BUILT ") }
                ?.substringBefore(' ')
        }
        if (port in 1..65535 && (est == "1" || !builtId.isNullOrBlank())) {
            updateState {
                DarkWebPolicy.onCircuitBuilt(it, builtId ?: "built", port)
            }
        } else {
            verifyCircuitLoop()
        }
        notifyForegroundService()
    }

    private fun startStatusPollLoop() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (_state.value.isConnecting) {
                val svc = torService
                if (svc != null && controlConnection == null) {
                    attachToControlConnection(svc)
                }
                delay(1000L)
            }
        }
    }

    private fun registerStatusReceiverIfNeeded(ctx: Context) {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(TorService.ACTION_STATUS)
            addAction(TorService.ACTION_ERROR)
        }
        SafeUtils.safeRun(TAG) {
            ContextCompat.registerReceiver(ctx, statusReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
        }
    }

    private fun registerNetworkCallbackIfNeeded(ctx: Context) {
        if (networkCallbackRegistered) return
        SafeUtils.safeRun(TAG) {
            val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return@safeRun
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(req, networkCallback)
            networkCallbackRegistered = true
        }
    }

    private fun unregisterNetworkCallbackIfNeeded(ctx: Context) {
        if (!networkCallbackRegistered) return
        SafeUtils.safeRun(TAG) {
            val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return@safeRun
            cm.unregisterNetworkCallback(networkCallback)
            networkCallbackRegistered = false
        }
    }

    private fun startForegroundService(ctx: Context) {
        SafeUtils.safeRun(TAG) {
            val intent = Intent(ctx, LumaTorForegroundService::class.java).apply {
                action = LumaTorForegroundService.ACTION_UPDATE
                putExtra(LumaTorForegroundService.EXTRA_PHASE, _state.value.phase.name)
                putExtra(LumaTorForegroundService.EXTRA_PERCENT, _state.value.bootstrapPercent)
                putExtra(LumaTorForegroundService.EXTRA_SUMMARY, _state.value.bootstrapSummary)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent)
            } else {
                ctx.startService(intent)
            }
        }
    }

    private fun notifyForegroundService() {
        val ctx = appContext ?: return
        val s = _state.value
        DarkWebStore.saveTorStatusSnapshot(ctx, s.phase, s.bootstrapPercent)
        if (s.phase == TorPhase.DISCONNECTED) return
        SafeUtils.safeRun(TAG) {
            val intent = Intent(ctx, LumaTorForegroundService::class.java).apply {
                action = LumaTorForegroundService.ACTION_UPDATE
                putExtra(LumaTorForegroundService.EXTRA_PHASE, s.phase.name)
                putExtra(LumaTorForegroundService.EXTRA_PERCENT, s.bootstrapPercent)
                putExtra(LumaTorForegroundService.EXTRA_SUMMARY, s.bootstrapSummary)
            }
            ctx.startService(intent)
        }
    }

    private fun stopForegroundService(ctx: Context) {
        SafeUtils.safeRun(TAG) {
            ctx.stopService(Intent(ctx, LumaTorForegroundService::class.java))
        }
    }

    private inline fun updateState(transform: (TorConnectionState) -> TorConnectionState) {
        val next = transform(_state.value)
        _state.value = next
        appContext?.let { ctx ->
            DarkWebStore.saveTorStatusSnapshot(ctx, next.phase, next.bootstrapPercent)
        }
    }
}
