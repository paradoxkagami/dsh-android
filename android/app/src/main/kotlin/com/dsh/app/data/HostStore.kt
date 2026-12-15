package com.dsh.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class HostProfile(
    val id: String,
    val name: String,
    val baseUrl: String,
    val token: String = "",
    val isLocal: Boolean = false,
)

class HostStore(context: Context) {
    private val prefs = context.getSharedPreferences("dsh_hosts", Context.MODE_PRIVATE)
    private val localHost = HostProfile(
        id = "local",
        name = "本机引擎",
        baseUrl = "http://127.0.0.1:3080",
        isLocal = true,
    )

    private val _hosts = MutableStateFlow(loadHosts())
    val hosts: StateFlow<List<HostProfile>> = _hosts.asStateFlow()

    private val _activeHostId = MutableStateFlow(prefs.getString("active_host_id", "local") ?: "local")
    val activeHostId: StateFlow<String> = _activeHostId.asStateFlow()

    fun activeHost(): HostProfile =
        _hosts.value.firstOrNull { it.id == _activeHostId.value } ?: localHost

    fun selectHost(id: String) {
        _activeHostId.value = id
        prefs.edit().putString("active_host_id", id).apply()
    }

    fun addRemoteHost(name: String, rawUrl: String, token: String = "") {
        val cleanUrl = rawUrl.trim().trimEnd('/')
        val extractedToken = if (token.isNotBlank()) token.trim() else {
            Regex("""[?&]token=([^&\s]+)""").find(cleanUrl)?.groupValues?.get(1).orEmpty()
        }
        val baseUrl = cleanUrl.substringBefore('?').trimEnd('/')
        val item = HostProfile(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { baseUrl.removePrefix("http://").removePrefix("https://") },
            baseUrl = baseUrl,
            token = extractedToken,
            isLocal = false,
        )
        val next = _hosts.value + item
        saveRemoteHosts(next)
        _hosts.value = next
        selectHost(item.id)
    }

    fun removeRemoteHost(id: String) {
        if (id == "local") return
        val next = _hosts.value.filterNot { it.id == id }
        saveRemoteHosts(next)
        _hosts.value = next
        if (_activeHostId.value == id) {
            selectHost("local")
        }
    }

    private fun loadHosts(): List<HostProfile> {
        val list = mutableListOf(localHost)
        val raw = prefs.getString("remote_hosts", null) ?: return list
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list += HostProfile(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    name = o.optString("name", "远程主机"),
                    baseUrl = o.optString("baseUrl", ""),
                    token = o.optString("token", ""),
                    isLocal = false,
                )
            }
        } catch (_: Exception) {
        }
        return list
    }

    private fun saveRemoteHosts(all: List<HostProfile>) {
        val arr = JSONArray()
        all.filterNot { it.isLocal }.forEach { h ->
            arr.put(
                JSONObject()
                    .put("id", h.id)
                    .put("name", h.name)
                    .put("baseUrl", h.baseUrl)
                    .put("token", h.token)
            )
        }
        prefs.edit().putString("remote_hosts", arr.toString()).apply()
    }
}
