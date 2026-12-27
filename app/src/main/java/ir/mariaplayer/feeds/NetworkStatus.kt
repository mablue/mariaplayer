package ir.mariaplayer.feeds

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

object NetworkStatus {

    private const val HOST_CACHE_TTL_MS = 60_000L
    private val resolvedHosts = ConcurrentHashMap<String, Long>()

    fun isRemoteHttpUri(uri: String?): Boolean {
        val u = uri?.trim() ?: return false
        return u.startsWith("http://", ignoreCase = true) ||
            u.startsWith("https://", ignoreCase = true)
    }

    /**
     * Checks whether the system has an active network interface capable of internet traffic.
     * Deliberately avoids requiring NET_CAPABILITY_VALIDATED because emulators, VPNs, and
     * networks where Google's captive-portal probe is blocked still have working connectivity.
     */
    fun isNetworkAvailable(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val net = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(net) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } else {
                @Suppress("DEPRECATION")
                cm.activeNetworkInfo?.isConnected == true
            }
        } catch (_: SecurityException) {
            true
        } catch (_: Exception) {
            true
        }
    }

    fun isHostRecentlyResolved(uri: String?): Boolean {
        if (!isRemoteHttpUri(uri)) return true
        val host = runCatching { URI(uri!!.trim()).host?.lowercase() }.getOrNull() ?: return false
        val cachedAt = resolvedHosts[host] ?: return false
        return System.currentTimeMillis() - cachedAt < HOST_CACHE_TTL_MS
    }

    private fun hasConfiguredProxy(parsedUri: URI): Boolean = runCatching {
        val proxies = ProxySelector.getDefault()?.select(parsedUri).orEmpty()
        proxies.any { it.type() != Proxy.Type.DIRECT }
    }.getOrDefault(false)

    suspend fun canReachRemoteUri(context: Context, uri: String?): Boolean {
        if (!isRemoteHttpUri(uri)) return true
        if (!isNetworkAvailable(context)) return false
        val parsed = runCatching { URI(uri!!.trim()) }.getOrNull() ?: return false
        val host = parsed.host?.lowercase()
        if (host.isNullOrBlank()) return false
        val now = System.currentTimeMillis()
        val cachedAt = resolvedHosts[host]
        if (cachedAt != null && now - cachedAt < HOST_CACHE_TTL_MS) {
            return true
        }
        if (hasConfiguredProxy(parsed)) {
            resolvedHosts[host] = now
            return true
        }
        val ok = withContext(Dispatchers.IO) {
            runCatching { InetAddress.getAllByName(host).isNotEmpty() }.getOrDefault(false)
        }
        if (ok) {
            resolvedHosts[host] = now
        } else {
            resolvedHosts.remove(host)
        }
        return ok
    }
}
