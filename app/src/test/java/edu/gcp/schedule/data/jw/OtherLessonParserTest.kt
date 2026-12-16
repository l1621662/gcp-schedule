package edu.gcp.schedule.data.jw

import org.junit.Assert.*
import org.junit.Test

class OtherLessonParserTest {
    @Test fun parsesInlineCoursesWithBothTeacherSeparators() {
        val courses = OtherLessonParser.parseText("其它课程： 体育3李明华(共7周)/2-8周/无;体育3（定向运动俱乐部） 王立新(共12周)/5-8周,11-18周/无;")
        assertEquals(2, courses.size)
        assertEquals("体育3", courses[0].name)
        assertEquals("李明华", courses[0].teacher)
        assertEquals("2-8周", courses[0].weeks)
        assertEquals("无", courses[0].room)
        assertEquals("体育3（定向运动俱乐部）", courses[1].name)
        assertEquals("王立新", courses[1].teacher)
        assertEquals("5-8周,11-18周", courses[1].weeks)
    }

    @Test fun supportsFullWidthPunctuationAndNamedLocation() {
        val course = OtherLessonParser.parseText("其他课程：摄影 陈老师（共4周）／3-6周／艺术楼；").single()
        assertEquals("摄影", course.name)
        assertEquals("陈老师", course.teacher)
        assertEquals("艺术楼", course.room)
    }

    @Test fun preservesAmbiguousTitleWithoutInventingTeacher() {
        val course = OtherLessonParser.parseText("其它课程:电影鉴赏(共8周)/1-8周/线上;").single()
        assertEquals("电影鉴赏", course.name)
        assertEquals("", course.teacher)
    }

    @Test fun handlesBothExtractFormats() {
        val courses = OtherLessonParser.parseExtractJson("""[{"raw":"其它课程：摄影 张老师(共4周)/1-4周/A101;"},{"name":"绘画","weeks":"5-8周","room":"B201","teacher":"李老师"}]""")
        assertEquals(2, courses.size)
        assertEquals("张老师", courses[0].teacher)
        assertEquals("绘画", courses[1].name)
    }

    @Test fun emptyFooterProducesNoFakeLesson() {
        assertTrue(OtherLessonParser.parseText("其它课程：").isEmpty())
    }
}
