using CarCare.Api.Dtos;
using CarCare.Api.Models;
using CarCare.Api.Services;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;

namespace CarCare.Api.Controllers;

/// <summary>
/// 오프라인 동기화 (보고서 기능 요구 9. 동기화).
/// 오프라인에서 만들 수 있는 것: 주행거리, 정비 기록, 점검 결과, 교체 주기 변경.
/// 차량 등록·삭제, 정비 기록 수정·삭제는 인터넷 연결이 필요하다(앱에서 연결 요청 창을 띄운다).
/// </summary>
[Route("api/sync")]
public class SyncController : ApiControllerBase
{
    private static readonly HashSet<string> InspectionResults = new() { "양호", "주의", "교체 필요" };
    private readonly CarCareContext _db;
    private readonly ILogger<SyncController> _logger;

    public SyncController(CarCareContext db, ILogger<SyncController> logger)
    {
        _db = db;
        _logger = logger;
    }

    // =====================================================================
    // 올리기
    // =====================================================================

    [HttpPost]
    public async Task<ActionResult<SyncPushResponse>> Push(SyncPushRequest request)
    {
        var results = new List<SyncItemResult>();
        var userId = CurrentUserId;

        // 내 차량 (소모품 포함) - 여러 기록이 같은 차량을 쓰므로 한 번만 읽는다
        var vehicles = await _db.Vehicles
            .Include(v => v.Vehicleitems)
            .Where(v => v.UserId == userId)
            .ToDictionaryAsync(v => v.VehicleId);

        // 1) 주행거리 (입력 시각 순서대로)
        foreach (var m in (request.Mileages ?? new()).OrderBy(m => m.RecordedAt))
            results.Add(await Safe("mileage", m.ClientId, () => PushMileageAsync(m, vehicles)));

        // 2) 정비 기록 (날짜 순서대로)
        foreach (var l in (request.Maintenances ?? new()).OrderBy(l => l.Date).ThenBy(l => l.Mileage))
            results.Add(await Safe("maintenance", l.ClientId, () => PushMaintenanceAsync(l, vehicles)));

        // 3) 점검 결과
        foreach (var i in request.Inspections ?? new())
            results.Add(await Safe("inspection", i.ClientId, () => PushInspectionAsync(i, vehicles)));

        // 4) 교체 주기 변경
        foreach (var c in request.Cycles ?? new())
            results.Add(await Safe("cycle", null, () => PushCycleAsync(c, vehicles)));

        return new SyncPushResponse(DateTime.UtcNow, results);
    }

    private async Task<SyncItemResult> PushMileageAsync(SyncMileageItem m, Dictionary<int, Vehicle> vehicles)
    {
        const string type = "mileage";
        if (await _db.Mileagelogs.AnyAsync(x => x.ClientId == m.ClientId))
            return Duplicate(type, m.ClientId);
        if (!vehicles.TryGetValue(m.VehicleId, out var vehicle))
            return Fail(type, m.ClientId, "차량을 찾을 수 없습니다.");
        if (m.Mileage is < 0 or > 2_000_000)
            return Fail(type, m.ClientId, "주행거리가 올바르지 않습니다.");

        var recordedAt = m.RecordedAt.ToUniversalTime();
        if (recordedAt > DateTime.UtcNow.AddMinutes(5))
            return Fail(type, m.ClientId, "입력 시각이 미래입니다.");

        await MaintenanceRules.AddMileageAsync(_db, vehicle, m.Mileage, recordedAt, m.ClientId);
        await _db.SaveChangesAsync();

        var id = await _db.Mileagelogs.Where(x => x.ClientId == m.ClientId).Select(x => x.MileageLogId).FirstAsync();
        return Created(type, m.ClientId, id);
    }

