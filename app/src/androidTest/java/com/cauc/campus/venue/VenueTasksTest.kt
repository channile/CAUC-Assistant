package com.cauc.campus.venue

import android.content.Context
import android.content.Intent
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.Manifest
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cauc.campus.data.beijingTime
import com.cauc.campus.data.formatBeijing
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VenueTasksTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context: Context get() = instrumentation.targetContext

    @Before fun setup() {
        val descriptor = instrumentation.uiAutomation.executeShellCommand("appops set com.cauc.campus SCHEDULE_EXACT_ALARM allow")
        ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
        context.getSharedPreferences("venue_tasks", Context.MODE_PRIVATE).edit().clear().commit()
    }
    @After fun cleanup() {
        VenueTasks.cancel(context, "student-a")
        context.getSharedPreferences("venue_tasks", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun phoneAndScheduledJobAreAccountScopedAndCancellable() {
        assertTrue(VenueTasks.canSchedule(context))
        VenueTasks.rememberPhone(context, "student-a", "13800000000")
        assertEquals("13800000000", VenueTasks.phone(context, "student-a"))
        assertEquals("", VenueTasks.phone(context, "student-b"))
        assertFalse(context.getSharedPreferences("venue_tasks", Context.MODE_PRIVATE).all.toString().contains("13800000000"))
        val date = formatBeijing(System.currentTimeMillis() + 86_400_000L, "yyyy-MM-dd")
        val job = JSONObject().put("sid", "student-a").put("date", date).put("runTime", "07:00").put("start", "15:00").put("end", "16:00")
            .put("deadline", 30).put("opensAt", beijingTime("$date 07:00", "yyyy-MM-dd HH:mm"))
            .put("venue", "体育馆").put("court", "1号场")
        val secrets = JSONObject().put("phone", "13800000000").put("session", JSONObject().put("portalToken", "test-token"))
        val stored = VenueTasks.schedule(context, job, secrets)
        assertEquals("pending", stored.getString("status"))
        assertEquals(0, VenueTasks.status(context, "student-b").length())
        assertEquals("test-token", VenueTasks.secrets(context).getJSONObject("session").getString("portalToken"))
        assertNull(VenueTasks.claim(context, stored.getString("id")))
        assertThrows(IllegalStateException::class.java) { VenueTasks.schedule(context, JSONObject(job.toString()), secrets) }
        VenueTasks.restore(context)
        assertEquals("cancelled", VenueTasks.cancel(context, "student-a").getString("status"))
        assertFalse(context.getSharedPreferences("venue_tasks", Context.MODE_PRIVATE).contains("secrets"))
    }

    @Test fun interruptedRunningJobRequiresOrderReview() {
        val job = JSONObject().put("id", "job-1").put("sid", "student-a").put("status", "running")
            .put("trigger", System.currentTimeMillis() - 1000)
        context.getSharedPreferences("venue_tasks", Context.MODE_PRIVATE).edit().putString("job", job.toString()).commit()
        assertNull(VenueTasks.claim(context, "job-1"))
        VenueTasks.restore(context)
        assertEquals("uncertain", VenueTasks.status(context, "student-a").getString("status"))
        assertTrue(VenueTasks.orderCheckRequired(context, "student-a"))
        assertFalse(VenueTasks.orderCheckRequired(context, "student-b"))
        VenueTasks.clearOrderCheck(context, "student-a")
        assertFalse(VenueTasks.orderCheckRequired(context, "student-a"))
    }

    @Test fun successfulNotificationIncludesOrderPathAndSlotDetails() {
        if (Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val job = JSONObject().put("status", "success").put("venue", "体育馆").put("court", "1号场")
            .put("date", "2026-12-20").put("start", "15:00").put("end", "16:00")
        val manager = context.getSystemService(NotificationManager::class.java)
        VenueNotifications.result(context, job)
        val stop = SystemClock.elapsedRealtime() + 5000
        while (SystemClock.elapsedRealtime() < stop && manager.activeNotifications.none { it.id == 1708 }) SystemClock.sleep(100)
        val extras = manager.activeNotifications.single { it.id == 1708 }.notification.extras
        val hint = "请前往「我的」→「我的预约」查看详情。"
        assertEquals(hint, extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals("体育馆 · 1号场\n2026-12-20 15:00–16:00\n$hint", extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString())
        manager.cancel(1708)
    }

    @Test fun alarmStartsBackgroundServiceAndReportsInterruptedExecution() {
        if (Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val now = System.currentTimeMillis()
        val job = JSONObject().put("id", "alarm-test").put("sid", "student-a").put("status", "pending")
            .put("trigger", now + 3000).put("venue", "体育馆").put("court", "1号场")
        context.getSharedPreferences("venue_tasks", Context.MODE_PRIVATE).edit()
            .putString("job", job.toString()).putString("secrets", "invalid").commit()
        val intent = Intent(context, VenueAlarmReceiver::class.java).putExtra("id", "alarm-test")
        val alarm = PendingIntent.getBroadcast(context, 1707, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        context.getSystemService(AlarmManager::class.java).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, now + 3000, alarm)
        val stop = SystemClock.elapsedRealtime() + 20_000
        while (SystemClock.elapsedRealtime() < stop && VenueTasks.status(context, "student-a").optString("status") == "pending") SystemClock.sleep(100)
        while (SystemClock.elapsedRealtime() < stop && VenueTasks.status(context, "student-a").optString("status") == "running") SystemClock.sleep(100)
        assertEquals("uncertain", VenueTasks.status(context, "student-a").getString("status"))
        assertTrue(VenueTasks.orderCheckRequired(context, "student-a"))
        val manager = context.getSystemService(NotificationManager::class.java)
        while (SystemClock.elapsedRealtime() < stop && manager.activeNotifications.none { it.id == 1708 }) SystemClock.sleep(100)
        assertTrue(manager.activeNotifications.any { it.id == 1708 })
        context.getSystemService(NotificationManager::class.java).cancel(1708)
        alarm.cancel()
    }
}
