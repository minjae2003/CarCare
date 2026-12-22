package com.carcare.app.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.carcare.app.R;
import com.carcare.app.data.TokenStore;
import com.carcare.app.net.ApiClient;
import com.carcare.app.net.ApiError;
import com.carcare.app.net.ApiModels.AuthResponse;
import com.carcare.app.net.ApiModels.LoginRequest;
import com.carcare.app.net.NetworkUtil;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** 로그인 화면 (보고서 화면 UI 설계 (1) 로그인) */
public class LoginActivity extends AppCompatActivity {

    private TextInputLayout emailLayout, passwordLayout;
    private TextInputEditText emailInput, passwordInput;
    private MaterialButton loginButton;
    private View progress;

    /** 회원가입 화면에서 돌아올 때 가입한 이메일을 받아 채운다 */
    private final ActivityResultLauncher<Intent> registerLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    emailInput.setText(result.getData().getStringExtra(RegisterActivity.EXTRA_EMAIL));
                    passwordInput.requestFocus();
                    Toast.makeText(this, "회원가입이 완료되었습니다. 로그인해 주세요.", Toast.LENGTH_LONG).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);
        UiUtil.applySystemBarInsets(findViewById(R.id.root));

        emailLayout = findViewById(R.id.emailLayout);
        passwordLayout = findViewById(R.id.passwordLayout);
        emailInput = findViewById(R.id.emailInput);
        passwordInput = findViewById(R.id.passwordInput);
        loginButton = findViewById(R.id.loginButton);
        progress = findViewById(R.id.progress);

        loginButton.setOnClickListener(v -> attemptLogin());
        findViewById(R.id.registerButton).setOnClickListener(v ->
                registerLauncher.launch(new Intent(this, RegisterActivity.class)));
    }

    private void attemptLogin() {
        emailLayout.setError(null);
        passwordLayout.setError(null);

        String email = text(emailInput);
        String password = text(passwordInput);

        if (TextUtils.isEmpty(email)) { emailLayout.setError("이메일을 입력하세요."); return; }
        if (TextUtils.isEmpty(password)) { passwordLayout.setError("비밀번호를 입력하세요."); return; }

        // 처음 로그인은 인터넷이 필요하다 (오프라인 저장 불가 → 버튼 없이 연결 요청만)
        if (!NetworkUtil.isOnline(this)) {
            UiUtil.showNetworkDialog(this, null);
            return;
        }

        setLoading(true);
        ApiClient.get(this).login(new LoginRequest(email, password)).enqueue(new Callback<AuthResponse>() {
            @Override
            public void onResponse(@NonNull Call<AuthResponse> call, @NonNull Response<AuthResponse> response) {
                setLoading(false);
                if (response.isSuccessful() && response.body() != null) {
                    new TokenStore(LoginActivity.this).save(response.body());
                    goToMain();
                } else if (response.code() == 401) {
                    passwordLayout.setError(ApiError.message(response));
                } else {
                    Toast.makeText(LoginActivity.this, ApiError.message(response), Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<AuthResponse> call, @NonNull Throwable t) {
                setLoading(false);
                Toast.makeText(LoginActivity.this, ApiError.connectionFailed(), Toast.LENGTH_LONG).show();
            }
        });
    }

    /** 로그인 성공 → 차량 선택 화면 (차량을 고르면 홈 화면으로) */
    private void goToMain() {
        Intent intent = new Intent(this, VehicleSelectActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void setLoading(boolean loading) {
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        loginButton.setEnabled(!loading);
    }

    private static String text(TextInputEditText input) {
        return input.getText() == null ? "" : input.getText().toString().trim();
    }
}
