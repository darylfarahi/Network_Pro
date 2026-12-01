package com.ex.networkpro.model

import androidx.annotation.ColorRes
import com.ex.networkpro.R

enum class SignalQuality(val label: String, @ColorRes val colorRes: Int, @ColorRes val bgRes: Int) {
    GOOD("Bagus", R.color.signal_good, R.color.signal_good_bg),
    MODERATE("Sedang", R.color.signal_moderate, R.color.signal_moderate_bg),
    POOR("Buruk", R.color.signal_poor, R.color.signal_poor_bg),
    UNKNOWN("N/A", R.color.text_muted, R.color.surface_dark)
}

data class SignalMetric(
    val key: String,
    val name: String,
    val fullName: String,
    val valueStr: String,
    val rawValue: Number?,
    val unit: String,
    val quality: SignalQuality,
    val referenceStandard: String,
    val progressPercent: Int
)

data class CellInfoData(
    val isServing: Boolean,
    val ratType: String,
    val bandName: String,
    val earfcnOrArfcn: Int,
    val pci: Int,
    val cellId: Long,
    val tac: Int,
    val operatorName: String,
    val signalDbm: Int,
    val rsrp: Int?,
    val rsrq: Int?,
    val sinr: Double?,
    val rssi: Int?,
    val asu: Int?,
    val bandwidthKhz: Int?
)

enum class TestPhase(val displayName: String) {
    IDLE("Siap"),
    PING("Mengukur Latensi & Jitter..."),
    DOWNLOAD("Mengukur Kecepatan Unduh..."),
    UPLOAD("Mengukur Kecepatan Unggah..."),
    COMPLETED("Pengujian Selesai"),
    ERROR("Pengujian Gagal")
}

data class SpeedTestResult(
    val isRunning: Boolean = false,
    val phase: TestPhase = TestPhase.IDLE,
    val pingMs: Double = 0.0,
    val jitterMs: Double = 0.0,
    val downloadSpeedMbps: Double = 0.0,
    val uploadSpeedMbps: Double = 0.0,
    val progressPercent: Int = 0,
    val statusMessage: String = "Tekan 'Mulai Test' untuk menguji kecepatan.",
    val errorMessage: String? = null
)
