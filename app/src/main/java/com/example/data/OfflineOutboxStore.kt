package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class OutboxStatus(val labelAr: String) {
    PENDING("بانتظار المزامنة"),
    SYNCED("تمت المزامنة")
}

data class OutboxItem(
    val clientRequestId: String,
    val entityType: String,
    val summary: String,
    val status: OutboxStatus,
    val createdAtMillis: Long,
    val syncedAtMillis: Long? = null
)

/**
 * Local persistent Outbox Queue tracking idempotent clientRequestIds so retries
 * never duplicate records or receipt serial numbers while working offline.
 */
class OfflineOutboxStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _items = MutableStateFlow(loadFromDisk())
    val items: StateFlow<List<OutboxItem>> = _items.asStateFlow()

    private val _isOnline = MutableStateFlow(checkCurrentlyOnline())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _isOnline.value = true
        }

        override fun onLost(network: Network) {
            _isOnline.value = checkCurrentlyOnline()
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            _isOnline.value = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
    }

    init {
        try {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, networkCallback)
        } catch (_: Exception) {
            _isOnline.value = checkCurrentlyOnline()
        }
    }

    fun release() {
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {
            // Safe ignore
        }
    }

    fun newIdempotencyKey(prefix: String = "req"): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"

    fun enqueue(clientRequestId: String, entityType: String, summary: String) {
        val current = _items.value.toMutableList()
        if (current.any { it.clientRequestId == clientRequestId }) return
        current.add(
            0,
            OutboxItem(
                clientRequestId = clientRequestId,
                entityType = entityType,
                summary = summary,
                status = if (_isOnline.value) OutboxStatus.SYNCED else OutboxStatus.PENDING,
                createdAtMillis = System.currentTimeMillis(),
                syncedAtMillis = if (_isOnline.value) System.currentTimeMillis() else null
            )
        )
        saveToDisk(current.take(MAX_ITEMS))
    }

    fun markSynced(clientRequestId: String) {
        val current = _items.value.map {
            if (it.clientRequestId == clientRequestId && it.status != OutboxStatus.SYNCED) {
                it.copy(status = OutboxStatus.SYNCED, syncedAtMillis = System.currentTimeMillis())
            } else it
        }
        saveToDisk(current)
    }

    fun markAllPendingSynced() {
        val now = System.currentTimeMillis()
        val current = _items.value.map {
            if (it.status == OutboxStatus.PENDING) it.copy(status = OutboxStatus.SYNCED, syncedAtMillis = now)
            else it
        }
        saveToDisk(current)
    }

    fun clearSynced() {
        val pendingOnly = _items.value.filter { it.status == OutboxStatus.PENDING }
        saveToDisk(pendingOnly)
    }

    private fun checkCurrentlyOnline(): Boolean {
        val net = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun loadFromDisk(): List<OutboxItem> {
        val raw = prefs.getString(KEY_QUEUE, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        OutboxItem(
                            clientRequestId = obj.getString("id"),
                            entityType = obj.optString("type", "عملية"),
                            summary = obj.optString("summary", ""),
                            status = safeEnum(obj.optString("status", "PENDING"), OutboxStatus.PENDING),
                            createdAtMillis = obj.optLong("createdAt", System.currentTimeMillis()),
                            syncedAtMillis = if (obj.has("syncedAt") && !obj.isNull("syncedAt")) obj.getLong("syncedAt") else null
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveToDisk(list: List<OutboxItem>) {
        _items.value = list
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.clientRequestId)
                    put("type", item.entityType)
                    put("summary", item.summary)
                    put("status", item.status.name)
                    put("createdAt", item.createdAtMillis)
                    if (item.syncedAtMillis != null) put("syncedAt", item.syncedAtMillis)
                }
            )
        }
        prefs.edit().putString(KEY_QUEUE, arr.toString()).apply()
    }

    private companion object {
        const val PREFS_NAME = "manasik_offline_outbox"
        const val KEY_QUEUE = "outbox_queue_v1"
        const val MAX_ITEMS = 120
    }
}
