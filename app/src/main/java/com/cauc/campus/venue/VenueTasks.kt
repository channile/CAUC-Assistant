package com.cauc.campus.venue

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.CalendarContract
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.app.NotificationCompat
import com.cauc.campus.MainActivity
import com.cauc.campus.R
import com.cauc.campus.data.SchoolClient
import com.cauc.campus.data.VENUE_WINDOW_MS
import com.cauc.campus.data.VenueResult
import com.cauc.campus.data.slotTime
import com.cauc.campus.data.venueTrigger
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal object VenueTasks {
    private fun prefs(context: Context) = context.getSharedPreferences("venue_tasks", Context.MODE_PRIVATE)
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return (store.getKey("venue_tasks_key", null) as? SecretKey) ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("venue_tasks_key", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    private fun seal(data: JSONObject): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + "." + Base64.encodeToString(cipher.doFinal(data.toString().toByteArray()), Base64.NO_WRAP)
    }
    private fun unseal(value: String): JSONObject {
        val parts = value.split('.', limit = 2)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP))) }
        return JSONObject(String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP))))
    }
    fun rememberPhone(context: Context, sid: String, phone: String) {
        prefs(context).edit().putString("phone:$sid", seal(JSONObject().put("phone", phone))).apply()
    }
    fun phone(context: Context, sid: String): String = runCatching {
        prefs(context).getString("phone:$sid", null)?.let { unseal(it).optString("phone") }.orEmpty()
    }.getOrDefault("")
    fun requireOrderCheck(context: Context, sid: String) = prefs(context).edit().putBoolean("check:$sid", true).apply()
    fun orderCheckRequired(context: Context, sid: String) = prefs(context).getBoolean("check:$sid", false)
    fun clearOrderCheck(context: Context, sid: String) = prefs(context).edit().remove("check:$sid").apply()
    fun canSchedule(context: Context) = Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    private fun pendingIntent(context: Context, id: String, flags: Int): PendingIntent? = PendingIntent.getBroadcast(context, 1707,
        Intent(context, VenueAlarmReceiver::class.java).putExtra("id", id), flags or PendingIntent.FLAG_IMMUTABLE)
    private fun register(context: Context, job: JSONObject) {
        val alarm = pendingIntent(context, job.getString("id"), PendingIntent.FLAG_UPDATE_CURRENT)!!
        context.getSystemService(AlarmManager::class.java).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, job.getLong("trigger"), alarm)
    }
    private fun stored(context: Context) = JSONObject(prefs(context).getString("job", "{}") ?: "{}")
    @Synchronized fun status(context: Context, sid: String): JSONObject {
        val job = stored(context)
        if (job.optString("sid") != sid) return JSONObject()
        val now = System.currentTimeMillis()
        if (job.optString("status") == "pending" && (now > job.optLong("trigger") + 120_000 || !canSchedule(context))) {
            return finish(context, job, VenueResult("failed", "未能在设定时间执行，请检查闹钟权限"))
        }
        if (job.optString("status") == "running" && now > job.optLong("trigger") + 240_000) {
            return finish(context, job, VenueResult("uncertain", "后台执行已中断，请核对预约记录"))
        }
        return job
    }
    @Synchronized fun schedule(context: Context, job: JSONObject, secrets: JSONObject): JSONObject {
        check(canSchedule(context)) { "请先允许设置闹钟和提醒" }
        val trigger = venueTrigger(job, System.currentTimeMillis())
        val previous = stored(context)
        val active = status(context, previous.optString("sid"))
        check(active.optString("status") !in listOf("pending", "running")) { "已有定时预约，请先取消或等待执行结束" }
        job.put("id", UUID.randomUUID().toString()).put("trigger", trigger).put("status", "pending").put("message", "等待执行")
        check(prefs(context).edit().putString("job", job.toString()).putString("secrets", seal(secrets)).commit()) { "无法保存定时预约" }
        try { register(context, job) } catch (error: Exception) {
            prefs(context).edit().remove("job").remove("secrets").commit()
            throw IllegalStateException("无法设置定时预约，请检查闹钟权限", error)
        }
        return job
    }
    @Synchronized fun cancel(context: Context, sid: String): JSONObject {
        val job = status(context, sid)
        if (job.optString("status") == "pending") {
            pendingIntent(context, "", PendingIntent.FLAG_NO_CREATE)?.let { context.getSystemService(AlarmManager::class.java).cancel(it); it.cancel() }
            return finish(context, job, VenueResult("cancelled", "定时预约已取消"))
        }
        return job
    }
    @Synchronized fun restore(context: Context) {
        val job = stored(context)
        if (job.optString("status") == "running") {
            finish(context, job, VenueResult("uncertain", "手机重启中断了预约，请核对预约记录"))
            return
        }
        if (job.optString("status") != "pending") return
        if (job.optLong("trigger") > System.currentTimeMillis() && canSchedule(context)) runCatching { register(context, job) }
            .onFailure { finish(context, job, VenueResult("failed", "重启后无法恢复定时预约")) }
        else finish(context, job, VenueResult("failed", "重启后已错过预约时间或闹钟权限不可用"))
    }
    @Synchronized fun claim(context: Context, id: String): JSONObject? {
        val job = stored(context)
        if (job.optString("id") != id || job.optString("status") != "pending") return null
        val now = System.currentTimeMillis()
        if (now < job.optLong("trigger")) return null
        if (now >= job.optLong("trigger") + VENUE_WINDOW_MS) {
            finish(context, job, VenueResult("failed", "后台触发过晚，已错过预约时间")); return null
        }
        job.put("status", "running").put("message", "正在提交预约")
        check(prefs(context).edit().putString("job", job.toString()).commit()) { "无法保存执行状态" }
        return job
    }
    fun secrets(context: Context): JSONObject = unseal(prefs(context).getString("secrets", "") ?: "")
    @Synchronized fun finish(context: Context, job: JSONObject, result: VenueResult): JSONObject {
        if (job.optString("id") != stored(context).optString("id")) return job
        job.put("status", result.status).put("message", result.message).put("orderCode", result.code)
        if (result.status == "uncertain") requireOrderCheck(context, job.optString("sid"))
        if (result.court.isNotBlank()) job.put("court", result.court)
        prefs(context).edit().putString("job", job.toString()).remove("secrets").commit()
        VenueNotifications.result(context, job)
        return job
    }
}

