namespace CarCare.Api.Dtos;

// =====================================================================
// 올리기 (앱 → 서버): POST /api/sync
// 오프라인에서 입력해 "동기화 대기"로 저장해 둔 기록을 한 번에 보낸다.
// ClientId는 앱이 기록을 만들 때 붙인 UUID. 같은 ClientId를 다시 보내도 한 번만 저장된다.
// =====================================================================

public record SyncPushRequest(
    List<SyncMileageItem>? Mileages,
    List<SyncMaintenanceItem>? Maintenances,
    List<SyncInspectionItem>? Inspections,
    List<SyncCycleItem>? Cycles);

public record SyncMileageItem(
    Guid ClientId,
    int VehicleId,
    int Mileage,
    DateTime RecordedAt);

public record SyncMaintenanceItem(
    Guid ClientId,
    int VehicleId,
    DateOnly Date,
    int Mileage,
    int? Cost,
    string? ShopName,
    string? Memo,
    List<int> ConsumableIds);

public record SyncInspectionItem(
    Guid ClientId,
    int VehicleItemId,
    DateOnly Date,
    string Result,
    string? Memo);

/// <summary>교체 주기 변경. UpdatedAt이 서버 값보다 늦을 때만 반영한다(늦게 바꾼 쪽이 이김).</summary>
public record SyncCycleItem(
    int VehicleItemId,
    int? CycleKm,
    int? CycleMonths,
    bool ResetToDefault,
    DateTime UpdatedAt);

/// <summary>
/// 기록 1건 처리 결과.
/// Result: created(저장됨) / duplicate(이미 저장된 기록, 앱은 "완료"로 바꾸면 됨) /
///         skipped(서버 값이 더 최신이라 반영 안 함) / error(잘못된 기록, Message 참고)
/// </summary>
public record SyncItemResult(string Type, Guid? ClientId, int? Id, string Result, string? Message);

public record SyncPushResponse(DateTime ServerTime, List<SyncItemResult> Results);

// =====================================================================
// 내려받기 (서버 → 앱): GET /api/sync?since=...
// since 이후 바뀐 기록만 준다. since를 비우면 전체. 응답의 ServerTime을 다음 since로 쓴다.
// =====================================================================

public record SyncVehicleDto(
    int VehicleId, Guid ClientId, string Nickname, string Model, int Year, string FuelType,
    int CurrentMileage, int? MonthlyAvgKm, DateTime UpdatedAt);

public record SyncVehicleItemDto(
    int VehicleItemId, Guid ClientId, int VehicleId, int ConsumableId,
    int? CycleKm, int? CycleMonths, int? LastReplacedKm, DateOnly? LastReplacedDate, DateTime UpdatedAt);

public record SyncMaintenanceDto(
    int LogId, Guid ClientId, int VehicleId, DateOnly Date, int Mileage, int? Cost,
    string? ShopName, string? Memo, string? ReceiptUrl, List<int> ConsumableIds, DateTime UpdatedAt);

public record SyncMileageDto(
    int MileageLogId, Guid ClientId, int VehicleId, int Mileage, DateTime RecordedAt, DateTime UpdatedAt);

public record SyncInspectionDto(
    int InspectionId, Guid ClientId, int VehicleItemId, DateOnly Date, string Result, string? Memo, DateTime UpdatedAt);

public record SyncPullResponse(
    DateTime ServerTime,
    /// <summary>true면 전체 데이터. 앱은 로컬 DB를 이 내용으로 바꿔도 된다(서버에서 지워진 기록 반영).</summary>
    bool Full,
    List<int> VehicleIds,   // 지금 서버에 있는 내 차량 번호 전체 (지워진 차량 확인용)
    List<SyncVehicleDto> Vehicles,
    List<SyncVehicleItemDto> Items,
    List<SyncMaintenanceDto> Maintenances,
    List<SyncMileageDto> Mileages,
    List<SyncInspectionDto> Inspections);
