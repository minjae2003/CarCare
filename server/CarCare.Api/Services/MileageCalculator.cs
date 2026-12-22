using CarCare.Api.Models;
using Microsoft.EntityFrameworkCore;

namespace CarCare.Api.Services;

public static class MileageCalculator
{
    /// <summary>
    /// 월평균 주행거리 = 최근 1년 안의 (가장 늦은 기록 - 가장 이른 기록) / 기간(개월)
    /// 기록이 2건 미만이거나 기간이 1일 미만이면 계산하지 않는다(null).
    /// </summary>
    public static async Task<int?> MonthlyAverageAsync(CarCareContext db, int vehicleId)
    {
        var from = DateTime.UtcNow.AddYears(-1);
        var logs = await db.Mileagelogs.AsNoTracking()
            .Where(m => m.VehicleId == vehicleId && m.RecordedAt >= from)
            .OrderBy(m => m.RecordedAt)
            .Select(m => new { m.Mileage, m.RecordedAt })
            .ToListAsync();

        if (logs.Count < 2) return null;

        var first = logs[0];
        var latest = logs[^1];
        var days = (latest.RecordedAt - first.RecordedAt).TotalDays;
        if (days < 1) return null;

        var perMonth = (latest.Mileage - first.Mileage) / days * ItemStatusCalculator.DaysPerMonth;
        return (int)Math.Round(perMonth);
    }
}
