package com.carcare.app.net;

import android.content.Context;

import com.carcare.app.data.TokenStore;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * Retrofit 준비. 앱 어디서든 ApiClient.get(context)로 서버 API를 쓴다.
 */
public final class ApiClient {

    /**
     * 서버 주소.
     * - 에뮬레이터: 10.0.2.2 는 "PC의 localhost"를 뜻한다. → http://10.0.2.2:5184/
     * - 실제 휴대폰: PC의 IP로 바꾼다. 예) http://192.168.0.10:5184/
     *   (서버 실행 방법과 network_security_config.xml도 함께 바꿔야 한다. 7-2 안내 참고)
     * 끝의 / 를 빼면 안 된다.
     */
    public static final String BASE_URL = "http://10.0.2.2:5184/";

    private static volatile CarCareApi api;

    private ApiClient() { }

    public static CarCareApi get(Context context) {
        if (api == null) {
            synchronized (ApiClient.class) {
                if (api == null) {
                    api = create(context.getApplicationContext());
                }
            }
        }
        return api;
    }

    private static CarCareApi create(Context appContext) {
        TokenStore tokenStore = new TokenStore(appContext);

        // 모든 요청에 로그인 토큰을 붙인다
        OkHttpClient.Builder http = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .addInterceptor(chain -> {
                    Request.Builder req = chain.request().newBuilder();
                    String token = tokenStore.getToken();
                    if (token != null) {
                        req.header("Authorization", "Bearer " + token);
                    }
                    return chain.proceed(req.build());
                });

        // 요청·응답 내용을 Logcat에 찍는다 (태그: okhttp.OkHttpClient)
        HttpLoggingInterceptor logging = new HttpLoggingInterceptor();
        logging.setLevel(HttpLoggingInterceptor.Level.BODY);
        logging.redactHeader("Authorization");   // 토큰은 로그에 남기지 않는다
        http.addInterceptor(logging);

        return new Retrofit.Builder()
                .baseUrl(BASE_URL)
                .client(http.build())
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(CarCareApi.class);
    }
}
