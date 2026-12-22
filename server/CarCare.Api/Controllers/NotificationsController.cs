using System.ComponentModel.DataAnnotations;
using CarCare.Api.Models;
using CarCare.Api.Services;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;

namespace CarCare.Api.Controllers;

public record NotificationResponse(int NotificationId, int VehicleItemId, string Message, string Status, DateTime SentAt);
public record NotificationSettingsRequest([Required] bool? Enabled);
public record NotificationSettingsResponse(bool Enabled, bool HasFcmToken);

/// <summary>알림 기록, 알림 켜기·끄기, 테스트 실행</summary>
[Route("api/notifications")]
public class NotificationsController : ApiControllerBase
{
    private readonly CarCareContext _db;
    private readonly IWebHostEnvironment _env;

    public NotificationsController(CarCareContext db, IWebHostEnvironment env)
    {
        _db = db;
        _env = env;
    }

    /// <summary>내 알림 기록 (최근 순)</summary>
    [HttpGet]
    public async Task<ActionResult<List<NotificationResponse>>> GetMine([FromQuery] int take = 50)
    {
        return await _db.Notificationlogs.AsNoTracking()
            .Where(n => n.UserId == CurrentUserId)
            .OrderByDescending(n => n.SentAt).ThenByDescending(n => n.NotificationId)
            .Take(Math.Clamp(take, 1, 200))
            .Select(n => new NotificationResponse(n.NotificationId, n.VehicleItemId, n.Message, n.Status, n.SentAt))
            .ToListAsync();
    }

    /// <summary>알림 설정 조회</summary>
    [HttpGet("settings")]
    public async Task<ActionResult<NotificationSettingsResponse>> GetSettings()
    {
        var user = await _db.Users.FindAsync(CurrentUserId);
        if (user is null) return Unauthorized();
        return new NotificationSettingsResponse(user.NotifyEnabled == true, !string.IsNullOrEmpty(user.FcmToken));
    }

    /// <summary>알림 켜기·끄기 (설정 화면)</summary>
    [HttpPut("settings")]
    public async Task<ActionResult<NotificationSettingsResponse>> UpdateSettings(NotificationSettingsRequest request)
    {
        var user = await _db.Users.FindAsync(CurrentUserId);
        if (user is null) return Unauthorized();

        user.NotifyEnabled = request.Enabled!.Value;
        await _db.SaveChangesAsync();
        return new NotificationSettingsResponse(user.NotifyEnabled == true, !string.IsNullOrEmpty(user.FcmToken));
    }

    /// <summary>
    /// [개발용] 내 계정만 지금 바로 알림 점검을 실행한다. 최근 7일 안에 보낸 알림도 다시 보낸다.
    /// 개발 환경(dotnet run)에서만 동작한다.
    /// </summary>
    [HttpPost("test-run")]
    public async Task<ActionResult<List<NotificationRunResult>>> TestRun([FromServices] NotificationService service)
    {
        if (!_env.IsDevelopment()) return NotFound();
        return await service.RunAsync(CurrentUserId, ignoreCooldown: true);
    }
}
