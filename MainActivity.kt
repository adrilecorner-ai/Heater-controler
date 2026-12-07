package com.example.heatercontrol

import android.Manifest
import android.app.Activity
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.ParcelUuid
import android.view.Gravity
import android.widget.*
import java.util.UUID

class MainActivity : Activity() {
    private val targetName = "UAF028"
    private val serviceUuid = UUID.fromString("0000feb0-0000-1000-8000-00805f9b34fb")
    private val notifyUuid = UUID.fromString("0000ffb2-0000-1000-8000-00805f9b34fb")
    private lateinit var status: TextView
    private lateinit var log: TextView
    private lateinit var scanner: BluetoothLeScanner
    private var gatt: BluetoothGatt? = null
    private var scanning = false

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.device.name ?: result.scanRecord?.deviceName ?: "Unknown"
            if (name == targetName) {
                stopScan()
                runOnUiThread { status.text = "UAF028 ملا — کنیکٹ ہو رہا ہے…" }
                if (hasConnectPermission()) {
                    gatt = result.device.connectGatt(this@MainActivity, false, gattCallback)
                }
            }
        }
        override fun onScanFailed(errorCode: Int) {
            runOnUiThread { status.text = "Scan ناکام: $errorCode" }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, statusCode: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                runOnUiThread { status.text = "UAF028 سے کنیکٹ ہو گیا — سروسز تلاش ہو رہی ہیں" }
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                runOnUiThread { status.text = "کنکشن ختم ہو گیا" }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
            val svc = g.getService(serviceUuid)
            val chars = svc?.characteristics?.joinToString("\n") { it.uuid.toString() } ?: "FEB0 سروس نہیں ملی"
            runOnUiThread { log.text = "ہیٹر سروس / خصوصیات:\n$chars\n\nفی الحال کوئی کنٹرول کمانڈ نہیں بھیجی جاتی۔" }
            val ch = svc?.getCharacteristic(notifyUuid)
            if (ch != null && ch.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) {
                if (Build.VERSION.SDK_INT >= 33) {
                    g.setCharacteristicNotification(ch, true)
                    val cccd = ch.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
                    if (cccd != null) {
                        g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    }
                } else {
                    @Suppress("DEPRECATION")
                    g.setCharacteristicNotification(ch, true)
                    @Suppress("DEPRECATION")
                    ch.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))?.let {
                        @Suppress("DEPRECATION")
                        it.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        g.writeDescriptor(it)
                    }
                }
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            runOnUiThread { log.append("\nموصولہ ڈیٹا: " + value.joinToString(" ") { "%02X".format(it) }) }
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            characteristic.value?.let { value ->
                runOnUiThread { log.append("\nموصولہ ڈیٹا: " + value.joinToString(" ") { "%02X".format(it) }) }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 36, 28, 28)
            gravity = Gravity.TOP
        }
        layout.addView(TextView(this).apply { text = "Heater Control"; textSize = 26f })
        status = TextView(this).apply { text = "UAF028 تلاش کرنے کے لیے Scan دبائیں"; textSize = 17f; setPadding(0, 24, 0, 20) }
        layout.addView(status)
        layout.addView(Button(this).apply { text = "UAF028 تلاش کریں"; setOnClickListener { beginScan() } })
        layout.addView(Button(this).apply { text = "Disconnect"; setOnClickListener { gatt?.disconnect(); gatt?.close(); gatt = null; status.text = "منقطع" } })
        log = TextView(this).apply { text = "کنکشن کی تفصیلات یہاں آئیں گی"; textSize = 14f; setPadding(0, 24, 0, 0) }
        layout.addView(log)
        layout.addView(TextView(this).apply {
            text = "\nحفاظتی نوٹ: یہ ابتدائی BLE ٹیسٹر ہے۔ ہیٹر کو ON/OFF یا حرارت کی کمانڈ نہیں بھیجتا، کیونکہ اصل پروٹوکول ابھی تصدیق شدہ نہیں۔"
            textSize = 13f
        })
        setContentView(ScrollView(this).apply { addView(layout) })
        requestNeededPermissions()
    }

    private fun requestNeededPermissions() {
        val perms = if (Build.VERSION.SDK_INT >= 31)
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing = perms.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 7)
    }

    private fun hasConnectPermission() =
        Build.VERSION.SDK_INT < 31 || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun beginScan() {
        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = manager.adapter
        if (adapter == null || !adapter.isEnabled) { status.text = "موبائل Bluetooth آن کریں"; return }
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
            status.text = "Nearby devices کی اجازت دیں"; requestNeededPermissions(); return
        }
        scanner = adapter.bluetoothLeScanner
        status.text = "UAF028 تلاش ہو رہا ہے…"
        scanning = true
        scanner.startScan(scanCallback)
        status.postDelayed({ if (scanning) { stopScan(); status.text = "UAF028 نہیں ملا — ہیٹر آن رکھ کر دوبارہ کوشش کریں" } }, 12000)
    }

    private fun stopScan() {
        if (scanning) {
            try { scanner.stopScan(scanCallback) } catch (_: SecurityException) {}
            scanning = false
        }
    }

    override fun onDestroy() {
        stopScan()
        gatt?.close()
        super.onDestroy()
    }
}
