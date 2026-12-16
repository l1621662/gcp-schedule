package edu.gcp.schedule.ui.campusinfo

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import edu.gcp.schedule.JwImportActivity
import edu.gcp.schedule.SubpageActivity
import edu.gcp.schedule.SubpageScreen
import edu.gcp.schedule.data.prefs.CampusInfoStore
import edu.gcp.schedule.domain.ExamTerms
import edu.gcp.schedule.domain.TermFormat
import edu.gcp.schedule.ui.jwvw.JwImportMode
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampusInfoScreen(inbox: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { CampusInfoStore(context) }
    val messages by store.messages.collectAsStateWithLifecycle(emptyList())
    val exams by store.exams.collectAsStateWithLifecycle(emptyList())
    val knownTerms by store.examTerms.collectAsStateWithLifecycle(emptySet())
    val scope = rememberCoroutineScope()
    val termGroups = exams.groupBy { TermFormat.normalize(it.term).orEmpty() }
    val terms = (termGroups.keys + knownTerms).sortedWith(compareByDescending<String> { it.isNotBlank() }.thenByDescending { it })
    var selectedTerm by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(terms) {
        if (selectedTerm !in terms) selectedTerm = terms.firstOrNull { it == ExamTerms.current() } ?: terms.firstOrNull()
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text(if (inbox) "信箱" else "考试信息") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } },
            actions = {
                if (!inbox) TextButton(onClick = { JwImportActivity.start(context, JwImportMode.Exams) }) { Text("从教务导入") }
            })
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (inbox) {
                if (messages.isEmpty()) item { Text("暂无消息。考试提醒和课表变化会显示在这里。") }
                items(messages, key = { it.id }) { message ->
                    Card(onClick = {
                        scope.launch {
                            store.markRead(message.id)
                            message.timetableId?.let { edu.gcp.schedule.Graph.repository(context).setCurrentTimetable(it) }
                            val target = SubpageScreen.entries.firstOrNull { it.name == message.destination }
                            if (target != null) SubpageActivity.start(context, target)
                        }
                    }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text((if (message.read) "" else "未读 · ") + message.title, style = MaterialTheme.typography.titleMedium)
                            Text(message.body)
                            Text(DateTimeFormatter.ofPattern("M月d日 HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(message.createdAt)), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            } else {
                item { Text("考试前一天和当天将提醒；请在考试安排变动后重新导入。", style = MaterialTheme.typography.bodySmall) }
                if (terms.isEmpty()) item { Text("暂无考试信息，请点击右上角从教务导入。") }
                terms.groupBy { if (it.isBlank()) ExamTerms.LEGACY else it.substringBeforeLast('-') + "学年" }.forEach { (year, yearTerms) ->
                    item(key = "year-$year") { Text(year, style = MaterialTheme.typography.titleMedium) }
                    yearTerms.forEach { term ->
                        val termExams = termGroups[term].orEmpty().sortedBy { it.date + it.start }
                        item(key = "term-$term") {
                            OutlinedButton(onClick = { selectedTerm = if (selectedTerm == term) null else term }, modifier = Modifier.fillMaxWidth()) {
                                Text((if (term.isBlank()) "旧版考试记录" else "第${term.substringAfterLast('-')}学期") + " · ${termExams.size} 场 · " + if (selectedTerm == term) "收起" else "展开")
                            }
                        }
                        if (selectedTerm == term && termExams.isEmpty()) item { Text("该学期暂无考试安排。") }
                        if (selectedTerm == term) items(termExams) { exam ->
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(exam.name, style = MaterialTheme.typography.titleMedium)
                                    Text("${exam.date}  ${exam.start}–${exam.end}")
                                    Text("地点：${exam.room.ifBlank { "待公布" }}")
                                    if (exam.seat.isNotBlank()) Text("座位：${exam.seat}")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
