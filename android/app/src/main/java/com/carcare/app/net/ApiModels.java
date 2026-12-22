package com.carcare.app.net;

import java.util.ArrayList;
import java.util.List;

/**
 * 서버와 주고받는 JSON 모양 (서버 Dtos와 이름을 맞춘다).
 * Gson이 필드 이름으로 JSON을 채우므로 필드 이름을 바꾸면 안 된다.
 * 날짜는 문자열로 받는다. 예) "2026-08-10", 시각은 "2026-12-21T05:00:00Z"
 */
public final class ApiModels {

    private ApiModels() { }

    // =====================================================================
    // 회원 (7-1)
    // =====================================================================

    public static class RegisterRequest {
        public String email;
        public String password;
        public String name;

        public RegisterRequest(String email, String password, String name) {
            this.email = email;
            this.password = password;
            this.name = name;
        }
    }

    public static class LoginRequest {
        public String email;
        public String password;

        public LoginRequest(String email, String password) {
            this.email = email;
            this.password = password;
        }
    }

    public static class FcmTokenRequest {
        public String fcmToken;

        public FcmTokenRequest(String fcmToken) {
            this.fcmToken = fcmToken;
        }
    }

    public static class AuthResponse {
        public int userId;
        public String email;
        public String name;
        public String role;
        public String token;
        public String expiresAt;
    }

    public static class MeResponse {
        public int userId;
        public String email;
        public String name;
        public String role;
        public boolean notifyEnabled;
        public String createdAt;
    }

    public static class EmailCheckResponse {
        public boolean available;
    }

    // =====================================================================
    // 소모품 기준표, 차량 (7-2)
    // =====================================================================

    public static class ConsumableResponse {
        public int consumableId;
        public String name;
        public String manageType;     // "주기" 또는 "상태"
        public Integer defaultKm;
        public Integer defaultMonths;
        public String fuelTypes;
        public String replaceRule;
    }

    /** 차량 등록 때 소모품별 마지막 교체 시점 (모르면 보내지 않는다) */
    public static class InitialItemRequest {
        public int consumableId;
        public Integer lastReplacedKm;
        public String lastReplacedDate;   // "2026-08-10"

        public InitialItemRequest(int consumableId, Integer lastReplacedKm, String lastReplacedDate) {
            this.consumableId = consumableId;
            this.lastReplacedKm = lastReplacedKm;
            this.lastReplacedDate = lastReplacedDate;
        }
    }

    public static class VehicleCreateRequest {
        public String nickname;
        public String model;
        public int year;
        public String fuelType;           // 가솔린, 디젤, LPG, 전기
        public int currentMileage;
        public List<InitialItemRequest> initialItems;
    }

    public static class VehicleResponse {
        public int vehicleId;
        public String nickname;
        public String model;
        public int year;
        public String fuelType;
        public int currentMileage;
        public Integer monthlyAvgKm;
        public int itemCount;
    }

    public static class VehicleItemResponse {
        public int vehicleItemId;
        public int consumableId;
        public String name;
        public String manageType;
        public Integer cycleKm;
        public Integer cycleMonths;
        public Integer lastReplacedKm;
        public String lastReplacedDate;
    }

    public static class VehicleDetailResponse {
        public VehicleResponse vehicle;
        public List<VehicleItemResponse> items;
    }

    // =====================================================================
    // 주행거리 (7-2)
    // =====================================================================

    public static class MileageRequest {
        public int mileage;
        public String recordedAt;   // null이면 서버 시각으로 저장 (오프라인 동기화 때만 채운다)
        public boolean confirmUnusual;   // 크게 늘어난 값을 사용자가 "맞다"고 확인했으면 true

        public MileageRequest(int mileage) {
            this.mileage = mileage;
        }

        public MileageRequest(int mileage, boolean confirmUnusual) {
            this.mileage = mileage;
            this.confirmUnusual = confirmUnusual;
        }
    }

    /** 409: 하루 1,000km 넘게 늘어서 저장 전에 확인이 필요함 */
    public static class UnusualMileageResponse {
        public String message;
        public int lastMileage;
        public String lastRecordedAt;
        public int kmPerDay;
    }

    /** 마지막 주행거리 입력 취소 결과 */
    public static class MileageUndoResponse {
        public int deletedMileage;
        public int currentMileage;
        public Integer monthlyAvgKm;
    }

    public static class MileageLogResponse {
        public int mileageLogId;
        public int mileage;
        public String recordedAt;
    }

    public static class MileageResultResponse {
        public int currentMileage;
        public Integer monthlyAvgKm;
        public boolean unusualIncrease;   // 하루 1,000km 넘게 늘었으면 true
    }

    // =====================================================================
    // 소모품 상태 - 홈 화면 (7-2)
    // =====================================================================

