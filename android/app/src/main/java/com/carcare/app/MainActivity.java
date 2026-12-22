package com.carcare.app;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.carcare.app.data.TokenStore;
import com.carcare.app.net.ApiClient;
import com.carcare.app.net.ApiError;
import com.carcare.app.net.ApiModels.ItemStatusResponse;
import com.carcare.app.net.ApiModels.MileageRequest;
import com.carcare.app.net.ApiModels.MileageResultResponse;
import com.carcare.app.net.ApiModels.VehicleResponse;
import com.carcare.app.net.ApiModels.VehicleStatusResponse;
import com.carcare.app.net.CarCareApi;
import com.carcare.app.net.NetworkUtil;
import com.carcare.app.ui.Format;
import com.carcare.app.ui.ItemDetailActivity;
import com.carcare.app.ui.LoginActivity;
import com.carcare.app.ui.MaintenanceListActivity;
import com.carcare.app.ui.StatusAdapter;
import com.carcare.app.ui.UiUtil;
import com.carcare.app.ui.VehicleRegisterActivity;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * 홈 화면 (보고서 화면 UI 설계: 홈(메인)).
 * 차량 선택, 현재 주행거리와 주행거리 입력 버튼, 소모품 상태 카드 목록(급한 것부터)을 보여준다.
 * 등록된 차량이 없으면 차량 등록 화면을 자동으로 연다.
 */
public class MainActivity extends AppCompatActivity {

    private static final String PREFS = "carcare_ui";
    private static final String KEY_VEHICLE = "selectedVehicleId";

    private TokenStore tokenStore;
    private CarCareApi api;

    private SwipeRefreshLayout swipe;
    private View headerCard, emptyView;
    private Spinner vehicleSpinner;
    private TextView nicknameText, mileageText, summaryText, messageText;
    private StatusAdapter adapter;

    private final List<VehicleResponse> vehicles = new ArrayList<>();
    private VehicleStatusResponse current;
    private int loadingVehicleId = 0;
    private boolean autoOpenedRegister = false;

