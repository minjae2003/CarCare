package com.carcare.app.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Patterns;
import android.view.View;
import android.widget.CheckBox;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.carcare.app.R;
import com.carcare.app.net.ApiClient;
import com.carcare.app.net.ApiError;
import com.carcare.app.net.ApiModels.AuthResponse;
import com.carcare.app.net.ApiModels.EmailCheckResponse;
import com.carcare.app.net.ApiModels.RegisterRequest;
import com.carcare.app.net.NetworkUtil;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.regex.Pattern;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * 회원가입 화면 (보고서 Usecase 명세서 1. 회원가입).
 * 이메일 중복 확인을 해야 가입 버튼이 동작하고, 가입이 끝나면 로그인 화면으로 돌아간다.
 */
public class RegisterActivity extends AppCompatActivity {

    public static final String EXTRA_EMAIL = "email";

    /** 서버와 같은 규칙: 영문과 숫자를 포함해 8자 이상 */
    private static final Pattern PASSWORD_RULE = Pattern.compile("^(?=.*[A-Za-z])(?=.*\\d).{8,64}$");

    private TextInputLayout nameLayout, emailLayout, passwordLayout, confirmLayout;
    private TextInputEditText nameInput, emailInput, passwordInput, confirmInput;
    private CheckBox agreeCheck;
    private MaterialButton checkEmailButton, registerButton;
    private View progress;

