package dev.ciel.app.platform

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.CalendarContract
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.ciel.app.AppGraph
import dev.ciel.app.CielApplication
import dev.ciel.app.R
import dev.ciel.engine.BriefItem
import dev.ciel.engine.BriefKind
import dev.ciel.engine.BriefingSource
import dev.ciel.engine.NudgeStore
import dev.ciel.skills.builtin.CalendarEvent
import dev.ciel.skills.builtin.CalendarStore
import dev.ciel.task.TaskStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

// ---------------------------------------------------------------------------------------------
// Calendar: the phone's own calendars (Google, Samsung, Outlook accounts synced to the phone).
// Read with READ_CALENDAR, written only with WRITE_CALENDAR and the user's approval per event.
// ---------------------------------------------------------------------------------------------
class AndroidCalendarStore(private val context: Context) : CalendarStore {
    private fun has(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    val canRead: Boolean get() = has(Manifest.permission.READ_CALENDAR)
    override val canWrite: Boolean get() = has(Manifest.permission.WRITE_CALENDAR) && canRead

    override suspend fun events(from: Long, to: Long): List<CalendarEvent> = withContext(Dispatchers.IO) {
        if (!canRead) return@withContext emptyList()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            android.content.ContentUris.appendId(it, from); android.content.ContentUris.appendId(it, to)
        }.build()
        val cols = arrayOf(CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.CALENDAR_DISPLAY_NAME)
        val out = mutableListOf<CalendarEvent>()
        runCatching {
            context.contentResolver.query(uri, cols, null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { c ->
                while (c.moveToNext()) {
                    val allDay = c.getInt(4) == 1
                    var start = c.getLong(2); var end = c.getLong(3)
                    if (allDay) { // all-day instances are stored in UTC midnights; show them on the local day
                        val d = Instant.ofEpochMilli(start).atZone(ZoneId.of("UTC")).toLocalDate()
                        start = d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                        end = d.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    }
                    out += CalendarEvent(c.getLong(0).toString(), c.getString(1) ?: "(no title)", start, end, allDay, c.getString(5), c.getString(6))
                }
            }
        }
        out
    }

    override suspend fun add(title: String, start: Long, end: Long, allDay: Boolean, location: String?): CalendarEvent? = withContext(Dispatchers.IO) {
        if (!canWrite) return@withContext null
        val calId = primaryCalendarId() ?: return@withContext null
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calId)
            put(CalendarContract.Events.TITLE, title)
            if (allDay) {
                val d = Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).toLocalDate()
                put(CalendarContract.Events.DTSTART, d.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli())
                put(CalendarContract.Events.DTEND, d.plusDays(1).atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli())
                put(CalendarContract.Events.ALL_DAY, 1)
                put(CalendarContract.Events.EVENT_TIMEZONE, "UTC")
            } else {
                put(CalendarContract.Events.DTSTART, start)
                put(CalendarContract.Events.DTEND, end)
                put(CalendarContract.Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
            }
            location?.let { put(CalendarContract.Events.EVENT_LOCATION, it) }
        }
        val uri = runCatching { context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) }.getOrNull() ?: return@withContext null
        CalendarEvent(uri.lastPathSegment ?: "new", title, start, end, allDay, location)
    }

    /** The primary writable calendar (the phone's main account), else the first writable one. */
    private fun primaryCalendarId(): Long? = runCatching {
        context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.IS_PRIMARY, CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL),
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?", arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()), null)?.use { c ->
            var first: Long? = null
            while (c.moveToNext()) {
                if (first == null) first = c.getLong(0)
                if (c.getInt(1) == 1) return@runCatching c.getLong(0)
            }
            first
        }
    }.getOrNull()
}

