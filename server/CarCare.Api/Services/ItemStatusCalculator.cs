using CarCare.Api.Models;

namespace CarCare.Api.Services;

/// <summary>소모품 1개의 상태 계산 결과</summary>
public record ItemStatus(
    int? CycleKm,
    int? CycleMonths,
    double? RemainingPercent,   // 남은 수명(%). 0 이하면 교체 시기 지남. 상태로 판단하는 소모품은 null
    DateOnly? ExpectedDate,     // 예상 교체일
    string Status,              // 정상 / 주의 / 교체 필요 / 정보 없음 / 점검 필요
    bool Overdue,               // 교체 시기를 넘겼는지
    bool NeedsInspection);      // 상태로 판단하는 소모품의 점검 시기가 됐는지

/// <summary>
/// 소모품 남은 수명 계산 (기획서 3. 주요 기능의 계산 방식).
/// 서버 API, 알림 스케줄러가 함께 쓰고, 앱(Java)도 같은 규칙으로 오프라인 계산을 한다.
///
///   거리 기준 남은 수명 = 1 - (현재 주행거리 - 마지막 교체 주행거리) / 거리 주기
///   기간 기준 남은 수명 = 1 - 경과 일수 / (기간 주기 개월 x 30.4)
///   표시 남은 수명     = 둘 중 작은 값
///   상태              = 30% 초과 정상, 10~30% 주의, 10% 이하 교체 필요
/// </summary>
public static class ItemStatusCalculator
{
    public const double DaysPerMonth = 30.4;
    public const double WarningRatio = 0.30;
    public const double ReplaceRatio = 0.10;
    public const int InspectionIntervalMonths = 3;   // 상태로 판단하는 소모품의 정기 점검 주기

    public const string Normal = "정상";
    public const string Warning = "주의";
    public const string Replace = "교체 필요";
    public const string NoInfo = "정보 없음";
    public const string InspectNeeded = "점검 필요";

    /// <param name="item">Consumable이 Include된 차량 소모품</param>
    /// <param name="vehicle">현재 주행거리, 월평균 주행거리</param>
    /// <param name="lastInspection">가장 최근 점검 기록 (없으면 null)</param>
    public static ItemStatus Calculate(Vehicleitem item, Vehicle vehicle, Inspectionlog? lastInspection, DateOnly today)
    {
        var c = item.Consumable;
        var cycleKm = item.CycleKm ?? c.DefaultKm;
        var cycleMonths = item.CycleMonths ?? c.DefaultMonths;

        // ---------- 상태로 판단하는 소모품 (브레이크 패드, 타이어 등) ----------
        if (c.ManageType == "상태")
        {
            // 점검 뒤에(또는 점검 기록 없이) 교체했으면 새 부품이므로 "정상"으로 본다.
            // 같은 날 점검하고 교체한 경우도 교체가 나중이라고 본다 (점검 결과 "교체 필요" → 교체).
            var replacedDate = item.LastReplacedDate;
            var inspectionDate = lastInspection?.Date;
            var replacedLast = replacedDate is not null
                && (inspectionDate is null || replacedDate.Value >= inspectionDate.Value);

            // 다음 점검 시기는 마지막 점검일과 마지막 교체일 중 늦은 날부터 3개월
            var lastCheck = replacedLast ? replacedDate : inspectionDate;
            var needsInspection = lastCheck is null
                || lastCheck.Value.AddMonths(InspectionIntervalMonths) <= today;

            var status = replacedLast
                ? Normal
                : lastInspection?.Result switch
                {
                    "양호" => Normal,
                    "주의" => Warning,
                    "교체 필요" => Replace,
                    _ => InspectNeeded
                };

            return new ItemStatus(cycleKm, cycleMonths, null, null, status,
                Overdue: status == Replace, NeedsInspection: needsInspection);
        }

        // ---------- 거리·기간으로 계산하는 소모품 ----------
        double? kmRatio = null;
        DateOnly? expectedByKm = null;
        if (cycleKm is > 0 && item.LastReplacedKm is not null)
        {
            var used = vehicle.CurrentMileage - item.LastReplacedKm.Value;
            kmRatio = 1.0 - (double)used / cycleKm.Value;

            if (vehicle.MonthlyAvgKm is > 0)
            {
                var remainingKm = item.LastReplacedKm.Value + cycleKm.Value - vehicle.CurrentMileage;
                var days = remainingKm / (double)vehicle.MonthlyAvgKm.Value * DaysPerMonth;
                expectedByKm = today.AddDays((int)Math.Round(days));
            }
        }

        double? monthRatio = null;
        DateOnly? expectedByMonth = null;
        if (cycleMonths is > 0 && item.LastReplacedDate is not null)
        {
            var elapsedDays = today.DayNumber - item.LastReplacedDate.Value.DayNumber;
            monthRatio = 1.0 - elapsedDays / (cycleMonths.Value * DaysPerMonth);
            expectedByMonth = item.LastReplacedDate.Value.AddMonths(cycleMonths.Value);
        }

        double? remaining = (kmRatio, monthRatio) switch
        {
            (null, null) => null,
            (null, var m) => m,
            (var k, null) => k,
            var (k, m) => Math.Min(k!.Value, m!.Value)
        };

        DateOnly? expected = (expectedByKm, expectedByMonth) switch
        {
            (null, null) => null,
            (null, var m) => m,
            (var k, null) => k,
            var (k, m) => k < m ? k : m
        };

        var result = remaining switch
        {
            null => NoInfo,
            <= ReplaceRatio => Replace,
            <= WarningRatio => Warning,
            _ => Normal
        };

        var overdue = remaining is <= 0.0 || (expected is not null && expected < today);

        return new ItemStatus(
            cycleKm,
            cycleMonths,
            remaining is null ? null : Math.Round(remaining.Value * 100, 1),
            expected,
            result,
            overdue,
            NeedsInspection: false);
    }

    /// <summary>목록 정렬 순서: 교체 필요 → 주의 → 점검 필요 → 정보 없음 → 정상</summary>
    public static int SortOrder(string status) => status switch
    {
        Replace => 0,
        Warning => 1,
        InspectNeeded => 2,
        NoInfo => 3,
        _ => 4
    };
}
