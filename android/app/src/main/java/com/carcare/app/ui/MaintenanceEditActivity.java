package com.carcare.app.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.carcare.app.R;
import com.carcare.app.data.OfflineRepo;
import com.carcare.app.net.ApiClient;
import com.carcare.app.net.ApiError;
import com.carcare.app.net.ApiModels.ItemStatusResponse;
import com.carcare.app.net.ApiModels.MaintenanceItemResponse;
import com.carcare.app.net.ApiModels.MaintenanceRequest;
import com.carcare.app.net.ApiModels.MaintenanceResponse;
import com.carcare.app.net.ApiModels.VehicleStatusResponse;
import com.carcare.app.net.CarCareApi;
import com.carcare.app.net.NetworkUtil;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * 정비 기록 입력·수정 화면 (보고서 Usecase 명세서 4. 정비 기록 등록).
 * 교체한 소모품을 여러 개 고를 수 있고, 저장하면 그 소모품들의 교체 주기가 처음부터 다시 시작된다.
 * 수정 모드(logId > 0)에서는 삭제 버튼이 보인다.
 */
public class MaintenanceEditActivity extends AppCompatActivity {

    public static final String EXTRA_VEHICLE_ID = "vehicleId";
    public static final String EXTRA_CURRENT_MILEAGE = "currentMileage";
    public static final String EXTRA_LOG_ID = "logId";
    public static final String EXTRA_PRESELECT_CONSUMABLE = "preselectConsumableId";

    /** 새 기록 */
    public static Intent forNew(Context context, int vehicleId, int currentMileage, int preselectConsumableId) {
        return new Intent(context, MaintenanceEditActivity.class)
                .putExtra(EXTRA_VEHICLE_ID, vehicleId)
                .putExtra(EXTRA_CURRENT_MILEAGE, currentMileage)
                .putExtra(EXTRA_PRESELECT_CONSUMABLE, preselectConsumableId);
    }

    /** 기존 기록 수정 */
    public static Intent forEdit(Context context, int vehicleId, int currentMileage, int logId) {
        return new Intent(context, MaintenanceEditActivity.class)
                .putExtra(EXTRA_VEHICLE_ID, vehicleId)
                .putExtra(EXTRA_CURRENT_MILEAGE, currentMileage)
                .putExtra(EXTRA_LOG_ID, logId);
    }

    private CarCareApi api;
    private int vehicleId, currentMileage, logId, preselectId;
    private String date = DatePick.today();

    private MaterialButton dateButton, saveButton, deleteButton;
    private TextInputLayout mileageLayout, costLayout;
    private TextInputEditText mileageInput, costInput, shopInput, memoInput;
    private LinearLayout consumableContainer;
    private View progress;

