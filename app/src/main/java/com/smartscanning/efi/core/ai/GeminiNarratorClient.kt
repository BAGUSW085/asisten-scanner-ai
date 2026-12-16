package com.smartscanning.efi.core.ai

import com.smartscanning.efi.core.model.EvidenceBasket
import com.smartscanning.efi.core.model.FormalReport
import com.smartscanning.efi.core.model.HealthScoreResult
import com.smartscanning.efi.core.model.ProbableCause
import com.smartscanning.efi.core.model.RuleEvaluationResult
import com.smartscanning.efi.core.report.OfflineTemplateReportBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class AiReportOutcome(
    val report: FormalReport,
    val usedAi: Boolean,
    val statusNote: String
)

@Serializable
private data class GeminiFormalPayload(
    val kesimpulan: String = "",
    val anomali: List<String> = emptyList(),
    val kemungkinan_penyebab: List<GeminiCausePayload> = emptyList(),
    val prosedur_pemeriksaan: List<String> = emptyList(),
    val dasar_logika: String = "",
    val keterbatasan: List<String> = emptyList()
)

@Serializable
private data class GeminiCausePayload(
    val penyebab: String = "",
    val alasan: String = "",
    val tingkat_keyakinan: String = ""
)

/**
 * FR-50..FR-55: Klien Gemini Interactions API modern (POST /v1/interactions).
 * - Hanya mengirim data teknis anonim (tanpa plat nomor, VIN, atau identitas pelanggan).
 * - Menyetel store=false demi privasi bengkel.
 * - Menggunakan model terbaru 'gemini-4-hydrogen' (atau pilihan model pada Pengaturan).
 * - Otomatis kembali (fallback) ke laporan template Rule Engine offline jika gagal/offline.
 */
class GeminiNarratorClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()
) {
    private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true }

    companion object {
        const val DEFAULT_MODEL = "gemini-4-hydrogen"
        private const val INTERACTIONS_URL = "https://generativelanguage.googleapis.com/v1/interactions"

        private const val SYSTEM_INSTRUCTION = """
Anda adalah Asisten Spesialis Diagnostik Mesin Bensin EFI berbahasa Indonesia teknik formal untuk teknisi bengkel otomotif.
ATURAN KETAT:
1. Susun laporan HANYA berdasarkan bukti data teknis dan temuan Rule Engine yang diberikan. Dilarang mengarang angka atau gejala di luar bukti.
2. Dilarang menyatakan komponen "pasti rusak". Gunakan bahasa indikatif prosedural seperti "indikasi kuat mengarah pada...", "periksa terlebih dahulu...".
3. Wajib merujuk temuan Rule Engine (R1–R7) secara konsisten.
4. Urutkan prosedur pemeriksaan fisik dari yang paling mudah, cepat, dan berbiaya rendah terlebih dahulu.
5. Gunakan bahasa Indonesia teknik otomotif yang formal, jelas, ringkas, dan terstruktur.
6. Nyatakan keterbatasan bukti secara jujur apabila data parsial atau prasyarat belum terpenuhi.
"""
    }

    suspend fun generateReport(
        apiKey: String?,
        model: String = DEFAULT_MODEL,
        basket: EvidenceBasket,
        eval: RuleEvaluationResult,
        score: HealthScoreResult
    ): AiReportOutcome = withContext(Dispatchers.IO) {
        val offlineFallback = OfflineTemplateReportBuilder.build(basket, eval, score)

        if (apiKey.isNullOrBlank()) {
            return@withContext AiReportOutcome(
                report = offlineFallback,
                usedAi = false,
                statusNote = "Kunci API Gemini belum diisi — menampilkan laporan template Rule Engine lokal."
            )
        }

        val requestJson = buildInteractionsRequestBody(
            model = model.ifBlank { DEFAULT_MODEL },
            promptInput = buildAnonymousTechnicalPrompt(basket, eval, score)
        )

        var lastError: String? = null
        // Coba maksimal 2 kali (1 percobaan utama + 1 retry singkat pada gangguan jaringan, FR-55)
        repeat(2) { attempt ->
            try {
                val req = Request.Builder()
                    .url(INTERACTIONS_URL)
                    .addHeader("x-goog-api-key", apiKey.trim())
                    .addHeader("Content-Type", "application/json")
                    .post(requestJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    val rawBody = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        val parsed = parseInteractionsResponse(rawBody, eval, score)
                        if (parsed != null) {
                            return@withContext AiReportOutcome(
                                report = parsed,
                                usedAi = true,
                                statusNote = "Laporan disusun oleh Gemini ($model) berbasis temuan Rule Engine."
                            )
                        } else {
                            lastError = "Format JSON respons AI tidak sesuai skema."
                        }
                    } else {
                        lastError = "HTTP ${resp.code}: ${extractApiError(rawBody)}"
                        // Jangan retry pada error autentikasi 400/401/403
                        if (resp.code in listOf(400, 401, 403)) {
                            return@withContext AiReportOutcome(
                                report = offlineFallback,
                                usedAi = false,
                                statusNote = "AI tidak dapat diakses ($lastError). Menggunakan laporan offline."
                            )
                        }
                    }
                }
            } catch (e: IOException) {
                lastError = e.message ?: "Koneksi internet terputus"
            } catch (e: Exception) {
                lastError = e.message ?: "Kesalahan tidak terduga"
            }
            if (attempt == 0) {
                try { Thread.sleep(600) } catch (_: InterruptedException) {}
            }
        }

        AiReportOutcome(
            report = offlineFallback,
            usedAi = false,
            statusNote = "Gagal menghubungi Gemini ($lastError). Menampilkan laporan Rule Engine offline."
        )
    }

    /**
     * Menyusun prompt teknis murni TANPA identitas pelanggan/plat nomor/VIN (FR-50, NFR-04).
     */
    fun buildAnonymousTechnicalPrompt(
        basket: EvidenceBasket,
        eval: RuleEvaluationResult,
        score: HealthScoreResult
    ): String = buildString {
        appendLine("=== PROFIL TEKNIS KENDARAAN (ANONIM) ===")
        appendLine("Merek/Model/Tahun: ${basket.vehicle.brand} ${basket.vehicle.model.ifBlank { "EFI" }} (${basket.vehicle.year})")
        appendLine("Transmisi: ${basket.vehicle.transmission} | Kondisi Uji: ${basket.vehicle.engineCondition.label}")
        appendLine("Sensor Udara Terdeteksi: ${eval.detectedAirSensor.label} | Sensor O2/AF: ${eval.detectedO2Sensor.label}")
        appendLine("Kategori Keluhan: ${basket.complaintCategory.label}")
        if (basket.complaintText.isNotBlank()) {
            appendLine("Catatan Keluhan: ${basket.complaintText}")
        }

        appendLine("\n=== DTC ===")
        if (basket.dtcs.isEmpty()) {
            appendLine(if (basket.dtcChecked) "0 DTC (Nihil / Tidak ada kode aktif)" else "Belum diperiksa")
        } else {
            basket.dtcs.forEach { appendLine("- ${it.code} [${it.status.label}]: ${it.description}") }
        }

        if (basket.freezeFrame.isNotEmpty()) {
            appendLine("\n=== FREEZE FRAME ===")
            basket.freezeFrame.forEach { appendLine("- ${it.pid?.displayName ?: it.rawName}: ${it.value} ${it.unit}") }
        }

        if (basket.scrollSamples.isNotEmpty()) {
            appendLine("\n=== LIVE DATA SNAPSHOT (SCROLL) ===")
            basket.scrollSamples.distinctBy { it.pid ?: it.rawName }.forEach {
                appendLine("- ${it.pid?.displayName ?: it.rawName}: ${it.value} ${it.unit}")
            }
        }

        if (basket.dynamicSamples.isNotEmpty()) {
            appendLine("\n=== RINGKASAN PANTAU GERAK (IDLE -> GAS) ===")
            val grouped = basket.dynamicSamples.filter { it.pid != null }.groupBy { it.pid!! }
            grouped.forEach { (pid, list) ->
                val min = list.minOf { it.value }
                val max = list.maxOf { it.value }
                appendLine("- ${pid.displayName}: min=$min, max=$max ${pid.standardUnit} (${list.size} sampel)")
            }
        }

        appendLine("\n=== TEMUAN RULE ENGINE LOKAL (${eval.ruleEngineVersion}) ===")
        appendLine("Indeks Bantu Kesehatan Mesin: ${score.totalScore}/100 (cappedByCritical=${score.cappedByCritical})")
        if (eval.findings.isEmpty()) {
            appendLine("- Tidak ada temuan melampaui ambang batas aturan R1–R7.")
        } else {
            eval.findings.forEach { f ->
                appendLine("- [${f.ruleCode}/${f.findingCode}] (${f.severity.label}, yakin ${(f.confidence * 100).toInt()}%, sistem ${f.system.label}): ${f.title}")
                appendLine("  Bukti: ${f.evidence}")
                appendLine("  Dasar: ${f.logicBasis}")
            }
        }

        if (eval.missingPrerequisites.isNotEmpty() || eval.partialEvidenceNotes.isNotEmpty()) {
            appendLine("\n=== KETERBATASAN & PRASYARAT ===")
            (eval.missingPrerequisites + eval.partialEvidenceNotes).forEach { appendLine("- $it") }
        }
    }

    private fun buildInteractionsRequestBody(model: String, promptInput: String): String {
        val schema = JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply {
                put("kesimpulan", JSONObject().put("type", "string").put("description", "Ringkasan kesimpulan kondisi mesin dalam bahasa teknik formal."))
                put("anomali", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")))
                put("kemungkinan_penyebab", JSONObject().put("type", "array").put("items", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("penyebab", JSONObject().put("type", "string"))
                        put("alasan", JSONObject().put("type", "string"))
                        put("tingkat_keyakinan", JSONObject().put("type", "string"))
                    })
                    put("required", JSONArray(listOf("penyebab", "alasan", "tingkat_keyakinan")))
                }))
                put("prosedur_pemeriksaan", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")))
                put("dasar_logika", JSONObject().put("type", "string"))
                put("keterbatasan", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")))
            })
            put("required", JSONArray(listOf("kesimpulan", "anomali", "kemungkinan_penyebab", "prosedur_pemeriksaan", "dasar_logika", "keterbatasan")))
        }

        val root = JSONObject().apply {
            put("model", model)
            put("store", false)
            put("system_instruction", SYSTEM_INSTRUCTION.trim())
            put("input", promptInput)
            put("response_format", JSONObject().apply {
                put("type", "text")
                put("mime_type", "application/json")
                put("schema", schema)
            })
            put("generation_config", JSONObject().apply {
                put("max_output_tokens", 1400)
            })
        }
        return root.toString()
    }

    /**
     * Mem-parse respons Interactions API (`steps[].content[].text`) menjadi FormalReport terstruktur.
     */
    fun parseInteractionsResponse(
        rawResponseJson: String,
        eval: RuleEvaluationResult,
        score: HealthScoreResult
    ): FormalReport? {
        return try {
            val root = JSONObject(rawResponseJson)
            val steps = root.optJSONArray("steps") ?: return null
            val textBuilder = StringBuilder()
            for (i in 0 until steps.length()) {
                val step = steps.optJSONObject(i) ?: continue
                if (step.optString("type") == "model_output") {
                    val content = step.optJSONArray("content") ?: continue
                    for (j in 0 until content.length()) {
                        val part = content.optJSONObject(j) ?: continue
                        if (part.optString("type") == "text") {
                            textBuilder.append(part.optString("text"))
                        }
                    }
                }
            }
            val payloadText = textBuilder.toString().trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            if (payloadText.isEmpty()) return null

            val payload = jsonParser.decodeFromString<GeminiFormalPayload>(payloadText)
            if (payload.kesimpulan.isBlank()) return null

            FormalReport(
                kesimpulan = payload.kesimpulan,
                anomali = payload.anomali.ifEmpty { listOf("Lihat daftar temuan Rule Engine lokal.") },
                kemungkinanPenyebab = payload.kemungkinan_penyebab.map {
                    ProbableCause(it.penyebab, it.alasan, it.tingkat_keyakinan)
                },
                prosedurPemeriksaan = payload.prosedur_pemeriksaan,
                dasarLogika = payload.dasar_logika,
                keterbatasan = (payload.keterbatasan + eval.missingPrerequisites + eval.partialEvidenceNotes).distinct(),
                source = "GEMINI_AI",
                ruleEngineVersion = eval.ruleEngineVersion,
                scoreFormulaVersion = score.formulaVersion,
                thresholdVersion = eval.thresholdVersion
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun extractApiError(rawBody: String): String {
        return try {
            val err = JSONObject(rawBody).optJSONObject("error")
            err?.optString("message")?.take(120) ?: rawBody.take(120)
        } catch (_: Exception) {
            rawBody.take(120)
        }
    }
}
