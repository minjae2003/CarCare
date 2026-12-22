using System.ComponentModel.DataAnnotations;

namespace CarCare.Api.Dtos;

// ---------- 소모품 상태 ----------

public record ItemStatusResponse(
    int VehicleItemId,
    int ConsumableId,
    string Name,
    string ManageType,
    string? ReplaceRule,
    int? CycleKm,
    int? CycleMonths,
    int? LastReplacedKm,
    DateOnly? LastReplacedDate,
    double? RemainingPercent,
    DateOnly? ExpectedDate,
    string Status,
    bool Overdue,
    bool NeedsInspection,
    DateOnly? LastInspectionDate,
    string? LastInspectionResult);

public record VehicleStatusResponse(
    int VehicleId,
    string Nickname,
    int CurrentMileage,
    int? MonthlyAvgKm,
    int ReplaceCount,     // 교체 필요 개수
    int WarningCount,     // 주의 개수
    List<ItemStatusResponse> Items,
    List<HiddenItemResponse> HiddenItems);   // "관리 안 함"으로 숨긴 소모품 (다시 관리할 때 고른다)

/// <summary>"관리 안 함"으로 숨긴 소모품</summary>
public record HiddenItemResponse(
    int VehicleItemId,
    int ConsumableId,
    string Name);

/// <summary>소모품 관리 여부. false면 "관리 안 함" (상태 목록·알림에서 빠진다)</summary>
public record ItemActiveRequest(bool IsActive);

/// <summary>
/// 교체 주기 직접 설정. 보낸 값만 바뀌고 null로 보낸 값은 그대로 둔다.
/// resetToDefault가 true면 두 값 모두 기준표의 기본값으로 되돌린다.
/// </summary>
public record CycleRequest(
    [Range(1, 1_000_000, ErrorMessage = "거리 주기가 올바르지 않습니다.")] int? CycleKm,
    [Range(1, 240, ErrorMessage = "기간 주기가 올바르지 않습니다.")] int? CycleMonths,
    bool ResetToDefault = false);

// ---------- 점검 기록 ----------

public record InspectionRequest(
    DateOnly Date,
    [Required(ErrorMessage = "점검 결과를 선택하세요.")]
    [RegularExpression("^(양호|주의|교체 필요)$", ErrorMessage = "점검 결과는 양호, 주의, 교체 필요 중 하나입니다.")]
    string Result,
    [StringLength(255)] string? Memo);

public record InspectionResponse(
    int InspectionId,
    int VehicleItemId,
    DateOnly Date,
    string Result,
    string? Memo);

// ---------- 정비 기록 ----------

public record MaintenanceRequest(
    DateOnly Date,
    [Range(0, 2_000_000, ErrorMessage = "주행거리가 올바르지 않습니다.")] int Mileage,
    [Range(0, 100_000_000, ErrorMessage = "비용이 올바르지 않습니다.")] int? Cost,
    [StringLength(50)] string? ShopName,
    [StringLength(255)] string? Memo,
    [Required(ErrorMessage = "교체한 소모품을 선택해 주세요.")]
    [MinLength(1, ErrorMessage = "교체한 소모품을 선택해 주세요.")]
    List<int> ConsumableIds);

public record MaintenanceItemResponse(int ConsumableId, string Name);

public record MaintenanceResponse(
    int LogId,
    DateOnly Date,
    int Mileage,
    int? Cost,
    string? ShopName,
    string? Memo,
    string? ReceiptUrl,
    List<MaintenanceItemResponse> Items);

// ---------- 정비 비용 통계 ----------

public record MonthlyCost(string Month, int Total);          // Month: "2026-08"
public record ConsumableCost(int ConsumableId, string Name, int Total);

public record StatsResponse(
    int TotalCost,
    int LogCount,
    int? MonthlyAvgKm,
    List<MonthlyCost> ByMonth,
    List<ConsumableCost> ByConsumable);
