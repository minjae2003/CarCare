package com.carcare.app.ui;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.carcare.app.R;
import com.carcare.app.net.ApiClient;
import com.carcare.app.net.ApiError;
import com.carcare.app.net.ApiModels.ConsumableResponse;
import com.carcare.app.net.ApiModels.InitialItemRequest;
import com.carcare.app.net.ApiModels.VehicleCreateRequest;
import com.carcare.app.net.ApiModels.VehicleDetailResponse;
import com.carcare.app.net.NetworkUtil;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * 차량 등록 화면 (보고서 Usecase 명세서 2. 차량 등록).
 * 차량 정보를 입력하고, 거리·기간으로 계산하는 소모품은 마지막 교체 시점을 입력할 수 있다(모르면 비워 둔다).
 * 차량 등록은 인터넷 연결이 필요하다.
 */
public class VehicleRegisterActivity extends AppCompatActivity {

    public static final String EXTRA_VEHICLE_ID = "vehicleId";

    private TextInputLayout nicknameLayout, modelLayout, yearLayout, mileageLayout;
    private TextInputEditText nicknameInput, modelInput, yearInput, mileageInput;
    private RadioGroup fuelGroup;
    private LinearLayout itemsContainer;
    private TextView itemsHint;
    private MaterialButton saveButton;
    private View progress;

    /** 마지막 교체 시점 입력 줄 */
    private final List<ItemRow> rows = new ArrayList<>();

    private static class ItemRow {
        ConsumableResponse consumable;
        TextInputLayout kmLayout;
        TextInputEditText kmInput;
        MaterialButton dateButton;
        String date;   // "2026-08-10" 또는 null(모름)
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_vehicle_register);
        UiUtil.applySystemBarInsets(findViewById(R.id.root));

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        nicknameLayout = findViewById(R.id.nicknameLayout);
        modelLayout = findViewById(R.id.modelLayout);
        yearLayout = findViewById(R.id.yearLayout);
        mileageLayout = findViewById(R.id.mileageLayout);
        nicknameInput = findViewById(R.id.nicknameInput);
        modelInput = findViewById(R.id.modelInput);
        yearInput = findViewById(R.id.yearInput);
        mileageInput = findViewById(R.id.mileageInput);
        fuelGroup = findViewById(R.id.fuelGroup);
        itemsContainer = findViewById(R.id.itemsContainer);
        itemsHint = findViewById(R.id.itemsHint);
        saveButton = findViewById(R.id.saveButton);
        progress = findViewById(R.id.progress);

        // 연료 종류를 바꾸면 해당 연료의 소모품 목록을 다시 불러온다 (전기차는 엔진오일 등이 빠짐)
        fuelGroup.setOnCheckedChangeListener((group, checkedId) -> loadConsumables(selectedFuel()));
        saveButton.setOnClickListener(v -> save());

