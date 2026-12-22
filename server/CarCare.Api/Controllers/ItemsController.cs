using CarCare.Api.Dtos;
using CarCare.Api.Models;
using CarCare.Api.Services;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;

namespace CarCare.Api.Controllers;

/// <summary>소모품 상태 조회, 교체 주기 설정, 점검 결과 입력</summary>
[Route("api/vehicles/{vehicleId:int}")]
public class ItemsController : ApiControllerBase
{
    private readonly CarCareContext _db;

    public ItemsController(CarCareContext db) => _db = db;

    private static DateOnly Today => DateOnly.FromDateTime(DateTime.Now);

    // =====================================================================
    // 소모품 상태 (홈 화면)
    // =====================================================================

    /// <summary>차량의 소모품별 남은 수명·예상 교체일·상태. 급한 것부터 정렬.</summary>
    [HttpGet("status")]
    public async Task<ActionResult<VehicleStatusResponse>> GetStatus(int vehicleId)
    {
        var vehicle = await _db.Vehicles.AsNoTracking()
            .Include(v => v.Vehicleitems).ThenInclude(i => i.Consumable)
            .FirstOrDefaultAsync(v => v.VehicleId == vehicleId && v.UserId == CurrentUserId);
        if (vehicle is null) return NotFound(Error("차량을 찾을 수 없습니다."));

        var lastInspections = await LastInspectionsAsync(vehicleId);
        var today = Today;

        var items = vehicle.Vehicleitems
            .Where(i => i.Consumable.IsActive == true && i.IsActive)
            .Select(i =>
            {
                lastInspections.TryGetValue(i.VehicleItemId, out var insp);
                var s = ItemStatusCalculator.Calculate(i, vehicle, insp, today);
                return new ItemStatusResponse(
                    i.VehicleItemId, i.ConsumableId, i.Consumable.Name, i.Consumable.ManageType,
                    i.Consumable.ReplaceRule, s.CycleKm, s.CycleMonths,
                    i.LastReplacedKm, i.LastReplacedDate,
                    s.RemainingPercent, s.ExpectedDate, s.Status, s.Overdue, s.NeedsInspection,
                    insp?.Date, insp?.Result);
            })
            .OrderBy(r => ItemStatusCalculator.SortOrder(r.Status))
            .ThenBy(r => r.RemainingPercent ?? double.MaxValue)
            .ThenBy(r => r.ConsumableId)
            .ToList();

        // "관리 안 함"으로 숨긴 소모품
        var hidden = vehicle.Vehicleitems
            .Where(i => i.Consumable.IsActive == true && !i.IsActive)
            .OrderBy(i => i.ConsumableId)
            .Select(i => new HiddenItemResponse(i.VehicleItemId, i.ConsumableId, i.Consumable.Name))
            .ToList();

        return new VehicleStatusResponse(
            vehicle.VehicleId, vehicle.Nickname, vehicle.CurrentMileage, vehicle.MonthlyAvgKm,
            items.Count(r => r.Status == ItemStatusCalculator.Replace),
            items.Count(r => r.Status == ItemStatusCalculator.Warning),
            items, hidden);
    }

    // =====================================================================
    // 관리 안 함 / 다시 관리
    // =====================================================================

    /// <summary>
    /// 이 차량에 해당하지 않는 소모품을 숨긴다 (isActive=false) 또는 다시 관리한다 (true).
    /// 숨겨도 교체·점검 기록은 지우지 않으므로 다시 관리하면 그대로 이어진다.
    /// </summary>
    [HttpPut("items/{itemId:int}/active")]
    public async Task<IActionResult> SetActive(int vehicleId, int itemId, ItemActiveRequest request)
    {
        var item = await FindMyItemAsync(vehicleId, itemId);
        if (item is null) return NotFound(Error("소모품을 찾을 수 없습니다."));

        item.IsActive = request.IsActive;
        item.UpdatedAt = DateTime.UtcNow;
        await _db.SaveChangesAsync();
        return NoContent();
    }

