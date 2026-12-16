package edu.gcp.schedule.domain

import edu.gcp.schedule.data.prefs.CampusExam
import java.time.LocalDate

object ExamTerms {
    const val LEGACY = "未分类（旧数据）"
    fun label(term: String): String = TermFormat.normalize(term)?.let {
        val parts = it.split('-')
        "${parts[0]}–${parts[1]}学年 · 第${parts[2]}学期"
    } ?: LEGACY

    fun current(today: LocalDate = LocalDate.now()): String {
        val year = if (today.monthValue >= 8) today.year else today.year - 1
        return "$year-${year + 1}-${if (today.monthValue in 2..7) 2 else 1}"
    }

    fun replaceTerm(old: List<CampusExam>, term: String, items: List<CampusExam>): List<CampusExam> {
        val normalized = requireNotNull(TermFormat.normalize(term)) { "请先在教务页面选择学年与学期" }
        require(items.all { it.term.isBlank() || TermFormat.sameTerm(it.term, normalized) }) { "考试学期与所选学期不一致" }
        return (old.filterNot { TermFormat.sameTerm(it.term, normalized) } + items.map { it.copy(term = normalized) })
            .distinct().sortedBy { it.date + it.start }
    }
}
