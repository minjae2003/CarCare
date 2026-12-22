using System.Text;
using CarCare.Api.Models;
using CarCare.Api.Services;
using Microsoft.AspNetCore.Authentication.JwtBearer;
using Microsoft.AspNetCore.Identity;
using Microsoft.EntityFrameworkCore;
using Microsoft.IdentityModel.Tokens;

var builder = WebApplication.CreateBuilder(args);

// ---------- DB 연결 ----------
// 연결 문자열은 비밀번호가 들어 있으므로 appsettings.json이 아니라 user-secrets에 저장한다.
//   dotnet user-secrets set "ConnectionStrings:CarCareDb" "server=localhost;port=3306;database=CarCareDB;user=root;password=..."
var connectionString = builder.Configuration.GetConnectionString("CarCareDb")
    ?? throw new InvalidOperationException(
        "ConnectionStrings:CarCareDb 설정이 없습니다. dotnet user-secrets로 등록하세요.");

builder.Services.AddDbContext<CarCareContext>(options =>
    options.UseMySql(connectionString, ServerVersion.AutoDetect(connectionString)));

// ---------- JWT 인증 ----------
// Issuer, Audience, ExpiresMinutes는 appsettings.json / Key는 user-secrets에 저장한다.
builder.Services.Configure<JwtOptions>(builder.Configuration.GetSection("Jwt"));
var jwt = builder.Configuration.GetSection("Jwt").Get<JwtOptions>()
    ?? throw new InvalidOperationException("Jwt 설정이 없습니다. appsettings.json을 확인하세요.");
if (string.IsNullOrWhiteSpace(jwt.Key) || Encoding.UTF8.GetByteCount(jwt.Key) < 32)
{
    throw new InvalidOperationException(
        "Jwt:Key가 없거나 너무 짧습니다(32바이트 이상). dotnet user-secrets로 등록하세요.");
}

builder.Services
    .AddAuthentication(JwtBearerDefaults.AuthenticationScheme)
    .AddJwtBearer(options =>
    {
        options.TokenValidationParameters = new TokenValidationParameters
        {
            ValidateIssuer = true,
            ValidIssuer = jwt.Issuer,
            ValidateAudience = true,
            ValidAudience = jwt.Audience,
            ValidateIssuerSigningKey = true,
            IssuerSigningKey = new SymmetricSecurityKey(Encoding.UTF8.GetBytes(jwt.Key)),
            ValidateLifetime = true,
            ClockSkew = TimeSpan.FromMinutes(1)
        };
    });
builder.Services.AddAuthorization();

// ---------- 서비스 ----------
// 비밀번호 해시: ASP.NET Core에 들어 있는 PasswordHasher (PBKDF2, 솔트 자동 포함)
builder.Services.AddSingleton<IPasswordHasher<User>, PasswordHasher<User>>();
builder.Services.AddSingleton<JwtTokenService>();

// ---------- 교체 알림 (매일 점검 + 푸시) ----------
builder.Services.Configure<NotificationOptions>(builder.Configuration.GetSection("Notification"));
builder.Services.AddScoped<NotificationService>();
builder.Services.AddHostedService<NotificationScheduler>();

// Firebase 서비스 계정 키 파일이 있으면 실제 FCM 푸시, 없으면 로그만 찍는 테스트 모드
var firebaseKeyPath = builder.Configuration["Firebase:CredentialPath"];
if (!string.IsNullOrWhiteSpace(firebaseKeyPath) && !Path.IsPathRooted(firebaseKeyPath))
    firebaseKeyPath = Path.Combine(builder.Environment.ContentRootPath, firebaseKeyPath);

if (!string.IsNullOrWhiteSpace(firebaseKeyPath) && File.Exists(firebaseKeyPath))
{
    builder.Services.AddSingleton<IPushSender>(sp =>
        new FcmPushSender(firebaseKeyPath, sp.GetRequiredService<ILogger<FcmPushSender>>()));
}
else
{
    builder.Services.AddSingleton<IPushSender, LogPushSender>();
}

builder.Services.AddControllers();
builder.Services.AddOpenApi();

var app = builder.Build();

if (app.Environment.IsDevelopment())
{
    app.MapOpenApi();                                   // /openapi/v1.json
    app.UseSwaggerUI(options =>                         // /swagger
        options.SwaggerEndpoint("/openapi/v1.json", "CarCare API v1"));
}
else
{
    // 개발 중에는 안드로이드 에뮬레이터(http://10.0.2.2)에서 바로 붙을 수 있게 HTTPS 강제를 끈다.
    app.UseHttpsRedirection();
}

app.UseAuthentication();
app.UseAuthorization();

app.MapControllers();

app.Run();
