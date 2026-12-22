using System.ComponentModel.DataAnnotations;

namespace CarCare.Api.Dtos;

// ---------- 요청 ----------

/// <summary>차량 등록</summary>
public record VehicleCreateRequest(
    [Required(ErrorMessage = "차량 별칭을 입력하세요.")]
    [StringLength(30)]
    string Nickname,

    [Required(ErrorMessage = "차종을 입력하세요.")]
    [StringLength(50)]
    string Model,

    [Range(1980, 2100, ErrorMessage = "연식이 올바르지 않습니다.")]
    int Year,

    [Required(ErrorMessage = "연료 종류를 선택하세요.")]
    [RegularExpression("^(가솔린|디젤|LPG|전기)$", ErrorMessage = "연료 종류는 가솔린, 디젤, LPG, 전기 중 하나입니다.")]
    string FuelType,

    [Range(0, 2_000_000, ErrorMessage = "주행거리가 올바르지 않습니다.")]
    int CurrentMileage,

    /// <summary>소모품별 마지막 교체 시점 (모르면 비워 둔다)</summary>
    List<InitialItemRequest>? InitialItems);

/// <summary>차량 등록 시 소모품별 마지막 교체 시점</summary>
public record InitialItemRequest(
    int ConsumableId,
    [Range(0, 2_000_000)] int? LastReplacedKm,
    DateOnly? LastReplacedDate);

/// <summary>차량 정보 수정 (연료 종류는 소모품 목록이 바뀌므로 수정하지 않는다)</summary>
public record VehicleUpdateRequest(
    [Required(ErrorMessage = "차량 별칭을 입력하세요.")]
    [StringLength(30)]
    string Nickname,

    [Required(ErrorMessage = "차종을 입력하세요.")]
    [StringLength(50)]
    string Model,

    [Range(1980, 2100, ErrorMessage = "연식이 올바르지 않습니다.")]
    int Year);

/// <summary>주행거리 입력</summary>
public record MileageRequest(
    [Range(0, 2_000_000, ErrorMessage = "주행거리가 올바르지 않습니다.")]
    int Mileage,

    /// <summary>입력 시각. 비우면 서버 시각. 오프라인에서 입력한 기록은 앱이 입력 시각을 보낸다.</summary>
    DateTime? RecordedAt);

// ---------- 응답 ----------

public record VehicleResponse(
    int VehicleId,
    string Nickname,
    string Model,
    int Year,
    string FuelType,
    int CurrentMileage,
    int? MonthlyAvgKm,
    int ItemCount);

public record VehicleItemResponse(
    int VehicleItemId,
    int ConsumableId,
    string Name,
    string ManageType,
    int? CycleKm,
    int? CycleMonths,
    int? LastReplacedKm,
    DateOnly? LastReplacedDate);

public record VehicleDetailResponse(
    VehicleResponse Vehicle,
    List<VehicleItemResponse> Items);

public record MileageLogResponse(
    int MileageLogId,
    int Mileage,
    DateTime RecordedAt);

public record MileageResultResponse(
    int CurrentMileage,
    int? MonthlyAvgKm,
    /// <summary>하루 1,000km를 넘게 늘어난 경우 앱이 "입력값을 다시 확인해 주세요" 창을 띄울 수 있게 알려준다.</summary>
    bool UnusualIncrease);

public record ConsumableResponse(
    int ConsumableId,
    string Name,
    string ManageType,
    int? DefaultKm,
    int? DefaultMonths,
    string FuelTypes,
    string? ReplaceRule);
