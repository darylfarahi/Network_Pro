package com.ex.networkpro.util

import com.ex.networkpro.model.SignalQuality
import kotlin.math.roundToInt

object BandHelper {

    /**
     * RSRP (Reference Signal Received Power)
     * Bagus: >= -90 dBm
     * Sedang: -105 dBm s/d -91 dBm
     * Buruk: < -105 dBm
     */
    fun evalRsrp(rsrp: Int?): SignalQuality {
        if (rsrp == null || rsrp == Int.MAX_VALUE || rsrp < -140 || rsrp > -40) {
            return SignalQuality.UNKNOWN
        }
        return when {
            rsrp >= -90 -> SignalQuality.GOOD
            rsrp >= -105 -> SignalQuality.MODERATE
            else -> SignalQuality.POOR
        }
    }

    /**
     * RSRQ (Reference Signal Received Quality)
     * Bagus: >= -10 dB
     * Sedang: -15 dB s/d -11 dB
     * Buruk: < -15 dB
     */
    fun evalRsrq(rsrq: Int?): SignalQuality {
        if (rsrq == null || rsrq == Int.MAX_VALUE || rsrq < -35 || rsrq > 0) {
            return SignalQuality.UNKNOWN
        }
        return when {
            rsrq >= -10 -> SignalQuality.GOOD
            rsrq >= -15 -> SignalQuality.MODERATE
            else -> SignalQuality.POOR
        }
    }

    /**
     * SINR / RSSNR (Signal-to-Interference-plus-Noise Ratio)
     * Bagus: >= 10 dB
     * Sedang: 0 dB s/d 9.9 dB
     * Buruk: < 0 dB
     */
    fun evalSinr(sinr: Double?): SignalQuality {
        if (sinr == null || sinr.isNaN() || sinr < -25 || sinr > 40) {
            return SignalQuality.UNKNOWN
        }
        return when {
            sinr >= 10.0 -> SignalQuality.GOOD
            sinr >= 0.0 -> SignalQuality.MODERATE
            else -> SignalQuality.POOR
        }
    }

    /**
     * RSSI (Received Signal Strength Indicator)
     * Bagus: >= -70 dBm
     * Sedang: -85 dBm s/d -71 dBm
     * Buruk: < -85 dBm
     */
    fun evalRssi(rssi: Int?): SignalQuality {
        if (rssi == null || rssi == Int.MAX_VALUE || rssi < -120 || rssi > -30) {
            return SignalQuality.UNKNOWN
        }
        return when {
            rssi >= -70 -> SignalQuality.GOOD
            rssi >= -85 -> SignalQuality.MODERATE
            else -> SignalQuality.POOR
        }
    }

    /**
     * ASU (Arbitrary Strength Unit)
     * Bagus: >= 50
     * Sedang: 35 s/d 49
     * Buruk: < 35
     */
    fun evalAsu(asu: Int?): SignalQuality {
        if (asu == null || asu == Int.MAX_VALUE || asu < 0 || asu > 99) {
            return SignalQuality.UNKNOWN
        }
        return when {
            asu >= 50 -> SignalQuality.GOOD
            asu >= 35 -> SignalQuality.MODERATE
            else -> SignalQuality.POOR
        }
    }

    /**
     * Hitung persentase bar visual (0 - 100%)
     */
    fun calculatePercent(value: Number?, min: Double, max: Double): Int {
        if (value == null) return 0
        val v = value.toDouble()
        val clamped = v.coerceIn(min, max)
        return (((clamped - min) / (max - min)) * 100).roundToInt().coerceIn(0, 100)
    }

