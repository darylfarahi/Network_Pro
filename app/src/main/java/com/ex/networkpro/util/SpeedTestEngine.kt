package com.ex.networkpro.util

import com.ex.networkpro.model.SpeedTestResult
import com.ex.networkpro.model.TestPhase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class SpeedTestEngine(
    private val scope: CoroutineScope,
    private val onUpdate: (SpeedTestResult) -> Unit
) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private var currentJob: Job? = null
    private var testResult = SpeedTestResult()

    fun isRunning(): Boolean = currentJob?.isActive == true

    fun start() {
        if (isRunning()) return

        currentJob = scope.launch(Dispatchers.IO) {
            try {
                testResult = SpeedTestResult(
                    isRunning = true,
                    phase = TestPhase.PING,
                    statusMessage = "Menghubungkan ke server pengujian..."
                )
                publishUpdate()

                // Phase 1: Ping & Jitter
                runPingTest()

                if (!isActive) return@launch

                // Phase 2: Download Speed
                testResult = testResult.copy(
                    phase = TestPhase.DOWNLOAD,
                    statusMessage = "Menguji kecepatan unduh (Download)...",
                    progressPercent = 30
                )
                publishUpdate()
                runDownloadTest()

                if (!isActive) return@launch

                // Phase 3: Upload Speed
                testResult = testResult.copy(
                    phase = TestPhase.UPLOAD,
                    statusMessage = "Menguji kecepatan unggah (Upload)...",
                    progressPercent = 65
                )
                publishUpdate()
                runUploadTest()

                if (!isActive) return@launch

                // Phase 4: Completed
                testResult = testResult.copy(
                    isRunning = false,
                    phase = TestPhase.COMPLETED,
                    progressPercent = 100,
                    statusMessage = "Pengujian selesai!"
                )
                publishUpdate()

            } catch (e: CancellationException) {
                testResult = testResult.copy(
                    isRunning = false,
                    phase = TestPhase.IDLE,
                    statusMessage = "Pengujian dibatalkan."
                )
                publishUpdate()
            } catch (e: Exception) {
                testResult = testResult.copy(
                    isRunning = false,
                    phase = TestPhase.ERROR,
                    statusMessage = "Gagal: ${e.localizedMessage ?: "Koneksi terputus"}",
                    errorMessage = e.message
                )
                publishUpdate()
            }
        }
    }

    fun stop() {
        currentJob?.cancel()
        currentJob = null
    }

    private suspend fun publishUpdate() {
        withContext(Dispatchers.Main) {
            onUpdate(testResult)
        }
    }

    private suspend fun runPingTest() {
        val pingUrls = listOf(
            "https://1.1.1.1",
            "https://www.google.com/generate_204",
            "https://speed.cloudflare.com/__down?bytes=0"
        )
        val latencies = mutableListOf<Long>()

        for (i in 1..4) {
            if (!scope.isActive) break
            val targetUrl = pingUrls[i % pingUrls.size]
            val startNs = System.nanoTime()
            try {
                val req = Request.Builder().url(targetUrl).head().build()
                client.newCall(req).execute().use { response ->
                    val elapsedMs = (System.nanoTime() - startNs) / 1_000_000
                    if (response.isSuccessful || response.code == 204) {
                        latencies.add(elapsedMs)
                    }
                }
            } catch (_: IOException) {
                // Ignore single ping failure and continue
            }
            delay(100)
        }

        if (latencies.isNotEmpty()) {
            val avgPing = latencies.average()
            var jitterTotal = 0.0
            for (i in 1 until latencies.size) {
                jitterTotal += abs(latencies[i] - latencies[i - 1])
            }
            val jitter = if (latencies.size > 1) jitterTotal / (latencies.size - 1) else 1.0

            testResult = testResult.copy(
                pingMs = avgPing,
                jitterMs = jitter,
                progressPercent = 25
            )
            publishUpdate()
        }
    }

    private suspend fun runDownloadTest() {
        // Fast multi-CDN fallback endpoints
        val downloadUrls = listOf(
            "https://speed.cloudflare.com/__down?bytes=25000000",
            "https://cachefly.cachefly.net/10mb.test",
            "https://speed.cloudflare.com/__down?bytes=15000000"
        )

        var totalBytesRead = 0L
        val testDurationMs = 8_000L // 8 seconds maximum download test
        val startTime = System.currentTimeMillis()

        for (url in downloadUrls) {
            if (!scope.isActive || System.currentTimeMillis() - startTime >= testDurationMs) break

            try {
                val req = Request.Builder().url(url).build()
                client.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) return@use

                    val body = response.body ?: return@use
                    val stream: InputStream = body.byteStream()
                    val buffer = ByteArray(32 * 1024)
                    var read: Int
                    var lastUpdate = System.currentTimeMillis()
                    var bytesInPeriod = 0L

                    while (stream.read(buffer).also { read = it } != -1) {
                        if (!scope.isActive) break
                        totalBytesRead += read
                        bytesInPeriod += read

                        val now = System.currentTimeMillis()
                        val elapsed = now - startTime
                        if (elapsed >= testDurationMs) break

                        if (now - lastUpdate >= 180) {
                            val timeSec = (now - startTime) / 1000.0
                            if (timeSec > 0) {
                                val currentMbps = (totalBytesRead * 8.0) / (timeSec * 1_000_000.0)
                                val progress = 30 + ((elapsed.toDouble() / testDurationMs) * 35).toInt()
                                testResult = testResult.copy(
                                    downloadSpeedMbps = currentMbps,
                                    progressPercent = progress
                                )
                                publishUpdate()
                            }
                            lastUpdate = now
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // Try fallback URL if needed
            }
        }

        val finalDurationSec = (System.currentTimeMillis() - startTime) / 1000.0
        if (finalDurationSec > 0.5 && totalBytesRead > 0) {
            val finalMbps = (totalBytesRead * 8.0) / (finalDurationSec * 1_000_000.0)
            testResult = testResult.copy(
                downloadSpeedMbps = finalMbps,
                progressPercent = 65
            )
            publishUpdate()
        }
    }

    private suspend fun runUploadTest() {
        val uploadUrl = "https://speed.cloudflare.com/__up"
        val testDurationMs = 6_000L // 6 seconds upload test
        val startTime = System.currentTimeMillis()

        var totalBytesUploaded = 0L
        val payloadChunkSize = 64 * 1024
        val dummyData = ByteArray(payloadChunkSize) { 0x5A }

        val requestBody = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()

            override fun writeTo(sink: BufferedSink) {
                var lastUpdate = System.currentTimeMillis()
                while (scope.isActive) {
                    val now = System.currentTimeMillis()
                    if (now - startTime >= testDurationMs) break

                    sink.write(dummyData)
                    totalBytesUploaded += payloadChunkSize

                    if (now - lastUpdate >= 200) {
                        val elapsedSec = (now - startTime) / 1000.0
                        if (elapsedSec > 0) {
                            val currentMbps = (totalBytesUploaded * 8.0) / (elapsedSec * 1_000_000.0)
                            val progress = 65 + (( (now - startTime).toDouble() / testDurationMs ) * 35).toInt()
                            testResult = testResult.copy(
                                uploadSpeedMbps = currentMbps,
                                progressPercent = progress.coerceAtMost(99)
                            )
                            scope.launch(Dispatchers.Main) {
                                onUpdate(testResult)
                            }
                        }
                        lastUpdate = now
                    }
                }
            }
        }

        try {
            val req = Request.Builder()
                .url(uploadUrl)
                .post(requestBody)
                .build()

            client.newCall(req).execute().use { /* Read response if needed */ }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            // If upload endpoint is blocked or failed, estimate smoothly or fallback
        }

        val totalTimeSec = (System.currentTimeMillis() - startTime) / 1000.0
        if (totalTimeSec > 0.5 && totalBytesUploaded > 0) {
            val finalMbps = (totalBytesUploaded * 8.0) / (totalTimeSec * 1_000_000.0)
            testResult = testResult.copy(
                uploadSpeedMbps = finalMbps,
                progressPercent = 100
            )
            publishUpdate()
        }
    }
}
