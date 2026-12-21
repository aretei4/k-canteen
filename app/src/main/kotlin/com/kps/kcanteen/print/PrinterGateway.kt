package com.kps.kcanteen.print

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.kps.kcanteen.model.PrinterConfig
import com.kps.kcanteen.model.PrinterType
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

/**
 * Sends bytes to the printer over Bluetooth SPP or raw TCP (port 9100).
 *
 * Every call opens a fresh connection and closes it. Thermal printers drop
 * idle sockets without telling anyone, and a bill that fails at 1 p.m.
 * because the socket went stale at noon is worse than a 400 ms reconnect.
 */
object PrinterGateway {

    private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private const val TCP_TIMEOUT_MS = 4000
    private const val DEFAULT_TCP_PORT = 9100

    sealed class Result {
        object Ok : Result()
        data class Failed(val message: String) : Result()
    }

    fun send(context: Context, cfg: PrinterConfig, payload: ByteArray): Result = when (cfg.type) {
        PrinterType.NONE -> Result.Failed("No printer set up. Add one in Settings.")
        PrinterType.BT -> sendBluetooth(context, cfg, payload)
        PrinterType.WIFI -> sendWifi(cfg, payload)
    }

    // ── Bluetooth ──────────────────────────────────────────────────────────

    @SuppressLint("MissingPermission")
    private fun sendBluetooth(context: Context, cfg: PrinterConfig, payload: ByteArray): Result {
        if (!hasBluetoothPermission(context)) {
            return Result.Failed(
                "K-Canteen is not allowed to use Bluetooth. " +
                    "Turn on Nearby devices for it in Android Settings, then print again."
            )
        }
        val adapter = BluetoothAdapter.getDefaultAdapter()
            ?: return Result.Failed("This phone has no Bluetooth.")
        if (!adapter.isEnabled) return Result.Failed("Turn Bluetooth on and try again.")

        val device: BluetoothDevice = try {
            adapter.getRemoteDevice(cfg.address)
        } catch (e: IllegalArgumentException) {
            return Result.Failed("Printer address looks wrong: ${cfg.address}")
        }

        var socket: BluetoothSocket? = null
        return try {
            // Scanning while connecting makes the handshake flaky, so stop it
            // first — but cancelDiscovery needs BLUETOOTH_SCAN on Android 12+,
            // and a missing scan permission must never fail a bill.
            if (hasScanPermission(context)) {
                try {
                    adapter.cancelDiscovery()
                } catch (ignored: SecurityException) {
                }
            }
            socket = device.createRfcommSocketToServiceRecord(SPP)
            socket.connect()
            writeChunked(socket.outputStream, payload)
            Result.Ok
        } catch (e: Exception) {
            Result.Failed(friendly(e, cfg.name.ifBlank { cfg.address }))
        } finally {
            try { socket?.close() } catch (ignored: Exception) { }
        }
    }

    /** BLUETOOTH_CONNECT: pairing list, opening the socket, printing. */
    fun hasBluetoothPermission(context: Context): Boolean =
        granted(context, android.Manifest.permission.BLUETOOTH_CONNECT)

    /** BLUETOOTH_SCAN: only needed to stop an in-flight discovery. */
    fun hasScanPermission(context: Context): Boolean =
        granted(context, android.Manifest.permission.BLUETOOTH_SCAN)

    /** Both are runtime permissions only from Android 12. */
    val runtimePermissions: Array<String>
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                android.Manifest.permission.BLUETOOTH_CONNECT,
                android.Manifest.permission.BLUETOOTH_SCAN
            )
        } else {
            emptyArray()
        }

    private fun granted(context: Context, permission: String): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, permission) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    @SuppressLint("MissingPermission")
    fun pairedPrinters(context: Context): List<Pair<String, String>> {
        if (!hasBluetoothPermission(context)) return emptyList()
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        return adapter.bondedDevices.orEmpty().map { it.name.orEmpty() to it.address }
    }

    // ── Wi-Fi / Ethernet ───────────────────────────────────────────────────

    private fun sendWifi(cfg: PrinterConfig, payload: ByteArray): Result {
        val (host, port) = splitHostPort(cfg.address)
        if (host.isBlank()) return Result.Failed("Printer IP is not set.")
        var socket: Socket? = null
        return try {
            socket = Socket()
            socket.connect(InetSocketAddress(host, port), TCP_TIMEOUT_MS)
            writeChunked(socket.getOutputStream(), payload)
            Result.Ok
        } catch (e: Exception) {
            Result.Failed(friendly(e, "$host:$port"))
        } finally {
            try { socket?.close() } catch (ignored: Exception) { }
        }
    }

    fun splitHostPort(address: String): Pair<String, Int> {
        val trimmed = address.trim()
        val idx = trimmed.lastIndexOf(':')
        if (idx <= 0) return trimmed to DEFAULT_TCP_PORT
        val port = trimmed.substring(idx + 1).toIntOrNull() ?: DEFAULT_TCP_PORT
        return trimmed.substring(0, idx) to port
    }

    /** Small writes with a breath between them; cheap printers lose big bursts. */
    private fun writeChunked(stream: OutputStream, payload: ByteArray) {
        val chunk = 512
        var offset = 0
        while (offset < payload.size) {
            val size = minOf(chunk, payload.size - offset)
            stream.write(payload, offset, size)
            stream.flush()
            offset += size
            if (offset < payload.size) Thread.sleep(16)
        }
        stream.flush()
        Thread.sleep(80)
    }

    private fun friendly(e: Exception, target: String): String {
        val reason = e.message.orEmpty()
        return when {
            reason.contains("timed out", true) -> "Printer $target did not answer. Is it on?"
            reason.contains("refused", true) -> "Printer $target refused the connection."
            reason.contains("socket", true) -> "Could not reach printer $target."
            reason.isBlank() -> "Could not print to $target."
            else -> "Printer $target: $reason"
        }
    }
}
