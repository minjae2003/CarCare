package com.carcare.app.net;

import com.carcare.app.net.ApiModels.AuthResponse;
import com.carcare.app.net.ApiModels.EmailCheckResponse;
import com.carcare.app.net.ApiModels.FcmTokenRequest;
import com.carcare.app.net.ApiModels.LoginRequest;
import com.carcare.app.net.ApiModels.MeResponse;
import com.carcare.app.net.ApiModels.RegisterRequest;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Query;

/**
 * 서버 API 목록. 7-2 단계부터 차량·정비 기록 API를 여기에 추가한다.
 * 로그인 토큰은 ApiClient가 자동으로 붙인다.
 */
public interface CarCareApi {

    // ---------- 회원 (AuthController) ----------

    @GET("api/auth/check-email")
    Call<EmailCheckResponse> checkEmail(@Query("email") String email);

    @POST("api/auth/register")
    Call<AuthResponse> register(@Body RegisterRequest request);

    @POST("api/auth/login")
    Call<AuthResponse> login(@Body LoginRequest request);

    @GET("api/auth/me")
    Call<MeResponse> me();

    @PUT("api/auth/fcm-token")
    Call<Void> updateFcmToken(@Body FcmTokenRequest request);
}
