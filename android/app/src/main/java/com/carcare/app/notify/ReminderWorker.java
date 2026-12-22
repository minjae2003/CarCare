package com.carcare.app.notify;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.carcare.app.data.OfflineRepo;
import com.carcare.app.data.TokenStore;
import com.carcare.app.net.ApiClient;
import com.carcare.app.net.ApiModels.ItemStatusResponse;
import com.carcare.app.net.ApiModels.VehicleResponse;
import com.carcare.app.net.ApiModels.VehicleStatusResponse;
import com.carcare.app.net.CarCareApi;
import com.carcare.app.net.NetworkUtil;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import retrofit2.Response;

/**
 * 교체 알림 확인 (기획서: 교체 시기 알림, 보고서 Usecase "교체 알림 받기").
 *  1) 인터넷이 되면 서버에서 최신 상태를 받아 보관한다 (안 되면 보관한 상태 그대로)
 *  2) 차량마다 상태를 계산해서(아직 안 보낸 오프라인 기록 포함) 알릴 소모품을 고른다
 *  3) 최근 7일 안에 알린 소모품은 빼고, 차량별로 알림 1개를 띄운다
 */
public class ReminderWorker extends Worker {

    private static final String TAG = "ReminderWorker";
    public static final String INPUT_IGNORE_COOLDOWN = "ignoreCooldown";
    public static final String OUTPUT_COUNT = "count";

    public ReminderWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        if (!new TokenStore(context).isLoggedIn() || !NotificationHelper.isEnabled(context)) {
            return done(0);
        }
        boolean ignoreCooldown = getInputData().getBoolean(INPUT_IGNORE_COOLDOWN, false);

        refreshFromServer(context);

        List<VehicleResponse> vehicles = OfflineRepo.cachedVehicles(context);
        if (vehicles == null) return done(0);

        LocalDate today = LocalDate.now();
        int count = 0;
        for (VehicleResponse v : vehicles) {
            VehicleStatusResponse s = OfflineRepo.localStatus(context, v.vehicleId);
            if (s == null || s.items == null) continue;

            List<String> lines = new ArrayList<>();
            for (ItemStatusResponse item : s.items) {
                String message = ReminderRules.describe(item, today);
                if (message == null) continue;
                if (!ignoreCooldown && NotificationHelper.recentlyNotified(context, item.vehicleItemId)) continue;
                lines.add(message);
                NotificationHelper.markNotified(context, item.vehicleItemId);
            }

            if (!lines.isEmpty()) {
                NotificationHelper.show(context, s.vehicleId, s.nickname, lines);
                count += lines.size();
            }
        }
        Log.i(TAG, "교체 알림 " + count + "건");
        return done(count);
    }

    /** 서버에서 차량 목록과 상태를 받아 보관한다. 실패하면 조용히 넘어간다 */
    private void refreshFromServer(Context context) {
        if (!NetworkUtil.isOnline(context)) return;
        try {
            CarCareApi api = ApiClient.get(context);
            Response<List<VehicleResponse>> vr = api.getVehicles().execute();
            if (!vr.isSuccessful() || vr.body() == null) return;
            OfflineRepo.saveCache(context, OfflineRepo.KEY_VEHICLES, vr.body());

            for (VehicleResponse v : vr.body()) {
                Response<VehicleStatusResponse> sr = api.getStatus(v.vehicleId).execute();
                if (sr.isSuccessful() && sr.body() != null) {
                    OfflineRepo.saveCache(context, OfflineRepo.statusKey(v.vehicleId), sr.body());
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "서버에서 최신 상태를 받지 못해 보관한 정보로 계산: " + e.getMessage());
        }
    }

    private static Result done(int count) {
        return Result.success(new Data.Builder().putInt(OUTPUT_COUNT, count).build());
    }
}
