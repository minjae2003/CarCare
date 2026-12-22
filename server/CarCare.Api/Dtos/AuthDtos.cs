using System.ComponentModel.DataAnnotations;

namespace CarCare.Api.Dtos;

// [ApiController]가 붙은 컨트롤러는 아래 검사에 실패하면 자동으로 400 응답을 보낸다.

public record RegisterRequest(
    [Required(ErrorMessage = "이메일을 입력하세요.")]
    [EmailAddress(ErrorMessage = "이메일 형식이 올바르지 않습니다.")]
    [StringLength(100)]
    string Email,

    [Required(ErrorMessage = "비밀번호를 입력하세요.")]
    [RegularExpression(@"^(?=.*[A-Za-z])(?=.*\d).{8,64}$",
        ErrorMessage = "비밀번호는 영문과 숫자를 포함해 8자 이상이어야 합니다.")]
    string Password,

    [Required(ErrorMessage = "이름을 입력하세요.")]
    [StringLength(30, MinimumLength = 1)]
    string Name);

public record LoginRequest(
    [Required(ErrorMessage = "이메일을 입력하세요.")]
    [EmailAddress(ErrorMessage = "이메일 형식이 올바르지 않습니다.")]
    string Email,

    [Required(ErrorMessage = "비밀번호를 입력하세요.")]
    string Password);

public record FcmTokenRequest(
    [Required]
    [StringLength(255)]
    string FcmToken);

public record AuthResponse(
    int UserId,
    string Email,
    string Name,
    string Role,
    string Token,
    DateTime ExpiresAt);

public record MeResponse(
    int UserId,
    string Email,
    string Name,
    string Role,
    bool NotifyEnabled,
    DateTime? CreatedAt);

public record EmailCheckResponse(bool Available);

public record ErrorResponse(string Message);
