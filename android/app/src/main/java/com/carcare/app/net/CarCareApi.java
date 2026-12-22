package com.carcare.app.net;

import com.carcare.app.net.ApiModels.AuthResponse;
import com.carcare.app.net.ApiModels.ConsumableResponse;
import com.carcare.app.net.ApiModels.CycleRequest;
import com.carcare.app.net.ApiModels.EmailCheckResponse;
import com.carcare.app.net.ApiModels.FcmTokenRequest;
import com.carcare.app.net.ApiModels.InspectionRequest;
import com.carcare.app.net.ApiModels.InspectionResponse;
import com.carcare.app.net.ApiModels.LoginRequest;
import com.carcare.app.net.ApiModels.MaintenanceRequest;
import com.carcare.app.net.ApiModels.MaintenanceResponse;
import com.carcare.app.net.ApiModels.MeResponse;
import com.carcare.app.net.ApiModels.MileageRequest;
import com.carcare.app.net.ApiModels.MileageResultResponse;
import com.carcare.app.net.ApiModels.RegisterRequest;
import com.carcare.app.net.ApiModels.VehicleCreateRequest;
import com.carcare.app.net.ApiModels.VehicleDetailResponse;
import com.carcare.app.net.ApiModels.VehicleResponse;
import com.carcare.app.net.ApiModels.VehicleStatusResponse;

import java.util.List;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;
import retrofit2.http.Query;

/**
 * 서버 API 목록. 로그인 토큰은 ApiClient가 자동으로 붙인다.
 * @Query 값이 null이면 Retrofit이 주소에서 뺀다.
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

    // ---------- 소모품 기준표 (ConsumablesController) ----------

    @GET("api/consumables")
    Call<List<ConsumableResponse>> getConsumables(@Query("fuelType") String fuelType);

    // ---------- 차량, 주행거리 (VehiclesController) ----------

    @GET("api/vehicles")
    Call<List<VehicleResponse>> getVehicles();

    @POST("api/vehicles")
    Call<VehicleDetailResponse> createVehicle(@Body VehicleCreateRequest request);

    @POST("api/vehicles/{id}/mileage")
    Call<MileageResultResponse> addMileage(@Path("id") int vehicleId, @Body MileageRequest request);

    // ---------- 소모품 상태, 주기, 점검 (ItemsController) ----------

    @GET("api/vehicles/{id}/status")
    Call<VehicleStatusResponse> getStatus(@Path("id") int vehicleId);

    @PUT("api/vehicles/{vid}/items/{itemId}/cycle")
    Call<Void> setCycle(@Path("vid") int vehicleId, @Path("itemId") int vehicleItemId, @Body CycleRequest request);

    @POST("api/vehicles/{vid}/items/{itemId}/inspections")
    Call<InspectionResponse> addInspection(@Path("vid") int vehicleId, @Path("itemId") int vehicleItemId,
                                           @Body InspectionRequest request);

    @GET("api/vehicles/{vid}/items/{itemId}/inspections")
    Call<List<InspectionResponse>> getInspections(@Path("vid") int vehicleId, @Path("itemId") int vehicleItemId);

    // ---------- 정비 기록 (MaintenanceController) ----------

    /** consumableId, from, to("2026-01-01")는 비우면(null) 전체 */
    @GET("api/vehicles/{vid}/maintenance")
    Call<List<MaintenanceResponse>> getMaintenanceLogs(@Path("vid") int vehicleId,
                                                       @Query("consumableId") Integer consumableId,
                                                       @Query("from") String from,
                                                       @Query("to") String to);

    @GET("api/vehicles/{vid}/maintenance/{logId}")
    Call<MaintenanceResponse> getMaintenanceLog(@Path("vid") int vehicleId, @Path("logId") int logId);

    @POST("api/vehicles/{vid}/maintenance")
    Call<MaintenanceResponse> createMaintenance(@Path("vid") int vehicleId, @Body MaintenanceRequest request);

    @PUT("api/vehicles/{vid}/maintenance/{logId}")
    Call<MaintenanceResponse> updateMaintenance(@Path("vid") int vehicleId, @Path("logId") int logId,
                                                @Body MaintenanceRequest request);

    @DELETE("api/vehicles/{vid}/maintenance/{logId}")
    Call<Void> deleteMaintenance(@Path("vid") int vehicleId, @Path("logId") int logId);
}
