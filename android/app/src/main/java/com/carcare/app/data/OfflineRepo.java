package com.carcare.app.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.carcare.app.data.local.AppDatabase;
import com.carcare.app.data.local.CacheEntry;
import com.carcare.app.data.local.PendingOp;
import com.carcare.app.net.ApiModels.ConsumableResponse;
import com.carcare.app.net.ApiModels.CycleRequest;
import com.carcare.app.net.ApiModels.InspectionRequest;
import com.carcare.app.net.ApiModels.ItemStatusResponse;
import com.carcare.app.net.ApiModels.MaintenanceRequest;
import com.carcare.app.net.ApiModels.SyncCycleItem;
import com.carcare.app.net.ApiModels.SyncInspectionItem;
import com.carcare.app.net.ApiModels.SyncMaintenanceItem;
import com.carcare.app.net.ApiModels.SyncMileageItem;
import com.carcare.app.net.ApiModels.VehicleResponse;
import com.carcare.app.net.ApiModels.VehicleStatusResponse;
import com.carcare.app.sync.SyncScheduler;
import com.carcare.app.ui.Format;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * 오프라인 저장소 (보고서 9. 오프라인 사용 및 동기화).
 *  - 서버에서 받은 차량·소모품 상태를 로컬 DB에 보관 → 인터넷이 없어도 홈 화면을 보여준다
 *  - [오프라인으로 저장]한 기록을 동기화 대기로 쌓고, 화면에는 바로 반영해서 보여준다
 *
 * Room은 화면(메인) 스레드에서 DB를 쓰면 오류를 내므로, DB 작업은 async(...)로 감싸서 부른다.
 */
public final class OfflineRepo {

    private static final String TAG = "OfflineRepo";

    public static final String SAVED_OFFLINE = "오프라인으로 저장했어요. 인터넷에 연결되면 자동으로 보내요.";

    public static final String KEY_VEHICLES = "vehicles";
    public static final String KEY_CONSUMABLES = "consumables";

    public static String statusKey(int vehicleId) { return "status_" + vehicleId; }

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Gson GSON = new Gson();

    private OfflineRepo() { }

    // =====================================================================
    // 백그라운드 실행 도우미
    // =====================================================================

    /** work를 백그라운드에서 실행하고, 결과를 화면 스레드의 done에 넘긴다 (오류면 null) */
    public static <T> void async(Callable<T> work, Consumer<T> done) {
        IO.execute(() -> {
            T result = null;
            try {
                result = work.call();
            } catch (Exception e) {
                Log.e(TAG, "로컬 DB 작업 오류", e);
            }
            final T r = result;
            if (done != null) MAIN.post(() -> done.accept(r));
        });
    }

    // =====================================================================
    // 캐시 (서버 응답 보관) - 아래 메서드는 백그라운드에서 부른다
    // =====================================================================

    public static void saveCache(Context context, String key, Object value) {
        CacheEntry e = new CacheEntry();
        e.cacheKey = key;
        e.json = GSON.toJson(value);
        e.savedAt = System.currentTimeMillis();
        AppDatabase.get(context).cache().put(e);
    }

    /** 저장한 시각 (없으면 0) */
    public static long cacheTime(Context context, String key) {
        CacheEntry e = AppDatabase.get(context).cache().get(key);
        return e == null ? 0 : e.savedAt;
    }

    /** 보관한 응답 하나 (없으면 null) */
    public static <T> T cached(Context context, String key, Class<T> type) {
        CacheEntry e = AppDatabase.get(context).cache().get(key);
        return e == null ? null : GSON.fromJson(e.json, type);
    }

    public static List<VehicleResponse> cachedVehicles(Context context) {
        CacheEntry e = AppDatabase.get(context).cache().get(KEY_VEHICLES);
        if (e == null) return null;
        return GSON.fromJson(e.json, new TypeToken<List<VehicleResponse>>() { }.getType());
    }

    private static VehicleStatusResponse cachedStatus(Context context, int vehicleId) {
        CacheEntry e = AppDatabase.get(context).cache().get(statusKey(vehicleId));
        return e == null ? null : GSON.fromJson(e.json, VehicleStatusResponse.class);
    }

    /** 소모품 기준표 (교체 주기를 "기본값으로" 되돌릴 때 기본 주기를 알기 위해) */
    private static Map<Integer, ConsumableResponse> cachedConsumables(Context context) {
        Map<Integer, ConsumableResponse> map = new HashMap<>();
        CacheEntry e = AppDatabase.get(context).cache().get(KEY_CONSUMABLES);
        if (e == null) return map;
        List<ConsumableResponse> list =
                GSON.fromJson(e.json, new TypeToken<List<ConsumableResponse>>() { }.getType());
        if (list != null) {
            for (ConsumableResponse c : list) map.put(c.consumableId, c);
        }
        return map;
    }

    // =====================================================================
    // 화면에 보여줄 상태 = 서버(또는 보관한) 상태 + 아직 안 보낸 기록
    // =====================================================================

