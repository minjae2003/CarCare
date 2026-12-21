package com.carcare.app;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.carcare.app.data.TokenStore;
import com.carcare.app.net.ApiClient;
import com.carcare.app.net.ApiError;
import com.carcare.app.net.ApiModels.MeResponse;
import com.carcare.app.net.NetworkUtil;
import com.carcare.app.ui.LoginActivity;
import com.carcare.app.ui.UiUtil;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * 앱 시작 화면.
 * 로그인되어 있지 않으면 로그인 화면으로 보낸다.
 * 7-1 단계에서는 로그인 확인용 임시 화면이고, 7-2 단계에서 홈(소모품 상태) 화면으로 바뀐다.
 */
public class MainActivity extends AppCompatActivity {

    private TokenStore tokenStore;
    private TextView statusText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        tokenStore = new TokenStore(this);

        if (!tokenStore.isLoggedIn()) {
            goToLogin();
            return;
        }

        setContentView(R.layout.activity_main);
        UiUtil.applySystemBarInsets(findViewById(R.id.root));

        TextView welcome = findViewById(R.id.welcomeText);
        statusText = findViewById(R.id.statusText);
        welcome.setText(tokenStore.getName() + "님, 환영합니다");

        findViewById(R.id.checkServerButton).setOnClickListener(v -> checkServer());
        findViewById(R.id.logoutButton).setOnClickListener(v -> {
            tokenStore.clear();
            goToLogin();
        });
    }

    /** 저장된 토큰으로 서버의 "내 정보"를 불러와 토큰이 제대로 동작하는지 확인한다 */
    private void checkServer() {
        if (!NetworkUtil.isOnline(this)) {
            UiUtil.showNetworkDialog(this, null);
            return;
        }
        statusText.setText("서버 확인 중...");

        ApiClient.get(this).me().enqueue(new Callback<MeResponse>() {
            @Override
            public void onResponse(@NonNull Call<MeResponse> call, @NonNull Response<MeResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    MeResponse me = response.body();
                    statusText.setText("서버 연결 성공\n회원 번호: " + me.userId
                            + "\n이메일: " + me.email
                            + "\n역할: " + me.role
                            + "\n알림: " + (me.notifyEnabled ? "켜짐" : "꺼짐"));
                } else if (response.code() == 401) {
                    // 토큰이 만료되었거나 서버의 JWT 키가 바뀐 경우
                    tokenStore.clear();
                    goToLogin();
                } else {
                    statusText.setText(ApiError.message(response));
                }
            }

            @Override
            public void onFailure(@NonNull Call<MeResponse> call, @NonNull Throwable t) {
                statusText.setText(ApiError.connectionFailed());
            }
        });
    }

    private void goToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
