using System.Security.Claims;
using CarCare.Api.Dtos;
using CarCare.Api.Models;
using CarCare.Api.Services;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Identity;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
// 컨트롤러에는 로그인한 사용자를 뜻하는 User 속성이 이미 있어서, 회원 엔티티는 별칭으로 쓴다.
using UserEntity = CarCare.Api.Models.User;

namespace CarCare.Api.Controllers;

[ApiController]
[Route("api/auth")]
public class AuthController : ControllerBase
{
    private readonly CarCareContext _db;
    private readonly IPasswordHasher<UserEntity> _hasher;
    private readonly JwtTokenService _jwt;

    public AuthController(CarCareContext db, IPasswordHasher<UserEntity> hasher, JwtTokenService jwt)
    {
        _db = db;
        _hasher = hasher;
        _jwt = jwt;
    }

    /// <summary>이메일 중복 확인 (회원가입 화면의 "중복 확인" 버튼)</summary>
    [HttpGet("check-email")]
    public async Task<ActionResult<EmailCheckResponse>> CheckEmail([FromQuery] string email)
    {
        var normalized = Normalize(email);
        var exists = await _db.Users.AnyAsync(u => u.Email == normalized);
        return new EmailCheckResponse(!exists);
    }

    /// <summary>회원가입. 성공하면 바로 로그인된 상태(토큰)를 돌려준다.</summary>
    [HttpPost("register")]
    public async Task<ActionResult<AuthResponse>> Register(RegisterRequest request)
    {
        var email = Normalize(request.Email);

        if (await _db.Users.AnyAsync(u => u.Email == email))
            return Conflict(new ErrorResponse("이미 사용 중인 이메일입니다."));

        var user = new UserEntity
        {
            Email = email,
            Name = request.Name.Trim(),
            Role = "USER",
            NotifyEnabled = true
        };
        user.PasswordHash = _hasher.HashPassword(user, request.Password);

        _db.Users.Add(user);
        try
        {
            await _db.SaveChangesAsync();
        }
        catch (DbUpdateException)
        {
            // 거의 동시에 같은 이메일로 가입한 경우 (DB의 UNIQUE 제약이 막아 준다)
            return Conflict(new ErrorResponse("이미 사용 중인 이메일입니다."));
        }

        return StatusCode(StatusCodes.Status201Created, ToAuthResponse(user));
    }

    /// <summary>로그인</summary>
    [HttpPost("login")]
    public async Task<ActionResult<AuthResponse>> Login(LoginRequest request)
    {
        var email = Normalize(request.Email);
        var user = await _db.Users.FirstOrDefaultAsync(u => u.Email == email);

        // 이메일이 없는지, 비밀번호가 틀린지 구분해서 알려주지 않는다 (계정 존재 여부 노출 방지)
        if (user is null)
            return Unauthorized(new ErrorResponse("이메일 또는 비밀번호가 올바르지 않습니다."));

        var result = _hasher.VerifyHashedPassword(user, user.PasswordHash, request.Password);
        if (result == PasswordVerificationResult.Failed)
            return Unauthorized(new ErrorResponse("이메일 또는 비밀번호가 올바르지 않습니다."));

        if (result == PasswordVerificationResult.SuccessRehashNeeded)
        {
            user.PasswordHash = _hasher.HashPassword(user, request.Password);
            await _db.SaveChangesAsync();
        }

        return ToAuthResponse(user);
    }

    /// <summary>내 정보 (토큰이 제대로 동작하는지 확인용)</summary>
    [Authorize]
    [HttpGet("me")]
    public async Task<ActionResult<MeResponse>> Me()
    {
        var user = await FindCurrentUserAsync();
        if (user is null) return Unauthorized();

        // "== true"는 scaffold가 NotifyEnabled를 bool, bool? 어느 쪽으로 만들어도 동작하게 하기 위한 것
        return new MeResponse(user.UserId, user.Email, user.Name, user.Role,
            user.NotifyEnabled == true, user.CreatedAt);
    }

    /// <summary>앱이 받은 FCM 토큰 등록·갱신 (푸시 알림용)</summary>
    [Authorize]
    [HttpPut("fcm-token")]
    public async Task<IActionResult> UpdateFcmToken(FcmTokenRequest request)
    {
        var user = await FindCurrentUserAsync();
        if (user is null) return Unauthorized();

        user.FcmToken = request.FcmToken;
        await _db.SaveChangesAsync();
        return NoContent();
    }

    // ---------- 내부 도우미 ----------

    private static string Normalize(string? email) => (email ?? "").Trim().ToLowerInvariant();

    private async Task<UserEntity?> FindCurrentUserAsync()
    {
        var idValue = User.FindFirst(ClaimTypes.NameIdentifier)?.Value;
        if (!int.TryParse(idValue, out var userId)) return null;
        return await _db.Users.FindAsync(userId);
    }

    private AuthResponse ToAuthResponse(UserEntity user)
    {
        var (token, expiresAt) = _jwt.Create(user);
        return new AuthResponse(user.UserId, user.Email, user.Name, user.Role, token, expiresAt);
    }
}
