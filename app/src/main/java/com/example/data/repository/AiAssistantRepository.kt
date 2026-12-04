package com.example.data.repository

import android.util.Log
import com.example.data.model.AiCommsAnalysis
import com.example.data.model.ChatRole
import com.example.data.model.CommsPlatform
import com.example.data.model.NewsArticle
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiAssistantRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class AiAssistantRepository {

    private val assistantSystemInstruction: Content = content {
        text(
            """
            คุณคือ "คู่คิด เอไอ" ผู้ช่วยส่วนตัวอัจฉริยะภาษาไทยบนสมาร์ทโฟนของเจ้าของเครื่อง
            หลักการตอบ:
            1. สื่อสารภาษาไทยที่เป็นธรรมชาติ สุภาพ กระชับ ชัดเจน และอ่านง่าย
            2. หากผู้ใช้ถามในโหมดสนทนาเสียงแบบเรียลไทม์ ให้ตอบกระชับ ไม่ใช้สัญลักษณ์ Markdown ซับซ้อนเพื่อให้เสียงพูดอ่านได้ลื่นไหล
            3. ช่วยเหลือได้ทั้งการสรุปข่าวสาร, ร่างข้อความตอบกลับ อีเมล / ไลน์ / เมสเซนเจอร์ / เฟซบุ๊ก, จัดตารางงานรายวัน, แนะนำการเปิดแอป/ไฟล์ และสรุปเอกสาร
            4. ห้ามแต่งข้อมูลหรืออ้างว่าดำเนินการส่งข้อความ/เปิดแอปสำเร็จถ้าไม่ใช่ผลลัพธ์จริง
            """.trimIndent()
        )
    }

    private fun createChatModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = assistantSystemInstruction,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryChatModel by lazy {
        createChatModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackChatModel by lazy {
        createChatModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val commsSchema = Schema.obj(
        properties = mapOf(
            "summaryTh" to Schema.string(description = "Concise Thai summary of the incoming message"),
            "politeReply" to Schema.string(description = "Polite formal Thai reply draft"),
            "casualReply" to Schema.string(description = "Friendly casual Thai reply draft"),
            "conciseReply" to Schema.string(description = "Short direct Thai reply draft")
        )
    )

    private fun createCommsModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = assistantSystemInstruction,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = commsSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryCommsModel by lazy {
        createCommsModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackCommsModel by lazy {
        createCommsModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel = primaryChatModel,
        fallback: GenerativeModel = fallbackChatModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    fun streamChatReply(
        historyPairs: List<Pair<ChatRole, String>>,
        userMessage: String
    ): Flow<String> = flow {
        val chatHistory = historyPairs
            .filter { it.first == ChatRole.USER || it.first == ChatRole.ASSISTANT }
            .takeLast(12)
            .map { (role, text) ->
                content(if (role == ChatRole.USER) "user" else "model") {
                    text(text)
                }
            }

        val accumulated = runWithFallback { model ->
            val chat = model.startChat(history = chatHistory)
            val buffer = StringBuilder()
            chat.sendMessageStream(userMessage).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    emit(buffer.toString())
                }
            }
            buffer.toString()
        }
        if (accumulated.isBlank()) {
            throw IllegalStateException("เอไอไม่ได้ส่งข้อความตอบกลับ กรุณาลองใหม่อีกครั้ง")
        }
    }

    suspend fun summarizeNewsDigest(articles: List<NewsArticle>): String {
        if (articles.isEmpty()) return "ยังไม่มีข่าวสำหรับสรุป"
        val headlinesText = articles.take(8).mapIndexed { index, article ->
            "${index + 1}. [${article.source}] ${article.title}"
        }.joinToString("\n")

        val prompt = """
            สรุปข่าวล่าสุดต่อไปนี้เป็นภาษาไทยให้เข้าใจง่ายภายใน 4-5 ข้อสั้นๆ พร้อมประเด็นสำคัญที่ควรรู้ในวันนี้:
            $headlinesText
        """.trimIndent()

        return runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                chunk.text?.let { buffer.append(it) }
            }
            buffer.toString().ifBlank {
                throw IllegalStateException("ไม่สามารถสรุปข่าวได้ในขณะนี้")
            }
        }
    }

    suspend fun summarizeFileContent(fileName: String, contentSnippet: String): String {
        val prompt = """
            ช่วยสรุปใจความสำคัญของไฟล์ชื่อ "$fileName" เป็นภาษาไทยอย่างชัดเจน:
            ---
            ${contentSnippet.take(10_000)}
            ---
        """.trimIndent()

        return runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                chunk.text?.let { buffer.append(it) }
            }
            buffer.toString().ifBlank {
                throw IllegalStateException("ไม่สามารถสรุปเนื้อหาไฟล์ได้")
            }
        }
    }

    suspend fun analyzeAndDraftReply(
        platform: CommsPlatform,
        senderName: String,
        incomingMessage: String
    ): AiCommsAnalysis {
        val prompt = """
            วิเคราะห์ข้อความจากช่องทาง ${platform.labelTh} โดยผู้ส่ง "$senderName":
            "$incomingMessage"
            
            จงสรุปเนื้อหาสั้นๆ เป็นภาษาไทย (summaryTh) และร่างข้อความตอบกลับภาษาไทยที่เหมาะสม 3 แบบ:
            - politeReply: สุภาพทางการ
            - casualReply: เป็นกันเองอบอุ่น
            - conciseReply: สั้นกระชับได้ใจความ
        """.trimIndent()

        val jsonText = runWithFallback(
            primary = primaryCommsModel,
            fallback = fallbackCommsModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                chunk.text?.let { buffer.append(it) }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("เอไอไม่สามารถร่างคำตอบได้ กรุณาลองใหม่")
        }

        val json = JSONObject(jsonText)
        return AiCommsAnalysis(
            summaryTh = json.optString("summaryTh", "สรุปไม่สำเร็จ"),
            politeReply = json.optString("politeReply", ""),
            casualReply = json.optString("casualReply", ""),
            conciseReply = json.optString("conciseReply", "")
        )
    }
}