    /** 서버에서 방금 받은 상태를 보관하고, 아직 안 보낸 기록을 반영한 결과를 돌려준다 */
    public static VehicleStatusResponse saveAndMerge(Context context, VehicleStatusResponse fromServer) {
        saveCache(context, statusKey(fromServer.vehicleId), fromServer);
        return withPending(context, fromServer);
    }

    /** 인터넷이 없을 때: 보관한 상태 + 안 보낸 기록 (보관한 것이 없으면 null) */
    public static VehicleStatusResponse localStatus(Context context, int vehicleId) {
        VehicleStatusResponse cached = cachedStatus(context, vehicleId);
        return cached == null ? null : withPending(context, cached);
    }

    private static VehicleStatusResponse withPending(Context context, VehicleStatusResponse base) {
        // 원본을 건드리지 않도록 복사해서 고친다
        VehicleStatusResponse s = GSON.fromJson(GSON.toJson(base), VehicleStatusResponse.class);
        List<PendingOp> ops = AppDatabase.get(context).pending().waitingFor(s.vehicleId);
        Map<Integer, ConsumableResponse> defaults = ops.isEmpty() ? null : cachedConsumables(context);

        for (PendingOp op : ops) {
            try {
                apply(s, op, defaults);
            } catch (Exception e) {
                Log.e(TAG, "대기 기록 반영 실패: " + op.summary, e);
            }
        }
        // 오늘 날짜로 다시 계산 (어제 보관한 상태여도 기간 기준 남은 수명이 맞게 줄어든다)
        LocalStatus.recalculate(s, LocalDate.now());
        return s;
    }

    private static void apply(VehicleStatusResponse s, PendingOp op, Map<Integer, ConsumableResponse> defaults) {
        switch (op.type) {
            case PendingOp.MILEAGE: {
                SyncMileageItem m = GSON.fromJson(op.payload, SyncMileageItem.class);
                s.currentMileage = Math.max(s.currentMileage, m.mileage);
                break;
            }
            case PendingOp.MAINTENANCE: {
                SyncMaintenanceItem l = GSON.fromJson(op.payload, SyncMaintenanceItem.class);
                s.currentMileage = Math.max(s.currentMileage, l.mileage);
                LocalDate date = LocalStatus.parse(l.date);
                if (s.items == null || l.consumableIds == null) break;
                for (ItemStatusResponse item : s.items) {
                    if (!l.consumableIds.contains(item.consumableId)) continue;
                    LocalDate last = LocalStatus.parse(item.lastReplacedDate);
                    // 이미 더 최근에 교체한 기록이 있으면 그대로 둔다
                    if (last == null || date == null || !date.isBefore(last)) {
                        item.lastReplacedKm = l.mileage;
                        item.lastReplacedDate = l.date;
                    }
                }
                break;
            }
            case PendingOp.INSPECTION: {
                SyncInspectionItem i = GSON.fromJson(op.payload, SyncInspectionItem.class);
                ItemStatusResponse item = LocalStatus.find(s.items, i.vehicleItemId);
                if (item == null) break;
                LocalDate last = LocalStatus.parse(item.lastInspectionDate);
                LocalDate date = LocalStatus.parse(i.date);
                if (last == null || date == null || !date.isBefore(last)) {
                    item.lastInspectionDate = i.date;
                    item.lastInspectionResult = i.result;
                }
                break;
            }
            case PendingOp.CYCLE: {
                SyncCycleItem c = GSON.fromJson(op.payload, SyncCycleItem.class);
                ItemStatusResponse item = LocalStatus.find(s.items, c.vehicleItemId);
                if (item == null) break;
                if (c.resetToDefault) {
                    ConsumableResponse d = defaults == null ? null : defaults.get(item.consumableId);
                    if (d != null) {   // 기준표를 모르면 동기화 뒤에 반영된다
                        item.cycleKm = d.defaultKm;
                        item.cycleMonths = d.defaultMonths;
                    }
                } else {
                    if (c.cycleKm != null) item.cycleKm = c.cycleKm;
                    if (c.cycleMonths != null) item.cycleMonths = c.cycleMonths;
                }
                break;
            }
            default:
                break;
        }
    }

    // =====================================================================
    // 동기화 대기 기록 만들기 ([오프라인으로 저장]) - 백그라운드에서 부른다
    // =====================================================================

    /** @return 만든 대기 기록 번호 (바로 취소할 때 쓴다) */
    public static long queueMileage(Context context, int vehicleId, int mileage) {
        SyncMileageItem m = new SyncMileageItem();
        m.clientId = UUID.randomUUID().toString();
        m.vehicleId = vehicleId;
        m.mileage = mileage;
        m.recordedAt = OffsetDateTime.now().toString();   // 입력한 시각 (월평균 계산에 쓰인다)

        return insert(context, PendingOp.MILEAGE, m.clientId, vehicleId, 0, m,
                "주행거리 " + Format.km(mileage));
    }

