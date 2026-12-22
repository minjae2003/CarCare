using CarCare.Api.Dtos;
using CarCare.Api.Models;
using CarCare.Api.Services;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;

namespace CarCare.Api.Controllers;

/// <summary>정비 기록 등록·조회·수정·삭제, 정비 비용 통계</summary>
[Route("api/vehicles/{vehicleId:int}")]
public class MaintenanceController : ApiControllerBase
{
    private readonly CarCareContext _db;

    public MaintenanceController(CarCareContext db) => _db = db;

    private static DateOnly Today => DateOnly.FromDateTime(DateTime.Now);

    // =====================================================================
    // 조회
    // =====================================================================

    /// <summary>정비 기록 목록 (최신순). consumableId, from, to로 거를 수 있다.</summary>
    [HttpGet("maintenance")]
    public async Task<ActionResult<List<MaintenanceResponse>>> GetLogs(
        int vehicleId,
        [FromQuery] int? consumableId,
        [FromQuery] DateOnly? from,
        [FromQuery] DateOnly? to)
    {
        if (!await IsMyVehicleAsync(vehicleId)) return NotFound(Error("차량을 찾을 수 없습니다."));

        var query = _db.Maintenancelogs.AsNoTracking()
            .Include(l => l.Maintenanceitems).ThenInclude(i => i.Consumable)
            .Where(l => l.VehicleId == vehicleId);

        if (consumableId is not null)
            query = query.Where(l => l.Maintenanceitems.Any(i => i.ConsumableId == consumableId));
        if (from is not null) query = query.Where(l => l.Date >= from);
        if (to is not null) query = query.Where(l => l.Date <= to);

        var logs = await query
            .OrderByDescending(l => l.Date).ThenByDescending(l => l.Mileage).ThenByDescending(l => l.LogId)
            .ToListAsync();

        return logs.Select(ToResponse).ToList();
    }

    [HttpGet("maintenance/{logId:int}")]
    public async Task<ActionResult<MaintenanceResponse>> GetLog(int vehicleId, int logId)
    {
        var log = await FindMyLogAsync(vehicleId, logId, tracking: false);
        if (log is null) return NotFound(Error("정비 기록을 찾을 수 없습니다."));
        return ToResponse(log);
    }

    // =====================================================================
    // 등록·수정·삭제
    // =====================================================================

    /// <summary>
    /// 정비 기록 등록. 선택한 소모품의 마지막 교체 시점이 갱신되어 주기가 초기화된다.
    /// 정비 주행거리가 현재 주행거리보다 크면 현재 주행거리도 함께 갱신한다.
    /// </summary>
    [HttpPost("maintenance")]
    public async Task<ActionResult<MaintenanceResponse>> Create(int vehicleId, MaintenanceRequest request)
    {
        var vehicle = await FindMyVehicleAsync(vehicleId);
        if (vehicle is null) return NotFound(Error("차량을 찾을 수 없습니다."));

        var error = MaintenanceRules.ValidateMaintenance(vehicle, request.Date, request.ConsumableIds);
        if (error is not null) return BadRequest(Error(error));

        var now = DateTime.UtcNow;
        var log = new Maintenancelog
        {
            VehicleId = vehicleId,
            Date = request.Date,
            Mileage = request.Mileage,
            Cost = request.Cost,
            ShopName = Clean(request.ShopName),
            Memo = Clean(request.Memo),
            UpdatedAt = now
        };
        foreach (var cid in request.ConsumableIds.Distinct())
            log.Maintenanceitems.Add(new Maintenanceitem { ConsumableId = cid, UpdatedAt = now });

        _db.Maintenancelogs.Add(log);
        await MaintenanceRules.UpdateCurrentMileageIfHigherAsync(_db, vehicle, request.Mileage, request.Date);
        await _db.SaveChangesAsync();

        await MaintenanceRules.RefreshLastReplacedAsync(_db, vehicle, request.ConsumableIds, oldSource: null);
        await _db.SaveChangesAsync();

        var saved = await FindMyLogAsync(vehicleId, log.LogId, tracking: false);
        return CreatedAtAction(nameof(GetLog), new { vehicleId, logId = log.LogId }, ToResponse(saved!));
    }

    /// <summary>정비 기록 수정. 바뀐 소모품들의 마지막 교체 시점을 다시 계산한다.</summary>
    [HttpPut("maintenance/{logId:int}")]
    public async Task<ActionResult<MaintenanceResponse>> Update(int vehicleId, int logId, MaintenanceRequest request)
    {
        var vehicle = await FindMyVehicleAsync(vehicleId);
        if (vehicle is null) return NotFound(Error("차량을 찾을 수 없습니다."));

        var log = await FindMyLogAsync(vehicleId, logId, tracking: true);
        if (log is null) return NotFound(Error("정비 기록을 찾을 수 없습니다."));

        var error = MaintenanceRules.ValidateMaintenance(vehicle, request.Date, request.ConsumableIds);
        if (error is not null) return BadRequest(Error(error));

        var oldSource = (log.Date, log.Mileage);
        var oldIds = log.Maintenanceitems.Select(i => i.ConsumableId).ToList();
        var newIds = request.ConsumableIds.Distinct().ToList();
        var now = DateTime.UtcNow;

        log.Date = request.Date;
        log.Mileage = request.Mileage;
        log.Cost = request.Cost;
        log.ShopName = Clean(request.ShopName);
        log.Memo = Clean(request.Memo);
        log.UpdatedAt = now;

        foreach (var removed in log.Maintenanceitems.Where(i => !newIds.Contains(i.ConsumableId)).ToList())
            _db.Maintenanceitems.Remove(removed);
        foreach (var added in newIds.Where(id => !oldIds.Contains(id)))
            log.Maintenanceitems.Add(new Maintenanceitem { ConsumableId = added, UpdatedAt = now });

        await MaintenanceRules.UpdateCurrentMileageIfHigherAsync(_db, vehicle, request.Mileage, request.Date);
        await _db.SaveChangesAsync();

        await MaintenanceRules.RefreshLastReplacedAsync(_db, vehicle, oldIds.Union(newIds), oldSource);
        await _db.SaveChangesAsync();

        var saved = await FindMyLogAsync(vehicleId, logId, tracking: false);
        return ToResponse(saved!);
    }