    /** 중복 확인을 통과한 이메일 (이메일을 바꾸면 다시 확인해야 한다) */
    private String checkedEmail = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);
        UiUtil.applySystemBarInsets(findViewById(R.id.root));

        nameLayout = findViewById(R.id.nameLayout);
        emailLayout = findViewById(R.id.emailLayout);
        passwordLayout = findViewById(R.id.passwordLayout);
        confirmLayout = findViewById(R.id.confirmLayout);
        nameInput = findViewById(R.id.nameInput);
        emailInput = findViewById(R.id.emailInput);
        passwordInput = findViewById(R.id.passwordInput);
        confirmInput = findViewById(R.id.confirmInput);
        agreeCheck = findViewById(R.id.agreeCheck);
        checkEmailButton = findViewById(R.id.checkEmailButton);
        registerButton = findViewById(R.id.registerButton);
        progress = findViewById(R.id.progress);

        // 이메일을 고치면 중복 확인을 다시 해야 한다
        emailInput.addTextChangedListener(new SimpleWatcher(() -> {
            checkedEmail = null;
            emailLayout.setError(null);
            emailLayout.setHelperText(null);
        }));

        checkEmailButton.setOnClickListener(v -> checkEmail());
        registerButton.setOnClickListener(v -> attemptRegister());
        findViewById(R.id.cancelButton).setOnClickListener(v -> confirmCancel());

        // 뒤로가기도 취소 확인을 거친다
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                confirmCancel();
            }
        });
    }

    // ---------------------------------------------------------------------
    // 이메일 중복 확인
    // ---------------------------------------------------------------------

    private void checkEmail() {
        String email = text(emailInput);
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            emailLayout.setError("이메일 형식이 올바르지 않습니다.");
            return;
        }
        if (!NetworkUtil.isOnline(this)) {
            UiUtil.showNetworkDialog(this, null);
            return;
        }

        setLoading(true);
        ApiClient.get(this).checkEmail(email).enqueue(new Callback<EmailCheckResponse>() {
            @Override
            public void onResponse(@NonNull Call<EmailCheckResponse> call, @NonNull Response<EmailCheckResponse> response) {
                setLoading(false);
                if (!response.isSuccessful() || response.body() == null) {
                    Toast.makeText(RegisterActivity.this, ApiError.message(response), Toast.LENGTH_LONG).show();
                    return;
                }
                if (response.body().available) {
                    checkedEmail = email;
                    emailLayout.setError(null);
                    emailLayout.setHelperText("사용할 수 있는 이메일입니다.");
                    emailLayout.setHelperTextColor(
                            ContextCompat.getColorStateList(RegisterActivity.this, android.R.color.holo_green_dark));
                } else {
                    checkedEmail = null;
                    emailLayout.setError("이미 사용 중인 이메일입니다.");
                    emailInput.requestFocus();
                }
            }

            @Override
            public void onFailure(@NonNull Call<EmailCheckResponse> call, @NonNull Throwable t) {
                setLoading(false);
                Toast.makeText(RegisterActivity.this, ApiError.connectionFailed(), Toast.LENGTH_LONG).show();
            }
        });
    }

    // ---------------------------------------------------------------------
    // 회원가입
    // ---------------------------------------------------------------------

    private void attemptRegister() {
        nameLayout.setError(null);
        passwordLayout.setError(null);
        confirmLayout.setError(null);

        String name = text(nameInput);
        String email = text(emailInput);
        String password = text(passwordInput);
        String confirm = text(confirmInput);

        // 필수 정보 미입력 (대안 시나리오 A4)
        boolean ok = true;
        if (TextUtils.isEmpty(name)) { nameLayout.setError("이름을 입력하세요."); ok = false; }
        if (TextUtils.isEmpty(email)) { emailLayout.setError("이메일을 입력하세요."); ok = false; }
        if (!PASSWORD_RULE.matcher(password).matches()) {
            passwordLayout.setError("비밀번호는 영문과 숫자를 포함해 8자 이상이어야 합니다.");
            ok = false;
        }
        if (!password.equals(confirm)) { confirmLayout.setError("비밀번호가 일치하지 않습니다."); ok = false; }
        if (!ok) {
            Toast.makeText(this, "필수 정보가 모두 입력되지 않았습니다.", Toast.LENGTH_SHORT).show();
            return;
        }

        if (!email.equals(checkedEmail)) {
            emailLayout.setError("이메일 중복 확인을 해 주세요.");
            emailInput.requestFocus();
            return;
        }
        if (!agreeCheck.isChecked()) {
            Toast.makeText(this, "약관에 동의해 주세요.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!NetworkUtil.isOnline(this)) {
            UiUtil.showNetworkDialog(this, null);
            return;
        }

        setLoading(true);
        ApiClient.get(this).register(new RegisterRequest(email, password, name)).enqueue(new Callback<AuthResponse>() {
            @Override
            public void onResponse(@NonNull Call<AuthResponse> call, @NonNull Response<AuthResponse> response) {
                setLoading(false);
                if (response.isSuccessful()) {
                    // 가입 완료 → 로그인 화면으로 돌아가며 이메일을 넘긴다 (후행 조건 2)
                    Intent data = new Intent().putExtra(EXTRA_EMAIL, email);
                    setResult(RESULT_OK, data);
                    finish();
                } else if (response.code() == 409) {
                    checkedEmail = null;
                    emailLayout.setError(ApiError.message(response));   // 이미 사용 중인 이메일
                } else {
                    Toast.makeText(RegisterActivity.this, ApiError.message(response), Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<AuthResponse> call, @NonNull Throwable t) {
                setLoading(false);
                Toast.makeText(RegisterActivity.this, ApiError.connectionFailed(), Toast.LENGTH_LONG).show();
            }
        });
    }

    /** 취소 확인 (대안 시나리오 A6) */
    private void confirmCancel() {
        new MaterialAlertDialogBuilder(this)
                .setMessage("정말 취소하시겠습니까?")
                .setPositiveButton("확인", (d, w) -> finish())
                .setNegativeButton("계속 작성", null)
                .show();
    }

    private void setLoading(boolean loading) {
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        registerButton.setEnabled(!loading);
        checkEmailButton.setEnabled(!loading);
    }

    private static String text(TextInputEditText input) {
        return input.getText() == null ? "" : input.getText().toString().trim();
    }

    /** 글자가 바뀔 때만 알려주는 간단한 TextWatcher */
    private static class SimpleWatcher implements TextWatcher {
        private final Runnable onChanged;
        SimpleWatcher(Runnable onChanged) { this.onChanged = onChanged; }
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) { onChanged.run(); }
        @Override public void afterTextChanged(Editable s) { }
    }
}