    /** @param names 교체한 소모품 이름들 (목록에 보여줄 설명용) */
    public static void queueMaintenance(Context context, int vehicleId, MaintenanceRequest r, String names) {
        SyncMaintenanceItem l = new SyncMaintenanceItem();
        l.clientId = UUID.randomUUID().toString();
        l.vehicleId = vehicleId;
        l.date = r.date;
        l.mileage = r.mileage;
        l.cost = r.cost;
        l.shopName = r.shopName;
        l.memo = r.memo;
        l.consumableIds = r.consumableIds;

        insert(context, PendingOp.MAINTENANCE, l.clientId, vehicleId, 0, l,
                "정비 기록 " + Format.date(r.date) + " · " + names);
    }

    public static void queueInspection(Context context, int vehicleId, int vehicleItemId,
                                       String itemName, InspectionRequest r) {
        SyncInspectionItem i = new SyncInspectionItem();
        i.clientId = UUID.randomUUID().toString();
        i.vehicleItemId = vehicleItemId;
        i.date = r.date;
        i.result = r.result;
        i.memo = r.memo;

        insert(context, PendingOp.INSPECTION, i.clientId, vehicleId, vehicleItemId, i,
                "점검 결과 " + itemName + " · " + r.result);
    }

    public static void queueCycle(Context context, int vehicleId, int vehicleItemId,
                                  String itemName, CycleRequest r) {
        SyncCycleItem c = new SyncCycleItem();
        c.vehicleItemId = vehicleItemId;
        c.cycleKm = r.cycleKm;
        c.cycleMonths = r.cycleMonths;
        c.resetToDefault = r.resetToDefault;
        c.updatedAt = OffsetDateTime.now().toString();

        String what;
        if (r.resetToDefault) {
            what = "기본값으로";
        } else {
            what = (r.cycleKm != null ? Format.km(r.cycleKm) : "")
                    + (r.cycleKm != null && r.cycleMonths != null ? " / " : "")
                    + (r.cycleMonths != null ? r.cycleMonths + "개월" : "");
        }
        insert(context, PendingOp.CYCLE, null, vehicleId, vehicleItemId, c,
                "교체 주기 " + itemName + " · " + what);
    }

    private static long insert(Context context, String type, String clientId, int vehicleId,
                               int vehicleItemId, Object payload, String summary) {
        PendingOp op = new PendingOp();
        op.type = type;
        op.clientId = clientId;
        op.vehicleId = vehicleId;
        op.vehicleItemId = vehicleItemId;
        op.payload = GSON.toJson(payload);
        op.summary = summary;
        op.createdAt = System.currentTimeMillis();
        op.state = PendingOp.WAITING;
        long id = AppDatabase.get(context).pending().insert(op);

        // 인터넷이 연결되면 자동으로 보내도록 예약
        SyncScheduler.enqueue(context);
        return id;
    }

    /** 이 차량에서 아직 안 보낸 가장 최근 주행거리 입력 (없으면 null) */
    public static PendingOp latestWaitingMileage(Context context, int vehicleId) {
        return AppDatabase.get(context).pending().latestWaitingMileage(vehicleId);
    }

    /** 대기 기록 1건 취소 */
    public static void deletePending(Context context, long id) {
        AppDatabase.get(context).pending().delete(id);
    }

    // =====================================================================
    // 대기 기록 조회·정리 - 백그라운드에서 부른다
    // =====================================================================

    public static int waitingCount(Context context) {
        return AppDatabase.get(context).pending().count(PendingOp.WAITING);
    }

    public static int failedCount(Context context) {
        return AppDatabase.get(context).pending().count(PendingOp.FAILED);
    }

    public static List<PendingOp> allPending(Context context) {
        return AppDatabase.get(context).pending().all();
    }

    /** 실패한 기록을 다시 보내기 대기로 */
    public static void retryFailed(Context context) {
        AppDatabase.get(context).pending().retryFailed();
    }

    public static void deleteFailed(Context context) {
        AppDatabase.get(context).pending().deleteFailed();
    }

    /** 이 차량의 안 보낸 기록 수 */
    public static int pendingCountFor(Context context, int vehicleId) {
        return AppDatabase.get(context).pending().countForVehicle(vehicleId);
    }

    /** 서버에서 차량을 지운 뒤: 그 차량의 안 보낸 기록과 보관한 상태·통계를 지운다 */
    public static void forgetVehicle(Context context, int vehicleId) {
        AppDatabase db = AppDatabase.get(context);
        db.pending().deleteForVehicle(vehicleId);
        db.cache().delete(statusKey(vehicleId), "stats_" + vehicleId + "_%");
    }

    /** 로그아웃하거나 다른 계정으로 로그인했을 때 로컬 DB를 비운다 */
    public static void clearAll(Context context) {
        AppDatabase db = AppDatabase.get(context);
        db.pending().clear();
        db.cache().clear();
    }
}
