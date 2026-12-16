package edu.gcp.schedule.data.jw

import org.junit.Assert.*
import org.junit.Test

class CampusImportTest {
    @Test fun loginPageIsExpiredButOrdinaryErrorsAreNot() {
        assertTrue(ZfJwSession.isLoginResponse("<input type='password' id='mm'>"))
        assertTrue(ZfJwSession.isLoginResponse("901"))
        assertFalse(ZfJwSession.isLoginResponse("null"))
        assertFalse(ZfJwSession.isLoginResponse("{\"kbList\":[]}"))
        assertFalse(ZfJwSession.isLoginResponse("服务器维护"))
    }

    @Test fun parsesExamDatesWithoutSemesterWeekEstimates() {
        val exam = ZhengfangExamParser.parse("""[{"kcmc":"数据库","kssj":"2026-12-22 09:00-11:00","cdmc":"A101","zwh":"12"}]""").single()
        assertEquals("2026-12-22", exam.date)
        assertEquals("09:00", exam.start)
        assertEquals("11:00", exam.end)
        assertEquals("A101", exam.room)
        assertEquals("12", exam.seat)
    }

    @Test(expected = IllegalStateException::class)
    fun incompleteExamDoesNotOverwriteGoodRecords() {
        ZhengfangExamParser.parse("""[{"kcmc":"数据库","kssj":"待定"}]""")
    }

    @Test fun emptyResponseIsNormal() {
        assertTrue(ZhengfangExamParser.parse("[]").isEmpty())
    }
}