        loadConsumables(selectedFuel());
    }

    private String selectedFuel() {
        int id = fuelGroup.getCheckedRadioButtonId();
        if (id == R.id.fuelDiesel) return "디젤";
        if (id == R.id.fuelLpg) return "LPG";
        if (id == R.id.fuelElectric) return "전기";
        return "가솔린";
    }

    // =====================================================================
    // 소모품별 마지막 교체 시점 입력 줄
    // =====================================================================

    private void loadConsumables(String fuel) {
        itemsContainer.removeAllViews();
        rows.clear();

        if (!NetworkUtil.isOnline(this)) {
            itemsHint.setText("인터넷에 연결되면 소모품 목록이 표시돼요.");
            UiUtil.showNetworkDialog(this, null);
            return;
        }
        itemsHint.setText("불러오는 중...");

        ApiClient.get(this).getConsumables(fuel).enqueue(new Callback<List<ConsumableResponse>>() {
            @Override
            public void onResponse(@NonNull Call<List<ConsumableResponse>> call, @NonNull Response<List<ConsumableResponse>> response) {
                if (!response.isSuccessful() || response.body() == null) {
                    itemsHint.setText(ApiError.message(response));
                    return;
                }
                if (!fuel.equals(selectedFuel())) return;   // 그사이 연료를 또 바꾼 경우

                int count = 0;
                for (ConsumableResponse c : response.body()) {
                    if (!"주기".equals(c.manageType)) continue;   // 점검으로 판단하는 소모품은 등록 뒤 점검 결과로 입력
                    addRow(c);
                    count++;
                }
                itemsHint.setText("알고 있는 것만 입력하세요. 모르면 비워 두면 돼요. (" + count + "개)");
            }

            @Override
            public void onFailure(@NonNull Call<List<ConsumableResponse>> call, @NonNull Throwable t) {
                itemsHint.setText(ApiError.connectionFailed());
            }
        });
    }

    private void addRow(ConsumableResponse c) {
        View view = LayoutInflater.from(this).inflate(R.layout.item_initial_consumable, itemsContainer, false);
        ItemRow row = new ItemRow();
        row.consumable = c;
        row.kmLayout = view.findViewById(R.id.kmLayout);
        row.kmInput = view.findViewById(R.id.kmInput);
        row.dateButton = view.findViewById(R.id.dateButton);

        ((TextView) view.findViewById(R.id.nameText)).setText(c.name);
        ((TextView) view.findViewById(R.id.ruleText)).setText(c.replaceRule != null ? c.replaceRule : "");

        row.dateButton.setOnClickListener(v -> pickDate(row));
        itemsContainer.addView(view);
        rows.add(row);
    }

    /** 교체일 선택. [모름]을 누르면 지운다. 오늘 이후 날짜는 고를 수 없다. */
    private void pickDate(ItemRow row) {
        LocalDate initial = row.date != null ? LocalDate.parse(row.date) : LocalDate.now();
        DatePickerDialog dialog = new DatePickerDialog(this, (picker, y, m, d) -> {
            row.date = LocalDate.of(y, m + 1, d).toString();
            row.dateButton.setText(Format.date(row.date));
        }, initial.getYear(), initial.getMonthValue() - 1, initial.getDayOfMonth());

        dialog.getDatePicker().setMaxDate(
                LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + 86_399_999L);
        dialog.setButton(DatePickerDialog.BUTTON_NEUTRAL, "모름", (d, w) -> {
            row.date = null;
            row.dateButton.setText("교체일 선택");
        });
        dialog.show();
    }

    // =====================================================================
    // 저장
    // =====================================================================

    private void save() {
        nicknameLayout.setError(null);
        modelLayout.setError(null);
        yearLayout.setError(null);
        mileageLayout.setError(null);

        String nickname = text(nicknameInput);
        String model = text(modelInput);
        Integer year = Format.parseIntOrNull(yearInput.getText());
        Integer mileage = Format.parseIntOrNull(mileageInput.getText());

        // 필수 정보 미입력 (대안 시나리오 A3)
        boolean ok = true;
        if (TextUtils.isEmpty(nickname)) { nicknameLayout.setError("차량 별칭을 입력하세요."); ok = false; }
        if (TextUtils.isEmpty(model)) { modelLayout.setError("차종을 입력하세요."); ok = false; }
        if (year == null || year < 1980 || year > LocalDate.now().getYear() + 1) {
            yearLayout.setError("연식을 확인하세요."); ok = false;
        }
        if (mileage == null || mileage < 0 || mileage > 2_000_000) {
            mileageLayout.setError("현재 주행거리를 입력하세요."); ok = false;
        }
        if (!ok) {
            Toast.makeText(this, "필수 정보가 입력되지 않았습니다.", Toast.LENGTH_SHORT).show();
            return;
        }

        // 마지막 교체 시점 (입력한 것만)
        List<InitialItemRequest> initialItems = new ArrayList<>();
        for (ItemRow row : rows) {
            row.kmLayout.setError(null);
            Integer km = Format.parseIntOrNull(row.kmInput.getText());
            if (km != null && km > mileage) {
                row.kmLayout.setError("현재 주행거리보다 클 수 없어요.");
                row.kmInput.requestFocus();
                return;
            }
            if (km != null || row.date != null) {
                initialItems.add(new InitialItemRequest(row.consumable.consumableId, km, row.date));
            }
        }

        // 차량 등록은 인터넷이 필요하다 (오프라인 저장 불가)
        if (!NetworkUtil.isOnline(this)) {
            UiUtil.showNetworkDialog(this, null);
            return;
        }

        VehicleCreateRequest request = new VehicleCreateRequest();
        request.nickname = nickname;
        request.model = model;
        request.year = year;
        request.fuelType = selectedFuel();
        request.currentMileage = mileage;
        request.initialItems = initialItems;

        setLoading(true);
        ApiClient.get(this).createVehicle(request).enqueue(new Callback<VehicleDetailResponse>() {
            @Override
            public void onResponse(@NonNull Call<VehicleDetailResponse> call, @NonNull Response<VehicleDetailResponse> response) {
                setLoading(false);
                if (response.isSuccessful() && response.body() != null && response.body().vehicle != null) {
                    Toast.makeText(VehicleRegisterActivity.this, "차량을 등록했어요.", Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK, new Intent().putExtra(EXTRA_VEHICLE_ID, response.body().vehicle.vehicleId));
                    finish();
                } else {
                    Toast.makeText(VehicleRegisterActivity.this, ApiError.message(response), Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<VehicleDetailResponse> call, @NonNull Throwable t) {
                setLoading(false);
                Toast.makeText(VehicleRegisterActivity.this, ApiError.connectionFailed(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void setLoading(boolean loading) {
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        saveButton.setEnabled(!loading);
    }

    private static String text(TextInputEditText input) {
        return input.getText() == null ? "" : input.getText().toString().trim();
    }
}
