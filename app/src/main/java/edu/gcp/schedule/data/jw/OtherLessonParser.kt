package edu.gcp.schedule.data.jw

import edu.gcp.schedule.data.prefs.OtherLesson
import kotlinx.serialization.json.*

/** 正方表格底部「其它课程」原文与卡片两种结构共用的解析入口。 */
object OtherLessonParser {
    fun parseExtractJson(payload: String): List<OtherLesson> =
        Json.parseToJsonElement(payload).jsonArray.flatMap { element ->
            val row = element.jsonObject
            fun field(key: String) = row[key]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val raw = field("raw")
            if (raw.isNotBlank()) parseText(raw) else {
                val name = field("name")
                if (name.isBlank()) emptyList() else listOf(OtherLesson(name, field("weeks"), field("room"), field("teacher")))
            }
        }.distinct()

    fun parseText(raw: String): List<OtherLesson> {
        val body = raw.replace(Regex("^\\s*其[他它]课程\\s*[：:]?"), "").trim()
        return body.split(Regex("[;；]" )).mapNotNull { entry ->
            if (entry.isBlank()) return@mapNotNull null
            val parts = entry.trim().split(Regex("[/／]"), limit = 3)
            // header = 课名 + 教师 + （共 N 周），周次与地点以 / 分隔。
            val header = parts[0].replace(Regex("[（(]\\s*共\\s*\\d+\\s*周\\s*[）)]"), "").trim()
            if (header.isBlank()) return@mapNotNull null
            val separated = Regex("^(.+?)\\s+([^\\s]+)$").matchEntire(header)
                ?: Regex("^(.+?\\d+)([\\p{IsHan}]{2,4})$").matchEntire(header)
            // 无可靠边界时保留完整标题，不猜测汉字长度来截断课程名。
            val name = separated?.groupValues?.get(1)?.trim() ?: header
            val teacher = separated?.groupValues?.get(2)?.trim().orEmpty()
            OtherLesson(name, parts.getOrNull(1)?.trim().orEmpty(), parts.getOrNull(2)?.trim().orEmpty(), teacher)
        }
    }
}
