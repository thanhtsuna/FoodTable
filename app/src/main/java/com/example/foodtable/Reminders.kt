package com.example.foodtable

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

object Reminders {

    private const val CHANNEL = "booking_reminders"

    private fun prefs(c: Context) =
        c.getSharedPreferences(
            "reminders",
            Context.MODE_PRIVATE
        )

    fun channel(c: Context) {

        if (Build.VERSION.SDK_INT >= 26) {

            c.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(
                    NotificationChannel(
                        CHANNEL,
                        "Nhắc giờ nhận bàn",
                        NotificationManager.IMPORTANCE_HIGH
                    )
                )
        }
    }

    private fun pending(
        c: Context,
        id: String
    ): PendingIntent = PendingIntent.getBroadcast(
        c,
        0,
        Intent(c, ReminderReceiver::class.java)
            .setData(
                android.net.Uri.parse("foodtable://reminder/$id")
            )
            .putExtra("id", id),

        PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
    )

    private fun schedule(
        c: Context,
        id: String,
        at: Long
    ) {

        if (at <= System.currentTimeMillis()) return

        val a = c.getSystemService(AlarmManager::class.java)
        val p = pending(c, id)

        try {

            if (
                Build.VERSION.SDK_INT < 31 ||
                a.canScheduleExactAlarms()
            ) {

                a.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    at,
                    p
                )

            } else {

                a.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    at,
                    p
                )
            }

        } catch (_: SecurityException) {

            a.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                at,
                p
            )
        }
    }

    fun sync(
        c: Context,
        uid: String,
        bookings: List<Booking>
    ) {

        val p = prefs(c)
        val now = System.currentTimeMillis()

        val current = bookings.filter {

            it.status in listOf("pending", "confirmed") &&
                    it.startsAt.toDate().time > now

        }.associate {

            it.id to it.startsAt.toDate().time
        }

        val a = c.getSystemService(AlarmManager::class.java)

        p.all.keys.filter {

            it != "uid" && it !in current

        }.forEach {

            a.cancel(pending(c, it))
        }

        val editor = p.edit()
            .clear()
            .putString("uid", uid)

        current.forEach { (id, at) ->

            editor.putLong(id, at)
            schedule(c, id, at)
        }

        editor.apply()
    }

    fun restore(c: Context) {

        if (BuildConfig.SERVER_REMINDERS) return

        val p = prefs(c)

        if (
            FirebaseApp.getApps(c).isEmpty() ||
            FirebaseAuth.getInstance().currentUser?.uid !=
            p.getString("uid", null)
        ) {

            clear(c)
            return
        }

        p.all.forEach { (id, at) ->

            if (at is Long) {
                schedule(c, id, at)
            }
        }
    }

    fun clear(c: Context) {

        val p = prefs(c)

        val a = c.getSystemService(AlarmManager::class.java)

        p.all.keys.filter {

            it != "uid"

        }.forEach {

            a.cancel(pending(c, it))
        }

        p.edit().clear().apply()
    }

    fun show(
        c: Context,
        id: String,
        title: String,
        body: String
    ) {

        if (
            Build.VERSION.SDK_INT >= 33 &&
            c.checkSelfPermission(
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) return

        channel(c)

        val open = PendingIntent.getActivity(
            c,
            0,
            Intent(c, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),

            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        val n = if (Build.VERSION.SDK_INT >= 26) {

            Notification.Builder(c, CHANNEL)

        } else {

            Notification.Builder(c)
        }

        c.getSystemService(NotificationManager::class.java)
            .notify(
                id,
                id.hashCode(),

                n.setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(
                        Notification.BigTextStyle()
                            .bigText(body)
                    )
                    .setAutoCancel(true)
                    .setContentIntent(open)
                    .build()
            )
    }
}


class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(
        context: Context,
        intent: Intent
    ) {

        val id = intent.getStringExtra("id") ?: return

        if (FirebaseApp.getApps(context).isEmpty()) return

        val uid = FirebaseAuth.getInstance()
            .currentUser?.uid ?: return

        val pending = goAsync()

        val handler = android.os.Handler(
            android.os.Looper.getMainLooper()
        )

        val finished =
            java.util.concurrent.atomic.AtomicBoolean(false)

        val finish = {

            if (finished.compareAndSet(false, true)) {
                pending.finish()
            }
        }

        handler.postDelayed(
            { finish() },
            8000
        )

        FirebaseFirestore.getInstance()
            .collection("reservations")
            .document(id)
            .get(Source.SERVER)
            .addOnCompleteListener { task ->

                try {

                    if (!finished.get() && task.isSuccessful) {

                        val b = task.result.booking()

                        val delta = System.currentTimeMillis() -
                                b.startsAt.toDate().time

                        if (
                            b.userId == uid &&
                            FirebaseAuth.getInstance()
                                .currentUser?.uid == uid &&
                            b.status == "confirmed" &&
                            delta in 0L..900000L
                        ) {

                            Reminders.show(
                                context,
                                id,
                                "Đã đến giờ nhận bàn!",
                                "Bàn ${b.tableId} · ${hourText(b.hour)}. " +
                                        "Vui lòng liên hệ nhân viên để nhận bàn."
                            )
                        }
                    }

                } finally {

                    finish()
                }
            }
    }
}


class RestoreReceiver : BroadcastReceiver() {

    override fun onReceive(
        context: Context,
        intent: Intent
    ) {

        Reminders.restore(context)
    }
}


class PushService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {

        if (
            !BuildConfig.SERVER_REMINDERS ||
            FirebaseApp.getApps(this).isEmpty()
        ) return

        val uid = FirebaseAuth.getInstance()
            .currentUser?.uid ?: return

        FirebaseFirestore.getInstance()
            .collection("users")
            .document(uid)
            .collection("devices")
            .document(deviceId(this))
            .set(
                mapOf("token" to token)
            )
    }

    override fun onMessageReceived(
        message: RemoteMessage
    ) {

        val uid = FirebaseAuth.getInstance()
            .currentUser?.uid

        if (
            BuildConfig.SERVER_REMINDERS &&
            uid != null &&
            message.data["userId"] == uid
        ) {

            Reminders.show(
                this,
                message.data["bookingId"] ?: "push",
                message.data["title"] ?: "FoodTable",
                message.data["body"].orEmpty()
            )
        }
    }
}