internal object VenueCalendar {
    private fun links(context: Context) = context.getSharedPreferences("venue_calendar", Context.MODE_PRIVATE)
    fun add(context: Context, booking: JSONObject, result: VenueResult): Boolean {
        if (result.status != "success" || result.code.isBlank() ||
            context.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED) return false
        if (links(context).contains(result.code)) return true
        return runCatching {
            val resolver = context.contentResolver
            val cursor = resolver.query(CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars._ID),
                "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ? AND ${CalendarContract.Calendars.VISIBLE} = 1",
                arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()), "${CalendarContract.Calendars.IS_PRIMARY} DESC")
            val calendar = cursor?.use { if (it.moveToFirst()) it.getLong(0) else null } ?: return false
            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendar)
                put(CalendarContract.Events.DTSTART, slotTime(booking.getString("date"), booking.getString("start")))
                put(CalendarContract.Events.DTEND, slotTime(booking.getString("date"), booking.getString("end")))
                put(CalendarContract.Events.EVENT_TIMEZONE, "Asia/Shanghai")
                put(CalendarContract.Events.TITLE, "${booking.optString("venue")} · 场馆预约")
                put(CalendarContract.Events.EVENT_LOCATION, booking.optString("venue") + " · " + booking.optString("court"))
                put(CalendarContract.Events.DESCRIPTION, "航大校园预约单号：${result.code}")
            }
            val uri = resolver.insert(CalendarContract.Events.CONTENT_URI, values) ?: return false
            links(context).edit().putLong(result.code, ContentUris.parseId(uri)).apply()
            true
        }.getOrDefault(false)
    }
    fun remove(context: Context, code: String) {
        if (!links(context).contains(code) || context.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED) return
        runCatching {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, links(context).getLong(code, -1))
            context.contentResolver.delete(uri, null, null)
            links(context).edit().remove(code).apply()
        }
    }
}