// ---------------------------------------------------------------------------------------------
// Briefing sources on the phone.
// ---------------------------------------------------------------------------------------------
object PhoneBriefingSources {
    fun all(graph: AppGraph): List<BriefingSource> = listOf(
        BriefingSource { now ->
            graph.calendarStore.events(now - 12 * 3_600_000L, now + 36 * 3_600_000L).map {
                BriefItem(BriefKind.CALENDAR, it.title, it.start, it.end, it.allDay, topic = "calendar " + (it.calendar ?: "").lowercase(), detail = it.location?.takeIf { l -> l.isNotBlank() })
            }
        },
        BriefingSource { _ -> graph.reminders.list().map { BriefItem(BriefKind.REMINDER, it.text, it.triggerAtMillis, topic = "reminder") } },
        BriefingSource { now ->
            graph.tasks.tasks.value.filter { (it.finishedAt ?: 0) > now - 24 * 3_600_000L }.mapNotNull { t ->
                when (t.status) {
                    TaskStatus.FAILED, TaskStatus.WAITING_FOR_USER -> BriefItem(BriefKind.TASK, t.name, needsAttention = true, detail = t.report?.lineSequence()?.firstOrNull()?.take(120), topic = "task " + (t.targetApp ?: ""))
                    TaskStatus.COMPLETED -> BriefItem(BriefKind.TASK, t.name, detail = "done", topic = "task")
                    else -> null
                }
            }
        },
        BriefingSource { _ ->
            graph.discordBoard.open().filter { it.kind != dev.ciel.comms.RequestKind.MENTION }.take(10).map {
                BriefItem(BriefKind.OTHER, "${it.from} asked: ${it.message.take(100)}", detail = it.where, topic = "discord ${it.where}".lowercase())
            }
        },
        BriefingSource { now ->
            graph.gameProfiles.all().flatMap { p ->
                p.events.filter { (it.endsAt ?: 0L) > now }.map { e ->
                    BriefItem(BriefKind.GAME_EVENT, "${p.name}: ${e.name}", endsAt = e.endsAt, topic = "game ${p.name}".lowercase())
                }
            }
        },
    )
}

/** Sent-nudge keys kept in SharedPreferences, so a restart never repeats a nudge. */
class PrefsNudgeStore(context: Context) : NudgeStore {
    private val prefs = context.getSharedPreferences("ciel_nudges", Context.MODE_PRIVATE)
    override fun wasSent(key: String) = prefs.contains(key)
    override fun markSent(key: String, at: Long) {
        val e = prefs.edit().putLong(key, at)
        // Forget entries older than 3 days.
        prefs.all.filter { (it.value as? Long ?: 0L) < at - 3 * 86_400_000L }.keys.forEach { e.remove(it) }
        e.apply()
    }
    override fun sentSince(since: Long) = prefs.all.values.count { (it as? Long ?: 0L) >= since }
}

// ---------------------------------------------------------------------------------------------
// Scheduling: one daily alarm for the briefing, a gentle 30-minute check for nudges.
// ---------------------------------------------------------------------------------------------
object DailyScheduler {
    private const val ACTION_BRIEFING = "dev.ciel.BRIEFING"
    private const val ACTION_NUDGE = "dev.ciel.NUDGE"

