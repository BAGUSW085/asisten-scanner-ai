package com.smartscanning.efi.core.ai

import com.smartscanning.efi.core.model.CostOrderedCheck
import com.smartscanning.efi.core.model.CostTier
import com.smartscanning.efi.core.model.DrivingRiskLevel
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
    val ringkasan_pelanggan: String = "",
    val anomali: List<String> = emptyList(),
    val kemungkinan_penyebab: List<GeminiCausePayload> = emptyList(),
    val checklist_biaya: List<GeminiCostCheckPayload> = emptyList(),
    val risiko_berkendara: String = "AMAN_SEMENTARA",
    val dasar_logika: String = "",
    val keterbatasan: List<String> = emptyList()
)

@Serializable
private data class GeminiCausePayload(
    val penyebab: String = "",
    val alasan: String = "",
    val tingkat_keyakinan: String = ""
)

@Serializable
private data class GeminiCostCheckPayload(
    val tier: String = "RP_0_VISUAL",
    val langkah: String = "",
    val alasan: String = ""
)

/**
 * FR-31 & FR-32: Klien Gemini Interactions API modern (POST /v1/interactions).
 * - Hanya mengirim data teknis anonim (TIDAK PERNAH mengirim VIN, plat nomor, atau nama pelanggan).
 * - store = false demi privasi bengkel.
 * - Menghasilkan Urutan Cek Hemat Biaya (Rp 0 -> Murah -> Uji Alat -> Ganti Part) & Risiko Berkendara.
 * - Fallback otomatis ke laporan template Rule Engine offline jika tanpa internet/API key.
 */
class GeminiNarratorClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(22, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()
) {
    private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true }

    companion object {
        const val DEFAULT_MODEL = "gemini-4-hydrogen"
        private const val INTERACTIONS_URL = "https://generativelanguage.googleapis.com/v1/interactions"

        private const val SYSTEM_INSTRUCTION = """
Anda adalah Dokter Spesialis Diagnostik Mesin Bensin EFI untuk aplikasi AGOS SCANNING (Indonesia).
ATURAN KETAT:
1. Susun analisis HANYA berdasarkan bukti data OBD-II dan temuan Rule Engine R1–R10 yang diberikan. Dilarang mengarang angka/kode.
2. Dilarang menyatakan komponen "pasti rusak". Gunakan bahasa indikatif profesional ("indikasi kuat mengarah pada...", "periksa terlebih dahulu...").
3. Wajib menyusun checklist_biaya secara terurut dari paling murah ke mahal dengan tier persis salah satu dari: RP_0_VISUAL, MURAH, MENENGAH, MAHAL.
4. Sediakan ringkasan_pelanggan dalam 2 kalimat ramah agar mudah dipahami pemilik mobil saat dikirim via WhatsApp.
5. Tentukan risiko_berkendara persis salah satu dari: AMAN_SEMENTARA, SEGERA_PERIKSA, JANGAN_DIPAKAI.
6. Nyatakan keterbatasan bukti secara jujur jika ada tahapan pengujian yang belum dilakukan.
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
                statusNote = "Mode Offline Aktif — laporan disusun langsung oleh Otak Diagnosa EFI v2.0 (R1–R10)."
            )
        }

        val requestJson = buildInteractionsRequestBody(
            model = model.ifBlank { DEFAULT_MODEL },
            promptInput = buildAnonymousTechnicalPrompt(basket, eval, score)
        )

        var lastError: String? = null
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
                        val parsed = parseInteractionsResponse(rawBody, eval, score, offlineFallback)
                        if (parsed != null) {
                            return@withContext AiReportOutcome(
                                report = parsed,
                                usedAi = true,
                                statusNote = "Laporan diperkaya Gemini AI ($model) berbasis bukti Rule Engine R1–R10."
                            )
                        } else {
                            lastError = "Format JSON respons AI tidak sesuai skema."
                        }
                    } else {
                        lastError = "HTTP ${resp.code}: ${extractApiError(rawBody)}"
                        if (resp.code in listOf(400, 401, 403)) {
                            return@withContext AiReportOutcome(
                                report = offlineFallback,
                                usedAi = false,
                                statusNote = "AI tidak dapat diakses ($lastError). Menampilkan laporan offline."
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
            statusNote = "AI tidak terjangkau ($lastError). Menampilkan laporan Rule Engine offline."
        )
    }

    /**
     * Prompt teknis anonim — TANPA VIN, TANPA plat nomor, TANPA nama pelanggan (NFR-02).
     */
    fun buildAnonymousTechnicalPrompt(
        basket: EvidenceBasket,
        eval: RuleEvaluationResult,
        score: HealthScoreResult
    ): String = buildString {
        appendLine("=== PROFIL TEKNIS KENDARAAN (ANONIM) ===")
        appendLine("Merek/Model/Tahun: ${basket.vehicle.brand} ${basket.vehicle.model.ifBlank { "EFI" }} (${basket.vehicle.year}), ${basket.vehicle.displacementCc} cc")
        appendLine("Sensor Udara: ${eval.detectedAirSensor.label} | Sensor O2/AF: ${eval.detectedO2Sensor.label}")
        appendLine("Keluhan: ${basket.complaintCategory.label}")
        if (basket.complaintText.isNotBlank()) appendLine("Keluhan Suara/Catatan: ${basket.complaintText}")

        appendLine("\n=== DTC (MODE 03 / 07 / 0A) ===")
        if (basket.dtcs.isEmpty()) {
            appendLine(if (basket.dtcChecked) "0 DTC (Nihil)" else "Belum diperiksa")
        } else {
            basket.dtcs.forEach { appendLine("- ${it.code} [${it.status.label}]: ${it.description}") }
        }

        if (basket.freezeFrame.isNotEmpty()) {
            appendLine("\n=== FREEZE FRAME (MODE 02) ===")
            basket.freezeFrame.forEach { appendLine("- ${it.pid?.displayName ?: it.rawName}: ${it.value} ${it.unit}") }
        }

        if (basket.minCrankingVoltageV != null || basket.peakVePercent != null) {
            appendLine("\n=== HASIL UJI AKTIF (CRANKING & VE%) ===")
            basket.minCrankingVoltageV?.let { appendLine("- Tegangan terendah saat starter: $it V (Max Cranking RPM: ${basket.crankingRpmMax ?: "-"})") }
            basket.peakVePercent?.let { appendLine("- Peak Efisiensi Volumetrik (VE%): $it% (pada TPS ${basket.peakVeTpsPercent ?: "-"}%, RPM ${basket.peakVeRpm ?: "-"})") }
        }

        if (basket.mode06Results.isNotEmpty()) {
            appendLine("\n=== MODE 06 (ON-BOARD MONITORING) ===")
            basket.mode06Results.forEach {
                appendLine("- ${it.label}: ${it.value} ${it.unit} (batas ${it.minLimit}..${it.maxLimit}, lulus=${it.passed})")
            }
        }

        basket.readiness?.let { r ->
            appendLine("\n=== I/M READINESS & INTEGRITAS RESET ===")
            appendLine("- MIL: ${if (r.milOn) "ON" else "OFF"} | Jarak sejak hapus DTC: ${r.distanceSinceClearKm ?: "-"} km | Waktu: ${r.timeSinceClearMin ?: "-"} mnt | Monitor Not Ready: ${r.notReadyMonitors.size}")
        }

        if (basket.dynamicSamples.isNotEmpty()) {
            appendLine("\n=== RINGKASAN DATA DINAMIS ===")
            basket.dynamicSamples.filter { it.pid != null }.groupBy { it.pid!! }.forEach { (pid, list) ->
                appendLine("- ${pid.displayName}: min=${list.minOf { it.value }}, max=${list.maxOf { it.value }} ${pid.standardUnit}")
            }
        }

        appendLine("\n=== TEMUAN RULE ENGINE LOKAL (${eval.ruleEngineVersion}) ===")
        appendLine("Skor Kesehatan Mesin: ${score.totalScore}/100 (cappedByCritical=${score.cappedByCritical})")
        if (eval.findings.isEmpty()) {
            appendLine("- Tidak ada pelanggaran ambang batas aturan R1–R10.")
        } else {
            eval.findings.forEach { f ->
                appendLine("- [${f.ruleCode}/${f.findingCode}] (${f.severity.label}, ${(f.confidence * 100).toInt()}%): ${f.title}")
                appendLine("  Bukti: ${f.evidence}")
            }
        }
    }

    private fun buildInteractionsRequestBody(model: String, promptInput: String): String {
        val schema = JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply {
                put("kesimpulan", JSONObject().put("type", "string"))
                put("ringkasan_pelanggan", JSONObject().put("type", "string"))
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
                put("checklist_biaya", JSONObject().put("type", "array").put("items", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("tier", JSONObject().put("type", "string"))
                        put("langkah", JSONObject().put("type", "string"))
                        put("alasan", JSONObject().put("type", "string"))
                    })
                    put("required", JSONArray(listOf("tier", "langkah")))
                }))
                put("risiko_berkendara", JSONObject().put("type", "string"))
                put("dasar_logika", JSONObject().put("type", "string"))
                put("keterbatasan", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")))
            })
            put("required", JSONArray(listOf("kesimpulan", "ringkasan_pelanggan", "anomali", "kemungkinan_penyebab", "checklist_biaya", "risiko_berkendara", "dasar_logika", "keterbatasan")))
        }

        return JSONObject().apply {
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
                put("max_output_tokens", 1600)
            })
        }.toString()
    }

    fun parseInteractionsResponse(
        rawResponseJson: String,
        eval: RuleEvaluationResult,
        score: HealthScoreResult,
        fallback: FormalReport
    ): FormalReport? {
        return try {
            val root = JSONObject(rawResponseJson)
            val textBuilder = StringBuilder()

            // Dukung baik struktur outputs[] maupun steps[] dari Interactions API
            val steps = root.optJSONArray("steps")
            if (steps != null) {
                for (i in 0 until steps.length()) {
                    val step = steps.optJSONObject(i) ?: continue
                    if (step.optString("type") == "model_output") {
                        val content = step.optJSONArray("content") ?: continue
                        for (j in 0 until content.length()) {
                            val part = content.optJSONObject(j) ?: continue
                            if (part.optString("type") == "text") textBuilder.append(part.optString("text"))
                        }
                    }
                }
            }
            if (textBuilder.isEmpty()) {
                val outputs = root.optJSONArray("outputs")
                if (outputs != null) {
                    for (i in 0 until outputs.length()) {
                        val out = outputs.optJSONObject(i) ?: continue
                        if (out.has("text")) textBuilder.append(out.optString("text"))
                    }
                }
            }

            val payloadText = textBuilder.toString().trim()
                .removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            if (payloadText.isEmpty()) return null

            val payload = jsonParser.decodeFromString<GeminiFormalPayload>(payloadText)
            if (payload.kesimpulan.isBlank()) return null

            val parsedChecks = payload.checklist_biaya.map { item ->
                val tier = runCatching { CostTier.valueOf(item.tier.uppercase().trim()) }
                    .getOrDefault(CostTier.RP_0_VISUAL)
                CostOrderedCheck(tier, item.langkah, item.alasan)
            }.sortedBy { it.tier.ordinal }.ifEmpty { fallback.checklistBiaya }

            val risk = runCatching { DrivingRiskLevel.valueOf(payload.risiko_berkendara.uppercase().trim()) }
                .getOrDefault(fallback.risikoBerkendara)

            FormalReport(
                kesimpulan = payload.kesimpulan,
                ringkasanPelanggan = payload.ringkasan_pelanggan.ifBlank { fallback.ringkasanPelanggan },
                anomali = payload.anomali.ifEmpty { fallback.anomali },
                kemungkinanPenyebab = payload.kemungkinan_penyebab.map {
                    ProbableCause(it.penyebab, it.alasan, it.tingkat_keyakinan)
                }.ifEmpty { fallback.kemungkinanPenyebab },
                prosedurPemeriksaan = parsedChecks.map { "[${it.tier.badge}] ${it.step}" },
                checklistBiaya = parsedChecks,
                risikoBerkendara = risk,
                dasarLogika = payload.dasar_logika.ifBlank { fallback.dasarLogika },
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
            JSONObject(rawBody).optJSONObject("error")?.optString("message")?.take(120) ?: rawBody.take(120)
        } catch (_: Exception) {
            rawBody.take(120)
        }
    }
}
