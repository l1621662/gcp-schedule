package edu.gcp.schedule.data.jw

import edu.gcp.schedule.data.prefs.CampusExam
import kotlinx.serialization.json.*
import java.time.LocalDate
import java.time.LocalTime

object ZhengfangExamParser {
    data class Import(val term: String, val exams: List<CampusExam>)
    fun parseImport(body: String): Import {
        require(!body.startsWith("ERR:")) { body.removePrefix("ERR:") }
        val root = Json.parseToJsonElement(body).jsonObject
        val term = requireNotNull(edu.gcp.schedule.domain.TermFormat.normalize(root["term"]?.jsonPrimitive?.contentOrNull)) {
            "取不到考试学期，请在教务页面选择学年与学期后重试"
        }
        return Import(term, parse(root.getValue("items").toString()).map { it.copy(term = term) })
    }
    fun parse(body: String): List<CampusExam> {
        require(!body.startsWith("ERR:")) { body.removePrefix("ERR:") }
        val rows = Json.parseToJsonElement(body).jsonArray
        return rows.map { element ->
            val row = element.jsonObject
            fun field(vararg keys: String) = keys.firstNotNullOfOrNull { key ->
                row[key]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            }.orEmpty()
            val name = field("kcmc", "kskcmc")
            require(name.isNotBlank()) { "考试数据缺少课程名称" }
            val raw = field("kssj", "kssjms")
            val date = field("ksrq", "ksrqxs").ifBlank { Regex("\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}").find(raw)?.value.orEmpty() }.replace('/', '-')
            val times = Regex("\\d{1,2}:\\d{2}").findAll(raw).map { it.value.padStart(5, '0') }.toList()
            val start = field("kssjks", "kssksj").ifBlank { times.getOrNull(0).orEmpty() }.padStart(5, '0')
            val end = field("kssjjs", "ksjssj").ifBlank { times.getOrNull(1).orEmpty() }.padStart(5, '0')
            val normalizedDate = runCatching {
                val parts = date.split('-').map(String::toInt)
                LocalDate.of(parts[0], parts[1], parts[2]).toString()
            }.getOrElse { error("《$name》缺少有效考试日期，请确认教务已公布安排") }
            require(runCatching { LocalTime.parse(start).isBefore(LocalTime.parse(end)) }.getOrDefault(false)) {
                "《$name》缺少有效考试起止时间"
            }
            CampusExam(name, normalizedDate, start, end, field("cdmc", "ksdd", "jsmc", "js_mc"), field("zwh", "zwxh"))
        }.distinct()
    }
}
