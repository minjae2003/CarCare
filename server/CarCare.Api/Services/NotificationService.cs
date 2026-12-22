using CarCare.Api.Models;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Options;

namespace CarCare.Api.Services;

/// <summary>appsettings.json의 "Notification" 섹션</summary>
public class NotificationOptions
{
    /// <summary>매일 점검 시각(서버 PC 기준 시). 기본 9시</summary>
    public int DailyHour { get; set; } = 9;
    /// <summary>서버를 켤 때 한 번 바로 점검할지 (테스트용)</summary>
    public bool RunOnStartup { get; set; } = false;
    /// <summary>같은 소모품은 며칠에 한 번만 알릴지</summary>
    public int CooldownDays { get; set; } = 7;
    /// <summary>예상 교체일이 며칠 이내면 알릴지</summary>
    public int NoticeDaysBefore { get; set; } = 14;
    /// <summary>남은 수명이 몇 % 이하면 알릴지</summary>
    public double NoticePercent { get; set; } = 10;
}

public record NotificationTarget(int VehicleId, int VehicleItemId, string Text);

public record NotificationRunResult(
    int UserId,
    bool Sent,
    bool DryRun,
    string Title,
    string Body,
    List<NotificationTarget> Targets,
    string? Error);

/// <summary>
/// 교체 알림 점검 (기획서 6. 교체 알림).
/// 1) 알림을 켠 회원의 모든 차량 소모품 상태를 계산한다.
/// 2) 남은 수명 10% 이하 / 예상 교체일 14일 이내 / 교체 필요 / 점검 필요인 소모품을 고른다.
/// 3) 최근 7일 안에 이미 알린 소모품은 뺀다.
/// 4) 회원마다 한 건으로 묶어 푸시를 보내고 알림 기록을 남긴다.
/// </summary>
public class NotificationService
{
    private readonly CarCareContext _db;
    private readonly IPushSender _push;
    private readonly NotificationOptions _options;
    private readonly ILogger<NotificationService> _logger;

    public NotificationService(CarCareContext db, IPushSender push,
        IOptions<NotificationOptions> options, ILogger<NotificationService> logger)
    {
        _db = db;
        _push = push;
        _options = options.Value;
        _logger = logger;
    }

