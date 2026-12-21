package com.carcare.app.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.carcare.app.net.ApiModels.AuthResponse;

import java.time.Instant;

/**
 * 로그인 정보 저장소 (휴대폰 안 SharedPreferences).
 * 한 번 로그인하면 토큰이 만료(30일)될 때까지 인터넷 없이도 로그인 상태가 유지된다.
 */
public class TokenStore {

    private static final String PREFS = "carcare_auth";
    private static final String KEY_TOKEN = "token";
    private static final String KEY_EXPIRES = "expiresAt";
    private static final String KEY_USER_ID = "userId";
    private static final String KEY_EMAIL = "email";
    private static final String KEY_NAME = "name";
    private static final String KEY_ROLE = "role";

    private final SharedPreferences prefs;

    public TokenStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public void save(AuthResponse auth) {
        prefs.edit()
                .putString(KEY_TOKEN, auth.token)
                .putString(KEY_EXPIRES, auth.expiresAt)
                .putInt(KEY_USER_ID, auth.userId)
                .putString(KEY_EMAIL, auth.email)
                .putString(KEY_NAME, auth.name)
                .putString(KEY_ROLE, auth.role)
                .apply();
    }

    public void clear() {
        prefs.edit().clear().apply();
    }

    public String getToken() { return prefs.getString(KEY_TOKEN, null); }
    public int getUserId()   { return prefs.getInt(KEY_USER_ID, 0); }
    public String getEmail() { return prefs.getString(KEY_EMAIL, ""); }
    public String getName()  { return prefs.getString(KEY_NAME, ""); }
    public String getRole()  { return prefs.getString(KEY_ROLE, "USER"); }

    /** 토큰이 있고 만료되지 않았으면 로그인 상태 */
    public boolean isLoggedIn() {
        String token = getToken();
        if (token == null || token.isEmpty()) return false;

        String expires = prefs.getString(KEY_EXPIRES, null);
        if (expires == null) return true;
        try {
            return Instant.parse(expires).isAfter(Instant.now());
        } catch (Exception e) {
            return true;   // 형식을 못 읽으면 일단 로그인 상태로 두고, 서버가 401을 주면 그때 로그아웃
        }
    }
}
