using CarCare.Api.Dtos;
using CarCare.Api.Models;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;

namespace CarCare.Api.Controllers;

/// <summary>차량 등록·조회·수정·삭제, 주행거리 입력</summary>
[Route("api/vehicles")]
public class VehiclesController : ApiControllerBase
{
    private const int UnusualKmPerDay = 1000;   // 하루 1,000km 넘게 늘면 확인 요청
    private readonly CarCareContext _db;

    public VehiclesController(CarCareContext db) => _db = db;

    // =====================================================================
    // 차량
    // =====================================================================

    /// <summary>내 차량 목록</summary>
    [HttpGet]
    public async Task<ActionResult<List<VehicleResponse>>> GetMyVehicles()
    {
        var vehicles = await _db.Vehicles.AsNoTracking()
            .Where(v => v.UserId == CurrentUserId)
            .OrderBy(v => v.VehicleId)
            .Select(v => new VehicleResponse(
                v.VehicleId, v.Nickname, v.Model, v.Year, v.FuelType,
                v.CurrentMileage, v.MonthlyAvgKm,
                v.Vehicleitems.Count(i => i.IsActive && i.Consumable.IsActive == true)))
            .ToListAsync();

        return vehicles;
    }

    /// <summary>차량 상세 (차량 소모품 목록 포함)</summary>
    [HttpGet("{id:int}")]
    public async Task<ActionResult<VehicleDetailResponse>> GetVehicle(int id)
    {
        var vehicle = await FindMyVehicleAsync(id, includeItems: true);
        if (vehicle is null) return NotFound(Error("차량을 찾을 수 없습니다."));

        return ToDetail(vehicle);
    }

    /// <summary>차량 등록. 연료 종류에 맞는 차량 소모품을 자동으로 만든다.</summary>
    [HttpPost]
    public async Task<ActionResult<VehicleDetailResponse>> Create(VehicleCreateRequest request)
    {
        var today = DateOnly.FromDateTime(DateTime.Now);
        var now = DateTime.UtcNow;

        // 1) 연료 종류에 해당하는 소모품 기준
        var consumables = (await _db.Consumables.ToListAsync())
            .Where(c => c.IsActive == true && FuelMatcher.Applies(c.FuelTypes, request.FuelType))
            .ToList();

        // 2) 마지막 교체 시점 검사
        var initial = (request.InitialItems ?? new List<InitialItemRequest>())
            .GroupBy(i => i.ConsumableId)
            .ToDictionary(g => g.Key, g => g.Last());

        foreach (var item in initial.Values)
        {
            if (consumables.All(c => c.ConsumableId != item.ConsumableId))
                return BadRequest(Error($"이 차량에 해당하지 않는 소모품입니다. (소모품 번호 {item.ConsumableId})"));
            if (item.LastReplacedKm > request.CurrentMileage)
                return BadRequest(Error("마지막 교체 주행거리는 현재 주행거리보다 클 수 없습니다."));
            if (item.LastReplacedDate > today)
                return BadRequest(Error("마지막 교체일은 오늘 이후일 수 없습니다."));
        }

        // 3) 차량 저장
        var vehicle = new Vehicle
        {
            UserId = CurrentUserId,
            Nickname = request.Nickname.Trim(),
            Model = request.Model.Trim(),
            Year = request.Year,
            FuelType = request.FuelType,
            CurrentMileage = request.CurrentMileage,
            CreatedAt = now,
            UpdatedAt = now
        };

        // 4) 차량 소모품 자동 생성
        //    마지막 교체 시점을 모르면 비워 둔다 → 상태 화면에서 "정보 없음"으로 보이고, 정비 기록을 넣으면 채워진다.
        foreach (var c in consumables)
        {
            initial.TryGetValue(c.ConsumableId, out var init);
            vehicle.Vehicleitems.Add(new Vehicleitem
            {
                ConsumableId = c.ConsumableId,
                LastReplacedKm = init?.LastReplacedKm,
                LastReplacedDate = init?.LastReplacedDate,
                UpdatedAt = now
            });
        }

        // 5) 첫 주행거리 기록 (월평균 계산의 시작점)
        vehicle.Mileagelogs.Add(new Mileagelog
        {
            Mileage = request.CurrentMileage,
            RecordedAt = now,
            UpdatedAt = now
        });

        _db.Vehicles.Add(vehicle);
        await _db.SaveChangesAsync();

        // 소모품 이름을 응답에 넣기 위해 다시 읽는다
        var saved = await FindMyVehicleAsync(vehicle.VehicleId, includeItems: true);
        return CreatedAtAction(nameof(GetVehicle), new { id = vehicle.VehicleId }, ToDetail(saved!));
    }

