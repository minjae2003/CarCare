package com.carcare.app.net;

/**
 * 서버와 주고받는 JSON 모양 (서버 Dtos와 이름을 맞춘다).
 * Gson이 필드 이름으로 JSON을 채우므로 필드 이름을 바꾸면 안 된다.
 */
public final class ApiModels {

    private ApiModels() { }

    // ---------- 요청 ----------

    public static class RegisterRequest {
        public String email;
        public String password;
        public String name;

        public RegisterRequest(String email, String password, String name) {
            this.email = email;
            this.password = password;
            this.name = name;
        }
    }

    public static class LoginRequest {
        public String email;
        public String password;

        public LoginRequest(String email, String password) {
            this.email = email;
            this.password = password;
        }
    }

    public static class FcmTokenRequest {
        public String fcmToken;

        public FcmTokenRequest(String fcmToken) {
            this.fcmToken = fcmToken;
        }
    }

    // ---------- 응답 ----------

    public static class AuthResponse {
        public int userId;
        public String email;
        public String name;
        public String role;
        public String token;
        public String expiresAt;   // 예: 2027-01-20T05:12:33.123Z
    }

    public static class MeResponse {
        public int userId;
        public String email;
        public String name;
        public String role;
        public boolean notifyEnabled;
        public String createdAt;
    }

    public static class EmailCheckResponse {
        public boolean available;
    }
}
