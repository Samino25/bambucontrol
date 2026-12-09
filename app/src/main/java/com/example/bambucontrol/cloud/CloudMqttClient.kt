package com.example.bambucontrol.cloud

import com.example.bambucontrol.core.ConnectionState
import com.example.bambucontrol.core.OperationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended
import org.eclipse.paho.client.mqttv3.MqttClient
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import javax.net.ssl.SSLSocketFactory

/**
 * Prichádzajúca správa z MQTT brokera.
 */
data class MqttIncomingMessage(
    val topic: String,
    val payload: String
)

/**
 * Zabezpečený TLS MQTT klient v balíku cloud.
 * Používa MemoryPersistence, takže funguje spoľahlivo na novom Androide aj na pozadí.
 */
class CloudMqttClient {

    private val mutex = Mutex()
    private var client: MqttClient? = null
    private var activeTopics: List<String> = emptyList()

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _messages = MutableSharedFlow<MqttIncomingMessage>(extraBufferCapacity = 64)
    val messages: SharedFlow<MqttIncomingMessage> = _messages.asSharedFlow()

    /**
     * Nadviaže TLS spojenie s MQTT serverom a prihlási sa na odber tém.
     */
    suspend fun connect(
        brokerUrl: String,
        clientId: String,
        username: String,
        password: String,
        subscribeTopics: List<String>
    ): OperationResult<Unit> = mutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                if (client?.isConnected == true) {
                    _connectionState.value = ConnectionState.CONNECTED
                    return@withContext OperationResult.Success(Unit)
                }

                _connectionState.value = ConnectionState.CONNECTING
                activeTopics = subscribeTopics

                val mqttClient = MqttClient(brokerUrl, clientId, MemoryPersistence())
                mqttClient.setCallback(object : MqttCallbackExtended {
                    override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                        _connectionState.value = ConnectionState.CONNECTED
                        subscribeInternal(mqttClient, activeTopics)
                    }

                    override fun connectionLost(cause: Throwable?) {
                        _connectionState.value = ConnectionState.DISCONNECTED
                    }

                    override fun messageArrived(topic: String?, message: MqttMessage?) {
                        if (topic != null && message != null) {
                            _messages.tryEmit(
                                MqttIncomingMessage(
                                    topic = topic,
                                    payload = String(message.payload, Charsets.UTF_8)
                                )
                            )
                        }
                    }

                    override fun deliveryComplete(token: IMqttDeliveryToken?) = Unit
                })

                val options = MqttConnectOptions().apply {
                    userName = username
                    this.password = password.toCharArray()
                    isCleanSession = true
                    isAutomaticReconnect = true
                    connectionTimeout = 15
                    keepAliveInterval = 60
                    socketFactory = SSLSocketFactory.getDefault()
                }

                mqttClient.connect(options)
                subscribeInternal(mqttClient, subscribeTopics)

                client = mqttClient
                _connectionState.value = ConnectionState.CONNECTED
                OperationResult.Success(Unit)
            } catch (e: Exception) {
                _connectionState.value = ConnectionState.DISCONNECTED
                OperationResult.Error(
                    message = "Nepodarilo sa pripojiť k MQTT serveru: ${e.localizedMessage}",
                    cause = e
                )
            }
        }
    }

    /** Odošle JSON príkaz na zadanú tému. */
    suspend fun publish(
        topic: String,
        payload: String,
        qos: Int = 0
    ): OperationResult<Unit> = withContext(Dispatchers.IO) {
        val activeClient = client
        if (activeClient == null || !activeClient.isConnected) {
            return@withContext OperationResult.Error("MQTT pripojenie nie je aktívne.")
        }

        try {
            val msg = MqttMessage(payload.toByteArray(Charsets.UTF_8)).apply {
                this.qos = qos
            }
            activeClient.publish(topic, msg)
            OperationResult.Success(Unit)
        } catch (e: Exception) {
            OperationResult.Error(
                message = "Zlyhalo odoslanie MQTT príkazu: ${e.localizedMessage}",
                cause = e
            )
        }
    }

    /** Ukončí MQTT spojenie a uvoľní prostriedky. */
    suspend fun disconnect() = mutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                client?.let {
                    if (it.isConnected) it.disconnect()
                    it.close()
                }
            } catch (_: Exception) {
                // Pri odpájaní ignorujeme chyby už zatvoreného spojenia
            } finally {
                client = null
                _connectionState.value = ConnectionState.DISCONNECTED
            }
        }
    }

    fun isConnected(): Boolean = client?.isConnected == true

    private fun subscribeInternal(mqttClient: MqttClient, topics: List<String>) {
        topics.forEach { topic ->
            try {
                mqttClient.subscribe(topic, 0)
            } catch (_: Exception) {
                // Prípadný výpadok zachytí ďalšia kontrola stavu
            }
        }
    }
}
