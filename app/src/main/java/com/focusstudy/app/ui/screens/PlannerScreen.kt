package com.focusstudy.app.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.focusstudy.app.data.Chapter
import com.focusstudy.app.data.Difficulty
import com.focusstudy.app.data.StudyTopic
import com.focusstudy.app.data.Subject
import com.focusstudy.app.data.TopicWithContext
import com.focusstudy.app.ui.MainUiState
import com.focusstudy.app.ui.theme.AmberAccent
import com.focusstudy.app.ui.theme.EmeraldSuccess
import com.focusstudy.app.ui.theme.RoseError
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val SubjectColors = listOf(
    0xFF4F46E5L, // Indigo
    0xFF0D9488L, // Teal
    0xFFD97706L, // Amber
    0xFFE11D48L, // Rose
    0xFF7C3AEDL, // Violet
    0xFF0284C7L  // Sky
)

@Composable
fun PlannerScreen(
    state: MainUiState,
    selectedDateTopics: List<TopicWithContext>,
    onSelectDate: (LocalDate) -> Unit,
    onRebalance: () -> Unit,
    onAddSubject: (String, LocalDate, Long) -> Unit,
    onUpdateSubjectDate: (Long, LocalDate) -> Unit,
    onDeleteSubject: (Long) -> Unit,
    onAddChapter: (Long, String) -> Unit,
    onDeleteChapter: (Long) -> Unit,
    onAddTopic: (Long, Long, String, Int, Difficulty) -> Unit,
    onToggleTopic: (StudyTopic) -> Unit,
    onDeleteTopic: (Long) -> Unit,
    onStartFocus: (TopicWithContext) -> Unit,
    onAskAi: (TopicWithContext) -> Unit
) {
    val context = LocalContext.current
    var showAddSubject by remember { mutableStateOf(false) }
    var chapterTargetSubject by remember { mutableStateOf<Subject?>(null) }
    var topicTargetPair by remember { mutableStateOf<Pair<Subject, Chapter>?>(null) }

    val dates = remember { (0..13).map { LocalDate.now().plusDays(it.toLong()) } }
    val dateFmt = remember { DateTimeFormatter.ofPattern("MMM d") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Target Planner",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Auto-scheduled by completion date",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onRebalance,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Rebalance")
                }
            }
        }

        // Date Strip
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(dates) { date ->
                    val selected = date == state.selectedDate
                    val count = state.topics.count { !it.isCompleted && it.scheduledDate == date }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                        shadowElevation = if (selected) 2.dp else 0.dp,
                        modifier = Modifier.clickable { onSelectDate(date) }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(3),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = date.dayOfMonth.toString(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            count > 0 && selected -> Color.White
                                            count > 0 -> MaterialTheme.colorScheme.primary
                                            else -> Color.Transparent
                                        }
                                    )
                            )
                        }
                    }
                }
            }
        }

        // Selected Day Topics
        item {
            val heading = if (state.selectedDate == LocalDate.now()) {
                "Scheduled Today (${selectedDateTopics.sumOf { if (!it.topic.isCompleted) it.topic.estimatedMinutes else 0 }}m left)"
            } else {
                "Scheduled for ${state.selectedDate.format(dateFmt)}"
            }
            Text(
                text = heading,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        if (selectedDateTopics.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = "Light day — no incomplete topics scheduled on this date.",
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(selectedDateTopics, key = { "sel_${it.topic.id}" }) { item ->
                TopicQueueCard(
                    item = item,
                    onToggle = { onToggleTopic(item.topic) },
                    onFocus = { onStartFocus(item) },
                    onAskAi = { onAskAi(item) }
                )
            }
        }

        // Subjects & Chapters Header
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Subjects & Chapters",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Button(
                    onClick = { showAddSubject = true },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Subject")
                }
            }
        }

        items(state.scheduleSummary.subjectProgress, key = { "subj_${it.subject.id}" }) { sp ->
            val subj = sp.subject
            val subjColor = Color(subj.colorHex)
            val chapters = state.chapters.filter { it.subjectId == subj.id }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .width(5.dp)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(subjColor)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = subj.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${sp.completedTopics}/${sp.totalTopics} topics • ${sp.recommendedMinutesPerDay} min/day needed",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (sp.isBehind) RoseError else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = { onDeleteSubject(subj.id) }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete subject",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    val ratio = if (sp.totalTopics == 0) 0f else sp.completedTopics.toFloat() / sp.totalTopics
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(50)),
                        color = subjColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // Target Date button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.clickable {
                                val init = subj.targetDate
                                DatePickerDialog(
                                    context,
                                    { _, y, m, d ->
                                        onUpdateSubjectDate(subj.id, LocalDate.of(y, m + 1, d))
                                    },
                                    init.year,
                                    init.monthValue - 1,
                                    init.dayOfMonth
                                ).show()
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.CalendarMonth,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = subjColor
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Target: ${subj.targetDate.format(dateFmt)} (${if (sp.daysRemaining >= 0) "${sp.daysRemaining}d left" else "Overdue"})",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (sp.daysRemaining < 0) RoseError else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        TextButton(onClick = { chapterTargetSubject = subj }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Chapter")
                        }
                    }

                    // Chapters & topics inside subject
                    chapters.forEach { chapter ->
                        val chapterTopics = state.topics.filter { it.chapterId == chapter.id }
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = chapter.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = { topicTargetPair = subj to chapter },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text("+ Topic", style = MaterialTheme.typography.labelSmall)
                                    }
                                    IconButton(
                                        onClick = { onDeleteChapter(chapter.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete chapter",
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                chapterTopics.forEach { topic ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = { onToggleTopic(topic) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (topic.isCompleted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                                contentDescription = null,
                                                tint = if (topic.isCompleted) EmeraldSuccess else subjColor,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = topic.title,
                                                style = MaterialTheme.typography.bodySmall,
                                                textDecoration = if (topic.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                            )
                                            Text(
                                                text = "${topic.estimatedMinutes}m • ${topic.difficulty.label} • ${topic.scheduledDate?.format(dateFmt) ?: "Unscheduled"}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (topic.difficulty == Difficulty.HARD) AmberAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                onAskAi(
                                                    TopicWithContext(
                                                        topic = topic,
                                                        chapterTitle = chapter.title,
                                                        subjectName = subj.name,
                                                        subjectColorHex = subj.colorHex,
                                                        subjectTargetDate = subj.targetDate
                                                    )
                                                )
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.AutoAwesome,
                                                contentDescription = "Ask AI",
                                                modifier = Modifier.size(15.dp),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteTopic(topic.id) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = "Delete topic",
                                                modifier = Modifier.size(15.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddSubject) {
        AddSubjectDialog(
            onDismiss = { showAddSubject = false },
            onAdd = { name, date, color ->
                onAddSubject(name, date, color)
                showAddSubject = false
            }
        )
    }

    chapterTargetSubject?.let { subj ->
        AddChapterDialog(
            subjectName = subj.name,
            onDismiss = { chapterTargetSubject = null },
            onAdd = { title ->
                onAddChapter(subj.id, title)
                chapterTargetSubject = null
            }
        )
    }

    topicTargetPair?.let { (subj, chap) ->
        AddTopicDialog(
            chapterTitle = chap.title,
            onDismiss = { topicTargetPair = null },
            onAdd = { title, mins, diff ->
                onAddTopic(subj.id, chap.id, title, mins, diff)
                topicTargetPair = null
            }
        )
    }
}

@Composable
private fun AddSubjectDialog(
    onDismiss: () -> Unit,
    onAdd: (String, LocalDate, Long) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var targetDate by remember { mutableStateOf(LocalDate.now().plusDays(14)) }
    var selectedColor by remember { mutableLongStateOf(SubjectColors.first()) }
    val fmt = remember { DateTimeFormatter.ofPattern("MMM d, yyyy") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Subject") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Subject name (e.g., Biology)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        DatePickerDialog(
                            context,
                            { _, y, m, d -> targetDate = LocalDate.of(y, m + 1, d) },
                            targetDate.year,
                            targetDate.monthValue - 1,
                            targetDate.dayOfMonth
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Target Date: ${targetDate.format(fmt)}")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SubjectColors.forEach { colorHex ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(colorHex))
                                .clickable { selectedColor = colorHex }
                                .padding(if (selectedColor == colorHex) 3.dp else 0.dp)
                        ) {
                            if (selectedColor == colorHex) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.45f))
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(name, targetDate, selectedColor) },
                enabled = name.isNotBlank()
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddChapterDialog(
    subjectName: String,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Chapter to $subjectName") },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Chapter title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onAdd(title) }, enabled = title.isNotBlank()) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddTopicDialog(
    chapterTitle: String,
    onDismiss: () -> Unit,
    onAdd: (String, Int, Difficulty) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var minutes by remember { mutableFloatStateOf(45f) }
    var difficulty by remember { mutableStateOf(Difficulty.MEDIUM) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Topic • $chapterTitle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Topic name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Estimated time: ${minutes.toInt()} min", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = minutes,
                    onValueChange = { minutes = it },
                    valueRange = 15f..120f,
                    steps = 6
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Difficulty.entries.forEach { d ->
                        FilterChip(
                            selected = difficulty == d,
                            onClick = { difficulty = d },
                            label = { Text(d.label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(title, minutes.toInt(), difficulty) },
                enabled = title.isNotBlank()
            ) { Text("Add & Schedule") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
