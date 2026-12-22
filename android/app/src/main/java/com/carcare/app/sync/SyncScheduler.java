package com.carcare.app.sync;

import android.content.Context;

import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import java.util.concurrent.TimeUnit;

/**
 * 동기화 예약 (WorkManager).
 * "인터넷 연결됨" 조건을 걸어 두면, 지금 오프라인이어도 연결되는 순간 안드로이드가 SyncWorker를 실행한다.
 * 앱을 꺼도 예약은 남아 있다.
 */
public final class SyncScheduler {

    public static final String WORK_NAME = "carcare-sync";

    private SyncScheduler() { }

    public static void enqueue(Context context) {
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(SyncWorker.class)
                .setConstraints(constraints)
                // 서버가 꺼져 있으면 30초, 1분, 2분 ... 간격으로 다시 시도
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build();

        // 이미 예약(또는 실행 중)이면 그대로 둔다. SyncWorker는 실행할 때 DB의 대기 기록을 전부 읽는다.
        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request);
    }

    /** 로그아웃할 때 */
    public static void cancel(Context context) {
        WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(WORK_NAME);
    }
}
