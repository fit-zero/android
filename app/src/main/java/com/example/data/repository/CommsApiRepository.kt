package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.model.CommsPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class FetchedPlatformMessage(
    val platform: CommsPlatform,
    val senderName: String,
    val messageText: String
)

class CommsApiRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun sendLinePushMessage(
        channelAccessToken: String,
        targetUserId: String,
        replyText: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (channelAccessToken.isBlank() || targetUserId.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("กรุณากรอกโทเค็นช่องทางไลน์และรหัสผู้รับในหน้าตั้งค่าเอพีไอก่อนส่ง")
            )
        }
        try {
            val payload = JSONObject().apply {
                put("to", targetUserId)
                put(
                    "messages",
                    JSONArray().put(
                        JSONObject().apply {
                            put("type", "text")
                            put("text", replyText)
                        }
                    )
                )
            }
            val request = Request.Builder()
                .url("https://api.line.me/v2/bot/message/push")
                .addHeader("Authorization", "Bearer $channelAccessToken")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success("ส่งข้อความไปยังไลน์สำเร็จ")
                } else {
                    val errBody = response.body?.string().orEmpty()
                    Result.failure(
                        IllegalStateException("ไลน์เอพีไอปฏิเสธ (${response.code}): ${errBody.take(160)}")
                    )
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendMessengerReply(
        pageAccessToken: String,
        recipientPsid: String,
        replyText: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (pageAccessToken.isBlank() || recipientPsid.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("กรุณากรอกโทเค็นเพจเฟซบุ๊กและรหัสผู้รับในหน้าตั้งค่าเอพีไอ")
            )
        }
        try {
            val payload = JSONObject().apply {
                put("recipient", JSONObject().put("id", recipientPsid))
                put("messaging_type", "RESPONSE")
                put("message", JSONObject().put("text", replyText))
            }
            val url = "https://graph.facebook.com/v19.0/me/messages?access_token=$pageAccessToken"
            val request = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success("ส่งข้อความผ่านเฟซบุ๊ก เมสเซนเจอร์ สำเร็จ")
                } else {
                    val errBody = response.body?.string().orEmpty()
                    Result.failure(
                        IllegalStateException("เฟซบุ๊กเอพีไอ (${response.code}): ${errBody.take(160)}")
                    )
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchFacebookMessengerConversations(
        pageAccessToken: String
    ): Result<List<FetchedPlatformMessage>> = withContext(Dispatchers.IO) {
        if (pageAccessToken.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("กรุณากรอกโทเค็นเพจเฟซบุ๊กเพื่อดึงแชทจากเฟซบุ๊ก / เมสเซนเจอร์เอพีไอ")
            )
        }
        try {
            val url =
                "https://graph.facebook.com/v19.0/me/conversations?fields=participants,messages.limit(3){message,from,created_time}&access_token=$pageAccessToken"
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("ดึงแชทเฟซบุ๊กเอพีไอไม่สำเร็จ (${response.code}): ${bodyStr.take(160)}")
                    )
                }
                val root = JSONObject(bodyStr)
                val dataArray = root.optJSONArray("data") ?: JSONArray()
                val fetched = mutableListOf<FetchedPlatformMessage>()
                for (i in 0 until dataArray.length()) {
                    val conv = dataArray.optJSONObject(i) ?: continue
                    val msgs = conv.optJSONObject("messages")?.optJSONArray("data") ?: continue
                    val latest = msgs.optJSONObject(0) ?: continue
                    val text = latest.optString("message", "").trim()
                    val sender = latest.optJSONObject("from")?.optString("name", "ผู้ติดต่อเฟซบุ๊ก")
                        ?: "ผู้ติดต่อเฟซบุ๊ก"
                    if (text.isNotEmpty()) {
                        fetched.add(
                            FetchedPlatformMessage(
                                platform = CommsPlatform.MESSENGER,
                                senderName = sender,
                                messageText = text
                            )
                        )
                    }
                }
                Result.success(fetched)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendEmailViaWebhook(
        webhookUrl: String,
        toOrSubject: String,
        body: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (webhookUrl.isBlank()) {
            return@withContext Result.failure(IllegalStateException("ยังไม่ได้ตั้งค่าลิงก์เว็บฮุกอีเมล"))
        }
        try {
            val payload = JSONObject().apply {
                put("subject", "ตอบกลับ: $toOrSubject")
                put("body", body)
            }
            val request = Request.Builder()
                .url(webhookUrl)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success("ส่งอีเมลผ่านเว็บฮุกเอพีไอสำเร็จ")
                } else {
                    Result.failure(IllegalStateException("เว็บฮุกอีเมล (${response.code})"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun openNativeEmailComposer(context: Context, subject: String, body: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:")
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "ส่งอีเมลด้วย...").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        } catch (_: Exception) {
            false
        }
    }
}
