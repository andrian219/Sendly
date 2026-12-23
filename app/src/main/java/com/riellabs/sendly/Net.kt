package com.riellabs.sendly

// The magic trick: instead of hoping two phones find each other on some Wi-Fi (where LocalSend fails),
// the sending phone opens its OWN little 5 GHz network (a Wi-Fi Direct group). Your normal Wi-Fi stays on.
// iPhones and laptops join it like any Wi-Fi; another Sendly joins it as a Wi-Fi Direct client.
import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL

object NetUtil {
    const val GO_IP = "192.168.49.1"            // a Wi-Fi Direct group owner is always here
    const val PORT = 8080
    fun ipv4(): List<Pair<String, String>> = try {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { n -> n.inetAddresses.toList().filterIsInstance<Inet4Address>().map { it.hostAddress!! to n.name } }
    } catch (_: Exception) { emptyList() }
    /** this phone's address on the normal Wi-Fi (or hotspot / cable), never the drop network's */
    fun lanIp(): String? = ipv4().firstOrNull { (ip, n) -> (n.startsWith("wlan") || n.startsWith("swlan") || n.startsWith("ap") || n.startsWith("eth")) && !ip.startsWith("192.168.49.") }?.first
    fun deviceName(c: Context): String =
        (Settings.Global.getString(c.contentResolver, "device_name") ?: Build.MODEL ?: "Phone").trim().ifBlank { "Phone" }
    fun open(net: Network?, url: String, timeoutMs: Int = 8000): HttpURLConnection =
        ((net?.openConnection(URL(url)) ?: URL(url).openConnection()) as HttpURLConnection).apply {
            connectTimeout = timeoutMs; readTimeout = 20000; useCaches = false
        }
}

/** Opens this phone's own network. 5 GHz when the phone allows it, else whatever band works. */
@SuppressLint("MissingPermission")
class Host(private val c: Context) {
    companion object {   // old-phone mode: open the drop on 2.4 GHz so phones/laptops without 5 GHz can see it
        private fun p(c: Context) = c.getSharedPreferences("net", Context.MODE_PRIVATE)
        fun oldPhones(c: Context) = p(c).getBoolean("oldPhones", false)
        fun setOldPhones(c: Context, on: Boolean) = p(c).edit().putBoolean("oldPhones", on).apply()
    }
    private val m = c.getSystemService(WifiP2pManager::class.java)
    private val ch = m.initialize(c, Looper.getMainLooper(), null)
    private val h = Handler(Looper.getMainLooper())
    @Volatile private var stopped = false

    fun start(done: (Hub.Net?, String?) -> Unit) {
        val name = NetUtil.deviceName(c).replace(Regex("[^A-Za-z0-9 '._-]"), "").take(14).trim().ifBlank { "Phone" }
        val ab = "abcdefghjkmnpqrstuvwxyz"
        val ssid = "DIRECT-" + ab.random() + ab.random() + "-Sendly $name"
        val pass = (1..10).map { "abcdefghjkmnpqrstuvwxyz23456789".random() }.joinToString("")
        fun create(band: Int, triesLeft: Int) {
            if (stopped) return
            val cfg = WifiP2pConfig.Builder().setNetworkName(ssid).setPassphrase(pass).setGroupOperatingBand(band).build()
            m.createGroup(ch, cfg, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { h.postDelayed({ info(ssid, pass, 8, done) }, 700) }
                override fun onFailure(reason: Int) {
                    if (stopped) return
                    when {
                        // 5 GHz first, twice: a busy radio (home Wi-Fi still on) often refuses once, then accepts.
                        // Only after that fall back to AUTO, which may land on slow 2.4 GHz.
                        band != WifiP2pConfig.GROUP_OWNER_BAND_AUTO && triesLeft > 0 -> { m.removeGroup(ch, null); h.postDelayed({ create(band, triesLeft - 1) }, 1500) }
                        band == WifiP2pConfig.GROUP_OWNER_BAND_5GHZ -> { m.removeGroup(ch, null); h.postDelayed({ create(WifiP2pConfig.GROUP_OWNER_BAND_AUTO, 2) }, 1500) }
                        triesLeft > 0 -> { m.removeGroup(ch, null); h.postDelayed({ create(band, triesLeft - 1) }, 1500) }
                        else -> done(null, if (reason == WifiP2pManager.BUSY) "Wi-Fi is busy. Is the phone's hotspot on? Turn it off and try again."
                            else "Couldn't open the Sendly network (code $reason). Is Wi-Fi switched on?")
                    }
                }
            })
        }
        m.removeGroup(ch, null)
        if (Build.VERSION.SDK_INT < 29) {   // Android 8-9: grup cara lama, nama+sandi dibuat Android, dibaca dari info grup
            h.postDelayed({ if (!stopped) m.createGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { h.postDelayed({ info(ssid, pass, 12, done) }, 700) }
                override fun onFailure(reason: Int) { if (!stopped) done(null, "Tidak bisa membuka jaringan Sendly (kode $reason). Wi-Fi menyala?") }
            }) }, 600)
            return
        }
        h.postDelayed({ if (!stopped) create(if (oldPhones(c)) WifiP2pConfig.GROUP_OWNER_BAND_2GHZ else WifiP2pConfig.GROUP_OWNER_BAND_5GHZ, 2) }, 600)
    }

    private fun info(ssid: String, pass: String, tries: Int, done: (Hub.Net?, String?) -> Unit) {
        if (stopped) return
        m.requestGroupInfo(ch) { g ->
            val ip = NetUtil.ipv4().firstOrNull { it.second.startsWith("p2p") }?.first
            if (g != null && ip != null) done(Hub.Net(g.networkName ?: ssid, g.passphrase ?: pass, if (Build.VERSION.SDK_INT >= 29) g.frequency else 0, ip, NetUtil.PORT), null)
            else if (tries > 0) h.postDelayed({ info(ssid, pass, tries - 1, done) }, 600)
            else done(null, "The Sendly network didn't come up. Try again.")
        }
    }

    fun stop() { stopped = true; try { m.removeGroup(ch, null) } catch (_: Exception) {}; try { if (Build.VERSION.SDK_INT >= 27) ch.close() } catch (_: Exception) {} }
}

