package com.fileflow.app

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.fileflow.core.data.AppDb
import com.fileflow.core.data.HistoryStore
import com.fileflow.core.data.SettingsStore
import com.fileflow.core.data.SqlitePendingStore
import com.fileflow.core.data.TrustedDeviceStore
import com.fileflow.core.discovery.BroadcastDiscovery
import com.fileflow.core.discovery.DiscoveryDefaults
import com.fileflow.core.discovery.LinkMonitor
import com.fileflow.core.discovery.NsdDiscovery
import com.fileflow.core.model.DeviceInfo
import com.fileflow.core.pairing.IdentityFactory
import com.fileflow.core.pairing.Tokens
import com.fileflow.core.storage.DestinationManager
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Contêiner manual de dependências — sem framework, mantendo o app leve
 * para TVs simples. Cada componente é criado uma única vez aqui.
 */
class AppGraph(private val appContext: Context) {

    val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default +
            kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
                android.util.Log.e("FileFlow", "Erro em segundo plano", e)
            }
    )

    val settingsStore = SettingsStore(appContext)
    val db = AppDb(appContext)
    val trustedStore = TrustedDeviceStore(db)
    val pendingStore = SqlitePendingStore(db)
    val historyStore = HistoryStore(db)
    val destination = DestinationManager(appContext)
    val linkMonitor = LinkMonitor(appContext)
    val nsd = NsdDiscovery(appContext)
    val broadcast = BroadcastDiscovery(appScope)

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("fileflow_identity", Context.MODE_PRIVATE)

    val deviceId: String =
        prefs.getString("device_id", null) ?: Tokens.deviceId().also {
            prefs.edit().putString("device_id", it).apply()
        }

    val identity: com.fileflow.core.pairing.DeviceIdentity by lazy {
        IdentityFactory.loadOrCreate(
            File(appContext.filesDir, "identity"),
            defaultDeviceName(),
        )
    }

    /** Nome de exibição atual, reativo à configuração. */
    @Volatile
    var displayName: String = defaultDeviceName()
        private set

    val self: DeviceInfo
        get() = DeviceInfo(
            id = deviceId,
            name = displayName,
            platform = if (isTvDevice()) "tv" else "phone",
            appVersion = 1,
        )

    val engine by lazy {
        com.fileflow.core.transport.TransferEngine(
            scope = appScope,
            identityProvider = { identity },
            selfProvider = { self },
            trustedStore = trustedStore,
            pendingStore = pendingStore,
        )
    }

    val incoming by lazy { IncomingController(this) }

    fun isTvDevice(): Boolean {
        val uiMode = (appContext.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_TYPE_MASK)
        if (uiMode == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION) return true
        return appContext.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
    }

    fun defaultDeviceName(): String {
        val model = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android"
        return if (isTvDevice()) "TV $model" else model
    }

    fun startReceiving(): Int {
        val port = engine.startServer(DiscoveryDefaults.PORT_TCP, incoming)
        AppLog.log("NET", if (port > 0) "Recepção ativa na porta $port" else "Falha ao abrir a porta de recepção")
        if (port < 0) return port
        nsd.startAdvertising(self, port)
        broadcast.startResponder(deviceId, displayName, port, isTvDevice())
        // Gera token e código de pareamento para esta janela de recepção.
        engine.pairingState.token = Tokens.pairingToken()
        engine.pairingState.code = com.fileflow.core.pairing.PairingCode.generate()
        return port
    }

    fun stopReceiving() {
        AppLog.log("NET", "Recepção desligada")
        nsd.stopAdvertising()
        broadcast.stopResponder()
        engine.stopServer()
        engine.pairingState.token = null
        engine.pairingState.code = null
    }

    fun init() {
        // Sem serviço em segundo plano e sem notificação fixa: a recepção
        // acompanha o ciclo de vida da Activity (onStart/onStop) — o app só
        // "escuta" a rede enquanto está aberto na tela.
        appScope.launch {
            engine.historyEvents.collect { entry ->
                val enriched = if (entry.direction == com.fileflow.core.model.TransferDirection.RECEIVED) {
                    entry.copy(location = destination.describeDestination())
                } else {
                    entry
                }
                historyStore.add(enriched)
            }
        }
        appScope.launch {
            settingsStore.settings.collect {
                displayName = it.deviceName ?: defaultDeviceName()
            }
        }
    }

    /** Liga receptor + anúncios na rede; idempotente e fora da thread de UI. */
    fun startReceivingSafe() {
        appScope.launch(Dispatchers.Default) {
            runCatching { startReceiving() }
        }
    }
}