    /** 소모품 번호 → 체크박스 */
    private final Map<Integer, CheckBox> checkBoxes = new LinkedHashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_maintenance_edit);
        UiUtil.applySystemBarInsets(findViewById(R.id.root));

        api = ApiClient.get(this);
        vehicleId = getIntent().getIntExtra(EXTRA_VEHICLE_ID, 0);
        currentMileage = getIntent().getIntExtra(EXTRA_CURRENT_MILEAGE, 0);
        logId = getIntent().getIntExtra(EXTRA_LOG_ID, 0);
        preselectId = getIntent().getIntExtra(EXTRA_PRESELECT_CONSUMABLE, 0);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setTitle(logId > 0 ? "정비 기록 수정" : "정비 기록 입력");
        toolbar.setNavigationOnClickListener(v -> finish());

        dateButton = findViewById(R.id.dateButton);
        saveButton = findViewById(R.id.saveButton);
        deleteButton = findViewById(R.id.deleteButton);
        mileageLayout = findViewById(R.id.mileageLayout);
        costLayout = findViewById(R.id.costLayout);
        mileageInput = findViewById(R.id.mileageInput);
        costInput = findViewById(R.id.costInput);
        shopInput = findViewById(R.id.shopInput);
        memoInput = findViewById(R.id.memoInput);
        consumableContainer = findViewById(R.id.consumableContainer);
        progress = findViewById(R.id.progress);

        dateButton.setText(Format.date(date));
        dateButton.setOnClickListener(v -> DatePick.show(this, date, picked -> {
            date = picked;
            dateButton.setText(Format.date(date));
        }));
        if (logId == 0) mileageInput.setText(String.valueOf(currentMileage));

        saveButton.setOnClickListener(v -> attemptSave());
        deleteButton.setVisibility(logId > 0 ? View.VISIBLE : View.GONE);
        deleteButton.setOnClickListener(v -> confirmDelete());

        loadConsumables();
    }

    // =====================================================================
    // 불러오기: 이 차량의 소모품 목록 → (수정이면) 기존 기록
    // =====================================================================

    private void loadConsumables() {
        if (!NetworkUtil.isOnline(this)) {
            if (logId > 0) {
                // 정비 기록 수정·삭제는 인터넷이 필요하다 (서버의 기록을 바꾸므로)
                Toast.makeText(this, "정비 기록 수정·삭제는 인터넷 연결이 필요해요.", Toast.LENGTH_LONG).show();
                UiUtil.showNetworkDialog(this, null);
                saveButton.setEnabled(false);
                deleteButton.setEnabled(false);
            } else {
                loadLocalConsumables();   // 새 기록은 오프라인으로 입력할 수 있다
            }
            return;
        }
        setLoading(true);
        api.getStatus(vehicleId).enqueue(new Callback<VehicleStatusResponse>() {
            @Override
            public void onResponse(@NonNull Call<VehicleStatusResponse> call, @NonNull Response<VehicleStatusResponse> response) {
                if (!response.isSuccessful() || response.body() == null) {
                    setLoading(false);
                    Toast.makeText(MaintenanceEditActivity.this, ApiError.message(response), Toast.LENGTH_LONG).show();
                    return;
                }
                currentMileage = response.body().currentMileage;
                buildCheckBoxes(response.body().items);

                if (logId > 0) {
                    loadLog();
                } else {
                    setLoading(false);
                    CheckBox pre = checkBoxes.get(preselectId);
                    if (pre != null) pre.setChecked(true);
                }
            }

            @Override
            public void onFailure(@NonNull Call<VehicleStatusResponse> call, @NonNull Throwable t) {
                setLoading(false);
                if (logId > 0) {
                    Toast.makeText(MaintenanceEditActivity.this, ApiError.connectionFailed(), Toast.LENGTH_LONG).show();
                } else {
                    loadLocalConsumables();   // 서버가 꺼져 있으면 보관한 소모품 목록으로
                }
            }
        });
    }

    /** 휴대폰에 보관한 소모품 목록으로 체크박스를 만든다 (오프라인 입력용) */
    private void loadLocalConsumables() {
        setLoading(true);
        OfflineRepo.async(() -> OfflineRepo.localStatus(this, vehicleId), s -> {
            setLoading(false);
            if (s == null) {
                Toast.makeText(this, "저장된 소모품 정보가 없어요. 인터넷에 연결한 뒤 다시 열어 주세요.", Toast.LENGTH_LONG).show();
                saveButton.setEnabled(false);
                return;
            }
            currentMileage = s.currentMileage;
            mileageInput.setText(String.valueOf(currentMileage));
            buildCheckBoxes(s.items);
            CheckBox pre = checkBoxes.get(preselectId);
            if (pre != null) pre.setChecked(true);
        });
    }

    private void buildCheckBoxes(List<ItemStatusResponse> items) {
        consumableContainer.removeAllViews();
        checkBoxes.clear();
        if (items == null) return;

        // 기준표 순서(소모품 번호 순)로 보여준다
        List<ItemStatusResponse> sorted = new ArrayList<>(items);
        sorted.sort((a, b) -> Integer.compare(a.consumableId, b.consumableId));
        for (ItemStatusResponse item : sorted) {
            CheckBox box = new CheckBox(this);
            box.setText(item.name);
            consumableContainer.addView(box);
            checkBoxes.put(item.consumableId, box);
        }
    }

    private void loadLog() {
        api.getMaintenanceLog(vehicleId, logId).enqueue(new Callback<MaintenanceResponse>() {
            @Override
            public void onResponse(@NonNull Call<MaintenanceResponse> call, @NonNull Response<MaintenanceResponse> response) {
                setLoading(false);
                if (!response.isSuccessful() || response.body() == null) {
                    Toast.makeText(MaintenanceEditActivity.this, ApiError.message(response), Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                MaintenanceResponse log = response.body();
                date = log.date;
                dateButton.setText(Format.date(date));
                mileageInput.setText(String.valueOf(log.mileage));
                costInput.setText(log.cost != null ? String.valueOf(log.cost) : "");
                shopInput.setText(log.shopName != null ? log.shopName : "");
                memoInput.setText(log.memo != null ? log.memo : "");
                if (log.items != null) {
                    for (MaintenanceItemResponse i : log.items) {
                        CheckBox box = checkBoxes.get(i.consumableId);
                        if (box != null) box.setChecked(true);
                    }
                }
            }

            @Override
            public void onFailure(@NonNull Call<MaintenanceResponse> call, @NonNull Throwable t) {
                setLoading(false);
                Toast.makeText(MaintenanceEditActivity.this, ApiError.connectionFailed(), Toast.LENGTH_LONG).show();
            }
        });
    }

    // =====================================================================
    // 저장
    // =====================================================================

    private void attemptSave() {
        mileageLayout.setError(null);
        costLayout.setError(null);

        Integer mileage = Format.parseIntOrNull(mileageInput.getText());
        if (mileage == null || mileage < 0 || mileage > 2_000_000) {
            mileageLayout.setError("정비할 때 주행거리를 입력하세요.");
            return;
        }

        Integer cost = Format.parseIntOrNull(costInput.getText());
        String costText = costInput.getText() == null ? "" : costInput.getText().toString().trim();
        if (!costText.isEmpty() && (cost == null || cost < 0)) {
            costLayout.setError("비용은 숫자로 입력하세요.");
            return;
        }

        List<Integer> ids = new ArrayList<>();
        for (Map.Entry<Integer, CheckBox> e : checkBoxes.entrySet()) {
            if (e.getValue().isChecked()) ids.add(e.getKey());
        }
        // 대안 시나리오 A3: 소모품 미선택
        if (ids.isEmpty()) {
            Toast.makeText(this, "교체한 소모품을 선택해 주세요.", Toast.LENGTH_SHORT).show();
            return;
        }

        MaintenanceRequest request = new MaintenanceRequest();
        request.date = date;
        request.mileage = mileage;
        request.cost = cost;
        request.shopName = emptyToNull(shopInput);
        request.memo = emptyToNull(memoInput);
        request.consumableIds = ids;

        // 대안 시나리오 A4: 현재 주행거리보다 큰 값이면 현재 주행거리도 바뀐다는 것을 확인
        if (mileage > currentMileage) {
            new MaterialAlertDialogBuilder(this)
                    .setMessage("현재 주행거리도 " + Format.km(mileage) + "로 바뀌어요. 저장할까요?")
                    .setPositiveButton("저장", (d, w) -> sendOrAsk(request))
                    .setNegativeButton("취소", null)
                    .show();
        } else {
            sendOrAsk(request);
        }
    }

    /** 인터넷이 없으면 네트워크 연결 요청 창 (새 기록만 [오프라인으로 저장] 가능) */
    private void sendOrAsk(MaintenanceRequest request) {
        if (NetworkUtil.isOnline(this)) {
            send(request);
        } else if (logId > 0) {
            UiUtil.showNetworkDialog(this, null);
        } else {
            UiUtil.showNetworkDialog(this, () -> saveOffline(request));
        }
    }

    private void saveOffline(MaintenanceRequest request) {
        // 목록에 보여줄 소모품 이름들
        List<String> names = new ArrayList<>();
        for (Map.Entry<Integer, CheckBox> e : checkBoxes.entrySet()) {
            if (e.getValue().isChecked()) names.add(e.getValue().getText().toString());
        }
        final String joined = TextUtils.join(", ", names);

        setLoading(true);
        OfflineRepo.async(() -> {
            OfflineRepo.queueMaintenance(this, vehicleId, request, joined);
            return null;
        }, x -> {
            setLoading(false);
            Toast.makeText(this, OfflineRepo.SAVED_OFFLINE, Toast.LENGTH_LONG).show();
            setResult(RESULT_OK);
            finish();
        });
    }

    private void send(MaintenanceRequest request) {
        setLoading(true);
        Call<MaintenanceResponse> call = logId > 0
                ? api.updateMaintenance(vehicleId, logId, request)
                : api.createMaintenance(vehicleId, request);

        call.enqueue(new Callback<MaintenanceResponse>() {
            @Override
            public void onResponse(@NonNull Call<MaintenanceResponse> c, @NonNull Response<MaintenanceResponse> response) {
                setLoading(false);
                if (response.isSuccessful()) {
                    Toast.makeText(MaintenanceEditActivity.this, "정비 기록이 저장되었습니다.", Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    finish();
                } else {
                    Toast.makeText(MaintenanceEditActivity.this, ApiError.message(response), Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<MaintenanceResponse> c, @NonNull Throwable t) {
                setLoading(false);
                if (logId > 0) {
                    Toast.makeText(MaintenanceEditActivity.this, ApiError.connectionFailed(), Toast.LENGTH_LONG).show();
                } else {
                    UiUtil.showServerDownDialog(MaintenanceEditActivity.this, () -> saveOffline(request));
                }
            }
        });
    }

    // =====================================================================
    // 삭제
    // =====================================================================

    private void confirmDelete() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("정비 기록 삭제")
                .setMessage("이 기록을 삭제하면 해당 소모품의 마지막 교체 시점이 이전 정비 기록으로 되돌아가요. 삭제할까요?")
                .setPositiveButton("삭제", (d, w) -> delete())
                .setNegativeButton("취소", null)
                .show();
    }

    private void delete() {
        if (!NetworkUtil.isOnline(this)) {
            UiUtil.showNetworkDialog(this, null);
            return;
        }
        setLoading(true);
        api.deleteMaintenance(vehicleId, logId).enqueue(new Callback<Void>() {
            @Override
            public void onResponse(@NonNull Call<Void> call, @NonNull Response<Void> response) {
                setLoading(false);
                if (response.isSuccessful()) {
                    Toast.makeText(MaintenanceEditActivity.this, "삭제했어요.", Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    finish();
                } else {
                    Toast.makeText(MaintenanceEditActivity.this, ApiError.message(response), Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<Void> call, @NonNull Throwable t) {
                setLoading(false);
                Toast.makeText(MaintenanceEditActivity.this, ApiError.connectionFailed(), Toast.LENGTH_LONG).show();
            }
        });
    }

    // =====================================================================

    private void setLoading(boolean loading) {
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        saveButton.setEnabled(!loading);
        deleteButton.setEnabled(!loading);
    }

    private static String emptyToNull(TextInputEditText input) {
        String s = input.getText() == null ? "" : input.getText().toString().trim();
        return TextUtils.isEmpty(s) ? null : s;
    }
}
