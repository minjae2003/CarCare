using Microsoft.Extensions.Options;

namespace CarCare.Api.Services;

/// <summary>
/// 매일 정해진 시각(기본 09:00)에 교체 알림 점검을 실행하는 백그라운드 작업.
/// 서버가 켜져 있는 동안만 동작한다.
/// </summary>
public class NotificationScheduler : BackgroundService
{
    private readonly IServiceScopeFactory _scopeFactory;
    private readonly NotificationOptions _options;
    private readonly ILogger<NotificationScheduler> _logger;

    public NotificationScheduler(IServiceScopeFactory scopeFactory,
        IOptions<NotificationOptions> options, ILogger<NotificationScheduler> logger)
    {
        _scopeFactory = scopeFactory;
        _options = options.Value;
        _logger = logger;
    }

    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        if (_options.RunOnStartup)
            await RunOnceAsync(stoppingToken);

        while (!stoppingToken.IsCancellationRequested)
        {
            var now = DateTime.Now;
            var next = now.Date.AddHours(Math.Clamp(_options.DailyHour, 0, 23));
            if (next <= now) next = next.AddDays(1);

            _logger.LogInformation("다음 교체 알림 점검: {Next:yyyy-MM-dd HH:mm}", next);

            try
            {
                await Task.Delay(next - now, stoppingToken);
            }
            catch (TaskCanceledException)
            {
                break;   // 서버 종료
            }

            await RunOnceAsync(stoppingToken);
        }
    }

    private async Task RunOnceAsync(CancellationToken ct)
    {
        try
        {
            // DbContext는 요청마다 새로 만드는 서비스라서 직접 범위를 만들어 꺼낸다.
            using var scope = _scopeFactory.CreateScope();
            var service = scope.ServiceProvider.GetRequiredService<NotificationService>();
            await service.RunAsync(onlyUserId: null, ignoreCooldown: false, ct);
        }
        catch (Exception ex) when (ex is not OperationCanceledException)
        {
            // 오류가 나도 다음 날 다시 시도하도록 스케줄러는 멈추지 않는다.
            _logger.LogError(ex, "교체 알림 점검 중 오류");
        }
    }
}
