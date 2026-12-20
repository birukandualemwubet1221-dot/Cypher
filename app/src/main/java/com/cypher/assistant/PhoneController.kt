package com.cypher.assistant

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Handles simple device commands locally (no internet needed).
 * handle() returns CYPHER's reply, or null when the text is not a device command.
 */
class PhoneController(private val context: Context) {

    private var torchOn = false

    fun handle(raw: String): String? {
        val text = raw.trim().lowercase(Locale.ROOT)
            .trimEnd('.', '!', '?')
            .replace("a.m", "am")
            .replace("p.m", "pm")

        if (text.isBlank()) return null

        return when {
            text.contains("what time") || text == "time" ||
                text.contains("current time") -> currentTime()

            text.contains("what's the date") || text.contains("what is the date") ||
                text.contains("today's date") || text.contains("what day is it") ->
                currentDate()

            text.contains("battery") -> batteryStatus()

            text == "am i online" || text == "am i connected" ||
                text.contains("internet connection") ||
                text.contains("check connection") -> networkStatus()

            text.contains("flashlight") || text.contains("torch") ->
                flashlight(text)

            text.contains("volume up") || text.contains("louder") ||
                text.contains("increase volume") ||
                text.contains("raise volume") -> volume(AudioManager.ADJUST_RAISE, "Volume up, Boss.")

            text.contains("volume down") || text.contains("quieter") ||
                text.contains("lower the volume") ||
                text.contains("decrease volume") -> volume(AudioManager.ADJUST_LOWER, "Volume down, Boss.")

            text == "mute" || text.contains("mute the phone") ->
                volume(AudioManager.ADJUST_MUTE, "Muted, Boss.")

            text.contains("alarm") -> alarm(text)

            text.contains("timer") -> timer(text)

            text.contains("wifi settings") || text.contains("wi-fi settings") ->
                openSettings(Settings.ACTION_WIFI_SETTINGS, "Opening Wi-Fi settings, Boss.")

            text.contains("bluetooth settings") ->
                openSettings(Settings.ACTION_BLUETOOTH_SETTINGS, "Opening Bluetooth settings, Boss.")

            text == "open settings" || text == "open the settings" ->
                openSettings(Settings.ACTION_SETTINGS, "Opening settings, Boss.")

            text.startsWith("open ") || text.startsWith("launch ") ||
                text.startsWith("start ") -> openApp(text)

            else -> null
        }
    }

    private fun currentTime(): String {
        val now = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
        return "It is $now, Boss."
    }

    private fun currentDate(): String {
        val today = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault())
            .format(Date())
        return "Today is $today, Boss."
    }

    private fun batteryStatus(): String {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val state = if (manager.isCharging) "and charging" else "and not charging"
        return "Battery is at $level percent $state, Boss."
    }

    private fun networkStatus(): String {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = manager.getNetworkCapabilities(manager.activeNetwork)

        if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return "No internet connection, Boss."
        }

        val kind = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"
            else -> "a network"
        }

        return if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
            "Online through $kind, Boss."
        } else {
            "Connected to $kind, but internet access is not confirmed, Boss."
        }
    }

    private fun flashlight(text: String): String {
        val wantOff = Regex("\\boff\\b").containsMatchIn(text)
        val wantOn = Regex("\\bon\\b").containsMatchIn(text)
        val target = when {
            wantOff -> false
            wantOn -> true
            else -> !torchOn
        }

        return try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = manager.cameraIdList.firstOrNull { cameraId ->
                val c = manager.getCameraCharacteristics(cameraId)
                c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    c.get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
            } ?: return "This phone has no flashlight, Boss."

            manager.setTorchMode(id, target)
            torchOn = target
            if (target) "Flashlight on, Boss." else "Flashlight off, Boss."
        } catch (e: CameraAccessException) {
            "I could not reach the flashlight, Boss. Another app may be using the camera."
        } catch (e: Exception) {
            "Flashlight control failed, Boss."
        }
    }

    private fun volume(direction: Int, reply: String): String {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            direction,
            AudioManager.FLAG_SHOW_UI
        )
        return reply
    }

    private fun alarm(text: String): String {
        val match = Regex("""\b(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\b""").find(text)
            ?: return "What time should I set the alarm for, Boss?"

        var hour = match.groupValues[1].toInt()
        val minute = match.groupValues[2].ifEmpty { "0" }.toInt()
        val period = match.groupValues[3]

        if (period == "pm" && hour < 12) hour += 12
        if (period == "am" && hour == 12) hour = 0

        if (hour !in 0..23 || minute !in 0..59) {
            return "That time does not look right, Boss. Try something like 7:30 am."
        }

        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_MESSAGE, "CYPHER")
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        return try {
            context.startActivity(intent)
            "I asked your clock app to set an alarm for %02d:%02d, Boss.".format(hour, minute)
        } catch (e: ActivityNotFoundException) {
            "No clock app was found to set the alarm, Boss."
        } catch (e: SecurityException) {
            "Alarm permission was denied, Boss."
        }
    }

    private fun timer(text: String): String {
        var seconds = 0
        Regex("""(\d+)\s*(hours?|hrs?|minutes?|mins?|seconds?|secs?)""")
            .findAll(text)
            .forEach {
                val amount = it.groupValues[1].toInt()
                seconds += when {
                    it.groupValues[2].startsWith("h") -> amount * 3600
                    it.groupValues[2].startsWith("m") -> amount * 60
                    else -> amount
                }
            }

        if (seconds <= 0) return "How long should the timer run, Boss?"

        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_MESSAGE, "CYPHER")
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        return try {
            context.startActivity(intent)
            "I asked your clock app to start a timer for ${seconds / 60} min ${seconds % 60} sec, Boss."
        } catch (e: ActivityNotFoundException) {
            "No clock app was found to start the timer, Boss."
        } catch (e: SecurityException) {
            "Timer permission was denied, Boss."
        }
    }

    private fun openSettings(action: String, reply: String): String {
        return try {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            reply
        } catch (e: ActivityNotFoundException) {
            "I could not open that screen, Boss."
        }
    }

    private fun openApp(text: String): String? {
        val name = text.substringAfter(" ").removePrefix("the ").trim()
        if (name.isBlank()) return null

        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcher, 0)

        val match = apps.firstOrNull {
            it.loadLabel(pm).toString().lowercase(Locale.ROOT) == name
        } ?: apps.firstOrNull {
            it.loadLabel(pm).toString().lowercase(Locale.ROOT).contains(name)
        }

        if (match == null) {
            // Long phrases are probably normal questions, let the AI answer them.
            return if (name.split(" ").size <= 3) {
                "I could not find an app called $name, Boss."
            } else null
        }

        val intent = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
            ?: return "I could not launch $name, Boss."

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return "Opening ${match.loadLabel(pm)}, Boss."
    }
}