    /// <summary>정비 기록 삭제. 해당 소모품의 마지막 교체 시점은 이전 정비 기록으로 되돌린다.</summary>
    [HttpDelete("maintenance/{logId:int}")]
    public async Task<IActionResult> Delete(int vehicleId, int logId)
    {
        var vehicle = await FindMyVehicleAsync(vehicleId);
        if (vehicle is null) return NotFound(Error("차량을 찾을 수 없습니다."));

        var log = await FindMyLogAsync(vehicleId, logId, tracking: true);
        if (log is null) return NotFound(Error("정비 기록을 찾을 수 없습니다."));

        var oldSource = (log.Date, log.Mileage);
        var ids = log.Maintenanceitems.Select(i => i.ConsumableId).ToList();

        _db.Maintenancelogs.Remove(log);
        await _db.SaveChangesAsync();

        await MaintenanceRules.RefreshLastReplacedAsync(_db, vehicle, ids, oldSource);
        await _db.SaveChangesAsync();

        return NoContent();
    }

    // =====================================================================
    // 정비 비용 통계
    // =====================================================================

    /// <summary>
    /// 최근 months개월의 월별 정비 비용과 소모품별 비용.
    /// 한 번에 여러 소모품을 교체한 기록은 비용을 소모품 수로 나눠 소모품별로 더한다.
    /// </summary>
    [HttpGet("stats")]
    public async Task<ActionResult<StatsResponse>> GetStats(int vehicleId, [FromQuery] int months = 12)
    {
        var vehicle = await _db.Vehicles.AsNoTracking()
            .FirstOrDefaultAsync(v => v.VehicleId == vehicleId && v.UserId == CurrentUserId);
        if (vehicle is null) return NotFound(Error("차량을 찾을 수 없습니다."));

        months = Math.Clamp(months, 1, 60);
        var today = Today;
        var firstMonth = new DateOnly(today.Year, today.Month, 1).AddMonths(-(months - 1));

        var logs = await _db.Maintenancelogs.AsNoTracking()
            .Include(l => l.Maintenanceitems).ThenInclude(i => i.Consumable)
            .Where(l => l.VehicleId == vehicleId && l.Date >= firstMonth)
            .ToListAsync();

        // 월별 (비용이 없는 달도 0으로 채운다)
        var byMonth = Enumerable.Range(0, months)
            .Select(k => firstMonth.AddMonths(k))
            .Select(m => new MonthlyCost(
                $"{m.Year:D4}-{m.Month:D2}",
                logs.Where(l => l.Date.Year == m.Year && l.Date.Month == m.Month).Sum(l => l.Cost ?? 0)))
            .ToList();

        // 소모품별
        var byConsumable = logs
            .Where(l => (l.Cost ?? 0) > 0 && l.Maintenanceitems.Count > 0)
            .SelectMany(l => l.Maintenanceitems.Select(i => new
            {
                i.ConsumableId,
                i.Consumable.Name,
                Share = (double)l.Cost!.Value / l.Maintenanceitems.Count
            }))
            .GroupBy(x => new { x.ConsumableId, x.Name })
            .Select(g => new ConsumableCost(g.Key.ConsumableId, g.Key.Name, (int)Math.Round(g.Sum(x => x.Share))))
            .OrderByDescending(c => c.Total)
            .ToList();

        return new StatsResponse(
            logs.Sum(l => l.Cost ?? 0),
            logs.Count,
            vehicle.MonthlyAvgKm,
            byMonth,
            byConsumable);
    }

    // =====================================================================
    // 내부 도우미
    // =====================================================================

    private Task<bool> IsMyVehicleAsync(int vehicleId) =>
        _db.Vehicles.AnyAsync(v => v.VehicleId == vehicleId && v.UserId == CurrentUserId);

    private Task<Vehicle?> FindMyVehicleAsync(int vehicleId) =>
        _db.Vehicles
            .Include(v => v.Vehicleitems)
            .FirstOrDefaultAsync(v => v.VehicleId == vehicleId && v.UserId == CurrentUserId);

    private Task<Maintenancelog?> FindMyLogAsync(int vehicleId, int logId, bool tracking)
    {
        IQueryable<Maintenancelog> query = _db.Maintenancelogs
            .Include(l => l.Maintenanceitems).ThenInclude(i => i.Consumable);
        if (!tracking) query = query.AsNoTracking();

        return query.FirstOrDefaultAsync(l => l.LogId == logId
                                           && l.VehicleId == vehicleId
                                           && l.Vehicle.UserId == CurrentUserId);
    }

    private static string? Clean(string? s) => string.IsNullOrWhiteSpace(s) ? null : s.Trim();

    private static MaintenanceResponse ToResponse(Maintenancelog l) => new(
        l.LogId, l.Date, l.Mileage, l.Cost, l.ShopName, l.Memo, l.ReceiptUrl,
        l.Maintenanceitems
            .OrderBy(i => i.ConsumableId)
            .Select(i => new MaintenanceItemResponse(i.ConsumableId, i.Consumable.Name))
            .ToList());
}