    /**
     * Dapatkan nama LTE Band berdasarkan EARFCN atau array bands dari API level 30+
     */
    fun getLteBand(earfcn: Int, bandsFromApi: IntArray? = null): String {
        if (bandsFromApi != null && bandsFromApi.isNotEmpty()) {
            val band = bandsFromApi[0]
            val desc = getLteBandDescription(band)
            return "Band $band ($desc)"
        }

        val band = when (earfcn) {
            in 0..599 -> 1
            in 600..1199 -> 2
            in 1200..1949 -> 3
            in 1950..2399 -> 4
            in 2400..2649 -> 5
            in 2650..2749 -> 6
            in 2750..3449 -> 7
            in 3450..3799 -> 8
            in 3800..4149 -> 9
            in 4150..4749 -> 10
            in 4750..4949 -> 11
            in 5010..5179 -> 12
            in 5180..5279 -> 13
            in 5280..5379 -> 14
            in 5730..5849 -> 17
            in 5850..5999 -> 18
            in 6000..6149 -> 19
            in 6150..6449 -> 20
            in 6450..6599 -> 21
            in 6600..7399 -> 22
            in 7500..7699 -> 24
            in 7700..8039 -> 25
            in 8040..8689 -> 26
            in 8690..9039 -> 28
            in 9210..9659 -> 30
            in 9660..9769 -> 31
            in 9770..9869 -> 32
            in 36000..36199 -> 33
            in 36200..36349 -> 34
            in 36350..36949 -> 35
            in 36950..37549 -> 36
            in 37550..37749 -> 37
            in 37750..38249 -> 38
            in 38250..38649 -> 39
            in 38650..39649 -> 40
            in 39650..41589 -> 41
            in 41590..43589 -> 42
            in 43590..45589 -> 43
            else -> 0
        }

        return if (band > 0) {
            "Band $band (${getLteBandDescription(band)})"
        } else {
            "LTE (EARFCN: $earfcn)"
        }
    }

    private fun getLteBandDescription(band: Int): String {
        return when (band) {
            1 -> "2100 MHz FDD"
            2 -> "1900 MHz FDD"
            3 -> "1800 MHz FDD"
            4 -> "1700/2100 AWS"
            5 -> "850 MHz FDD"
            7 -> "2600 MHz FDD"
            8 -> "900 MHz FDD"
            20 -> "800 MHz DD"
            28 -> "700 MHz APT"
            38 -> "2600 MHz TDD"
            40 -> "2300 MHz TDD"
            41 -> "2500 MHz TDD"
            else -> "FDD/TDD"
        }
    }

    /**
     * Dapatkan nama 5G NR Band berdasarkan NR-ARFCN atau array bands dari API level 30+
     */
    fun getNrBand(nrarfcn: Int, bandsFromApi: IntArray? = null): String {
        if (bandsFromApi != null && bandsFromApi.isNotEmpty()) {
            val band = bandsFromApi[0]
            val desc = getNrBandDescription(band)
            return "n$band ($desc)"
        }

        val band = when (nrarfcn) {
            in 422000..434000 -> 1
            in 386000..398000 -> 2
            in 361000..376000 -> 3
            in 173800..178800 -> 5
            in 524000..538000 -> 7
            in 185000..192000 -> 8
            in 145800..149200 -> 20
            in 151600..160600 -> 28
            in 514000..524000 -> 38
            in 460000..480000 -> 40
            in 499200..537999 -> 41
            in 620000..653333 -> 78
            in 653334..680000 -> 77
            in 690000..730000 -> 79
            else -> 0
        }

        return if (band > 0) {
            "n$band (${getNrBandDescription(band)})"
        } else {
            "5G NR (ARFCN: $nrarfcn)"
        }
    }

    private fun getNrBandDescription(band: Int): String {
        return when (band) {
            1 -> "2100 MHz"
            3 -> "1800 MHz"
            5 -> "850 MHz"
            7 -> "2600 MHz"
            8 -> "900 MHz"
            28 -> "700 MHz"
            40 -> "2300 MHz TDD"
            41 -> "2500 MHz TDD"
            77 -> "3700 MHz C-Band"
            78 -> "3500 MHz Mid-Band"
            79 -> "4700 MHz"
            else -> "Sub-6 GHz"
        }
    }
}
