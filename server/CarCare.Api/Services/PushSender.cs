using FirebaseAdmin;
using FirebaseAdmin.Messaging;
using Google.Apis.Auth.OAuth2;

namespace CarCare.Api.Services;

public record PushResult(bool Success, bool TokenInvalid, string? Error);

/// <summary>푸시 알림 보내기. Firebase 설정이 있으면 FCM, 없으면 로그만 찍는 테스트용을 쓴다.</summary>
public interface IPushSender
{
    bool IsDryRun { get; }
    Task<PushResult> SendAsync(string token, string title, string body,
        IReadOnlyDictionary<string, string> data, CancellationToken ct);
}

/// <summary>
/// 테스트용: 실제로 보내지 않고 서버 로그에만 남긴다.
/// appsettings.json의 Firebase:CredentialPath 파일이 없을 때 자동으로 쓰인다.
/// </summary>
public class LogPushSender : IPushSender
{
    private readonly ILogger<LogPushSender> _logger;
    public LogPushSender(ILogger<LogPushSender> logger) => _logger = logger;

    public bool IsDryRun => true;

    public Task<PushResult> SendAsync(string token, string title, string body,
        IReadOnlyDictionary<string, string> data, CancellationToken ct)
    {
        _logger.LogInformation("[푸시 테스트] 토큰={Token} 제목={Title} 내용={Body}", token, title, body);
        return Task.FromResult(new PushResult(true, false, null));
    }
}

/// <summary>Firebase Cloud Messaging으로 실제 푸시를 보낸다.</summary>
public class FcmPushSender : IPushSender
{
    private readonly ILogger<FcmPushSender> _logger;

    public FcmPushSender(string credentialPath, ILogger<FcmPushSender> logger)
    {
        _logger = logger;
        if (FirebaseApp.DefaultInstance is null)
        {
#pragma warning disable CS0618 // GoogleCredential.FromFile은 '신뢰할 수 있는 파일만 쓰라'는 경고가 붙어 있다. 우리 서비스 계정 키 파일만 읽는다.
            FirebaseApp.Create(new AppOptions { Credential = GoogleCredential.FromFile(credentialPath) });
#pragma warning restore CS0618
        }
    }

    public bool IsDryRun => false;

    public async Task<PushResult> SendAsync(string token, string title, string body,
        IReadOnlyDictionary<string, string> data, CancellationToken ct)
    {
        var message = new Message
        {
            Token = token,
            Notification = new Notification { Title = title, Body = body },
            Data = data,
            Android = new AndroidConfig { Priority = Priority.High }
        };

        try
        {
            await FirebaseMessaging.DefaultInstance.SendAsync(message, ct);
            return new PushResult(true, false, null);
        }
        catch (FirebaseMessagingException ex)
        {
            // 앱을 지웠거나 토큰이 바뀐 경우 → 토큰을 지워서 다음부터 보내지 않는다.
            var invalid = ex.MessagingErrorCode is MessagingErrorCode.Unregistered
                       or MessagingErrorCode.InvalidArgument
                       or MessagingErrorCode.SenderIdMismatch;
            _logger.LogWarning(ex, "FCM 전송 실패: {Code}", ex.MessagingErrorCode);
            return new PushResult(false, invalid, ex.MessagingErrorCode?.ToString() ?? ex.Message);
        }
    }
}
