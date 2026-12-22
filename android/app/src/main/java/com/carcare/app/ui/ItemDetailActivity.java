package com.carcare.app.ui;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.carcare.app.R;
import com.carcare.app.data.LocalStatus;
import com.carcare.app.data.OfflineRepo;
import com.carcare.app.net.ApiClient;
import com.carcare.app.net.ApiError;
import com.carcare.app.net.ApiModels.CycleRequest;
import com.carcare.app.net.ApiModels.InspectionRequest;
import com.carcare.app.net.ApiModels.InspectionResponse;
import com.carcare.app.net.ApiModels.ItemActiveRequest;
import com.carcare.app.net.ApiModels.ItemStatusResponse;
import com.carcare.app.net.ApiModels.MaintenanceResponse;
import com.carcare.app.net.ApiModels.VehicleStatusResponse;
import com.carcare.app.net.CarCareApi;
import com.carcare.app.net.NetworkUtil;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.gson.Gson;

import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * 소모품 상세 화면 (보고서 화면 UI 설계: 소모품 상세).
 * 교체 주기, 마지막 교체, 남은 수명, [교체 완료](정비 기록 입력), [주기 수정], [점검 결과 입력], 정비·점검 이력.
 */
public class ItemDetailActivity extends AppCompatActivity {

    private static final String EXTRA_VEHICLE_ID = "vehicleId";
    private static final String EXTRA_CURRENT_MILEAGE = "currentMileage";
    private static final String EXTRA_ITEM_JSON = "itemJson";

    public static Intent intent(Context context, int vehicleId, int currentMileage, ItemStatusResponse item) {
        return new Intent(context, ItemDetailActivity.class)
                .putExtra(EXTRA_VEHICLE_ID, vehicleId)
                .putExtra(EXTRA_CURRENT_MILEAGE, currentMileage)
                .putExtra(EXTRA_ITEM_JSON, new Gson().toJson(item));
    }

    private CarCareApi api;
    private int vehicleId, currentMileage;
    private ItemStatusResponse item;

    private MaterialToolbar toolbar;
    private TextView statusText, remainingText, lastText, cycleText, ruleText, inspectionText, historyEmpty;
    private LinearProgressIndicator progressBar;
    private MaterialButton cycleButton, inspectButton;
    private View inspectionSection;
    private MaintenanceAdapter historyAdapter;

