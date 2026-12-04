package com.example.data.repository

import com.example.data.model.InstalledAppInfo
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

sealed interface CommandAction {
    data class RespondOnly(val reply: String) : CommandAction
    data class LaunchApp(val app: InstalledAppInfo, val reply: String) : CommandAction
    data class AddTask(val taskTitle: String, val reply: String) : CommandAction
    data class MediaControl(val action: MediaActionType, val reply: String) : CommandAction
    data class NavigateTab(val tabIndex: Int, val reply: String) : CommandAction
    data object NeedsOnlineAi : CommandAction
}

enum class MediaActionType {
    PLAY,
    PAUSE,
    NEXT,
    PREVIOUS
}

class OfflineCommandEngine {

    fun tryHandleCommand(
        rawInput: String,
        installedApps: List<InstalledAppInfo>,
        forceOffline: Boolean
    ): CommandAction {
        val text = rawInput.trim()
        val lower = text.lowercase(Locale.ROOT)

        // 1. Time & Thai Buddhist Calendar Date
        if (lower.contains("กี่โมง") || lower.contains("เวลา") || lower.contains("time")) {
            val cal = Calendar.getInstance()
            val timeStr = SimpleDateFormat("HH:mm น.", Locale("th", "TH")).format(cal.time)
            return CommandAction.RespondOnly("ตอนนี้เวลา $timeStr ครับ (ประมวลผลแบบออฟไลน์)")
        }

        if (lower.contains("วันอะไร") || lower.contains("วันที่") || lower.contains("today") || lower.contains("date")) {
            val cal = Calendar.getInstance()
            val beYear = cal.get(Calendar.YEAR) + 543
            val dayMonth = SimpleDateFormat("EEEEที่ d MMMM", Locale("th", "TH")).format(cal.time)
            return CommandAction.RespondOnly("วันนี้คือ$dayMonth พ.ศ. $beYear ครับ (โหมดออฟไลน์)")
        }

        // 2. Media controls
        if (lower == "เล่นเพลง" || lower.contains("เปิดเพลง") || lower == "play" || lower == "play music") {
            return CommandAction.MediaControl(MediaActionType.PLAY, "กำลังเล่นเพลงให้ครับ")
        }
        if (lower.contains("หยุดเพลง") || lower.contains("พักเพลง") || lower == "pause" || lower == "stop music") {
            return CommandAction.MediaControl(MediaActionType.PAUSE, "หยุดพักเพลงชั่วคราวให้แล้วครับ")
        }
        if (lower.contains("เพลงถัดไป") || lower.contains("เพลงต่อไป") || lower == "next") {
            return CommandAction.MediaControl(MediaActionType.NEXT, "เปลี่ยนเป็นเพลงถัดไปครับ")
        }
        if (lower.contains("เพลงก่อนหน้า") || lower.contains("previous")) {
            return CommandAction.MediaControl(MediaActionType.PREVIOUS, "ย้อนกลับไปเพลงก่อนหน้าครับ")
        }

        // 3. Navigation shortcuts
        if (lower.contains("ดูข่าว") || lower.contains("ข่าวล่าสุด") || lower.contains("เปิดข่าว")) {
            return CommandAction.NavigateTab(2, "พาไปที่หน้าอัปเดตข่าวล่าสุดให้แล้วครับ")
        }
        if (lower.contains("เปิดไฟล์") || lower.contains("จัดการไฟล์") || lower.contains("file manager")) {
            return CommandAction.NavigateTab(4, "เปิดหน้าจัดการไฟล์ในเครื่องให้แล้วครับ")
        }
        if (lower.contains("แดชบอร์ด") || lower.contains("สรุปงาน") || lower.contains("งานวันนี้")) {
            return CommandAction.NavigateTab(1, "เปิดแดชบอร์ดสรุปงานรายวันให้แล้วครับ")
        }
        if (lower.contains("เครื่องเล่นวิดีโอ") || lower.contains("ดูวิดีโอ") || lower.contains("google drive") || lower.contains("google รูป")) {
            return CommandAction.NavigateTab(3, "เปิดหน้าเครื่องเล่นเพลงและวิดีโอให้แล้วครับ")
        }

        // 4. Add task offline/online ("เพิ่มงาน ...", "จดงาน ...", "add task ...")
        val taskPrefixes = listOf("เพิ่มงาน ", "จดงาน ", "สร้างงาน ", "เตือนความจำ ", "add task ")
        for (prefix in taskPrefixes) {
            if (lower.startsWith(prefix)) {
                val taskTitle = text.substring(prefix.length).trim()
                if (taskTitle.isNotEmpty()) {
                    return CommandAction.AddTask(
                        taskTitle = taskTitle,
                        reply = "เพิ่มงาน \"$taskTitle\" ลงในรายการงานวันนี้เรียบร้อยครับ"
                    )
                }
            }
        }

        // 5. Launch installed app ("เปิดแอป ...", "เปิด ...")
        if (lower.startsWith("เปิดแอป ") || lower.startsWith("เปิด ") || lower.startsWith("open ")) {
            val query = text
                .removePrefix("เปิดแอป ")
                .removePrefix("เปิด ")
                .removePrefix("open ")
                .removePrefix("OPEN ")
                .trim()
                .lowercase(Locale.ROOT)
            if (query.isNotEmpty()) {
                val match = installedApps.firstOrNull {
                    it.label.lowercase(Locale.ROOT).contains(query) ||
                        it.packageName.lowercase(Locale.ROOT).contains(query)
                }
                if (match != null) {
                    return CommandAction.LaunchApp(
                        app = match,
                        reply = "กำลังเปิดแอป ${match.label} ให้ครับ"
                    )
                } else if (forceOffline) {
                    return CommandAction.RespondOnly(
                        "ไม่พบแอป \"$query\" ในเครื่อง หรือลองไปเลือกเปิดจากแท็บ ไฟล์ & แอป ได้เลยครับ"
                    )
                }
            }
        }

        // 6. Help in offline mode
        if (forceOffline) {
            if (lower.contains("ช่วย") || lower.contains("ทำอะไรได้") || lower.contains("คำสั่ง") || lower.contains("สวัสดี")) {
                return CommandAction.RespondOnly(
                    """
                    สวัสดีครับ ขณะนี้ทำงานในโหมดออฟไลน์ สามารถใช้คำสั่งพื้นฐานได้ทันที:
                    • "กี่โมงแล้ว" / "วันนี้วันอะไร"
                    • "เพิ่มงาน [ชื่องาน]"
                    • "เปิด [ชื่อแอป]" เช่น เปิดเบราว์เซอร์, เปิดตั้งค่า
                    • "เล่นเพลง" / "หยุดเพลง" / "เพลงถัดไป"
                    • "เปิดจัดการไฟล์" / "สรุปงาน" / "เปิดข่าว"
                    """.trimIndent()
                )
            }
            return CommandAction.RespondOnly(
                "ตอนนี้อยู่ในโหมดออฟไลน์ครับ สามารถสั่งคำสั่งพื้นฐานได้ เช่น \"กี่โมงแล้ว\", \"เพิ่มงาน ส่งเอกสาร\", \"เล่นเพลง\", \"เปิดจัดการไฟล์\" หรือปิดโหมดออฟไลน์เมื่อต่อเน็ตเพื่อคุยกับ เจมิไน เอไอ ครับ"
            )
        }

        return CommandAction.NeedsOnlineAi
    }
}
