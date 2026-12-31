package com.move2wake.app.ui

import android.app.NotificationManager
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.move2wake.app.data.AppDatabase
import com.move2wake.app.data.ClassSchedule
import com.move2wake.app.data.ItemType
import com.move2wake.app.data.PlannerItem
import com.move2wake.app.reminders.ReminderScheduler
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val Muted = Color(0xFF94A3B8)

/** Monday first. */
private val Days = listOf(
    Calendar.MONDAY to "Mon",
    Calendar.TUESDAY to "Tue",
    Calendar.WEDNESDAY to "Wed",
    Calendar.THURSDAY to "Thu",
    Calendar.FRIDAY to "Fri",
    Calendar.SATURDAY to "Sat",
    Calendar.SUNDAY to "Sun"
)

private fun formatMinutes(minutes: Int): String {
    val calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, minutes / 60)
        set(Calendar.MINUTE, minutes % 60)
    }
    return SimpleDateFormat("h:mm a", Locale.getDefault()).format(calendar.time)
}

private fun formatDateTime(millis: Long): String =
    SimpleDateFormat("EEE, MMM d, yyyy • h:mm a", Locale.getDefault()).format(Date(millis))

// ---------------- Class schedule ----------------

@Composable
fun ClassScheduleScreen() {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }
    var classes by remember { mutableStateOf(db.getClasses()) }
    var editing by remember { mutableStateOf<ClassSchedule?>(null) }

    ListScreen(
        title = "Class Schedule",
        subtitle = "You get a notification 15 minutes before each class.",
        addLabel = "+ Add class",
        isEmpty = classes.isEmpty(),
        emptyText = "No classes yet.",
        onAdd = {
            val today = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
            editing = ClassSchedule(subject = "", dayOfWeek = today, startMinutes = 8 * 60, endMinutes = 9 * 60)
        }
    ) {
        items(classes, key = { it.id }) { item ->
            Card(Modifier.fillMaxWidth().clickable { editing = item }) {
                Column(Modifier.padding(16.dp)) {
                    val day = Days.first { it.first == item.dayOfWeek }.second
                    Text(
                        "$day • ${formatMinutes(item.startMinutes)} – ${formatMinutes(item.endMinutes)}",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 13.sp
                    )
                    Text(item.subject, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    val details = listOf(item.room, item.instructor).filter { it.isNotBlank() }
                    if (details.isNotEmpty()) Text(details.joinToString(" • "), color = Muted)
                    if (!item.remind) Text("Reminder off", color = Muted, fontSize = 12.sp)
                }
            }
        }
    }

    editing?.let { original ->
        ClassDialog(
            original = original,
            onDismiss = { editing = null },
            onSave = { updated ->
                val id = db.saveClass(updated)
                ReminderScheduler.schedule(context, updated.copy(id = id))
                classes = db.getClasses()
                editing = null
            },
            onDelete = {
                ReminderScheduler.cancel(context, ReminderScheduler.KIND_CLASS, original.id)
                db.deleteClass(original.id)
                classes = db.getClasses()
                editing = null
            }
        )
    }
}

@Composable
private fun ClassDialog(
    original: ClassSchedule,
    onDismiss: () -> Unit,
    onSave: (ClassSchedule) -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var draft by remember { mutableStateOf(original) }
    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }

    EditDialog(
        title = if (original.id == 0L) "Add class" else "Edit class",
        isNew = original.id == 0L,
        onDismiss = onDismiss,
        onDelete = onDelete,
        onSave = {
            val error = when {
                draft.subject.isBlank() -> "Enter the subject"
                draft.endMinutes <= draft.startMinutes -> "End time must be after start time"
                else -> null
            }
            if (error != null) {
                Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
            } else {
                onSave(draft.copy(subject = draft.subject.trim()))
            }
        }
    ) {
        Field("Subject", draft.subject) { draft = draft.copy(subject = it) }
        Field("Room (optional)", draft.room) { draft = draft.copy(room = it) }
        Field("Instructor (optional)", draft.instructor) { draft = draft.copy(instructor = it) }
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Days.forEach { (value, label) ->
                FilterChip(
                    selected = draft.dayOfWeek == value,
                    onClick = { draft = draft.copy(dayOfWeek = value) },
                    label = { Text(label) }
                )
            }
        }
        PickerButton("Starts: ${formatMinutes(draft.startMinutes)}") { pickingStart = true }
        PickerButton("Ends: ${formatMinutes(draft.endMinutes)}") { pickingEnd = true }
        ReminderSwitch(draft.remind) { draft = draft.copy(remind = it) }
    }

    if (pickingStart) {
        TimeDialog(draft.startMinutes, onDismiss = { pickingStart = false }) {
            // Keep the class length when the start time moves.
            val length = (draft.endMinutes - draft.startMinutes).coerceAtLeast(0)
            draft = draft.copy(startMinutes = it, endMinutes = (it + length).coerceAtMost(23 * 60 + 59))
            pickingStart = false
        }
    }
    if (pickingEnd) {
        TimeDialog(draft.endMinutes, onDismiss = { pickingEnd = false }) {
            draft = draft.copy(endMinutes = it)
            pickingEnd = false
        }
    }
}

// ---------------- Tasks and events ----------------

