package edu.gcp.schedule.data.jw

import edu.gcp.schedule.data.prefs.CampusExam
import edu.gcp.schedule.domain.ExamTerms
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ExamTermsTest {
    private fun exam(name: String, term: String = "") = CampusExam(name, "2026-12-20", "09:00", "11:00", term = term)

    @Test fun updatingOneTermKeepsOtherTermsAndLegacy() {
        val old = listOf(exam("旧记录"), exam("上学期", "2025-2026-2"), exam("旧考试", "2026-2027-1"))
        val result = ExamTerms.replaceTerm(old, "2026-2027学年第一学期", listOf(exam("新考试")))
        assertEquals(setOf("旧记录", "上学期", "新考试"), result.map { it.name }.toSet())
        assertEquals("2026-2027-1", result.single { it.name == "新考试" }.term)
    }

    @Test fun confirmedEmptyTermClearsOnlyThatTerm() {
        val result = ExamTerms.replaceTerm(listOf(exam("A", "2026-2027-1"), exam("B", "2025-2026-2")), "2026-2027-1", emptyList())
        assertEquals(listOf("B"), result.map { it.name })
    }

    @Test fun reimportIsIdempotent() {
        val once = ExamTerms.replaceTerm(emptyList(), "2026-2027-1", listOf(exam("A"), exam("A")))
        assertEquals(once, ExamTerms.replaceTerm(once, "2026-2027-1", listOf(exam("A"))))
    }

    @Test fun legacyDataDecodesWithoutInventingTerm() {
        val old = Json.decodeFromString<CampusExam>("""{"name":"旧考试","date":"2026-12-20"}""")
        assertEquals("", old.term)
        assertEquals(ExamTerms.LEGACY, ExamTerms.label(old.term))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownTermBeforeOverwrite() {
        ExamTerms.replaceTerm(emptyList(), "全部学期", listOf(exam("A")))
    }

    @Test fun importRetainsExplicitSemester() {
        val draft = ZhengfangExamParser.parseImport("""{"term":"2026-2027-1","items":[{"kcmc":"测试课","kssj":"2026-12-22 09:00-11:00"}]}""")
        assertEquals("2026-2027-1", draft.term)
        assertEquals("2026-2027-1", draft.exams.single().term)
    }
}