    /** 차량 등록 화면에서 돌아오면 새 차량을 선택하고 다시 불러온다 */
    private final ActivityResultLauncher<Intent> registerLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    int id = result.getData().getIntExtra(VehicleRegisterActivity.EXTRA_VEHICLE_ID, 0);
                    if (id > 0) saveSelectedVehicle(id);
                }
                loadVehicles();
            });

    /** 소모품 상세, 정비 기록 화면에서 돌아오면 지금 차량의 상태를 다시 불러온다 */
    private final ActivityResultLauncher<Intent> detailLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (current != null) loadStatus(current.vehicleId);
            });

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

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        toolbar.setSubtitle(tokenStore.getName() + "님");

        api = ApiClient.get(this);

        swipe = findViewById(R.id.swipe);
        headerCard = findViewById(R.id.headerCard);
        emptyView = findViewById(R.id.emptyView);
        vehicleSpinner = findViewById(R.id.vehicleSpinner);
        nicknameText = findViewById(R.id.nicknameText);
        mileageText = findViewById(R.id.mileageText);
        summaryText = findViewById(R.id.summaryText);
        messageText = findViewById(R.id.messageText);

        RecyclerView list = findViewById(R.id.statusList);
        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new StatusAdapter(this::onItemClicked);
        list.setAdapter(adapter);

        swipe.setOnRefreshListener(this::loadVehicles);
        findViewById(R.id.mileageButton).setOnClickListener(v -> showMileageDialog());
        findViewById(R.id.emptyRegisterButton).setOnClickListener(v -> openRegister());

        vehicleSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position < 0 || position >= vehicles.size()) return;
                int vehicleId = vehicles.get(position).vehicleId;
                if (vehicleId == loadingVehicleId) return;   // 이미 불러오는 중인 차량
                saveSelectedVehicle(vehicleId);
                loadStatus(vehicleId);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });

        loadVehicles();
    }

    // =====================================================================
    // 메뉴 (차량 추가, 로그아웃)
    // =====================================================================

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_main, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_maintenance) {
            if (current == null) {
                Toast.makeText(this, "차량을 먼저 등록해 주세요.", Toast.LENGTH_SHORT).show();
            } else {
                detailLauncher.launch(MaintenanceListActivity.intent(this, current.vehicleId, current.nickname));
            }
            return true;
        }
        if (item.getItemId() == R.id.action_add_vehicle) {
            openRegister();
            return true;
        }
        if (item.getItemId() == R.id.action_logout) {
            new MaterialAlertDialogBuilder(this)
                    .setMessage("로그아웃하시겠습니까?")
                    .setPositiveButton("로그아웃", (d, w) -> {
                        tokenStore.clear();
                        goToLogin();
                    })
                    .setNegativeButton("취소", null)
                    .show();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    // =====================================================================
    // 차량 목록 → 소모품 상태
    // =====================================================================

    private void loadVehicles() {
        if (!NetworkUtil.isOnline(this)) {
            swipe.setRefreshing(false);
            showMessage("인터넷에 연결되어 있지 않습니다. (오프라인 표시는 7-4 단계에서 추가돼요)");
            UiUtil.showNetworkDialog(this, null);
            return;
        }

        swipe.setRefreshing(true);
        api.getVehicles().enqueue(new Callback<List<VehicleResponse>>() {
            @Override
            public void onResponse(@NonNull Call<List<VehicleResponse>> call, @NonNull Response<List<VehicleResponse>> response) {
                if (response.code() == 401) { logoutExpired(); return; }
                if (!response.isSuccessful() || response.body() == null) {
                    swipe.setRefreshing(false);
                    showMessage(ApiError.message(response));
                    return;
                }

                vehicles.clear();
                vehicles.addAll(response.body());

                if (vehicles.isEmpty()) {
                    swipe.setRefreshing(false);
                    showEmpty();
                    // 처음 로그인했을 때는 차량 등록 화면을 바로 연다 (기능 요구 2-1)
                    if (!autoOpenedRegister) {
                        autoOpenedRegister = true;
                        openRegister();
                    }
                    return;
                }
                showVehicles();
            }

            @Override
            public void onFailure(@NonNull Call<List<VehicleResponse>> call, @NonNull Throwable t) {
                swipe.setRefreshing(false);
                showMessage(ApiError.connectionFailed());
            }
        });
    }

    private void showVehicles() {
        emptyView.setVisibility(View.GONE);
        headerCard.setVisibility(View.VISIBLE);
        messageText.setVisibility(View.GONE);

        // 저장해 둔 차량이 목록에 없으면 첫 번째 차량
        int savedId = getSelectedVehicle();
        int index = 0;
        for (int i = 0; i < vehicles.size(); i++) {
            if (vehicles.get(i).vehicleId == savedId) { index = i; break; }
        }
        int vehicleId = vehicles.get(index).vehicleId;

        // 차량이 2대 이상일 때만 선택 목록을 보여준다
        List<String> names = new ArrayList<>();
        for (VehicleResponse v : vehicles) names.add(v.nickname + " (" + v.model + ")");
        ArrayAdapter<String> spinnerAdapter =
                new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, names);
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);

        loadingVehicleId = vehicleId;   // 아래 setSelection이 부르는 선택 이벤트를 무시하기 위해
        vehicleSpinner.setAdapter(spinnerAdapter);
        vehicleSpinner.setSelection(index, false);
        vehicleSpinner.setVisibility(vehicles.size() > 1 ? View.VISIBLE : View.GONE);

        saveSelectedVehicle(vehicleId);
        loadStatus(vehicleId);
    }

    private void loadStatus(int vehicleId) {
        loadingVehicleId = vehicleId;
        swipe.setRefreshing(true);

        api.getStatus(vehicleId).enqueue(new Callback<VehicleStatusResponse>() {
            @Override
            public void onResponse(@NonNull Call<VehicleStatusResponse> call, @NonNull Response<VehicleStatusResponse> response) {
                swipe.setRefreshing(false);
                if (response.code() == 401) { logoutExpired(); return; }
                if (response.code() == 404) {   // 다른 곳에서 지운 차량
                    saveSelectedVehicle(0);
                    loadVehicles();
                    return;
                }
                if (!response.isSuccessful() || response.body() == null) {
                    showMessage(ApiError.message(response));
                    return;
                }
                current = response.body();
                bindHeader(current);
                adapter.submit(current.items);
            }

            @Override
            public void onFailure(@NonNull Call<VehicleStatusResponse> call, @NonNull Throwable t) {
                swipe.setRefreshing(false);
                showMessage(ApiError.connectionFailed());
            }
        });
    }

    private void bindHeader(VehicleStatusResponse s) {
        nicknameText.setText(s.nickname);

        String mileage = "현재 " + Format.km(s.currentMileage);
        mileage += s.monthlyAvgKm != null
                ? " · 월평균 " + Format.km(s.monthlyAvgKm)
                : " · 월평균은 주행거리를 두 번 이상 입력하면 계산돼요";
        mileageText.setText(mileage);

        int noInfo = 0, inspect = 0;
        if (s.items != null) {
            for (ItemStatusResponse i : s.items) {
                if ("정보 없음".equals(i.status)) noInfo++;
                if ("점검 필요".equals(i.status)) inspect++;
            }
        }

        List<String> parts = new ArrayList<>();
        if (s.replaceCount > 0) parts.add("교체 필요 " + s.replaceCount + "개");
        if (s.warningCount > 0) parts.add("주의 " + s.warningCount + "개");
        if (inspect > 0) parts.add("점검 필요 " + inspect + "개");
        if (noInfo > 0) parts.add("교체 시점 모름 " + noInfo + "개");
        summaryText.setText(parts.isEmpty() ? "모든 소모품이 정상이에요." : android.text.TextUtils.join(" · ", parts));
    }

    // =====================================================================
    // 주행거리 입력
    // =====================================================================

    private void showMileageDialog() {
        if (current == null) return;

        View view = LayoutInflater.from(this).inflate(R.layout.dialog_mileage, null);
        TextInputLayout layout = view.findViewById(R.id.mileageLayout);
        TextInputEditText input = view.findViewById(R.id.mileageInput);
        layout.setHelperText("마지막 입력 " + Format.km(current.currentMileage));

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("주행거리 입력")
                .setView(view)
                .setPositiveButton("저장", null)   // 아래에서 직접 처리 (잘못 입력하면 창을 닫지 않기 위해)
                .setNegativeButton("취소", null)
                .create();

        dialog.setOnShowListener(d -> {
            Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            save.setOnClickListener(v -> {
                Integer value = Format.parseIntOrNull(input.getText());
                if (value == null) {
                    layout.setError("주행거리를 숫자로 입력하세요.");
                    return;
                }
                if (value < current.currentMileage) {
                    layout.setError("이전 주행거리보다 작은 값은 입력할 수 없습니다.");
                    return;
                }
                if (!NetworkUtil.isOnline(this)) {
                    // 오프라인 저장은 7-4 단계에서 [오프라인으로 저장] 버튼으로 추가한다
                    UiUtil.showNetworkDialog(this, null);
                    return;
                }
                dialog.dismiss();
                saveMileage(current.vehicleId, value);
            });
        });
        dialog.show();
    }

    private void saveMileage(int vehicleId, int mileage) {
        swipe.setRefreshing(true);
        api.addMileage(vehicleId, new MileageRequest(mileage)).enqueue(new Callback<MileageResultResponse>() {
            @Override
            public void onResponse(@NonNull Call<MileageResultResponse> call, @NonNull Response<MileageResultResponse> response) {
                if (response.code() == 401) { logoutExpired(); return; }
                if (!response.isSuccessful() || response.body() == null) {
                    swipe.setRefreshing(false);
                    Toast.makeText(MainActivity.this, ApiError.message(response), Toast.LENGTH_LONG).show();
                    return;
                }

                if (response.body().unusualIncrease) {
                    // 대안 시나리오: 비정상적으로 큰 증가 → 확인 안내
                    new MaterialAlertDialogBuilder(MainActivity.this)
                            .setTitle("입력값을 다시 확인해 주세요")
                            .setMessage("직전 기록보다 하루 1,000km 넘게 늘었어요. 잘못 입력했다면 다시 입력해 주세요.")
                            .setPositiveButton("확인", null)
                            .show();
                } else {
                    Toast.makeText(MainActivity.this, "주행거리를 저장했어요.", Toast.LENGTH_SHORT).show();
                }
                loadStatus(vehicleId);
            }

            @Override
            public void onFailure(@NonNull Call<MileageResultResponse> call, @NonNull Throwable t) {
                swipe.setRefreshing(false);
                Toast.makeText(MainActivity.this, ApiError.connectionFailed(), Toast.LENGTH_LONG).show();
            }
        });
    }

    // =====================================================================
    // 기타
    // =====================================================================

    /** 카드를 누르면 소모품 상세 화면 */
    private void onItemClicked(ItemStatusResponse item) {
        if (current == null) return;
        detailLauncher.launch(ItemDetailActivity.intent(this, current.vehicleId, current.currentMileage, item));
    }

    private void openRegister() {
        registerLauncher.launch(new Intent(this, VehicleRegisterActivity.class));
    }

    private void showEmpty() {
        headerCard.setVisibility(View.GONE);
        messageText.setVisibility(View.GONE);
        emptyView.setVisibility(View.VISIBLE);
        adapter.submit(null);
        current = null;
    }

    private void showMessage(String message) {
        messageText.setText(message);
        messageText.setVisibility(View.VISIBLE);
    }

    private void saveSelectedVehicle(int vehicleId) {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_VEHICLE, vehicleId).apply();
    }

    private int getSelectedVehicle() {
        SharedPreferences prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return prefs.getInt(KEY_VEHICLE, 0);
    }

    /** 토큰이 만료되었거나 서버의 키가 바뀐 경우 */
    private void logoutExpired() {
        Toast.makeText(this, "로그인이 만료되었습니다. 다시 로그인해 주세요.", Toast.LENGTH_LONG).show();
        tokenStore.clear();
        goToLogin();
    }

    private void goToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