@Composable
fun PlannerScreen(type: ItemType) {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }
    var list by remember(type) { mutableStateOf(db.getItems(type)) }
    var editing by remember(type) { mutableStateOf<PlannerItem?>(null) }
    val isTask = type == ItemType.TASK

    ListScreen(
        title = if (isTask) "Tasks" else "Events",
        subtitle = "You get a notification 15 minutes before " +
            if (isTask) "a task is due." else "an event starts.",
        addLabel = if (isTask) "+ Add task" else "+ Add event",
        isEmpty = list.isEmpty(),
        emptyText = if (isTask) "No tasks yet." else "No events yet.",
        onAdd = {
            // Default to the next full hour.
            val next = Calendar.getInstance().apply {
                add(Calendar.HOUR_OF_DAY, 1)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            editing = PlannerItem(type = type, title = "", dateTime = next.timeInMillis)
        }
    ) {
        items(list, key = { it.id }) { item ->
            Card(Modifier.fillMaxWidth().clickable { editing = item }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (isTask) {
                        Checkbox(
                            checked = item.done,
                            onCheckedChange = { done ->
                                val updated = item.copy(done = done)
                                db.saveItem(updated)
                                ReminderScheduler.schedule(context, updated)
                                list = db.getItems(type)
                            }
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Column {
                        Text(
                            item.title,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            textDecoration = if (item.done) TextDecoration.LineThrough else null
                        )
                        val past = !item.done && item.dateTime < System.currentTimeMillis()
                        Text(
                            formatDateTime(item.dateTime) +
                                if (past) (if (isTask) " • Overdue" else " • Past") else "",
                            color = if (past) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            fontSize = 13.sp
                        )
                        if (item.notes.isNotBlank()) Text(item.notes, color = Muted)
                        if (!item.remind) Text("Reminder off", color = Muted, fontSize = 12.sp)
                    }
                }
            }
        }
    }

    editing?.let { original ->
        PlannerDialog(
            original = original,
            onDismiss = { editing = null },
            onSave = { updated ->
                val id = db.saveItem(updated)
                ReminderScheduler.schedule(context, updated.copy(id = id))
                list = db.getItems(type)
                editing = null
            },
            onDelete = {
                ReminderScheduler.cancel(context, ReminderScheduler.KIND_ITEM, original.id)
                db.deleteItem(original.id)
                list = db.getItems(type)
                editing = null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlannerDialog(
    original: PlannerItem,
    onDismiss: () -> Unit,
    onSave: (PlannerItem) -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var draft by remember { mutableStateOf(original) }
    var pickingDate by remember { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf(false) }
    val noun = if (original.type == ItemType.TASK) "task" else "event"
    val local = Calendar.getInstance().apply { timeInMillis = draft.dateTime }

    EditDialog(
        title = if (original.id == 0L) "Add $noun" else "Edit $noun",
        isNew = original.id == 0L,
        onDismiss = onDismiss,
        onDelete = onDelete,
        onSave = {
            if (draft.title.isBlank()) {
                Toast.makeText(context, "Enter a title", Toast.LENGTH_SHORT).show()
            } else {
                onSave(draft.copy(title = draft.title.trim()))
            }
        }
    ) {
        Field("Title", draft.title) { draft = draft.copy(title = it) }
        Field("Notes (optional)", draft.notes) { draft = draft.copy(notes = it) }
        PickerButton("Date: " + SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault()).format(local.time)) {
            pickingDate = true
        }
        PickerButton("Time: " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(local.time)) {
            pickingTime = true
        }
        ReminderSwitch(draft.remind) { draft = draft.copy(remind = it) }
    }

    if (pickingDate) {
        // The date picker works in UTC, so convert the calendar date both ways.
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
        }
        val state = rememberDatePickerState(initialSelectedDateMillis = utc.timeInMillis)
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { selected ->
                        utc.timeInMillis = selected
                        val updated = local.clone() as Calendar
                        updated.set(
                            utc.get(Calendar.YEAR),
                            utc.get(Calendar.MONTH),
                            utc.get(Calendar.DAY_OF_MONTH)
                        )
                        draft = draft.copy(dateTime = updated.timeInMillis)
                    }
                    pickingDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = state)
        }
    }
    if (pickingTime) {
        val minutes = local.get(Calendar.HOUR_OF_DAY) * 60 + local.get(Calendar.MINUTE)
        TimeDialog(minutes, onDismiss = { pickingTime = false }) {
            val updated = local.clone() as Calendar
            updated.set(Calendar.HOUR_OF_DAY, it / 60)
            updated.set(Calendar.MINUTE, it % 60)
            draft = draft.copy(dateTime = updated.timeInMillis)
            pickingTime = false
        }
    }
}

// ---------------- Shared pieces ----------------

@Composable
private fun ListScreen(
    title: String,
    subtitle: String,
    addLabel: String,
    isEmpty: Boolean,
    emptyText: String,
    onAdd: () -> Unit,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit
) {
    val context = LocalContext.current
    val notificationsOn = context.getSystemService(NotificationManager::class.java)
        .areNotificationsEnabled()

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Muted, fontSize = 13.sp)
        if (!notificationsOn) {
            Text(
                "Notifications are off. Turn them on in your phone's app settings to get reminders.",
                color = MaterialTheme.colorScheme.error,
                fontSize = 13.sp
            )
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isEmpty) item { Text(emptyText, color = Muted) }
            content()
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(addLabel, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun EditDialog(
    title: String,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )
        },
        confirmButton = { TextButton(onClick = onSave) { Text("Save", fontWeight = FontWeight.Bold) } },
        dismissButton = {
            Row {
                if (!isNew) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun PickerButton(text: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(text) }
}

@Composable
private fun ReminderSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Remind me 15 min before")
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(minutes: Int, onDismiss: () -> Unit, onPicked: (Int) -> Unit) {
    val state = rememberTimePickerState(
        initialHour = minutes / 60,
        initialMinute = minutes % 60,
        is24Hour = false
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onPicked(state.hour * 60 + state.minute) }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = { TimePicker(state = state) }
    )
}
