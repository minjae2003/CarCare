package com.carcare.app.sync;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.carcare.app.data.TokenStore;
import com.carcare.app.data.local.AppDatabase;
import com.carcare.app.data.local.PendingDao;
import com.carcare.app.data.local.PendingOp;
import com.carcare.app.net.ApiClient;
import com.carcare.app.net.ApiError;
import com.carcare.app.net.ApiModels.SyncCycleItem;
import com.carcare.app.net.ApiModels.SyncInspectionItem;
import com.carcare.app.net.ApiModels.SyncItemResult;
import com.carcare.app.net.ApiModels.SyncMaintenanceItem;
import com.carcare.app.net.ApiModels.SyncMileageItem;
import com.carcare.app.net.ApiModels.SyncPushRequest;
import com.carcare.app.net.ApiModels.SyncPushResponse;
import com.google.gson.Gson;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import retrofit2.Response;

/**
 * 동기화 대기 기록을 서버(POST /api/sync)로 보낸다. WorkManager가 백그라운드에서 실행한다.
 *  - created / duplicate : 서버에 저장됨 → 대기 기록 삭제
 *  - skipped, error      : 서버가 반영하지 않음 → "보내지 못한 기록"으로 표시 (홈 화면에서 확인)
 *  - 서버 연결 실패        : 잠시 뒤 다시 시도 (Result.retry)
 */
public class SyncWorker extends Worker {

    private static final String TAG = "SyncWorker";
    public static final String OUTPUT_SENT = "sent";
    private static final int MAX_ATTEMPTS = 5;

    public SyncWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        if (!new TokenStore(context).isLoggedIn()) return Result.failure();

        PendingDao dao = AppDatabase.get(context).pending();
        List<PendingOp> ops = dao.waiting();
        if (ops.isEmpty()) return Result.success();

        // ---------- 보낼 내용 만들기 ----------
        Gson gson = new Gson();
        SyncPushRequest request = new SyncPushRequest();
        Map<String, PendingOp> byClientId = new HashMap<>();
        List<PendingOp> cycleOps = new ArrayList<>();   // 교체 주기는 clientId가 없어서 보낸 순서로 맞춘다

        for (PendingOp op : ops) {
            switch (op.type) {
                case PendingOp.MILEAGE:
                    request.mileages.add(gson.fromJson(op.payload, SyncMileageItem.class));
                    byClientId.put(key(op.clientId), op);
                    break;
                case PendingOp.MAINTENANCE:
                    request.maintenances.add(gson.fromJson(op.payload, SyncMaintenanceItem.class));
                    byClientId.put(key(op.clientId), op);
                    break;
                case PendingOp.INSPECTION:
                    request.inspections.add(gson.fromJson(op.payload, SyncInspectionItem.class));
                    byClientId.put(key(op.clientId), op);
                    break;
                case PendingOp.CYCLE:
                    request.cycles.add(gson.fromJson(op.payload, SyncCycleItem.class));
                    cycleOps.add(op);
                    break;
                default:
                    dao.markFailed(op.id, "알 수 없는 기록입니다.");
            }
        }

        // ---------- 보내기 ----------
        Response<SyncPushResponse> response;
        try {
            response = ApiClient.get(context).pushSync(request).execute();
        } catch (IOException e) {
            Log.w(TAG, "서버 연결 실패, 다시 시도 예정: " + e.getMessage());
            return Result.retry();
        }

        if (response.code() == 401) return Result.failure();   // 로그인 만료 → 앱을 열면 다시 로그인

        if (!response.isSuccessful() || response.body() == null || response.body().results == null) {
            if (getRunAttemptCount() + 1 >= MAX_ATTEMPTS) {
                String message = ApiError.message(response);
                for (PendingOp op : ops) dao.markFailed(op.id, message);
                return Result.failure();
            }
            return Result.retry();
        }

        // ---------- 결과 반영 ----------
        int sent = 0;
        int cycleIndex = 0;
        for (SyncItemResult r : response.body().results) {
            PendingOp op;
            if (PendingOp.CYCLE.equals(r.type)) {
                op = cycleIndex < cycleOps.size() ? cycleOps.get(cycleIndex++) : null;
            } else {
                op = byClientId.get(key(r.clientId));
            }
            if (op == null) continue;

            if ("created".equals(r.result) || "duplicate".equals(r.result)) {
                dao.delete(op.id);
                sent++;
            } else {
                dao.markFailed(op.id, r.message != null ? r.message : "서버에 반영되지 않았습니다.");
            }
        }

        Log.i(TAG, "동기화 완료: " + sent + "건");
        return Result.success(new Data.Builder().putInt(OUTPUT_SENT, sent).build());
    }

    private static String key(String clientId) {
        return clientId == null ? "" : clientId.toLowerCase(Locale.ROOT);
    }
}
