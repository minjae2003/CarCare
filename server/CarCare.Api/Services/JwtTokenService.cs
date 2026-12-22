using System.Security.Claims;
using System.Text;
using CarCare.Api.Models;
using Microsoft.Extensions.Options;
using Microsoft.IdentityModel.JsonWebTokens;
using Microsoft.IdentityModel.Tokens;

namespace CarCare.Api.Services;

/// <summary>appsettings.json의 "Jwt" 섹션과 user-secrets의 Jwt:Key</summary>
public class JwtOptions
{
    public string Issuer { get; set; } = "CarCare";
    public string Audience { get; set; } = "CarCare.App";
    public string Key { get; set; } = "";
    /// <summary>토큰 유효 시간(분). 오프라인 사용을 고려해 길게 둔다. 기본 30일</summary>
    public int ExpiresMinutes { get; set; } = 60 * 24 * 30;
}

/// <summary>로그인한 회원에게 줄 JWT를 만든다.</summary>
public class JwtTokenService
{
    private readonly JwtOptions _options;
    private readonly SigningCredentials _credentials;

    public JwtTokenService(IOptions<JwtOptions> options)
    {
        _options = options.Value;
        var key = new SymmetricSecurityKey(Encoding.UTF8.GetBytes(_options.Key));
        _credentials = new SigningCredentials(key, SecurityAlgorithms.HmacSha256);
    }

    public (string Token, DateTime ExpiresAt) Create(User user)
    {
        var expiresAt = DateTime.UtcNow.AddMinutes(_options.ExpiresMinutes);

        var claims = new List<Claim>
        {
            new(ClaimTypes.NameIdentifier, user.UserId.ToString()),
            new(ClaimTypes.Email, user.Email),
            new(ClaimTypes.Name, user.Name),
            new(ClaimTypes.Role, user.Role)
        };

        var descriptor = new SecurityTokenDescriptor
        {
            Subject = new ClaimsIdentity(claims),
            Issuer = _options.Issuer,
            Audience = _options.Audience,
            Expires = expiresAt,
            SigningCredentials = _credentials
        };

        var token = new JsonWebTokenHandler().CreateToken(descriptor);
        return (token, expiresAt);
    }
}