    private async Task<SyncItemResult> PushMaintenanceAsync(SyncMaintenanceItem l, Dictionary<int, Vehicle> vehicles)
    {
        const string type = "maintenance";
        if (await _db.Maintenancelogs.AnyAsync(x => x.ClientId == l.ClientId))
            return Duplicate(type, l.ClientId);
        if (!vehicles.TryGetValue(l.VehicleId, out var vehicle))
            return Fail(type, l.ClientId, "차량을 찾을 수 없습니다.");

        var ids = (l.ConsumableIds ?? new()).Distinct().ToList();
        var error = MaintenanceRules.ValidateMaintenance(vehicle, l.Date, ids);
        if (error is not null) return Fail(type, l.ClientId, error);
        if (l.Mileage is < 0 or > 2_000_000) return Fail(type, l.ClientId, "주행거리가 올바르지 않습니다.");

        var now = DateTime.UtcNow;
        var log = new Maintenancelog
        {
            ClientId = l.ClientId,
            VehicleId = l.VehicleId,
            Date = l.Date,
            Mileage = l.Mileage,
            Cost = l.Cost is >= 0 ? l.Cost : null,
            ShopName = Clean(l.ShopName, 50),
            Memo = Clean(l.Memo, 255),
            UpdatedAt = now
        };
        foreach (var cid in ids)
            log.Maintenanceitems.Add(new Maintenanceitem { ConsumableId = cid, UpdatedAt = now });

        _db.Maintenancelogs.Add(log);
        await MaintenanceRules.UpdateCurrentMileageIfHigherAsync(_db, vehicle, l.Mileage, l.Date);
        await _db.SaveChangesAsync();

        await MaintenanceRules.RefreshLastReplacedAsync(_db, vehicle, ids, oldSource: null);
        await _db.SaveChangesAsync();

        return Created(type, l.ClientId, log.LogId);
    }

    private async Task<SyncItemResult> PushInspectionAsync(SyncInspectionItem i, Dictionary<int, Vehicle> vehicles)
    {
        const string type = "inspection";
        if (await _db.Inspectionlogs.AnyAsync(x => x.ClientId == i.ClientId))
            return Duplicate(type, i.ClientId);

        var item = vehicles.Values.SelectMany(v => v.Vehicleitems).FirstOrDefault(x => x.VehicleItemId == i.VehicleItemId);
        if (item is null) return Fail(type, i.ClientId, "소모품을 찾을 수 없습니다.");
        if (!InspectionResults.Contains(i.Result)) return Fail(type, i.ClientId, "점검 결과는 양호, 주의, 교체 필요 중 하나입니다.");
        if (i.Date > DateOnly.FromDateTime(DateTime.Now)) return Fail(type, i.ClientId, "점검일은 오늘 이후일 수 없습니다.");

        var log = new Inspectionlog
        {
            ClientId = i.ClientId,
            VehicleItemId = i.VehicleItemId,
            Date = i.Date,
            Result = i.Result,
            Memo = Clean(i.Memo, 255),
            UpdatedAt = DateTime.UtcNow
        };
        _db.Inspectionlogs.Add(log);
        await _db.SaveChangesAsync();

        return Created(type, i.ClientId, log.InspectionId);
    }

    private async Task<SyncItemResult> PushCycleAsync(SyncCycleItem c, Dictionary<int, Vehicle> vehicles)
    {
        const string type = "cycle";
        var item = vehicles.Values.SelectMany(v => v.Vehicleitems).FirstOrDefault(x => x.VehicleItemId == c.VehicleItemId);
        if (item is null) return Fail(type, null, "소모품을 찾을 수 없습니다.");
        if (c.CycleKm is < 1 or > 1_000_000 || c.CycleMonths is < 1 or > 240)
            return Fail(type, null, "교체 주기가 올바르지 않습니다.");

        var changedAt = c.UpdatedAt.ToUniversalTime();
        if (changedAt <= item.UpdatedAt)
            return new SyncItemResult(type, null, item.VehicleItemId, "skipped", "서버에 더 최근 변경이 있습니다.");

        if (c.ResetToDefault)
        {
            item.CycleKm = null;
            item.CycleMonths = null;
        }
        else
        {
            if (c.CycleKm is not null) item.CycleKm = c.CycleKm;
            if (c.CycleMonths is not null) item.CycleMonths = c.CycleMonths;
        }
        item.UpdatedAt = changedAt;
        await _db.SaveChangesAsync();

        return new SyncItemResult(type, null, item.VehicleItemId, "created", null);
    }

    // =====================================================================
    // 내려받기
    // =====================================================================

