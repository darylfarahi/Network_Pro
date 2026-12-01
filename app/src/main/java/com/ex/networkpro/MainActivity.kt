package com.ex.networkpro

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.telephony.CellInfo
import android.telephony.SignalStrength
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.ex.networkpro.databinding.ActivityMainBinding
import com.ex.networkpro.databinding.ItemNeighborCellBinding
import com.ex.networkpro.model.CellInfoData
import com.ex.networkpro.model.SignalQuality
import com.ex.networkpro.model.SpeedTestResult
import com.ex.networkpro.model.TestPhase
import com.ex.networkpro.util.BandHelper
import com.ex.networkpro.util.SpeedTestEngine
import com.ex.networkpro.util.TelephonyHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var telephonyManager: TelephonyManager
    private var speedTestEngine: SpeedTestEngine? = null
    private var pollingJob: Job? = null
    private var lastSignalStrength: SignalStrength? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineLocationGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (fineLocationGranted) {
            refreshTelephonyData()
        } else {
            Toast.makeText(
                this,
                "Izin lokasi diperlukan untuk membaca band dan menara seluler.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 1. Edge-to-Edge setup (Layout tidak menutupi status bar dan navigation bar)
        enableEdgeToEdge()

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        telephonyManager = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager

        // 2. Terapkan WindowInsets agar status bar dan nav bar tidak menutupi layout
        setupWindowInsets()

        // 3. Setup navigasi tab
        setupBottomNavigation()

        // 4. Setup speed test engine
        setupSpeedTest()

        // 5. Setup tombol refresh
        binding.btnRefresh.setOnClickListener {
            refreshTelephonyData()
            Toast.makeText(this, "Memperbarui data jaringan...", Toast.LENGTH_SHORT).show()
        }

        // 6. Cek dan minta izin seluler
        checkPermissionsAndStart()

        // 7. Daftarkan callback telephony
        registerTelephonyCallbacks()
    }

    private fun setupWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val statusBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())

            // Atur padding atas pada topBar agar konten tidak tertutup status bar
            binding.topBar.setPadding(
                binding.topBar.paddingLeft,
                statusBars.top,
                binding.topBar.paddingRight,
                binding.topBar.paddingBottom
            )

            // Atur padding bawah pada bottomNav agar navigasi tab tidak tertutup navigation bar / gesture pill
            binding.bottomNav.setPadding(
                binding.bottomNav.paddingLeft,
                binding.bottomNav.paddingTop,
                binding.bottomNav.paddingRight,
                navBars.bottom
            )

            insets
        }
    }

    private fun setupBottomNavigation() {
        binding.bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_signal -> {
                    binding.tabSignal.root.visibility = View.VISIBLE
                    binding.tabBand.root.visibility = View.GONE
                    binding.tabSpeed.root.visibility = View.GONE
                    true
                }
                R.id.nav_band -> {
                    binding.tabSignal.root.visibility = View.GONE
                    binding.tabBand.root.visibility = View.VISIBLE
                    binding.tabSpeed.root.visibility = View.GONE
                    true
                }
                R.id.nav_speed -> {
                    binding.tabSignal.root.visibility = View.GONE
                    binding.tabBand.root.visibility = View.GONE
                    binding.tabSpeed.root.visibility = View.VISIBLE
                    true
                }
                else -> false
            }
        }
    }

    private fun setupSpeedTest() {
        speedTestEngine = SpeedTestEngine(lifecycleScope) { result ->
            updateSpeedTestUi(result)
        }

        binding.tabSpeed.btnStartSpeedTest.setOnClickListener {
            val engine = speedTestEngine ?: return@setOnClickListener
            if (engine.isRunning()) {
                engine.stop()
            } else {
                engine.start()
            }
        }
    }

    private fun updateSpeedTestUi(result: SpeedTestResult) {
        val speedBinding = binding.tabSpeed

        speedBinding.btnStartSpeedTest.text = if (result.isRunning) "Batalkan Test" else "Mulai Speed Test"
        val btnColor = if (result.isRunning) R.color.signal_poor else R.color.primary
        speedBinding.btnStartSpeedTest.backgroundTintList = ColorStateList.valueOf(
            ContextCompat.getColor(this, btnColor)
        )

        speedBinding.progressSpeedTest.progress = result.progressPercent
        speedBinding.tvSpeedStatusMessage.text = result.statusMessage

        when (result.phase) {
            TestPhase.PING -> {
                speedBinding.tvSpeedPhaseLabel.text = "LATENSI"
                speedBinding.tvLiveSpeedValue.text = String.format(Locale.US, "%.0f", result.pingMs)
            }
            TestPhase.DOWNLOAD -> {
                speedBinding.tvSpeedPhaseLabel.text = "UNDUH (DOWNLOAD)"
                speedBinding.tvLiveSpeedValue.text = String.format(Locale.US, "%.2f", result.downloadSpeedMbps)
            }
            TestPhase.UPLOAD -> {
                speedBinding.tvSpeedPhaseLabel.text = "UNGGAH (UPLOAD)"
                speedBinding.tvLiveSpeedValue.text = String.format(Locale.US, "%.2f", result.uploadSpeedMbps)
            }
            TestPhase.COMPLETED -> {
                speedBinding.tvSpeedPhaseLabel.text = "SELESAI"
                speedBinding.tvLiveSpeedValue.text = String.format(Locale.US, "%.2f", result.downloadSpeedMbps)
            }
            TestPhase.ERROR -> {
                speedBinding.tvSpeedPhaseLabel.text = "GAGAL"
                speedBinding.tvLiveSpeedValue.text = "0.00"
            }
            TestPhase.IDLE -> {
                speedBinding.tvSpeedPhaseLabel.text = "INTERNET"
                speedBinding.tvLiveSpeedValue.text = "0.00"
            }
        }

        speedBinding.tvResultPing.text = if (result.pingMs > 0) "${result.pingMs.toInt()} ms" else "-- ms"
        speedBinding.tvResultJitter.text = if (result.jitterMs > 0) "Jitter: ${String.format(Locale.US, "%.1f", result.jitterMs)} ms" else "Jitter: -- ms"
        speedBinding.tvResultDownload.text = if (result.downloadSpeedMbps > 0) "${String.format(Locale.US, "%.2f", result.downloadSpeedMbps)} Mbps" else "-- Mbps"
        speedBinding.tvResultUpload.text = if (result.uploadSpeedMbps > 0) "${String.format(Locale.US, "%.2f", result.uploadSpeedMbps)} Mbps" else "-- Mbps"
    }

    private fun checkPermissionsAndStart() {
        val fineLocation = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val readPhoneState = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE)

        if (fineLocation == PackageManager.PERMISSION_GRANTED) {
            refreshTelephonyData()
        } else {
            val permissions = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
            if (readPhoneState != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.READ_PHONE_STATE)
            }
            permissionLauncher.launch(permissions.toTypedArray())
        }
    }

    private fun registerTelephonyCallbacks() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                telephonyManager.registerTelephonyCallback(
                    mainExecutor,
                    object : TelephonyCallback(), TelephonyCallback.SignalStrengthsListener, TelephonyCallback.CellInfoListener {
                        override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
                            lastSignalStrength = signalStrength
                            refreshTelephonyData()
                        }

                        override fun onCellInfoChanged(cellInfo: MutableList<CellInfo>) {
                            refreshTelephonyData()
                        }
                    }
                )
            } catch (_: SecurityException) {}
        }
    }

    override fun onResume() {
        super.onResume()
        startPeriodicPolling()
        refreshTelephonyData()
    }

    override fun onPause() {
        super.onPause()
        stopPeriodicPolling()
    }

    private fun startPeriodicPolling() {
        pollingJob?.cancel()
        pollingJob = lifecycleScope.launch {
            while (isActive) {
                refreshTelephonyData()
                delay(3000)
            }
        }
    }

    private fun stopPeriodicPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    private fun refreshTelephonyData() {
        val operator = TelephonyHelper.getOperatorName(this, telephonyManager)
        val techType = TelephonyHelper.getNetworkTypeName(this, telephonyManager)

        val cellList = TelephonyHelper.extractAllCells(telephonyManager)
        val servingCell = cellList.firstOrNull { it.isServing } ?: cellList.firstOrNull()
        val neighborCells = cellList.filter { (!it.isServing) && (it != servingCell) }

        // Header Top Bar
        binding.tvHeaderSubtitle.text = "$operator • $techType"

        // 1. Tab Sinyal (RSRP, RSRQ, SINR, RSSI, ASU)
        updateSignalTab(operator, techType, servingCell)

        // 2. Tab LTE / 5G Band (Sedang Digunakan & Tersedia)
        updateBandTab(operator, techType, servingCell, neighborCells)
    }

    private fun updateSignalTab(
        operator: String,
        techType: String,
        servingCell: CellInfoData?
    ) {
        val signalTab = binding.tabSignal

        signalTab.tvSignalSummaryOperator.text = operator
        signalTab.tvSignalSummaryTech.text = "Tipe Jaringan: $techType"
        signalTab.tvSignalSummaryBand.text = servingCell?.bandName ?: "Frekuensi tidak terdeteksi"

        val metrics = TelephonyHelper.buildSignalMetrics(servingCell, lastSignalStrength)

        // Cari kualitas keseluruhan (berdasarkan RSRP jika ada)
        val overallQuality = metrics.firstOrNull { it.key == "RSRP" }?.quality
            ?: metrics.firstOrNull { it.quality != SignalQuality.UNKNOWN }?.quality
            ?: SignalQuality.UNKNOWN

        applyQualityBadge(signalTab.tvOverallQualityBadge, overallQuality)

        // Terapkan masing-masing metrik
        metrics.forEach { metric ->
            when (metric.key) {
                "RSRP" -> {
                    signalTab.tvRsrpValue.text = metric.valueStr
                    applyQualityBadge(signalTab.badgeRsrp, metric.quality)
                    signalTab.progressRsrp.progress = metric.progressPercent
                    signalTab.progressRsrp.setIndicatorColor(ContextCompat.getColor(this, metric.quality.colorRes))
                }
                "RSRQ" -> {
                    signalTab.tvRsrqValue.text = metric.valueStr
                    applyQualityBadge(signalTab.badgeRsrq, metric.quality)
                    signalTab.progressRsrq.progress = metric.progressPercent
                    signalTab.progressRsrq.setIndicatorColor(ContextCompat.getColor(this, metric.quality.colorRes))
                }
                "SINR" -> {
                    signalTab.tvSinrValue.text = metric.valueStr
                    applyQualityBadge(signalTab.badgeSinr, metric.quality)
                    signalTab.progressSinr.progress = metric.progressPercent
                    signalTab.progressSinr.setIndicatorColor(ContextCompat.getColor(this, metric.quality.colorRes))
                }
                "RSSI" -> {
                    signalTab.tvRssiValue.text = metric.valueStr
                    applyQualityBadge(signalTab.badgeRssi, metric.quality)
                    signalTab.progressRssi.progress = metric.progressPercent
                    signalTab.progressRssi.setIndicatorColor(ContextCompat.getColor(this, metric.quality.colorRes))
                }
                "ASU" -> {
                    signalTab.tvAsuValue.text = metric.valueStr
                    applyQualityBadge(signalTab.badgeAsu, metric.quality)
                    signalTab.progressAsu.progress = metric.progressPercent
                    signalTab.progressAsu.setIndicatorColor(ContextCompat.getColor(this, metric.quality.colorRes))
                }
            }
        }
    }

    private fun updateBandTab(
        operator: String,
        techType: String,
        servingCell: CellInfoData?,
        neighborCells: List<CellInfoData>
    ) {
        val bandTab = binding.tabBand

        if (servingCell != null) {
            bandTab.tvServingRatBadge.text = servingCell.ratType
            bandTab.tvServingStatus.text = if (servingCell.isServing) "Terkoneksi Aktif" else "Terdeteksi Utama"
            bandTab.tvServingDbm.text = "${servingCell.signalDbm} dBm"
            bandTab.tvServingBandName.text = servingCell.bandName
            bandTab.tvServingOperator.text = "Operator: ${if (servingCell.operatorName.isNotBlank()) servingCell.operatorName else operator}"

            bandTab.tvServingChannel.text = if (servingCell.earfcnOrArfcn > 0) "${servingCell.earfcnOrArfcn}" else "-"
            bandTab.tvServingPci.text = if (servingCell.pci in 0..1007) "${servingCell.pci}" else "-"
            bandTab.tvServingCellId.text = if (servingCell.cellId > 0) "${servingCell.cellId}" else "-"
            bandTab.tvServingTac.text = if (servingCell.tac > 0) "${servingCell.tac}" else "-"

            if (servingCell.bandwidthKhz != null && servingCell.bandwidthKhz > 0) {
                bandTab.containerBandwidth.visibility = View.VISIBLE
                val mhz = servingCell.bandwidthKhz / 1000.0
                bandTab.tvServingBandwidth.text = "${String.format(Locale.US, "%.1f", mhz)} MHz"
            } else {
                bandTab.containerBandwidth.visibility = View.GONE
            }
        } else {
            bandTab.tvServingRatBadge.text = techType
            bandTab.tvServingBandName.text = "Mendeteksi Cell Info..."
            bandTab.tvServingOperator.text = "Operator: $operator"
            bandTab.tvServingChannel.text = "-"
            bandTab.tvServingPci.text = "-"
            bandTab.tvServingCellId.text = "-"
            bandTab.tvServingTac.text = "-"
            bandTab.containerBandwidth.visibility = View.GONE
        }

        // Tampilkan Menara / Band Sekitar yang Tersedia
        bandTab.containerNeighborCells.removeAllViews()

        if (neighborCells.isEmpty()) {
            bandTab.cardNoNeighbors.visibility = View.VISIBLE
            bandTab.containerNeighborCells.addView(bandTab.cardNoNeighbors)
        } else {
            bandTab.cardNoNeighbors.visibility = View.GONE
            neighborCells.forEach { neighbor ->
                val itemBinding = ItemNeighborCellBinding.inflate(layoutInflater, bandTab.containerNeighborCells, false)
                itemBinding.tvNeighborRat.text = neighbor.ratType
                itemBinding.tvNeighborBand.text = neighbor.bandName
                itemBinding.tvNeighborDbm.text = "${neighbor.signalDbm} dBm"

                val quality = BandHelper.evalRsrp(neighbor.rsrp ?: neighbor.signalDbm)
                itemBinding.tvNeighborDbm.setTextColor(ContextCompat.getColor(this, quality.colorRes))

                itemBinding.tvNeighborChannel.text = "CH: ${neighbor.earfcnOrArfcn}"
                itemBinding.tvNeighborPci.text = "PCI: ${if (neighbor.pci >= 0) neighbor.pci else "-"}"
                itemBinding.tvNeighborTac.text = if (neighbor.tac > 0) "TAC: ${neighbor.tac}" else ""

                bandTab.containerNeighborCells.addView(itemBinding.root)
            }
        }
    }

    private fun applyQualityBadge(badge: TextView, quality: SignalQuality) {
        badge.text = quality.label
        badge.setTextColor(ContextCompat.getColor(this, quality.colorRes))
        badge.backgroundTintList = ColorStateList.valueOf(
            ContextCompat.getColor(this, quality.bgRes)
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        speedTestEngine?.stop()
        stopPeriodicPolling()
    }
}