    /** 정비 기록 화면에서 돌아오면 상태와 이력을 다시 불러온다 */
    private final ActivityResultLauncher<Intent> editLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    setResult(RESULT_OK);
                    refreshItem();
                    loadHistory();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_item_detail);
        UiUtil.applySystemBarInsets(findViewById(R.id.root));

        api = ApiClient.get(this);
        vehicleId = getIntent().getIntExtra(EXTRA_VEHICLE_ID, 0);
        currentMileage = getIntent().getIntExtra(EXTRA_CURRENT_MILEAGE, 0);
        item = new Gson().fromJson(getIntent().getStringExtra(EXTRA_ITEM_JSON), ItemStatusResponse.class);

        toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        statusText = findViewById(R.id.statusText);
        remainingText = findViewById(R.id.remainingText);
        lastText = findViewById(R.id.lastText);
        cycleText = findViewById(R.id.cycleText);
        ruleText = findViewById(R.id.ruleText);
        inspectionText = findViewById(R.id.inspectionText);
        historyEmpty = findViewById(R.id.historyEmpty);
        progressBar = findViewById(R.id.progress);
        cycleButton = findViewById(R.id.cycleButton);
        inspectButton = findViewById(R.id.inspectButton);
        inspectionSection = findViewById(R.id.inspectionSection);

        RecyclerView history = findViewById(R.id.historyList);
        history.setLayoutManager(new LinearLayoutManager(this));
        history.setNestedScrollingEnabled(false);
        historyAdapter = new MaintenanceAdapter(log ->
                editLauncher.launch(MaintenanceEditActivity.forEdit(this, vehicleId, currentMileage, log.logId)));
        history.setAdapter(historyAdapter);

        findViewById(R.id.replaceButton).setOnClickListener(v -> editLauncher.launch(
                MaintenanceEditActivity.forNew(this, vehicleId, currentMileage, item.consumableId)));
        cycleButton.setOnClickListener(v -> showCycleDialog());
        inspectButton.setOnClickListener(v -> showInspectionDialog());
        findViewById(R.id.hideButton).setOnClickListener(v -> confirmHide());

        bind();
        loadHistory();
    }

    // =====================================================================
    // 화면 채우기
    // =====================================================================

    private void bind() {
        toolbar.setTitle(item.name);
        boolean byInspection = "상태".equals(item.manageType);

        statusText.setText(item.overdue && "교체 필요".equals(item.status) ? "기한 지남" : item.status);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(40f);
        bg.setColor(Format.statusColor(item.status));
        statusText.setBackground(bg);

        // 남은 수명
        if (item.remainingPercent != null) {
            int percent = (int) Math.round(item.remainingPercent);
            progressBar.setVisibility(View.VISIBLE);
            progressBar.setIndicatorColor(Format.statusColor(item.status));
            progressBar.setProgress(Math.max(0, Math.min(100, percent)));
            String expected = Format.date(item.expectedDate);
            remainingText.setText("남은 수명 " + Math.max(percent, 0) + "%"
                    + (item.overdue ? " · 교체 시기가 지났어요"
                    : expected != null ? "\n예상 교체일 " + expected : ""));
        } else {
            progressBar.setVisibility(View.GONE);
            remainingText.setText(byInspection
                    ? "점검 결과로 상태를 판단하는 소모품이에요."
                    : "마지막 교체 시점을 몰라서 남은 수명을 계산할 수 없어요.");
        }

        // 마지막 교체
        String last = Format.date(item.lastReplacedDate);
        if (last == null && item.lastReplacedKm == null) {
            lastText.setText("마지막 교체: 정보 없음");
        } else {
            lastText.setText("마지막 교체: " + (last != null ? last : "")
                    + (item.lastReplacedKm != null ? (last != null ? " · " : "") + Format.km(item.lastReplacedKm) : ""));
        }

        // 교체 주기 (점검 소모품은 주기가 없다)
        if (byInspection) {
            cycleText.setVisibility(View.GONE);
            cycleButton.setVisibility(View.GONE);
        } else {
            cycleText.setVisibility(View.VISIBLE);
            cycleButton.setVisibility(View.VISIBLE);
            StringBuilder c = new StringBuilder("교체 주기: ");
            if (item.cycleKm == null && item.cycleMonths == null) c.append("없음");
            if (item.cycleKm != null) c.append(Format.km(item.cycleKm));
            if (item.cycleMonths != null) c.append(item.cycleKm != null ? " 또는 " : "").append(item.cycleMonths).append("개월");
            if (item.cycleKm != null && item.cycleMonths != null) c.append(" (먼저 도달하는 쪽)");
            cycleText.setText(c);
        }

        ruleText.setText(item.replaceRule != null ? "교체 기준: " + item.replaceRule : "");
        ruleText.setVisibility(item.replaceRule != null ? View.VISIBLE : View.GONE);

        // 점검 (점검 소모품만)
        inspectionSection.setVisibility(byInspection ? View.VISIBLE : View.GONE);
        inspectButton.setVisibility(byInspection ? View.VISIBLE : View.GONE);
    }

    /** 이 소모품의 최신 상태를 다시 받아온다 (오프라인이면 보관한 상태 + 안 보낸 기록) */
    private void refreshItem() {
        if (!NetworkUtil.isOnline(this)) {
            refreshItemLocal();
            return;
        }
        api.getStatus(vehicleId).enqueue(new Callback<VehicleStatusResponse>() {
            @Override
            public void onResponse(@NonNull Call<VehicleStatusResponse> call, @NonNull Response<VehicleStatusResponse> response) {
                if (!response.isSuccessful() || response.body() == null) return;
                final VehicleStatusResponse fromServer = response.body();
                OfflineRepo.async(() -> OfflineRepo.saveAndMerge(ItemDetailActivity.this, fromServer),
                        merged -> applyStatus(merged != null ? merged : fromServer));
            }

            @Override
            public void onFailure(@NonNull Call<VehicleStatusResponse> call, @NonNull Throwable t) {
                refreshItemLocal();
            }
        });
    }

    private void refreshItemLocal() {
        OfflineRepo.async(() -> OfflineRepo.localStatus(this, vehicleId), this::applyStatus);
    }

    private void applyStatus(VehicleStatusResponse s) {
        if (s == null) return;
        currentMileage = s.currentMileage;
        ItemStatusResponse found = LocalStatus.find(s.items, item.vehicleItemId);
        if (found != null) {
            item = found;
            bind();
        }
    }

    private void loadHistory() {
        if (!NetworkUtil.isOnline(this)) {
            historyEmpty.setText("인터넷에 연결되면 이력이 표시돼요.");
            historyEmpty.setVisibility(View.VISIBLE);
            inspectionText.setText("인터넷에 연결되면 점검 이력이 표시돼요.");
            return;
        }

        api.getMaintenanceLogs(vehicleId, item.consumableId, null, null).enqueue(new Callback<List<MaintenanceResponse>>() {
            @Override
            public void onResponse(@NonNull Call<List<MaintenanceResponse>> call, @NonNull Response<List<MaintenanceResponse>> response) {
                List<MaintenanceResponse> logs = response.isSuccessful() ? response.body() : null;
                historyAdapter.submit(logs);
                boolean empty = logs == null || logs.isEmpty();
                historyEmpty.setText(response.isSuccessful() ? "아직 정비 기록이 없어요." : ApiError.message(response));
                historyEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onFailure(@NonNull Call<List<MaintenanceResponse>> call, @NonNull Throwable t) {
                historyEmpty.setText(ApiError.connectionFailed());
                historyEmpty.setVisibility(View.VISIBLE);
            }
        });

        if ("상태".equals(item.manageType)) loadInspections();
    }

    private void loadInspections() {
        api.getInspections(vehicleId, item.vehicleItemId).enqueue(new Callback<List<InspectionResponse>>() {
            @Override
            public void onResponse(@NonNull Call<List<InspectionResponse>> call, @NonNull Response<List<InspectionResponse>> response) {
                List<InspectionResponse> list = response.body();
                if (!response.isSuccessful() || list == null || list.isEmpty()) {
                    inspectionText.setText("아직 점검 기록이 없어요.");
                    return;
                }
                StringBuilder s = new StringBuilder();
                for (InspectionResponse i : list) {
                    if (s.length() > 0) s.append("\n");
                    s.append(Format.date(i.date)).append(" · ").append(i.result);
                    if (i.memo != null) s.append(" · ").append(i.memo);
                }
                inspectionText.setText(s);
            }

            @Override
            public void onFailure(@NonNull Call<List<InspectionResponse>> call, @NonNull Throwable t) {
                inspectionText.setText(ApiError.connectionFailed());
            }
        });
    }

    // =====================================================================
    // 교체 주기 수정 (Usecase 명세서 7)
    // =====================================================================

    private void showCycleDialog() {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_cycle, null);
        TextInputLayout kmLayout = view.findViewById(R.id.kmLayout);
        TextInputLayout monthsLayout = view.findViewById(R.id.monthsLayout);
        TextInputEditText kmInput = view.findViewById(R.id.kmInput);
        TextInputEditText monthsInput = view.findViewById(R.id.monthsInput);
        if (item.cycleKm != null) kmInput.setText(String.valueOf(item.cycleKm));
        if (item.cycleMonths != null) monthsInput.setText(String.valueOf(item.cycleMonths));

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(item.name + " 교체 주기")
                .setMessage("차량 매뉴얼이나 운전 습관에 맞게 바꿀 수 있어요.")
                .setView(view)
                .setPositiveButton("저장", null)
                .setNeutralButton("기본값으로", (d, w) -> sendCycle(new CycleRequest(null, null, true)))
                .setNegativeButton("취소", null)
                .create();

        dialog.setOnShowListener(d -> {
            Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            save.setOnClickListener(v -> {
                kmLayout.setError(null);
                monthsLayout.setError(null);
                Integer km = Format.parseIntOrNull(kmInput.getText());
                Integer months = Format.parseIntOrNull(monthsInput.getText());

                // 대안 시나리오 A3: 0 이하 또는 숫자가 아닌 값
                if (km != null && (km < 1 || km > 1_000_000)) { kmLayout.setError("올바르지 않은 값입니다."); return; }
                if (months != null && (months < 1 || months > 240)) { monthsLayout.setError("올바르지 않은 값입니다."); return; }
                if (km == null && months == null) { kmLayout.setError("거리나 기간 중 하나는 입력하세요."); return; }

                dialog.dismiss();
                sendCycle(new CycleRequest(km, months, false));
            });
        });
        dialog.show();
    }

    private void sendCycle(CycleRequest request) {
        if (!NetworkUtil.isOnline(this)) {
            // 네트워크 연결 요청 창: [네트워크 설정] / [오프라인으로 저장]
            UiUtil.showNetworkDialog(this, () -> saveCycleOffline(request));
            return;
        }
        api.setCycle(vehicleId, item.vehicleItemId, request).enqueue(new Callback<Void>() {
            @Override
            public void onResponse(@NonNull Call<Void> call, @NonNull Response<Void> response) {
                if (response.isSuccessful()) {
                    Toast.makeText(ItemDetailActivity.this, "교체 주기를 저장했어요.", Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    refreshItem();
                } else {
                    Toast.makeText(ItemDetailActivity.this, ApiError.message(response), Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<Void> call, @NonNull Throwable t) {
                UiUtil.showServerDownDialog(ItemDetailActivity.this, () -> saveCycleOffline(request));
            }
        });
    }

    private void saveCycleOffline(CycleRequest request) {
        final int itemId = item.vehicleItemId;
        final String name = item.name;
        OfflineRepo.async(() -> {
            OfflineRepo.queueCycle(this, vehicleId, itemId, name, request);
            return null;
        }, x -> {
            Toast.makeText(this, OfflineRepo.SAVED_OFFLINE, Toast.LENGTH_LONG).show();
            setResult(RESULT_OK);
            refreshItemLocal();
        });
    }

    // =====================================================================
    // 점검 결과 입력 (브레이크 패드, 타이어 등)
    // =====================================================================

    private void showInspectionDialog() {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_inspection, null);
        MaterialButton dateButton = view.findViewById(R.id.dateButton);
        RadioGroup resultGroup = view.findViewById(R.id.resultGroup);
        TextInputEditText memoInput = view.findViewById(R.id.memoInput);

        final String[] date = {DatePick.today()};
        dateButton.setText(Format.date(date[0]));
        dateButton.setOnClickListener(v -> DatePick.show(this, date[0], picked -> {
            date[0] = picked;
            dateButton.setText(Format.date(picked));
        }));

        new MaterialAlertDialogBuilder(this)
                .setTitle(item.name + " 점검 결과")
                .setView(view)
                .setPositiveButton("저장", (d, w) -> {
                    int checked = resultGroup.getCheckedRadioButtonId();
                    String result = checked == R.id.resultReplace ? "교체 필요"
                            : checked == R.id.resultWarning ? "주의" : "양호";
                    String memo = memoInput.getText() == null ? "" : memoInput.getText().toString().trim();
                    sendInspection(new InspectionRequest(date[0], result, memo.isEmpty() ? null : memo));
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void sendInspection(InspectionRequest request) {
        if (!NetworkUtil.isOnline(this)) {
            UiUtil.showNetworkDialog(this, () -> saveInspectionOffline(request));
            return;
        }
        api.addInspection(vehicleId, item.vehicleItemId, request).enqueue(new Callback<InspectionResponse>() {
            @Override
            public void onResponse(@NonNull Call<InspectionResponse> call, @NonNull Response<InspectionResponse> response) {
                if (response.isSuccessful()) {
                    Toast.makeText(ItemDetailActivity.this, "점검 결과를 저장했어요.", Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    refreshItem();
                    loadInspections();
                } else {
                    Toast.makeText(ItemDetailActivity.this, ApiError.message(response), Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<InspectionResponse> call, @NonNull Throwable t) {
                UiUtil.showServerDownDialog(ItemDetailActivity.this, () -> saveInspectionOffline(request));
            }
        });
    }

    private void saveInspectionOffline(InspectionRequest request) {
        final int itemId = item.vehicleItemId;
        final String name = item.name;
        OfflineRepo.async(() -> {
            OfflineRepo.queueInspection(this, vehicleId, itemId, name, request);
            return null;
        }, x -> {
            Toast.makeText(this, OfflineRepo.SAVED_OFFLINE, Toast.LENGTH_LONG).show();
            setResult(RESULT_OK);
            refreshItemLocal();
            inspectionText.setText("보내기 대기: " + Format.date(request.date) + " · " + request.result
                    + (request.memo != null ? " · " + request.memo : ""));
        });
    }

    // =====================================================================
    // 관리 안 함 (이 차량에 해당하지 않는 소모품 숨기기)
    // =====================================================================

    private void confirmHide() {
        if (!NetworkUtil.isOnline(this)) {
            UiUtil.showNetworkDialog(this, null);   // 서버의 설정을 바꾸므로 인터넷이 필요하다
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("'" + item.name + "' 관리 안 함")
                .setMessage("홈 화면 목록과 교체 알림에서 빠져요.\n"
                        + "교체·점검 기록은 지워지지 않고, 홈 화면의 \"관리 안 함 소모품\"에서 언제든 다시 관리할 수 있어요.")
                .setPositiveButton("관리 안 함", (d, w) -> hide())
                .setNegativeButton("취소", null)
                .show();
    }

    private void hide() {
        api.setItemActive(vehicleId, item.vehicleItemId, new ItemActiveRequest(false)).enqueue(new Callback<Void>() {
            @Override
            public void onResponse(@NonNull Call<Void> call, @NonNull Response<Void> response) {
                if (!response.isSuccessful()) {
                    Toast.makeText(ItemDetailActivity.this, ApiError.message(response), Toast.LENGTH_LONG).show();
                    return;
                }
                Toast.makeText(ItemDetailActivity.this, "'" + item.name + "'을(를) 관리하지 않아요.", Toast.LENGTH_SHORT).show();
                setResult(RESULT_OK);   // 홈 화면이 다시 불러온다
                finish();
            }

            @Override
            public void onFailure(@NonNull Call<Void> call, @NonNull Throwable t) {
                Toast.makeText(ItemDetailActivity.this, ApiError.connectionFailed(), Toast.LENGTH_LONG).show();
            }
        });
    }
}