/** Joins someone else's drop network. First as a Wi-Fi Direct client (keeps your normal Wi-Fi on);
 *  if that fails, as a normal Wi-Fi network (Android asks you once to allow it). */
@SuppressLint("MissingPermission")
class Join(private val c: Context) {
    private val t00 = System.currentTimeMillis()
    private fun log(m: String) { if (BuildConfig.DEBUG) try { java.io.File(c.filesDir, "join.log").appendText("${(System.currentTimeMillis() - t00) / 100 / 10.0}s $m\n") } catch (_: Exception) {} }
    private val m = c.getSystemService(WifiP2pManager::class.java)
    private val ch = m.initialize(c, Looper.getMainLooper(), null)
    private val cm = c.getSystemService(ConnectivityManager::class.java)
    private val h = Handler(Looper.getMainLooper())
    private var cb: ConnectivityManager.NetworkCallback? = null
    @Volatile private var over = false
    @Volatile var network: Network? = null      // null = reached over Wi-Fi Direct (plain sockets work)

    fun go(ssid: String, pass: String, done: (Boolean, String?) -> Unit) {
        var finished = false
        fun end(ok: Boolean, why: String?) { if (!finished) { finished = true; done(ok, why) } }
        if (Build.VERSION.SDK_INT < 29) { legacyJoin(ssid, pass, ::end); return }   // Android 8-9: sambung wifi grup cara lama
        // Speed first: join as ordinary Wi-Fi through Android's official permission dialog.
        // The home Wi-Fi drops while receiving (full radio for the transfer) and returns afterwards.
        // Wi-Fi Direct client mode keeps home Wi-Fi on and shares the radio, so it is only the fallback.
        plain(ssid, pass) { ok, why -> if (ok) end(true, null) else if (!over) p2pJoin(ssid, pass, ::end) else end(false, why) }
    }