    [HttpGet]
    public async Task<ActionResult<SyncPullResponse>> Pull([FromQuery] DateTime? since)
    {
        var serverTime = DateTime.UtcNow;   // 조회 전에 잡아야 조회 중 바뀐 기록을 다음에 놓치지 않는다
        var userId = CurrentUserId;
        var from = since?.ToUniversalTime() ?? DateTime.MinValue;

        var vehicleIds = await _db.Vehicles.Where(v => v.UserId == userId)
            .Select(v => v.VehicleId).ToListAsync();

        var vehicles = await _db.Vehicles.AsNoTracking()
            .Where(v => v.UserId == userId && v.UpdatedAt > from)
            .Select(v => new SyncVehicleDto(v.VehicleId, v.ClientId, v.Nickname, v.Model, v.Year, v.FuelType,
                v.CurrentMileage, v.MonthlyAvgKm, v.UpdatedAt))
            .ToListAsync();

        var items = await _db.Vehicleitems.AsNoTracking()
            .Where(i => vehicleIds.Contains(i.VehicleId) && i.UpdatedAt > from)
            .Select(i => new SyncVehicleItemDto(i.VehicleItemId, i.ClientId, i.VehicleId, i.ConsumableId,
                i.CycleKm, i.CycleMonths, i.LastReplacedKm, i.LastReplacedDate, i.UpdatedAt))
            .ToListAsync();

        var maintenances = (await _db.Maintenancelogs.AsNoTracking()
                .Include(l => l.Maintenanceitems)
                .Where(l => vehicleIds.Contains(l.VehicleId) && l.UpdatedAt > from)
                .ToListAsync())
            .Select(l => new SyncMaintenanceDto(l.LogId, l.ClientId, l.VehicleId, l.Date, l.Mileage, l.Cost,
                l.ShopName, l.Memo, l.ReceiptUrl,
                l.Maintenanceitems.Select(i => i.ConsumableId).OrderBy(x => x).ToList(), l.UpdatedAt))
            .ToList();

        var mileages = await _db.Mileagelogs.AsNoTracking()
            .Where(m => vehicleIds.Contains(m.VehicleId) && m.UpdatedAt > from)
            .Select(m => new SyncMileageDto(m.MileageLogId, m.ClientId, m.VehicleId, m.Mileage, m.RecordedAt, m.UpdatedAt))
            .ToListAsync();

        var inspections = await _db.Inspectionlogs.AsNoTracking()
            .Where(i => vehicleIds.Contains(i.VehicleItem.VehicleId) && i.UpdatedAt > from)
            .Select(i => new SyncInspectionDto(i.InspectionId, i.ClientId, i.VehicleItemId, i.Date, i.Result, i.Memo, i.UpdatedAt))
            .ToListAsync();

        return new SyncPullResponse(serverTime, since is null, vehicleIds,
            vehicles, items, maintenances, mileages, inspections);
    }

    // =====================================================================
    // 내부 도우미
    // =====================================================================

    /// <summary>기록 1건 처리 중 오류가 나도 나머지 기록은 계속 처리한다.</summary>
    private async Task<SyncItemResult> Safe(string type, Guid? clientId, Func<Task<SyncItemResult>> action)
    {
        try
        {
            return await action();
        }
        catch (Exception ex)
        {
            _logger.LogError(ex, "동기화 처리 오류: {Type} {ClientId}", type, clientId);
            _db.ChangeTracker.Clear();   // 실패한 변경이 다음 기록 저장에 섞이지 않게
            return Fail(type, clientId, "서버에서 처리하지 못했습니다. 다음 동기화 때 다시 시도합니다.");
        }
    }

    private static SyncItemResult Created(string type, Guid clientId, int id) => new(type, clientId, id, "created", null);
    private static SyncItemResult Duplicate(string type, Guid clientId) => new(type, clientId, null, "duplicate", null);
    private static SyncItemResult Fail(string type, Guid? clientId, string message) => new(type, clientId, null, "error", message);

    private static string? Clean(string? s, int max)
    {
        if (string.IsNullOrWhiteSpace(s)) return null;
        s = s.Trim();
        return s.Length <= max ? s : s[..max];
    }
}