    fun arm(context: Context, graph: AppGraph) {
        val s = graph.settings.current.briefing
        val alarms = context.getSystemService(AlarmManager::class.java)
        val brief = pending(context, ACTION_BRIEFING, 701)
        val nudge = pending(context, ACTION_NUDGE, 702)
        alarms.cancel(brief); alarms.cancel(nudge)
        if (s.enabled) {
            val zone = ZoneId.systemDefault()
            val now = java.time.ZonedDateTime.now(zone)
            var next = now.withHour(s.hour).withMinute(s.minute).withSecond(0).withNano(0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            val at = next.toInstant().toEpochMilli()
            if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, brief)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, brief)
        }
        if (s.nudges) alarms.setInexactRepeating(AlarmManager.RTC, System.currentTimeMillis() + 15 * 60_000L, AlarmManager.INTERVAL_HALF_HOUR, nudge)
    }

    private fun pending(context: Context, action: String, code: Int) = PendingIntent.getBroadcast(context, code,
        Intent(context, DailyReceiver::class.java).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun canNotify(context: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun postBriefing(context: Context, text: String, title: String) {
        if (!canNotify(context)) return
        Notifications.ensureChannels(context)
        val open = PendingIntent.getActivity(context, 703, Intent(context, dev.ciel.app.ui.MainActivity::class.java)
            .putExtra(dev.ciel.app.ui.MainActivity.EXTRA_ROUTE, "briefing"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, Notifications.BRIEFING)
            .setSmallIcon(R.drawable.ic_ciel_mono).setContentTitle(title).setContentText(text.lineSequence().firstOrNull() ?: "")
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(703, n) }
    }

    fun postNudge(context: Context, key: String, title: String, text: String) {
        if (!canNotify(context)) return
        Notifications.ensureChannels(context)
        val open = PendingIntent.getActivity(context, 704, Intent(context, dev.ciel.app.ui.MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, Notifications.NUDGES)
            .setSmallIcon(R.drawable.ic_ciel_mono).setContentTitle("Notice. $title").setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text + "\n\nSay \"Ciel, mute nudges about …\" to silence a topic."))
            .setContentIntent(open).setAutoCancel(true).build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(key.hashCode(), n) }
    }

    internal fun isBriefing(action: String?) = action == ACTION_BRIEFING
    internal fun isNudge(action: String?) = action == ACTION_NUDGE
}

class DailyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val graph = CielApplication.graph
        val pending = goAsync()
        graph.appScope.launch {
            try {
                when {
                    DailyScheduler.isBriefing(intent.action) -> {
                        val b = graph.briefing.briefing()
                        DailyScheduler.postBriefing(context, b.lines.joinToString("\n"), b.title)
                        DailyScheduler.arm(context, graph) // next day
                    }
                    DailyScheduler.isNudge(intent.action) -> graph.briefing.dueNudges().forEach { DailyScheduler.postNudge(context, it.key, it.title, it.text) }
                }
            } finally { pending.finish() }
        }
    }
}

/** One notification per finished errand, so the user hears about each while doing other things. */
object ErrandNotifier {
    fun post(context: Context, o: dev.ciel.engine.ErrandOutcome) {
        if (!DailyScheduler.canNotify(context)) return
        Notifications.ensureChannels(context)
        val open = PendingIntent.getActivity(context, 705, Intent(context, dev.ciel.app.ui.MainActivity::class.java)
            .putExtra(dev.ciel.app.ui.MainActivity.EXTRA_ROUTE, "tasks"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, Notifications.TASKS)
            .setSmallIcon(R.drawable.ic_ciel_mono)
            .setContentTitle(if (o.success) "Report. Errand done" else "Notice. Errand needs you")
            .setContentText(o.job)
            .setStyle(NotificationCompat.BigTextStyle().bigText(o.job + "\n\n" + o.summary))
            .setContentIntent(open).setAutoCancel(true).build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(("errand" + o.job).hashCode(), n) }
    }
}

/** Pictures/Ciel via MediaStore (no storage permission needed on Android 10+). */
class MediaStoreImageStore(private val context: Context) : dev.ciel.engine.ImageStore {
    override suspend fun saveImage(fileName: String, mimeType: String, bytes: ByteArray): String = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/Ciel")
            }
            val uri = context.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Android did not create the picture.")
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: throw IllegalStateException("Could not write the picture.")
            val back = context.contentResolver.openInputStream(uri)?.use { it.readBytes().size } ?: -1
            if (back != bytes.size) throw IllegalStateException("The saved picture could not be verified.")
            "Pictures/Ciel/$fileName"
        } else {
            val dir = java.io.File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES), "Ciel").apply { mkdirs() }
            val f = java.io.File(dir, fileName).apply { writeBytes(bytes) }
            if (f.length() != bytes.size.toLong()) throw IllegalStateException("The saved picture could not be verified.")
            f.absolutePath
        }
    }
}