    private fun p2pJoin(ssid: String, pass: String, end: (Boolean, String?) -> Unit) {
        var finished = false
        fun end2(ok: Boolean, why: String?) { if (!finished) { finished = true; end(ok, why) } }
        val cfg = WifiP2pConfig.Builder().setNetworkName(ssid).setPassphrase(pass).build()
        m.cancelConnect(ch, null); m.removeGroup(ch, null)
        h.postDelayed({
            m.connect(ch, cfg, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { log("p2p connect accepted") }
                override fun onFailure(reason: Int) { log("p2p connect failed $reason"); if (!over) end2(false, "Tidak dapat menyambung ke pengirim. Dekatkan kedua perangkat, lalu pindai lagi.") }
            })
            val start = System.currentTimeMillis()
            fun poll() {
                if (over || finished) return
                Thread {
                    val ok = reachable(null); log("p2p reach $ok")
                    h.post {
                        when {
                            ok -> end2(true, null)
                            System.currentTimeMillis() - start > 16000 -> {   // leave the half-joined Wi-Fi Direct group first: two links on 192.168.49.x
                                m.cancelConnect(ch, null); m.removeGroup(ch, null)   //  (Android 16 keeps a dead p2p0) and nothing gets through
                                h.postDelayed({ end2(false, "Tidak dapat menyambung ke pengirim. Dekatkan kedua perangkat, lalu pindai lagi.") }, 1500) }
                            else -> h.postDelayed({ poll() }, 900)
                        }
                    }
                }.start()
            }
            h.postDelayed({ poll() }, 1500)
        }, 500)
    }

    private var plainTried = false
    /** A quick look first: if a fresh scan can't see the drop, say so now instead of making Android search for a
     *  minute (and then show its own "the application cancelled" box). If the scan can't be trusted, Android searches. */
    @Suppress("DEPRECATION")
    private fun plain(ssid: String, pass: String, end: (Boolean, String?) -> Unit) {
        if (plainTried || over) return
        plainTried = true
        val wm = c.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)
        val asked = System.currentTimeMillis()
        val scanStarted = try { wm.startScan() } catch (_: Exception) { false }
        if (!scanStarted) { plainJoin(ssid, pass, end); return }
        h.postDelayed({
            if (over) return@postDelayed
            val res = try { wm.scanResults } catch (_: Exception) { null }.orEmpty()
            val now = android.os.SystemClock.elapsedRealtime()
            val fresh = res.filter { now - it.timestamp / 1000 < 30000 }   // seen in the last 30 s
            val seen = fresh.any { it.SSID == ssid || (Build.VERSION.SDK_INT >= 33 && it.wifiSsid?.toString()?.trim('"') == ssid) }
            log("scan ${res.size} results, ${fresh.size} fresh, drop seen $seen (${System.currentTimeMillis() - asked} ms)")
            if (!seen && fresh.size >= 2) end(false, "Can't find the sender. Is Sendly still open on the other phone? Move closer and scan again.")
            else plainJoin(ssid, pass, end)
        }, 4000)
    }

    private fun plainJoin(ssid: String, pass: String, end: (Boolean, String?) -> Unit) {
        if (Build.VERSION.SDK_INT < 29) { legacyJoin(ssid, pass, end); return }
        log("plain start")
        val spec = WifiNetworkSpecifier.Builder().setSsid(ssid).setWpa2Passphrase(pass).build()
        val req = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).setNetworkSpecifier(spec).build()
        var plainDone = false
        fun fail(why: String) { if (plainDone) return; plainDone = true
            cb?.let { try { cm.unregisterNetworkCallback(it) } catch (_: Exception) {} }; cb = null; end(false, why) }
        val k = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(n: Network) { network = n; if (plainDone) return
                log("plain available ${cm.getLinkProperties(n)?.linkAddresses}")
                Thread { val t0 = System.currentTimeMillis(); var ok = reachable(n)
                    while (!ok && !over && System.currentTimeMillis() - t0 < 15000) { Thread.sleep(1000); ok = reachable(n) }
                    h.post { if (plainDone) return@post; if (ok) { plainDone = true; network = n; end(true, null) } else fail("Joined, but the sender didn't answer.") } }.start() }
            override fun onUnavailable() { log("plain unavailable"); h.post { fail("Couldn't join the sender. Move closer and scan again.") } }
        }
        cb = k
        cm.requestNetwork(req, k)   // no timeout of ours: cutting Android off makes it show "the application cancelled"
    }


    private var legacyId = -1
    /** Android 8-9 receiver: join the sender's group as ordinary Wi-Fi (WifiConfiguration),
     *  wait for DHCP, bind this process to that network so sockets don't wander to mobile data. */
    @Suppress("DEPRECATION")
    private fun legacyJoin(ssid: String, pass: String, end: (Boolean, String?) -> Unit) {
        log("legacy join $ssid")
        val wm = c.applicationContext.getSystemService(WifiManager::class.java)
        if (wm == null || !wm.isWifiEnabled) { end(false, "Wi-Fi mati. Nyalakan Wi-Fi lalu pindai lagi."); return }
        val conf = WifiConfiguration().apply {
            SSID = "\"$ssid\""
            preSharedKey = "\"$pass\""
            allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK)
        }
        legacyId = wm.addNetwork(conf)
        if (legacyId < 0) legacyId = wm.configuredNetworks?.firstOrNull { it.SSID == "\"$ssid\"" }?.networkId ?: -1
        if (legacyId < 0) { end(false, "Tidak bisa menyimpan jaringan pengirim. Coba pindai lagi."); return }
        wm.disconnect(); wm.enableNetwork(legacyId, true); wm.reconnect()
        val start = System.currentTimeMillis()
        fun poll() {
            if (over) return
            Thread {
                val info = try { wm.connectionInfo } catch (_: Exception) { null }
                val dhcp = try { wm.dhcpInfo } catch (_: Exception) { null }
                val joined = info?.ssid?.trim('"') == ssid && (dhcp?.ipAddress ?: 0) != 0
                var ok = false
                if (joined) {
                    // bind to the wifi network so plain sockets use the group, not mobile data
                    val n = cm.allNetworks.firstOrNull { net ->
                        cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true &&
                        cm.getLinkProperties(net)?.linkAddresses?.any { it.address.hostAddress?.startsWith("192.168.49.") == true } == true
                    }
                    if (n != null) { try { cm.bindProcessToNetwork(n) } catch (_: Exception) {}; network = n }
                    ok = reachable(n) || reachable(null)
                }
                log("legacy joined=$joined ok=$ok")
                h.post {
                    when {
                        ok -> end(true, null)
                        System.currentTimeMillis() - start > 45000 ->
                            end(false, "Tidak tersambung ke jaringan pengirim. Dekatkan kedua HP, pastikan layar QR pengirim masih terbuka, lalu pindai lagi.")
                        else -> h.postDelayed({ poll() }, 1200)
                    }
                }
            }.start()
        }
        h.postDelayed({ poll() }, 1500)
    }

    private fun reachable(n: Network?) = try {
        NetUtil.open(n, "http://${NetUtil.GO_IP}:${NetUtil.PORT}/api/info", 1500).run { val ok = responseCode == 200; disconnect(); ok }
    } catch (e: Exception) { log("reach ${if (n == null) "p2p" else "net"} failed: ${e.javaClass.simpleName} ${e.message?.take(90)}"); false }

    fun leave() {
        over = true
        try { cm.bindProcessToNetwork(null) } catch (_: Exception) {}
        if (legacyId >= 0) try { c.applicationContext.getSystemService(WifiManager::class.java)?.removeNetwork(legacyId) } catch (_: Exception) {}
        cb?.let { try { cm.unregisterNetworkCallback(it) } catch (_: Exception) {} }; cb = null
        try { m.cancelConnect(ch, null); m.removeGroup(ch, null) } catch (_: Exception) {}
        h.postDelayed({ try { if (Build.VERSION.SDK_INT >= 27) ch.close() } catch (_: Exception) {} }, 800)
    }
}