    public static class ItemStatusResponse {
        public int vehicleItemId;
        public int consumableId;
        public String name;
        public String manageType;
        public String replaceRule;
        public Integer cycleKm;
        public Integer cycleMonths;
        public Integer lastReplacedKm;
        public String lastReplacedDate;
        public Double remainingPercent;    // 상태로 판단하는 소모품은 null
        public String expectedDate;
        public String status;              // 정상, 주의, 교체 필요, 정보 없음, 점검 필요
        public boolean overdue;
        public boolean needsInspection;
        public String lastInspectionDate;
        public String lastInspectionResult;
    }

    public static class VehicleStatusResponse {
        public int vehicleId;
        public String nickname;
        public int currentMileage;
        public Integer monthlyAvgKm;
        public int replaceCount;
        public int warningCount;
        public List<ItemStatusResponse> items;
        public List<HiddenItemResponse> hiddenItems;   // "관리 안 함"으로 숨긴 소모품 (예전에 보관한 정보면 null)
    }

    /** "관리 안 함"으로 숨긴 소모품 */
    public static class HiddenItemResponse {
        public int vehicleItemId;
        public int consumableId;
        public String name;
    }

    public static class ItemActiveRequest {
        public boolean isActive;

        public ItemActiveRequest(boolean isActive) {
            this.isActive = isActive;
        }
    }

    // =====================================================================
    // 교체 주기, 점검, 정비 기록 (7-3)
    // =====================================================================

    /** 교체 주기 설정. null인 값은 바꾸지 않는다. resetToDefault면 기준표 기본값으로 */
    public static class CycleRequest {
        public Integer cycleKm;
        public Integer cycleMonths;
        public boolean resetToDefault;

        public CycleRequest(Integer cycleKm, Integer cycleMonths, boolean resetToDefault) {
            this.cycleKm = cycleKm;
            this.cycleMonths = cycleMonths;
            this.resetToDefault = resetToDefault;
        }
    }

    public static class InspectionRequest {
        public String date;      // "2026-12-21"
        public String result;    // 양호, 주의, 교체 필요
        public String memo;

        public InspectionRequest(String date, String result, String memo) {
            this.date = date;
            this.result = result;
            this.memo = memo;
        }
    }

    public static class InspectionResponse {
        public int inspectionId;
        public int vehicleItemId;
        public String date;
        public String result;
        public String memo;
    }

    public static class MaintenanceRequest {
        public String date;
        public int mileage;
        public Integer cost;
        public String shopName;
        public String memo;
        public List<Integer> consumableIds;
    }

    public static class MaintenanceItemResponse {
        public int consumableId;
        public String name;
    }

    public static class MaintenanceResponse {
        public int logId;
        public String date;
        public int mileage;
        public Integer cost;
        public String shopName;
        public String memo;
        public String receiptUrl;
        public List<MaintenanceItemResponse> items;
    }

    // =====================================================================
    // 오프라인 동기화 (7-4) - POST /api/sync
    // =====================================================================

    public static class SyncMileageItem {
        public String clientId;
        public int vehicleId;
        public int mileage;
        public String recordedAt;   // "2026-12-22T10:31:05.123+09:00"
    }

    public static class SyncMaintenanceItem {
        public String clientId;
        public int vehicleId;
        public String date;
        public int mileage;
        public Integer cost;
        public String shopName;
        public String memo;
        public List<Integer> consumableIds;
    }

    public static class SyncInspectionItem {
        public String clientId;
        public int vehicleItemId;
        public String date;
        public String result;
        public String memo;
    }

    public static class SyncCycleItem {
        public int vehicleItemId;
        public Integer cycleKm;
        public Integer cycleMonths;
        public boolean resetToDefault;
        public String updatedAt;    // 바꾼 시각. 서버 값보다 늦을 때만 반영된다
    }

    public static class SyncPushRequest {
        public List<SyncMileageItem> mileages = new ArrayList<>();
        public List<SyncMaintenanceItem> maintenances = new ArrayList<>();
        public List<SyncInspectionItem> inspections = new ArrayList<>();
        public List<SyncCycleItem> cycles = new ArrayList<>();
    }

    /** result: created / duplicate / skipped / error */
    public static class SyncItemResult {
        public String type;
        public String clientId;
        public Integer id;
        public String result;
        public String message;
    }

    public static class SyncPushResponse {
        public String serverTime;
        public List<SyncItemResult> results;
    }

    // =====================================================================
    // 알림 설정 (7-5)
    // =====================================================================

    public static class NotificationSettingsRequest {
        public Boolean enabled;

        public NotificationSettingsRequest(boolean enabled) {
            this.enabled = enabled;
        }
    }

    public static class NotificationSettingsResponse {
        public boolean enabled;
        public boolean hasFcmToken;
    }

    // =====================================================================
    // 정비 비용 통계 (7-6)
    // =====================================================================

    public static class MonthlyCost {
        public String month;   // "2026-08"
        public int total;
    }

    public static class ConsumableCost {
        public int consumableId;
        public String name;
        public int total;
    }

    public static class StatsResponse {
        public int totalCost;
        public int logCount;
        public Integer monthlyAvgKm;
        public List<MonthlyCost> byMonth;
        public List<ConsumableCost> byConsumable;
    }
}
