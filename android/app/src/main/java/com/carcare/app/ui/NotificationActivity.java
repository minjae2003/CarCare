package com.carcare.app.ui;

import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;

import com.carcare.app.R;
import com.carcare.app.net.ApiClient;
import com.carcare.app.net.ApiModels.NotificationSettingsRequest;
import com.carcare.app.net.ApiModels.NotificationSettingsResponse;
import com.carcare.app.net.CarCareApi;
import com.carcare.app.net.NetworkUtil;
import com.carcare.app.notify.NotificationHelper;
import com.carcare.app.notify.NotificationHelper.HistoryEntry;
import com.carcare.app.notify.ReminderScheduler;
import com.carcare.app.notify.ReminderWorker;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.util.List;
import java.util.UUID;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * 알림 화면 (보고서 Usecase: 교체 알림 받기 / 알림 설정).
 * 알림 켜기·끄기(서버 설정과 맞춘다), 지금 알림 확인하기(테스트), 이 휴대폰에서 받은 알림 목록.
 */
public class NotificationActivity extends AppCompatActivity {

    private CarCareApi api;
    private SwitchMaterial enabledSwitch;
    private View systemOffView;
    private MaterialButton testButton;
    private TextView emptyText;
    private LinearLayout historyContainer;

    /** 코드에서 스위치를 바꿀 때는 저장하지 않도록 */
    private boolean bindingSwitch = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_notifications);
        UiUtil.applySystemBarInsets(findViewById(R.id.root));

        api = ApiClient.get(this);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        enabledSwitch = findViewById(R.id.enabledSwitch);
        systemOffView = findViewById(R.id.systemOffView);
        testButton = findViewById(R.id.testButton);
        emptyText = findViewById(R.id.emptyText);
        historyContainer = findViewById(R.id.historyContainer);

        setSwitch(NotificationHelper.isEnabled(this));
        enabledSwitch.setOnCheckedChangeListener((b, checked) -> {
            if (!bindingSwitch) saveEnabled(checked);
        });

        findViewById(R.id.systemSettingsButton).setOnClickListener(v -> startActivity(
                new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())));
        testButton.setOnClickListener(v -> runNow());

        loadServerSetting();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 휴대폰 설정에서 알림을 켜고 돌아왔을 수 있으므로 매번 확인
        systemOffView.setVisibility(NotificationHelper.systemAllowed(this) ? View.GONE : View.VISIBLE);
        showHistory();
    }

    // =====================================================================
    // 알림 켜기·끄기 (휴대폰과 서버에 함께 저장)
    // =====================================================================

    private void setSwitch(boolean checked) {
        bindingSwitch = true;
        enabledSwitch.setChecked(checked);
        bindingSwitch = false;
        testButton.setEnabled(checked);
    }

    /** 서버에 저장된 설정을 받아 온다 (다른 휴대폰에서 바꿨을 수 있다) */
    private void loadServerSetting() {
        if (!NetworkUtil.isOnline(this)) return;
        api.getNotificationSettings().enqueue(new Callback<NotificationSettingsResponse>() {
            @Override
            public void onResponse(@NonNull Call<NotificationSettingsResponse> call,
                                   @NonNull Response<NotificationSettingsResponse> response) {
                if (!response.isSuccessful() || response.body() == null) return;
                NotificationHelper.setEnabled(NotificationActivity.this, response.body().enabled);
                setSwitch(response.body().enabled);
            }

            @Override
            public void onFailure(@NonNull Call<NotificationSettingsResponse> call, @NonNull Throwable t) { }
        });
    }

    private void saveEnabled(boolean enabled) {
        // 휴대폰 알림은 휴대폰 설정만 보면 되므로 바로 저장한다
        NotificationHelper.setEnabled(this, enabled);
        testButton.setEnabled(enabled);
        Toast.makeText(this, enabled ? "교체 알림을 켰어요." : "교체 알림을 껐어요.", Toast.LENGTH_SHORT).show();

        // 서버 설정(푸시 알림용)도 맞춘다. 실패하면 다음에 화면을 열 때 서버 값으로 다시 맞춰진다
        if (!NetworkUtil.isOnline(this)) return;
        api.updateNotificationSettings(new NotificationSettingsRequest(enabled))
                .enqueue(new Callback<NotificationSettingsResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<NotificationSettingsResponse> call,
                                           @NonNull Response<NotificationSettingsResponse> response) { }

                    @Override
                    public void onFailure(@NonNull Call<NotificationSettingsResponse> call, @NonNull Throwable t) { }
                });
    }

    // =====================================================================
    // 지금 알림 확인하기 (테스트용: 7일 제한 없이 바로 실행)
    // =====================================================================

    private void runNow() {
        testButton.setEnabled(false);
        UUID id = ReminderScheduler.runNow(this);
        WorkManager.getInstance(this).getWorkInfoByIdLiveData(id).observe(this, info -> {
            if (info == null || !info.getState().isFinished()) return;
            testButton.setEnabled(NotificationHelper.isEnabled(this));

            int count = info.getOutputData().getInt(ReminderWorker.OUTPUT_COUNT, 0);
            if (info.getState() != WorkInfo.State.SUCCEEDED) {
                Toast.makeText(this, "알림을 확인하지 못했어요.", Toast.LENGTH_SHORT).show();
            } else if (count == 0) {
                Toast.makeText(this, "지금 알릴 소모품이 없어요.", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "소모품 " + count + "개를 알렸어요.", Toast.LENGTH_SHORT).show();
            }
            showHistory();
        });
    }

    // =====================================================================
    // 받은 알림 목록
    // =====================================================================

    private void showHistory() {
        historyContainer.removeAllViews();
        List<HistoryEntry> list = NotificationHelper.history(this);
        emptyText.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);

        int pad = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 10, getResources().getDisplayMetrics());
        for (HistoryEntry e : list) {
            TextView title = new TextView(this);
            title.setText(e.title + "  ·  " + Format.dateTime(e.time));
            title.setTextSize(14);
            title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
            title.setPadding(0, pad, 0, 0);

            TextView body = new TextView(this);
            body.setText(e.lines == null ? "" : "· " + TextUtils.join("\n· ", e.lines));
            body.setTextSize(13);

            historyContainer.addView(title);
            historyContainer.addView(body);
        }
    }
}