/** A drop network left open when the app was killed (force-stop, update, reinstall): Android keeps the group up
 *  with nobody serving it. Closed on the next start, only if it's ours ("-Sendly " in the name) and no drop is running. */
@SuppressLint("MissingPermission")
object Leftover {
    private fun idle() = DropService.running == null && Hub.mode == ""
    fun close(c: Context) {
        if (!idle()) return
        try {
            val m = c.getSystemService(WifiP2pManager::class.java) ?: return
            val ch = m.initialize(c, Looper.getMainLooper(), null) ?: return
            m.requestGroupInfo(ch) { g ->
                if (g != null && g.isGroupOwner && g.networkName?.contains("-Sendly ") == true && idle())
                    m.removeGroup(ch, object : WifiP2pManager.ActionListener {
                        override fun onSuccess() { if (Build.VERSION.SDK_INT >= 27) ch.close() }
                        override fun onFailure(r: Int) { if (Build.VERSION.SDK_INT >= 27) ch.close() } })
                else if (Build.VERSION.SDK_INT >= 27) ch.close()
            }
        } catch (_: Exception) {}
    }
}

/** wakes the app right after an update or reinstall, so a leftover drop network closes without opening the app */
class ReplacedReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(c: Context, i: android.content.Intent) {
        val p = goAsync(); Leftover.close(c.applicationContext); Handler(Looper.getMainLooper()).postDelayed({ p.finish() }, 3000)
    }
}
