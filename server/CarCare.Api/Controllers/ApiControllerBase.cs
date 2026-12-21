using System.Security.Claims;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;

namespace CarCare.Api.Controllers;

/// <summary>
/// 로그인이 필요한 API 컨트롤러의 공통 부모.
/// [Authorize]가 붙어 있어서, 이 클래스를 상속한 컨트롤러는 토큰 없이 호출하면 401이 된다.
/// </summary>
[ApiController]
[Authorize]
public abstract class ApiControllerBase : ControllerBase
{
    /// <summary>토큰에 들어 있는 로그인한 회원 번호</summary>
    protected int CurrentUserId
    {
        get
        {
            var value = User.FindFirst(ClaimTypes.NameIdentifier)?.Value;
            return int.TryParse(value, out var id)
                ? id
                : throw new UnauthorizedAccessException("토큰에 회원 번호가 없습니다.");
        }
    }

    /// <summary>오류 메시지를 { "message": "..." } 형태로 돌려준다.</summary>
    protected static object Error(string message) => new { message };
}
