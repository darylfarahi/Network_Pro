package com.ex.networkpro.util

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellIdentityNr
import android.telephony.SignalStrength
import android.telephony.TelephonyManager
import com.ex.networkpro.model.CellInfoData
import com.ex.networkpro.model.SignalMetric
import com.ex.networkpro.model.SignalQuality
import java.lang.reflect.Method
import java.util.Locale

object TelephonyHelper {

    fun getOperatorName(context: Context, telephonyManager: TelephonyManager): String {
        val simOp = telephonyManager.simOperatorName
        val netOp = telephonyManager.networkOperatorName
        return when {
            netOp.isNotBlank() -> netOp
            simOp.isNotBlank() -> simOp
            else -> "Seluler Terhubung"
        }
    }

    @SuppressLint("MissingPermission")
    fun getNetworkTypeName(context: Context, telephonyManager: TelephonyManager): String {
        return try {
            val networkType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                telephonyManager.dataNetworkType
            } else {
                @Suppress("DEPRECATION")
                telephonyManager.networkType
            }
            when (networkType) {
                TelephonyManager.NETWORK_TYPE_NR -> "5G NR"
                TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
                TelephonyManager.NETWORK_TYPE_HSPAP,
                TelephonyManager.NETWORK_TYPE_HSPA,
                TelephonyManager.NETWORK_TYPE_UMTS -> "3G HSPA/UMTS"
                TelephonyManager.NETWORK_TYPE_EDGE,
                TelephonyManager.NETWORK_TYPE_GPRS -> "2G GSM"
                else -> "Seluler"
            }
        } catch (_: Exception) {
            "Seluler"
        }
    }

    @SuppressLint("MissingPermission")
    fun extractAllCells(telephonyManager: TelephonyManager): List<CellInfoData> {
        val result = mutableListOf<CellInfoData>()
        try {
            val cellList: List<CellInfo>? = telephonyManager.allCellInfo
            if (cellList != null) {
                for (cell in cellList) {
                    val data = parseCellInfo(cell)
                    if (data != null) {
                        result.add(data)
                    }
                }
            }
        } catch (_: SecurityException) {
            // Permission not granted
        } catch (_: Exception) {
            // Device specific error
        }
        return result
    }

    private fun parseCellInfo(cell: CellInfo): CellInfoData? {
        return when (cell) {
            is CellInfoLte -> {
                val identity = cell.cellIdentity
                val strength = cell.cellSignalStrength

                val earfcn = identity.earfcn
                val bands = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    identity.bands
                } else null
                val bandName = BandHelper.getLteBand(earfcn, bands)

                val rsrp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    strength.rsrp.takeIf { it != Int.MAX_VALUE && it in -140..-40 }
                } else {
                    strength.dbm.takeIf { it != Int.MAX_VALUE && it in -140..-40 }
                }

                val rsrq = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    strength.rsrq.takeIf { it != Int.MAX_VALUE && it in -35..0 }
                } else null

                val rssnrRaw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    strength.rssnr
                } else Int.MAX_VALUE
                val sinr = if (rssnrRaw != Int.MAX_VALUE && rssnrRaw in -300..400) {
                    rssnrRaw.toDouble() / (if (rssnrRaw > 40 || rssnrRaw < -30) 10.0 else 1.0)
                } else null

                val rssi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    strength.rssi.takeIf { it != Int.MAX_VALUE && it in -120..-30 }
                } else {
                    rsrp?.let { it + 25 }
                }

                val asu = strength.asuLevel.takeIf { it != Int.MAX_VALUE && it in 0..99 }

                val bandwidth = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val bw = identity.bandwidth
                    if (bw > 0) bw else null
                } else null

                val operator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    identity.operatorAlphaLong?.toString()?.takeIf { it.isNotBlank() } ?: ""
                } else ""

                CellInfoData(
                    isServing = cell.isRegistered,
                    ratType = "LTE 4G",
                    bandName = bandName,
                    earfcnOrArfcn = earfcn,
                    pci = identity.pci,
                    cellId = identity.ci.toLong().takeIf { it > 0 } ?: 0L,
                    tac = identity.tac.takeIf { it > 0 } ?: 0,
                    operatorName = operator,
                    signalDbm = strength.dbm,
                    rsrp = rsrp,
                    rsrq = rsrq,
                    sinr = sinr,
                    rssi = rssi,
                    asu = asu,
                    bandwidthKhz = bandwidth
                )
            }
            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && cell is CellInfoNr) {
                    parseCellInfoNr(cell)
                } else if (cell is CellInfoWcdma) {
                    val identity = cell.cellIdentity
                    val strength = cell.cellSignalStrength
                    CellInfoData(
                        isServing = cell.isRegistered,
                        ratType = "3G WCDMA",
                        bandName = "UARFCN: ${identity.uarfcn}",
                        earfcnOrArfcn = identity.uarfcn,
                        pci = identity.psc,
                        cellId = identity.cid.toLong().takeIf { it > 0 } ?: 0L,
                        tac = identity.lac.takeIf { it > 0 } ?: 0,
                        operatorName = "",
                        signalDbm = strength.dbm,
                        rsrp = null,
                        rsrq = null,
                        sinr = null,
                        rssi = strength.dbm,
                        asu = strength.asuLevel,
                        bandwidthKhz = null
                    )
                } else if (cell is CellInfoGsm) {
                    val identity = cell.cellIdentity
                    val strength = cell.cellSignalStrength
                    CellInfoData(
                        isServing = cell.isRegistered,
                        ratType = "2G GSM",
                        bandName = "ARFCN: ${identity.arfcn}",
                        earfcnOrArfcn = identity.arfcn,
                        pci = identity.bsic,
                        cellId = identity.cid.toLong().takeIf { it > 0 } ?: 0L,
                        tac = identity.lac.takeIf { it > 0 } ?: 0,
                        operatorName = "",
                        signalDbm = strength.dbm,
                        rsrp = null,
                        rsrq = null,
                        sinr = null,
                        rssi = strength.dbm,
                        asu = strength.asuLevel,
                        bandwidthKhz = null
                    )
                } else {
                    null
                }
            }
        }
    }

    private fun parseCellInfoNr(cell: CellInfoNr): CellInfoData? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val identity = cell.cellIdentity as? CellIdentityNr ?: return null
        val strength = cell.cellSignalStrength as? CellSignalStrengthNr ?: return null

        val arfcn = identity.nrarfcn
        val bands = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            identity.bands
        } else null
        val bandName = BandHelper.getNrBand(arfcn, bands)

        val ssRsrp = strength.ssRsrp.takeIf { it != Int.MAX_VALUE && it in -140..-40 }
        val csiRsrp = strength.csiRsrp.takeIf { it != Int.MAX_VALUE && it in -140..-40 }
        val rsrp = ssRsrp ?: csiRsrp

        val ssRsrq = strength.ssRsrq.takeIf { it != Int.MAX_VALUE && it in -35..0 }
        val csiRsrq = strength.csiRsrq.takeIf { it != Int.MAX_VALUE && it in -35..0 }
        val rsrq = ssRsrq ?: csiRsrq

        val ssSinr = strength.ssSinr.takeIf { it != Int.MAX_VALUE && it in -30..40 }?.toDouble()
        val csiSinr = strength.csiSinr.takeIf { it != Int.MAX_VALUE && it in -30..40 }?.toDouble()
        val sinr = ssSinr ?: csiSinr

        val asu = strength.asuLevel.takeIf { it != Int.MAX_VALUE && it in 0..99 }

        val operator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            identity.operatorAlphaLong?.toString()?.takeIf { it.isNotBlank() } ?: ""
        } else ""

        return CellInfoData(
            isServing = cell.isRegistered,
            ratType = "5G NR",
            bandName = bandName,
            earfcnOrArfcn = arfcn,
            pci = identity.pci,
            cellId = identity.nci.takeIf { it > 0 } ?: 0L,
            tac = identity.tac.takeIf { it > 0 } ?: 0,
            operatorName = operator,
            signalDbm = strength.dbm,
            rsrp = rsrp,
            rsrq = rsrq,
            sinr = sinr,
            rssi = rsrp?.let { it + 25 },
            asu = asu,
            bandwidthKhz = null
        )
    }

    /**
     * Membuat daftar analisis 5 metrik utama: RSRP, RSRQ, SINR, RSSI, ASU
     */
    fun buildSignalMetrics(servingCell: CellInfoData?, fallbackStrength: SignalStrength?): List<SignalMetric> {
        var rsrp = servingCell?.rsrp
        var rsrq = servingCell?.rsrq
        var sinr = servingCell?.sinr
        var rssi = servingCell?.rssi
        var asu = servingCell?.asu

        // Coba ekstrak dari fallback SignalStrength jika belum terisi
        if (fallbackStrength != null && (rsrp == null || rsrq == null || sinr == null)) {
            val extracted = extractFromSignalStrength(fallbackStrength)
            if (rsrp == null) rsrp = extracted.rsrp
            if (rsrq == null) rsrq = extracted.rsrq
            if (sinr == null) sinr = extracted.sinr
            if (rssi == null) rssi = extracted.rssi
            if (asu == null) asu = extracted.asu
        }

        // Metrik 1: RSRP
        val rsrpQuality = BandHelper.evalRsrp(rsrp)
        val rsrpPercent = BandHelper.calculatePercent(rsrp, -130.0, -60.0)
        val mRsrp = SignalMetric(
            key = "RSRP",
            name = "RSRP",
            fullName = "Reference Signal Received Power",
            valueStr = rsrp?.let { "$it" } ?: "-",
            rawValue = rsrp,
            unit = "dBm",
            quality = rsrpQuality,
            referenceStandard = "Bagus: ≥ -90 | Sedang: -105 s/d -91 | Buruk: < -105",
            progressPercent = rsrpPercent
        )

        // Metrik 2: RSRQ
        val rsrqQuality = BandHelper.evalRsrq(rsrq)
        val rsrqPercent = BandHelper.calculatePercent(rsrq, -25.0, -3.0)
        val mRsrq = SignalMetric(
            key = "RSRQ",
            name = "RSRQ",
            fullName = "Reference Signal Received Quality",
            valueStr = rsrq?.let { "$it" } ?: "-",
            rawValue = rsrq,
            unit = "dB",
            quality = rsrqQuality,
            referenceStandard = "Bagus: ≥ -10 | Sedang: -15 s/d -11 | Buruk: < -15",
            progressPercent = rsrqPercent
        )

        // Metrik 3: SINR
        val sinrQuality = BandHelper.evalSinr(sinr)
        val sinrPercent = BandHelper.calculatePercent(sinr, -10.0, 30.0)
        val mSinr = SignalMetric(
            key = "SINR",
            name = "SINR / RSSNR",
            fullName = "Signal to Interference plus Noise Ratio",
            valueStr = sinr?.let { String.format(Locale.US, "%.1f", it) } ?: "-",
            rawValue = sinr,
            unit = "dB",
            quality = sinrQuality,
            referenceStandard = "Bagus: ≥ 10.0 | Sedang: 0.0 s/d 9.9 | Buruk: < 0.0",
            progressPercent = sinrPercent
        )

        // Metrik 4: RSSI
        val rssiQuality = BandHelper.evalRssi(rssi)
        val rssiPercent = BandHelper.calculatePercent(rssi, -115.0, -50.0)
        val mRssi = SignalMetric(
            key = "RSSI",
            name = "RSSI",
            fullName = "Received Signal Strength Indicator",
            valueStr = rssi?.let { "$it" } ?: "-",
            rawValue = rssi,
            unit = "dBm",
            quality = rssiQuality,
            referenceStandard = "Bagus: ≥ -70 | Sedang: -85 s/d -71 | Buruk: < -85",
            progressPercent = rssiPercent
        )

        // Metrik 5: ASU
        val asuQuality = BandHelper.evalAsu(asu)
        val asuPercent = BandHelper.calculatePercent(asu, 0.0, 97.0)
        val mAsu = SignalMetric(
            key = "ASU",
            name = "ASU",
            fullName = "Arbitrary Strength Unit",
            valueStr = asu?.let { "$it" } ?: "-",
            rawValue = asu,
            unit = "asu",
            quality = asuQuality,
            referenceStandard = "Bagus: ≥ 50 | Sedang: 35 s/d 49 | Buruk: < 35",
            progressPercent = asuPercent
        )

        return listOf(mRsrp, mRsrq, mSinr, mRssi, mAsu)
    }

    private data class ExtractedValues(
        val rsrp: Int? = null,
        val rsrq: Int? = null,
        val sinr: Double? = null,
        val rssi: Int? = null,
        val asu: Int? = null
    )

    private fun extractFromSignalStrength(signalStrength: SignalStrength): ExtractedValues {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            for (css in signalStrength.cellSignalStrengths) {
                if (css is CellSignalStrengthLte) {
                    val rsrp = css.rsrp.takeIf { it != Int.MAX_VALUE && it in -140..-40 }
                    val rsrq = css.rsrq.takeIf { it != Int.MAX_VALUE && it in -35..0 }
                    val rssnr = css.rssnr.takeIf { it != Int.MAX_VALUE }?.toDouble()
                    val rssi = css.rssi.takeIf { it != Int.MAX_VALUE && it in -120..-30 }
                    val asu = css.asuLevel.takeIf { it != Int.MAX_VALUE && it in 0..99 }
                    return ExtractedValues(rsrp, rsrq, rssnr, rssi, asu)
                } else if (css is CellSignalStrengthNr) {
                    val ssRsrp = css.ssRsrp.takeIf { it != Int.MAX_VALUE && it in -140..-40 }
                    val ssRsrq = css.ssRsrq.takeIf { it != Int.MAX_VALUE && it in -35..0 }
                    val ssSinr = css.ssSinr.takeIf { it != Int.MAX_VALUE }?.toDouble()
                    val asu = css.asuLevel.takeIf { it != Int.MAX_VALUE && it in 0..99 }
                    return ExtractedValues(ssRsrp, ssRsrq, ssSinr, ssRsrp?.let { it + 25 }, asu)
                }
            }
        } else {
            try {
                val getLteRsrp: Method? = signalStrength.javaClass.getMethod("getLteRsrp")
                val getLteRsrq: Method? = signalStrength.javaClass.getMethod("getLteRsrq")
                val getLteRssnr: Method? = signalStrength.javaClass.getMethod("getLteRssnr")
                val rsrp = (getLteRsrp?.invoke(signalStrength) as? Int)?.takeIf { it != Int.MAX_VALUE && it in -140..-40 }
                val rsrq = (getLteRsrq?.invoke(signalStrength) as? Int)?.takeIf { it != Int.MAX_VALUE && it in -35..0 }
                val rssnr = (getLteRssnr?.invoke(signalStrength) as? Int)?.takeIf { it != Int.MAX_VALUE }?.toDouble()
                return ExtractedValues(rsrp, rsrq, rssnr, rsrp?.let { it + 25 }, null)
            } catch (_: Exception) {}
        }
        return ExtractedValues()
    }
}
