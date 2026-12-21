using CarCare.Api.Dtos;
using CarCare.Api.Models;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;

namespace CarCare.Api.Controllers;

/// <summary>소모품 기준표 조회 (차량 등록 화면에서 마지막 교체 시점을 입력받을 목록)</summary>
[Route("api/consumables")]
public class ConsumablesController : ApiControllerBase
{
    private readonly CarCareContext _db;

    public ConsumablesController(CarCareContext db) => _db = db;

    /// <summary>사용 중인 소모품 목록. fuelType을 주면 그 연료에 해당하는 것만.</summary>
    [HttpGet]
    public async Task<ActionResult<List<ConsumableResponse>>> GetAll([FromQuery] string? fuelType)
    {
        var all = await _db.Consumables.AsNoTracking()
            .OrderBy(c => c.ConsumableId)
            .ToListAsync();

        // "== true"는 scaffold가 IsActive를 bool, bool? 어느 쪽으로 만들어도 동작하게 하기 위한 것
        var result = all
            .Where(c => c.IsActive == true)
            .Where(c => string.IsNullOrEmpty(fuelType) || FuelMatcher.Applies(c.FuelTypes, fuelType))
            .Select(c => new ConsumableResponse(
                c.ConsumableId, c.Name, c.ManageType, c.DefaultKm, c.DefaultMonths, c.FuelTypes, c.ReplaceRule))
            .ToList();

        return result;
    }
}

/// <summary>소모품 기준표의 FuelTypes("가솔린,디젤,LPG")에 연료 종류가 들어 있는지 확인</summary>
public static class FuelMatcher
{
    public static bool Applies(string fuelTypes, string fuelType) =>
        fuelTypes.Split(',', StringSplitOptions.TrimEntries | StringSplitOptions.RemoveEmptyEntries)
                 .Contains(fuelType);
}