    /// <param name="onlyUserId">한 회원만 점검할 때 (테스트용). null이면 전체</param>
    /// <param name="ignoreCooldown">최근 알림 여부와 상관없이 보낼지 (테스트용)</param>
    public async Task<List<NotificationRunResult>> RunAsync(int? onlyUserId, bool ignoreCooldown, CancellationToken ct = default)
    {
        var today = DateOnly.FromDateTime(DateTime.Now);
        var now = DateTime.UtcNow;
        var results = new List<NotificationRunResult>();

        var users = await _db.Users
            .Where(u => u.NotifyEnabled == true && u.FcmToken != null && u.FcmToken != "")
            .Where(u => onlyUserId == null || u.UserId == onlyUserId)
            .ToListAsync(ct);

        foreach (var user in users)
        {
            var vehicles = await _db.Vehicles.AsNoTracking()
                .Include(v => v.Vehicleitems).ThenInclude(i => i.Consumable)
                .Where(v => v.UserId == user.UserId)
                .ToListAsync(ct);

            var itemIds = vehicles.SelectMany(v => v.Vehicleitems).Select(i => i.VehicleItemId).ToList();

            var lastInspections = (await _db.Inspectionlogs.AsNoTracking()
                    .Where(i => itemIds.Contains(i.VehicleItemId))
                    .ToListAsync(ct))
                .GroupBy(i => i.VehicleItemId)
                .ToDictionary(g => g.Key,
                              g => g.OrderByDescending(i => i.Date).ThenByDescending(i => i.InspectionId).First());

            var cooldownFrom = now.AddDays(-_options.CooldownDays);
            var recentlyNotified = ignoreCooldown
                ? new HashSet<int>()
                : (await _db.Notificationlogs.AsNoTracking()
                        .Where(n => n.UserId == user.UserId && n.Status == "SENT" && n.SentAt >= cooldownFrom)
                        .Select(n => n.VehicleItemId)
                        .ToListAsync(ct))
                  .ToHashSet();

            var targets = new List<NotificationTarget>();
            foreach (var vehicle in vehicles)
            {
                // 기준표에서 빠진 소모품과 사용자가 "관리 안 함"으로 숨긴 소모품은 알리지 않는다
                foreach (var item in vehicle.Vehicleitems.Where(i => i.Consumable.IsActive == true && i.IsActive))
                {
                    if (recentlyNotified.Contains(item.VehicleItemId)) continue;

                    lastInspections.TryGetValue(item.VehicleItemId, out var insp);
                    var s = ItemStatusCalculator.Calculate(item, vehicle, insp, today);
                    var text = DescribeIfNeeded(vehicle, item, s, today);
                    if (text is not null)
                        targets.Add(new NotificationTarget(vehicle.VehicleId, item.VehicleItemId, text));
                }
            }

            if (targets.Count == 0) continue;

            // 한 회원에게 한 건으로 묶어서 보낸다
            const string title = "소모품 교체 알림";
            var body = string.Join(", ", targets.Take(2).Select(t => t.Text))
                     + (targets.Count > 2 ? $" 외 {targets.Count - 2}건" : "");
            var data = new Dictionary<string, string>
            {
                ["type"] = "replace",
                ["vehicleId"] = targets[0].VehicleId.ToString(),
                ["vehicleItemId"] = targets[0].VehicleItemId.ToString()
            };

            var result = await _push.SendAsync(user.FcmToken!, title, body, data, ct);

            foreach (var t in targets)
            {
                _db.Notificationlogs.Add(new Notificationlog
                {
                    UserId = user.UserId,
                    VehicleItemId = t.VehicleItemId,
                    SentAt = now,
                    Message = Truncate((_push.IsDryRun ? "[테스트] " : "") + t.Text, 255),
                    Status = result.Success ? "SENT" : "FAILED"
                });
            }

            if (result.TokenInvalid)
            {
                user.FcmToken = null;
                _logger.LogInformation("회원 {UserId}의 FCM 토큰이 더 이상 유효하지 않아 지웠습니다.", user.UserId);
            }

            await _db.SaveChangesAsync(ct);

            results.Add(new NotificationRunResult(user.UserId, result.Success, _push.IsDryRun,
                title, body, targets, result.Error));
        }

        _logger.LogInformation("교체 알림 점검 완료: 대상 회원 {Users}명, 알림 보낸 회원 {Sent}명",
            users.Count, results.Count(r => r.Sent));
        return results;
    }

    /// <summary>알림이 필요한 소모품이면 알림 문구, 아니면 null</summary>
    private string? DescribeIfNeeded(Vehicle vehicle, Vehicleitem item, ItemStatus s, DateOnly today)
    {
        var name = $"{vehicle.Nickname} {item.Consumable.Name}";

        if (item.Consumable.ManageType == "상태")
        {
            if (s.Status == ItemStatusCalculator.Replace) return $"{name} 교체 필요";
            if (s.NeedsInspection) return $"{name} 점검 필요";
            return null;
        }

        if (s.RemainingPercent is null) return null;   // 마지막 교체 시점을 모르면 알리지 않는다

        if (s.Overdue) return $"{name} 교체 시기 지남";

        var lowLife = s.RemainingPercent <= _options.NoticePercent;
        var soon = s.ExpectedDate is not null && s.ExpectedDate <= today.AddDays(_options.NoticeDaysBefore);
        if (!lowLife && !soon) return null;

        return s.ExpectedDate is not null
            ? $"{name} {s.ExpectedDate:M월 d일} 교체 예정 (남은 수명 {s.RemainingPercent:0}%)"
            : $"{name} 교체 필요 (남은 수명 {s.RemainingPercent:0}%)";
    }

    private static string Truncate(string s, int max) => s.Length <= max ? s : s[..max];
}