internal object VenueNotifications {
    private fun builder(context: Context, channel: String): NotificationCompat.Builder {
        if (Build.VERSION.SDK_INT >= 26) context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, if (channel == "venue_progress") "场馆定时预约" else "场馆预约结果", if (channel == "venue_progress") NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_HIGH))
        val intent = PendingIntent.getActivity(context, 1707, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(context, channel).setSmallIcon(android.R.drawable.ic_menu_my_calendar).setContentIntent(intent)
    }
    fun progress(context: Context): Notification = builder(context, "venue_progress").setContentTitle("场馆定时预约").setContentText("正在提交预约").setOngoing(true).build()
    fun result(context: Context, job: JSONObject) {
        val status = job.optString("status")
        if (status !in listOf("success", "failed", "uncertain")) return
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val title = when (status) { "success" -> "场馆预约成功"; "uncertain" -> "预约结果待确认"; else -> "场馆预约失败" }
        val message = if (status == "success") context.getString(R.string.venue_view_orders) else job.optString("message")
        val details = if (status == "success") "${job.optString("venue")} · ${job.optString("court")}\n${job.optString("date")} ${job.optString("start")}–${job.optString("end")}\n$message" else message
        context.getSystemService(NotificationManager::class.java).notify(1708, builder(context, "venue_result").setContentTitle(title)
            .setContentText(message).setStyle(NotificationCompat.BigTextStyle().bigText(details)).setAutoCancel(true).build())
    }
}

class VenueAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) { VenueTasks.restore(context); return }
        val id = intent.getStringExtra("id") ?: return
        try {
            val service = Intent(context, VenueBookingService::class.java).putExtra("id", id)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(service) else context.startService(service)
        } catch (_: RuntimeException) {
            VenueTasks.claim(context, id)?.let { VenueTasks.finish(context, it, VenueResult("failed", "系统未允许后台执行预约")) }
        }
    }
}

class VenueBookingService : Service() {
    private var active = false
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (active) return START_NOT_STICKY
        val id = intent?.getStringExtra("id") ?: return START_NOT_STICKY.also { stopSelf() }
        try {
            val notification = VenueNotifications.progress(this)
            if (Build.VERSION.SDK_INT >= 29) startForeground(1707, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(1707, notification)
        }
        catch (_: RuntimeException) {
            VenueTasks.claim(this, id)?.let { VenueTasks.finish(this, it, VenueResult("failed", "系统未允许后台执行预约")) }
            stopSelf(); return START_NOT_STICKY
        }
        active = true
        Thread {
            val lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Campus:VenueBooking")
            var job: JSONObject? = null
            try {
                lock.acquire(90_000)
                job = VenueTasks.claim(this, id)
                if (job != null) {
                    val secrets = VenueTasks.secrets(this)
                    val api = SchoolClient.fromVenueSession(secrets.getJSONObject("session")).venueApi(secrets.optString("venueToken"))
                    val stop = job.getLong("trigger") + VENUE_WINDOW_MS
                    var result = VenueResult("failed", "预约执行时间已过")
                    while (System.currentTimeMillis() < stop) {
                        result = api.book(job, secrets.getString("phone"), stop)
                        if (!result.retryable) break
                        Thread.sleep(200)
                    }
                    if (result.status == "success" && job.optBoolean("calendar") && !VenueCalendar.add(this, job, result))
                        result = result.copy(message = "预约成功，未能添加到日历")
                    VenueTasks.finish(this, job, result)
                }
            } catch (_: Exception) {
                job?.let { VenueTasks.finish(this, it, VenueResult("uncertain", "后台执行已中断，请核对预约记录")) }
            } finally {
                if (lock.isHeld) lock.release()
                if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
                stopSelf()
            }
        }.start()
        return START_NOT_STICKY
    }
}