    /// <summary>차량 정보 수정 (별칭, 차종, 연식)</summary>
    [HttpPut("{id:int}")]
    public async Task<ActionResult<VehicleResponse>> Update(int id, VehicleUpdateRequest request)
    {
        var vehicle = await FindMyVehicleAsync(id, includeItems: true);
        if (vehicle is null) return NotFound(Error("차량을 찾을 수 없습니다."));

        vehicle.Nickname = request.Nickname.Trim();
        vehicle.Model = request.Model.Trim();
        vehicle.Year = request.Year;
        vehicle.UpdatedAt = DateTime.UtcNow;
        await _db.SaveChangesAsync();

        return ToResponse(vehicle);
    }

    /// <summary>차량 삭제 (소모품·정비 기록·주행거리 기록도 함께 삭제됨)</summary>
    [HttpDelete("{id:int}")]
    public async Task<IActionResult> Delete(int id)
    {
        var vehicle = await FindMyVehicleAsync(id, includeItems: false);
        if (vehicle is null) return NotFound(Error("차량을 찾을 수 없습니다."));

        _db.Vehicles.Remove(vehicle);
        await _db.SaveChangesAsync();
        return NoContent();
    }

    // =====================================================================
    // 주행거리
    // =====================================================================

    /// <summary>주행거리 입력. 현재 주행거리와 월평균 주행거리를 갱신한다.</summary>
    [HttpPost("{id:int}/mileage")]
    public async Task<ActionResult<MileageResultResponse>> AddMileage(int id, MileageRequest request)
    {
        var vehicle = await FindMyVehicleAsync(id, includeItems: false);
        if (vehicle is null) return NotFound(Error("차량을 찾을 수 없습니다."));

        if (request.Mileage < vehicle.CurrentMileage)
            return BadRequest(Error("이전 주행거리보다 작은 값은 입력할 수 없습니다."));

        var now = DateTime.UtcNow;
        var recordedAt = request.RecordedAt?.ToUniversalTime() ?? now;
        if (recordedAt > now.AddMinutes(5))
            return BadRequest(Error("입력 시각이 미래입니다."));

        // 이상하게 큰 증가인지 (직전 기록 기준 하루 1,000km 초과)
        var last = await _db.Mileagelogs.AsNoTracking()
            .Where(m => m.VehicleId == id)
            .OrderByDescending(m => m.RecordedAt)
            .FirstOrDefaultAsync();
        var unusual = false;
        if (last is not null)
        {
            var days = Math.Max((recordedAt - last.RecordedAt).TotalDays, 1.0);
            var perDay = (request.Mileage - last.Mileage) / days;
            unusual = perDay > UnusualKmPerDay;

            // 확인 없이 크게 늘어난 값은 저장하지 않고 먼저 물어본다 (0을 하나 더 쓰는 실수 방지)
            if (unusual && !request.ConfirmUnusual)
            {
                return Conflict(new UnusualMileageResponse(
                    $"직전 기록({last.Mileage:N0} km)보다 하루 {perDay:N0} km씩 늘어난 값이에요. 입력한 값이 맞나요?",
                    last.Mileage, last.RecordedAt, (int)Math.Round(perDay)));
            }
        }

        _db.Mileagelogs.Add(new Mileagelog
        {
            VehicleId = id,
            Mileage = request.Mileage,
            RecordedAt = recordedAt,
            UpdatedAt = now
        });

        vehicle.CurrentMileage = request.Mileage;
        vehicle.UpdatedAt = now;
        await _db.SaveChangesAsync();

        // 월평균 주행거리 다시 계산
        vehicle.MonthlyAvgKm = await CalculateMonthlyAvgAsync(id);
        await _db.SaveChangesAsync();

        return new MileageResultResponse(vehicle.CurrentMileage, vehicle.MonthlyAvgKm, unusual);
    }

