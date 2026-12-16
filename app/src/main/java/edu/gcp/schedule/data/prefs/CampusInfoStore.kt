package edu.gcp.schedule.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.campusInfo by preferencesDataStore("campus_info")

@Serializable
data class OtherLesson(val name: String, val weeks: String = "", val room: String = "", val teacher: String = "")

@Serializable
data class CampusExam(
    val name: String, val date: String = "", val start: String = "", val end: String = "",
    val room: String = "", val seat: String = "",
    val term: String = "",
)

@Serializable
data class CampusMessage(
    val id: String, val title: String, val body: String, val destination: String,
    val createdAt: Long = System.currentTimeMillis(), val read: Boolean = false,
    val timetableId: Long? = null,
)

class CampusInfoStore(context: Context) {
    private val data = context.applicationContext.campusInfo
    private val json = Json { ignoreUnknownKeys = true }
    private val messageKey = stringPreferencesKey("messages")
    private val examKey = stringPreferencesKey("exams")
    private val examTermsKey = stringSetPreferencesKey("exam_terms")
    val messages = data.data.map { json.decodeFromString<List<CampusMessage>>(it[messageKey] ?: "[]") }
    val exams = data.data.map { json.decodeFromString<List<CampusExam>>(it[examKey] ?: "[]") }
    val examTerms = data.data.map { it[examTermsKey].orEmpty() }
    fun otherLessons(id: Long) = data.data.map {
        json.decodeFromString<List<OtherLesson>>(it[stringPreferencesKey("other_$id")] ?: "[]")
    }
    suspend fun saveOtherLessons(id: Long, items: List<OtherLesson>) {
        data.edit { it[stringPreferencesKey("other_$id")] = json.encodeToString(items.distinct()) }
    }
    suspend fun saveExams(term: String, items: List<CampusExam>) {
        data.edit {
            val old = json.decodeFromString<List<CampusExam>>(it[examKey] ?: "[]")
            it[examKey] = json.encodeToString(edu.gcp.schedule.domain.ExamTerms.replaceTerm(old, term, items))
            val normalized = requireNotNull(edu.gcp.schedule.domain.TermFormat.normalize(term))
            it[examTermsKey] = it[examTermsKey].orEmpty() + normalized
        }
    }
    suspend fun post(message: CampusMessage) {
        data.edit { prefs ->
            val old = json.decodeFromString<List<CampusMessage>>(prefs[messageKey] ?: "[]")
            if (old.none { it.id == message.id }) prefs[messageKey] = json.encodeToString((listOf(message) + old).take(200))
        }
    }
    suspend fun markRead(id: String) {
        data.edit { prefs ->
            val old = json.decodeFromString<List<CampusMessage>>(prefs[messageKey] ?: "[]")
            prefs[messageKey] = json.encodeToString(old.map { if (it.id == id) it.copy(read = true) else it })
        }
    }
}
