package com.example.domain

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "OwnerAiFinancialAnalyst"

sealed interface AiNarrativeUiState {
    data object Idle : AiNarrativeUiState
    data object Loading : AiNarrativeUiState
    data class Streaming(val text: String) : AiNarrativeUiState
    data class Success(val text: String) : AiNarrativeUiState
    data class Error(val message: String) : AiNarrativeUiState
}

/**
 * Gemini-powered Executive Financial Advisor via Firebase AI Logic (gemini-3.8-flash).
 * Strictly grounded in actual computed financial figures from FinancialCalculationEngine.
 */
class OwnerAiFinancialAnalyst {

    private val model by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            systemInstruction = content {
                text(
                    """
                    Anda adalah Senior Financial Controller & Business Advisor profesional untuk Owner ReShoes Shoecare.
                    ATURAN KETAT:
                    1. Gunakan HANYA angka riil yang diberikan dalam data. JANGAN PERNAH mengarang atau mengasumsikan angka baru.
                    2. Jika suatu pos bernilai Rp0 atau data belum lengkap, nyatakan secara jujur dan jelas.
                    3. Tulis dalam Bahasa Indonesia eksekutif yang ringkas, tajam, dan mudah dipahami Owner bisnis.
                    4. Struktur wajib mencakup 8 bagian:
                       1) Executive Summary
                       2) Financial Performance
                       3) Operational Performance
                       4) Financial Impact
                       5) Business Risk
                       6) Strategic Insight
                       7) Recommended Actions (spesifik & terukur)
                       8) Priority Level (Tinggi / Sedang / Rendah)
                    5. Jawab langsung isi analisis tanpa basa-basi pembuka.
                    """.trimIndent()
                )
            }
        )
    }

    fun streamExecutiveAnalysis(analytics: OwnerFinancialAnalytics): Flow<AiNarrativeUiState> = flow {
        emit(AiNarrativeUiState.Loading)
        val payload = FinancialCalculationEngine.buildAiPromptSummary(analytics)
        val prompt = """
            Berikut data keuangan & operasional aktual ReShoes yang telah terverifikasi (akrual, bebas double-counting):
            $payload

            Susun narasi analisis keuangan eksekutif sesuai kerangka What Happened, So What, Why It Happened, dan Now What dalam 8 bagian wajib.
        """.trimIndent()

        val buffer = StringBuilder()
        try {
            withTimeout(60_000L) {
                model.generateContentStream(prompt).collect { chunk ->
                    val piece = chunk.text.orEmpty()
                    if (piece.isNotEmpty()) {
                        buffer.append(piece)
                        emit(AiNarrativeUiState.Streaming(buffer.toString()))
                    }
                }
            }
            if (buffer.isNotBlank()) {
                emit(AiNarrativeUiState.Success(buffer.toString()))
            } else {
                emit(AiNarrativeUiState.Error("Model AI tidak mengembalikan teks analisis. Coba ulangi."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI financial analysis timed out", e)
            emit(AiNarrativeUiState.Error("Analisis AI melebihi batas waktu 60 detik. Periksa koneksi lalu coba lagi."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI financial analysis failed", e)
            emit(AiNarrativeUiState.Error(e.localizedMessage ?: "Gagal terhubung ke layanan Gemini AI."))
        }
    }
}
