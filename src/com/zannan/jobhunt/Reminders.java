package com.zannan.jobhunt;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/** Per-application local reminders: normal notification or alarm. */
public class Reminders extends BroadcastReceiver {

    public static final String PREFS = "jobhunt_native";
    private static final int OLD_DAILY_REQUEST = 7001;

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean canScheduleExact(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true;
        AlarmManager manager = (AlarmManager)
                context.getSystemService(Context.ALARM_SERVICE);
        return manager != null && manager.canScheduleExactAlarms();
    }

    private static int requestCode(String jobId) {
        return 10000 + Math.abs(jobId.hashCode() % 100000);
    }

    private static PendingIntent pendingIntent(Context context, String jobId) {
        Intent intent = new Intent(context, Reminders.class);
        intent.setAction("com.zannan.jobhunt.JOB_REMINDER");
        intent.putExtra("jobId", jobId);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(
                context, requestCode(jobId), intent, flags);
    }

    private static void cancelOldDaily(Context context) {
        AlarmManager manager = (AlarmManager)
                context.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) return;
        Intent intent = new Intent(context, Reminders.class);
        intent.setAction("com.zannan.jobhunt.REMINDER");
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        manager.cancel(PendingIntent.getBroadcast(
                context, OLD_DAILY_REQUEST, intent, flags));
        prefs(context).edit().remove("reminder_enabled").apply();
    }

    public static void scheduleJob(Context context, Job job) {
        AlarmManager manager = (AlarmManager)
                context.getSystemService(Context.ALARM_SERVICE);
        if (manager == null || job == null || job.id == null) return;
        PendingIntent operation = pendingIntent(context, job.id);
        manager.cancel(operation);
        if (job.reminderAt <= System.currentTimeMillis()) return;
        try {
            if ("alarm".equals(job.reminderType)) {
                Intent show = new Intent(context, MainActivity.class);
                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    flags |= PendingIntent.FLAG_IMMUTABLE;
                }
                PendingIntent showIntent = PendingIntent.getActivity(
                        context, requestCode(job.id) + 500000, show, flags);
                manager.setAlarmClock(new AlarmManager.AlarmClockInfo(
                        job.reminderAt, showIntent), operation);
            } else if (canScheduleExact(context)) {
                manager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP, job.reminderAt, operation);
            } else {
                manager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP, job.reminderAt, operation);
            }
        } catch (SecurityException e) {
            manager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, job.reminderAt, operation);
        }
    }

    public static void scheduleAll(Context context, List<Job> jobs) {
        cancelOldDaily(context);
        if (jobs == null) return;
        for (Job job : jobs) {
            scheduleJob(context, job);
        }
        showStatusBarIcon(context, jobs);
    }

    /** Permanent small white JobHunt icon in the status bar. */
    public static void showStatusBarIcon(Context context, List<Job> jobs) {
        NotificationManager manager = (NotificationManager)
                context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        String channelId = "jobhunt_status";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    channelId, "JobHunt status bar",
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Keeps the JobHunt icon in the status bar");
            channel.setSound(null, null);
            channel.enableVibration(false);
            channel.setShowBadge(false);
            manager.createNotificationChannel(channel);
        }
        int toApply = 0;
        int followUps = 0;
        int stale = 0;
        if (jobs != null) {
            for (Job job : jobs) {
                if ("apply".equals(job.stage)) toApply++;
                if ("followup".equals(job.stage)
                        && !"Rejected".equals(job.status)) followUps++;
                if (job.isStale()) stale++;
            }
        }
        String text = toApply + " to apply  |  " + followUps
                + " follow-ups  |  " + stale + " overdue";
        Intent open = new Intent(context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent contentIntent = PendingIntent.getActivity(
                context, 7005, open, flags);
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(context, channelId)
                : new Notification.Builder(context);
        builder.setSmallIcon(R.drawable.ic_stat_jobhunt)
                .setContentTitle("JobHunt")
                .setContentText(text)
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setPriority(Notification.PRIORITY_LOW)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_PUBLIC);
        try {
            manager.notify(7004, builder.build());
        } catch (SecurityException ignored) {
        }
    }

    public static void scheduleAllFromPrefs(Context context) {
        cancelOldDaily(context);
        java.util.List<Job> jobs = new java.util.ArrayList<>();
        try {
            String raw = prefs(context).getString("jobs", "[]");
            JSONArray array = new JSONArray(raw == null ? "[]" : raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item != null) {
                    Job job = Job.fromJson(item);
                    jobs.add(job);
                    scheduleJob(context, job);
                }
            }
        } catch (Exception ignored) {
        }
        showStatusBarIcon(context, jobs);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? "" : intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || "android.intent.action.QUICKBOOT_POWERON".equals(action)) {
            scheduleAllFromPrefs(context);
            return;
        }
        String jobId = intent == null ? null : intent.getStringExtra("jobId");
        if (jobId == null) return;
        Job job = findJob(context, jobId);
        if (job == null || job.reminderAt <= 0) return;
        notifyReminder(context, job);
        clearReminder(context, jobId);
    }

    private Job findJob(Context context, String jobId) {
        try {
            String raw = prefs(context).getString("jobs", "[]");
            JSONArray array = new JSONArray(raw == null ? "[]" : raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item != null && jobId.equals(item.optString("id"))) {
                    return Job.fromJson(item);
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void clearReminder(Context context, String jobId) {
        try {
            String raw = prefs(context).getString("jobs", "[]");
            JSONArray array = new JSONArray(raw == null ? "[]" : raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item != null && jobId.equals(item.optString("id"))) {
                    item.put("reminderAt", 0);
                    break;
                }
            }
            prefs(context).edit().putString("jobs", array.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    private void notifyReminder(Context context, Job job) {
        boolean alarm = "alarm".equals(job.reminderType);
        String body = job.title
                + (job.company.isEmpty() ? "" : " at " + job.company)
                + " - " + job.status + ". Time to follow up on this application.";

        NotificationManager manager = (NotificationManager)
                context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;

        String channelId = alarm ? "jobhunt_alarm" : "jobhunt_reminders";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    channelId,
                    alarm ? "JobHunt alarm" : "JobHunt reminders",
                    NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Per-application job reminders");
            channel.enableVibration(true);
            if (alarm) {
                Uri sound = RingtoneManager.getDefaultUri(
                        RingtoneManager.TYPE_ALARM);
                if (sound == null) {
                    sound = RingtoneManager.getDefaultUri(
                            RingtoneManager.TYPE_NOTIFICATION);
                }
                AudioAttributes attributes = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build();
                channel.setSound(sound, attributes);
                channel.setVibrationPattern(new long[]{0, 500, 250, 500, 250, 800});
            }
            manager.createNotificationChannel(channel);
        }

        Intent open = new Intent(context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent contentIntent = PendingIntent.getActivity(
                context, requestCode(job.id) + 600000, open, flags);

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(context, channelId)
                : new Notification.Builder(context);
        builder.setSmallIcon(R.drawable.ic_stat_jobhunt)
                .setContentTitle(alarm ? "JobHunt alarm" : "JobHunt reminder")
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .setCategory(alarm
                        ? Notification.CATEGORY_ALARM
                        : Notification.CATEGORY_REMINDER)
                .setPriority(Notification.PRIORITY_MAX)
                .setVisibility(Notification.VISIBILITY_PUBLIC);
        if (alarm) {
            builder.setFullScreenIntent(contentIntent, true);
            builder.setVibrate(new long[]{0, 500, 250, 500, 250, 800});
            Uri sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (sound != null) builder.setSound(sound);
        } else {
            builder.setDefaults(Notification.DEFAULT_ALL);
        }
        try {
            manager.notify(requestCode(job.id), builder.build());
        } catch (SecurityException ignored) {
        }
    }
}
