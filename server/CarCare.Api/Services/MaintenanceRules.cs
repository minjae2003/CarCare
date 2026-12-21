using CarCare.Api.Models;
using Microsoft.EntityFrameworkCore;

namespace CarCare.Api.Services;

/// <summary>
/// 정비 기록 API와 동기화 API가 함께 쓰는 규칙.
/// (현재 주행거리 갱신, 소모품의 마지막 교체 시점 갱신)
/// </summary>
public static class MaintenanceRules
{
    private static DateOnly Today => DateOnly.FromDateTime(DateTime.Now);

    /// <summary>
    /// 주행거리 기록을 추가한다. 현재 주행거리보다 크면 현재 주행거리도 올리고 월평균을 다시 계산한다.
    /// 작은 값(오프라인에서 예전에 입력한 기록 등)은 기록만 남기고 현재 주행거리는 바꾸지 않는다.
    /// </summary>
    public static async Task AddMileageAsync(CarCareContext db, Vehicle vehicle, int mileage, DateTime recordedAtUtc, Guid? clientId = null)
    {
        var now = DateTime.UtcNow;
        var log = new Mileagelog
        {
            VehicleId = vehicle.VehicleId,
            Mileage = mileage,
            RecordedAt = recordedAtUtc,
            UpdatedAt = now
        };
        if (clientId is not null) log.ClientId = clientId.Value;
        db.Mileagelogs.Add(log);

        if (mileage > vehicle.CurrentMileage)
        {
            vehicle.CurrentMileage = mileage;
            vehicle.UpdatedAt = now;
        }
        await db.SaveChangesAsync();

        vehicle.MonthlyAvgKm = await MileageCalculator.MonthlyAverageAsync(db, vehicle.VehicleId);
    }

    /// <summary>정비 주행거리가 현재보다 크면 현재 주행거리와 주행거리 기록, 월평균을 갱신한다.</summary>
    public static async Task UpdateCurrentMileageIfHigherAsync(CarCareContext db, Vehicle vehicle, int mileage, DateOnly date)
    {
        if (mileage <= vehicle.CurrentMileage) return;

        var recordedAt = date == Today
            ? DateTime.UtcNow
            : date.ToDateTime(new TimeOnly(12, 0), DateTimeKind.Utc);

        await AddMileageAsync(db, vehicle, mileage, recordedAt);
    }

    /// <summary>
    /// 소모품들의 마지막 교체 시점(LastReplacedKm/Date)을 정비 기록 기준으로 다시 맞춘다.
    /// - 더 최근 정비 기록이 있으면 그 기록으로 바꾼다.
    /// - 지금 값이 수정·삭제된 기록(oldSource)에서 온 것이면, 남은 기록 중 최신 것으로 되돌린다(없으면 비움).
    /// - 차량 등록 때 직접 입력한 값이 더 최근이면 그대로 둔다.
    /// vehicle은 Vehicleitems가 Include되어 있어야 한다.
    /// </summary>
    public static async Task RefreshLastReplacedAsync(
        CarCareContext db, Vehicle vehicle, IEnumerable<int> consumableIds, (DateOnly Date, int Mileage)? oldSource)
    {
        var now = DateTime.UtcNow;
        foreach (var cid in consumableIds.Distinct())
        {
            var item = vehicle.Vehicleitems.FirstOrDefault(i => i.ConsumableId == cid);
            if (item is null) continue;

            var latest = await db.Maintenancelogs.AsNoTracking()
                .Where(l => l.VehicleId == vehicle.VehicleId && l.Maintenanceitems.Any(i => i.ConsumableId == cid))
                .OrderByDescending(l => l.Date).ThenByDescending(l => l.Mileage)
                .Select(l => new { l.Date, l.Mileage })
                .FirstOrDefaultAsync();

            var cameFromOld = oldSource is not null
                && item.LastReplacedDate == oldSource.Value.Date
                && item.LastReplacedKm == oldSource.Value.Mileage;

            if (latest is not null)
            {
                var isNewer = item.LastReplacedDate is null
                    || latest.Date > item.LastReplacedDate
                    || (latest.Date == item.LastReplacedDate && latest.Mileage >= (item.LastReplacedKm ?? 0));

                if (cameFromOld || isNewer)
                {
                    item.LastReplacedDate = latest.Date;
                    item.LastReplacedKm = latest.Mileage;
                    item.UpdatedAt = now;
                }
            }
            else if (cameFromOld)
            {
                item.LastReplacedDate = null;
                item.LastReplacedKm = null;
                item.UpdatedAt = now;
            }
        }
    }

    /// <summary>정비 기록 요청 검사. 문제가 있으면 오류 메시지, 없으면 null</summary>
    public static string? ValidateMaintenance(Vehicle vehicle, DateOnly date, IEnumerable<int> consumableIds)
    {
        if (date > Today)
            return "올바르지 않은 날짜입니다. (미래 날짜)";

        var ids = consumableIds.ToList();
        if (ids.Count == 0)
            return "교체한 소모품을 선택해 주세요.";

        var vehicleConsumableIds = vehicle.Vehicleitems.Select(i => i.ConsumableId).ToHashSet();
        var invalid = ids.Where(id => !vehicleConsumableIds.Contains(id)).Distinct().ToList();
        if (invalid.Count > 0)
            return $"이 차량에 없는 소모품입니다. (소모품 번호 {string.Join(", ", invalid)})";

        return null;
    }
}
