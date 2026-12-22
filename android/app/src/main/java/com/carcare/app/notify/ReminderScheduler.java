package com.carcare.app.notify;

import android.content.Context;

import androidx.work.Data;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 교체 알림 예약 (WorkManager).
 * 하루에 한 번, 오전 9시쯤 ReminderWorker를 실행한다 (서버 알림 스케줄러 DailyHour와 같은 시각).
 * 인터넷이 없어도 휴대폰에 보관한 정보로 계산해서 알린다.
 * 안드로이드가 배터리 절약을 위해 몇 분~몇십 분 늦게 실행할 수 있다.
 */
public final class ReminderScheduler {

    public static final String WORK_NAME = "carcare-reminder";
    public static final int DAILY_HOUR = 9;

    private ReminderScheduler() { }

    /** 매일 알림 예약 (이미 예약되어 있으면 그대로 둔다) */
    public static void schedule(Context context) {
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(ReminderWorker.class, 1, TimeUnit.DAYS)
                .setInitialDelay(delayUntilNextRun(), TimeUnit.MILLISECONDS)
                .build();
        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request);
    }

    /** [지금 알림 확인하기] 버튼: 7일 제한 없이 바로 한 번 실행 */
    public static UUID runNow(Context context) {
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(ReminderWorker.class)
                .setInputData(new Data.Builder().putBoolean(ReminderWorker.INPUT_IGNORE_COOLDOWN, true).build())
                .build();
        WorkManager.getInstance(context.getApplicationContext()).enqueue(request);
        return request.getId();
    }

    public static void cancel(Context context) {
        WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(WORK_NAME);
    }

    /** 지금부터 다음 오전 9시까지 남은 시간 */
    private static long delayUntilNextRun() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime next = now.toLocalDate().atTime(DAILY_HOUR, 0);
        if (!next.isAfter(now)) next = next.plusDays(1);
        return Duration.between(now, next).toMillis();
    }
}