    /// <summary>
    /// 마지막 주행거리 입력 취소 (잘못 입력했을 때).
    /// 가장 최근 기록 1건만 지울 수 있고, 현재 주행거리는 남은 기록 중 가장 큰 값으로 돌아간다.
    /// 차량 등록 때 만든 첫 기록은 지울 수 없다.
    /// </summary>
    [HttpDelete("{id:int}/mileage/last")]
    public async Task<ActionResult<MileageUndoResponse>> UndoLastMileage(int id)
    {
        var vehicle = await FindMyVehicleAsync(id, includeItems: false);
        if (vehicle is null) return NotFound(Error("차량을 찾을 수 없습니다."));

        var logs = await _db.Mileagelogs
            .Where(m => m.VehicleId == id)
            .OrderByDescending(m => m.RecordedAt).ThenByDescending(m => m.MileageLogId)
            .Take(2)
            .ToListAsync();
        if (logs.Count < 2)
            return BadRequest(Error("차량을 등록할 때 입력한 첫 주행거리는 지울 수 없어요."));

        var target = logs[0];
        var restMax = await _db.Mileagelogs
            .Where(m => m.VehicleId == id && m.MileageLogId != target.MileageLogId)
            .MaxAsync(m => m.Mileage);

        // 지운 값보다 큰 주행거리로 저장한 정비 기록이 있으면 정비 기록을 먼저 고쳐야 한다
        var maintenanceMax = await _db.Maintenancelogs
            .Where(l => l.VehicleId == id)
            .Select(l => (int?)l.Mileage)
            .MaxAsync();
        if (maintenanceMax is not null && maintenanceMax > restMax)
            return BadRequest(Error($"{maintenanceMax:N0} km로 저장한 정비 기록이 있어요. 정비 기록의 주행거리를 먼저 고쳐 주세요."));

        _db.Mileagelogs.Remove(target);
        vehicle.CurrentMileage = restMax;
        vehicle.UpdatedAt = DateTime.UtcNow;
        await _db.SaveChangesAsync();

        vehicle.MonthlyAvgKm = await CalculateMonthlyAvgAsync(id);
        await _db.SaveChangesAsync();

        return new MileageUndoResponse(target.Mileage, vehicle.CurrentMileage, vehicle.MonthlyAvgKm);
    }

    /// <summary>주행거리 입력 기록 (최근 순)</summary>
    [HttpGet("{id:int}/mileage")]
    public async Task<ActionResult<List<MileageLogResponse>>> GetMileageLogs(int id, [FromQuery] int take = 50)
    {
        var vehicle = await FindMyVehicleAsync(id, includeItems: false);
        if (vehicle is null) return NotFound(Error("차량을 찾을 수 없습니다."));

        var logs = await _db.Mileagelogs.AsNoTracking()
            .Where(m => m.VehicleId == id)
            .OrderByDescending(m => m.RecordedAt)
            .Take(Math.Clamp(take, 1, 500))
            .Select(m => new MileageLogResponse(m.MileageLogId, m.Mileage, m.RecordedAt))
            .ToListAsync();

        return logs;
    }

    // =====================================================================
    // 내부 도우미
    // =====================================================================

    /// <summary>내 차량만 찾는다. 다른 사람 차량이면 null (404 처리)</summary>
    private async Task<Vehicle?> FindMyVehicleAsync(int id, bool includeItems)
    {
        IQueryable<Vehicle> query = _db.Vehicles;
        if (includeItems)
            query = query.Include(v => v.Vehicleitems).ThenInclude(i => i.Consumable);

        return await query.FirstOrDefaultAsync(v => v.VehicleId == id && v.UserId == CurrentUserId);
    }

    /// <summary>
    /// 월평균 주행거리 = 최근 1년 안의 (가장 늦은 기록 - 가장 이른 기록) / 기간(개월)
    /// 기록이 2건 미만이거나 기간이 1일 미만이면 계산하지 않는다(null).
    /// </summary>
    private async Task<int?> CalculateMonthlyAvgAsync(int vehicleId)
    {
        var from = DateTime.UtcNow.AddYears(-1);
        var logs = await _db.Mileagelogs.AsNoTracking()
            .Where(m => m.VehicleId == vehicleId && m.RecordedAt >= from)
            .OrderBy(m => m.RecordedAt)
            .Select(m => new { m.Mileage, m.RecordedAt })
            .ToListAsync();

        if (logs.Count < 2) return null;

        var first = logs[0];
        var latest = logs[^1];
        var days = (latest.RecordedAt - first.RecordedAt).TotalDays;
        if (days < 1) return null;

        var perMonth = (latest.Mileage - first.Mileage) / days * 30.4;
        return (int)Math.Round(perMonth);
    }

    private static VehicleResponse ToResponse(Vehicle v) => new(
        v.VehicleId, v.Nickname, v.Model, v.Year, v.FuelType,
        v.CurrentMileage, v.MonthlyAvgKm, v.Vehicleitems.Count(i => i.IsActive));

    private static VehicleDetailResponse ToDetail(Vehicle v) => new(
        ToResponse(v),
        v.Vehicleitems
            .OrderBy(i => i.ConsumableId)
            .Select(i => new VehicleItemResponse(
                i.VehicleItemId,
                i.ConsumableId,
                i.Consumable.Name,
                i.Consumable.ManageType,
                i.CycleKm ?? i.Consumable.DefaultKm,
                i.CycleMonths ?? i.Consumable.DefaultMonths,
                i.LastReplacedKm,
                i.LastReplacedDate))
            .ToList());
}