    // =====================================================================
    // 교체 주기 설정
    // =====================================================================

    [HttpPut("items/{itemId:int}/cycle")]
    public async Task<IActionResult> SetCycle(int vehicleId, int itemId, CycleRequest request)
    {
        var item = await FindMyItemAsync(vehicleId, itemId);
        if (item is null) return NotFound(Error("소모품을 찾을 수 없습니다."));

        if (request.ResetToDefault)
        {
            item.CycleKm = null;
            item.CycleMonths = null;
        }
        else
        {
            if (request.CycleKm is null && request.CycleMonths is null)
                return BadRequest(Error("거리 주기나 기간 주기 중 하나는 입력해 주세요."));

            if (request.CycleKm is not null) item.CycleKm = request.CycleKm;
            if (request.CycleMonths is not null) item.CycleMonths = request.CycleMonths;
        }

        item.UpdatedAt = DateTime.UtcNow;
        await _db.SaveChangesAsync();
        return NoContent();
    }

    // =====================================================================
    // 점검 기록 (브레이크 패드, 타이어, 와이퍼 등)
    // =====================================================================

    [HttpPost("items/{itemId:int}/inspections")]
    public async Task<ActionResult<InspectionResponse>> AddInspection(int vehicleId, int itemId, InspectionRequest request)
    {
        var item = await FindMyItemAsync(vehicleId, itemId);
        if (item is null) return NotFound(Error("소모품을 찾을 수 없습니다."));
        if (request.Date > Today) return BadRequest(Error("점검일은 오늘 이후일 수 없습니다."));

        var log = new Inspectionlog
        {
            VehicleItemId = itemId,
            Date = request.Date,
            Result = request.Result,
            Memo = string.IsNullOrWhiteSpace(request.Memo) ? null : request.Memo.Trim(),
            UpdatedAt = DateTime.UtcNow
        };
        _db.Inspectionlogs.Add(log);
        await _db.SaveChangesAsync();

        return StatusCode(StatusCodes.Status201Created,
            new InspectionResponse(log.InspectionId, itemId, log.Date, log.Result, log.Memo));
    }

    [HttpGet("items/{itemId:int}/inspections")]
    public async Task<ActionResult<List<InspectionResponse>>> GetInspections(int vehicleId, int itemId)
    {
        var item = await FindMyItemAsync(vehicleId, itemId);
        if (item is null) return NotFound(Error("소모품을 찾을 수 없습니다."));

        return await _db.Inspectionlogs.AsNoTracking()
            .Where(i => i.VehicleItemId == itemId)
            .OrderByDescending(i => i.Date).ThenByDescending(i => i.InspectionId)
            .Select(i => new InspectionResponse(i.InspectionId, i.VehicleItemId, i.Date, i.Result, i.Memo))
            .ToListAsync();
    }

    // =====================================================================
    // 내부 도우미
    // =====================================================================

    private Task<Vehicleitem?> FindMyItemAsync(int vehicleId, int itemId) =>
        _db.Vehicleitems
            .FirstOrDefaultAsync(i => i.VehicleItemId == itemId
                                   && i.VehicleId == vehicleId
                                   && i.Vehicle.UserId == CurrentUserId);

    /// <summary>차량 소모품별 가장 최근 점검 기록</summary>
    private async Task<Dictionary<int, Inspectionlog>> LastInspectionsAsync(int vehicleId)
    {
        var logs = await _db.Inspectionlogs.AsNoTracking()
            .Where(i => i.VehicleItem.VehicleId == vehicleId)
            .ToListAsync();

        return logs
            .GroupBy(i => i.VehicleItemId)
            .ToDictionary(
                g => g.Key,
                g => g.OrderByDescending(i => i.Date).ThenByDescending(i => i.InspectionId).First());
    }
}
