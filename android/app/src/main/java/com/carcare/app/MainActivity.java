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
import androidx.work.WorkInfo;
import androidx.work.WorkManager;

import com.carcare.app.data.OfflineRepo;
import com.carcare.app.data.TokenStore;
import com.carcare.app.data.local.PendingOp;
import com.carcare.app.net.ApiClient;
import com.carcare.app.net.ApiError;
import com.carcare.app.net.ApiModels.ConsumableResponse;
import com.carcare.app.net.ApiModels.HiddenItemResponse;
import com.carcare.app.net.ApiModels.ItemActiveRequest;
import com.carcare.app.net.ApiModels.ItemStatusResponse;
import com.carcare.app.net.ApiModels.MileageLogResponse;
import com.carcare.app.net.ApiModels.MileageRequest;
import com.carcare.app.net.ApiModels.MileageResultResponse;
import com.carcare.app.net.ApiModels.MileageUndoResponse;
import com.carcare.app.net.ApiModels.UnusualMileageResponse;
import com.carcare.app.net.ApiModels.VehicleResponse;
import com.carcare.app.net.ApiModels.VehicleStatusResponse;
import com.carcare.app.net.CarCareApi;
import com.carcare.app.net.NetworkUtil;
import com.carcare.app.notify.NotificationHelper;
import com.carcare.app.notify.ReminderScheduler;
import com.carcare.app.sync.SyncScheduler;
import com.carcare.app.sync.SyncWorker;
import com.carcare.app.ui.Format;
import com.carcare.app.ui.ItemDetailActivity;
import com.carcare.app.ui.LoginActivity;
import com.carcare.app.ui.MaintenanceListActivity;
import com.carcare.app.ui.NotificationActivity;
import com.carcare.app.ui.StatsActivity;
import com.carcare.app.ui.StatusAdapter;
import com.carcare.app.ui.UiUtil;
import com.carcare.app.ui.VehicleManageActivity;
import com.carcare.app.ui.VehicleRegisterActivity;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * 홈 화면 (보고서 화면 UI 설계: 홈(메인)).
 * 차량 선택, 현재 주행거리와 주행거리 입력 버튼, 소모품 상태 카드 목록(급한 것부터)을 보여준다.
 * 등록된 차량이 없으면 차량 등록 화면을 자동으로 연다.
 *
 * 7-5 알림: 매일 오전 9시쯤 교체 시기가 다가온 소모품을 알린다 (⋮ → 알림).
 * 7-4 오프라인: 인터넷이 없거나 서버에 연결할 수 없으면 마지막으로 받은 상태를 보여주고,
 * 주행거리는 [오프라인으로 저장]으로 저장해 두었다가 연결되면 자동으로 보낸다.
 */
public class MainActivity extends AppCompatActivity {

    /** 홈 화면에서 처음 보여줄 차량 (차량 선택 화면, 교체 알림에서 넘겨준다) */
    public static final String EXTRA_VEHICLE_ID = NotificationHelper.EXTRA_VEHICLE_ID;

    private static final String PREFS = "carcare_ui";
    private static final String KEY_VEHICLE = "selectedVehicleId";
    private static final String KEY_DB_USER = "localDbUserId";

    private TokenStore tokenStore;
    private CarCareApi api;

    private SwipeRefreshLayout swipe;
    private View headerCard, emptyView;
    private Spinner vehicleSpinner;
    private TextView nicknameText, mileageText, summaryText, messageText, syncText, hiddenText;
    private StatusAdapter adapter;

    private final List<VehicleResponse> vehicles = new ArrayList<>();
    private VehicleStatusResponse current;
    private int loadingVehicleId = 0;
    private boolean autoOpenedRegister = false;

    /** true면 서버 대신 휴대폰에 보관한 정보를 보여주는 중 */
    private boolean offlineMode = false;

    /** 이미 처리한 동기화 작업 (같은 결과로 여러 번 새로고침하지 않기 위해) */
    private final Set<UUID> handledSyncWork = new HashSet<>();
    private boolean firstSyncObserve = true;

    /** 차량 등록·차량 관리 화면에서 돌아오면 (새 차량이 있으면 선택하고) 다시 불러온다 */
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
        syncText = findViewById(R.id.syncText);
        hiddenText = findViewById(R.id.hiddenText);
        hiddenText.setOnClickListener(v -> showHiddenItemsDialog());

        RecyclerView list = findViewById(R.id.statusList);
        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new StatusAdapter(this::onItemClicked);
        list.setAdapter(adapter);

        swipe.setOnRefreshListener(this::loadVehicles);
        findViewById(R.id.mileageButton).setOnClickListener(v -> showMileageDialog());
        findViewById(R.id.emptyRegisterButton).setOnClickListener(v -> openRegister());
        syncText.setOnClickListener(v -> showPendingDialog());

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

        checkLocalDbOwner();

        // 차량 선택 화면에서 골랐거나 교체 알림을 눌러서 열었으면 그 차량을 보여준다
        int openVehicleId = getIntent().getIntExtra(EXTRA_VEHICLE_ID, 0);
        if (openVehicleId > 0) saveSelectedVehicle(openVehicleId);

        // 교체 알림: 채널 만들기 + 매일 오전 9시 확인 예약 (7-5)
        NotificationHelper.ensureChannel(this);
        ReminderScheduler.schedule(this);

        observeSync();
        loadVehicles();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (tokenStore != null && tokenStore.isLoggedIn() && syncText != null) {
            // 보낼 기록이 있으면 동기화 예약 (없으면 SyncWorker가 바로 끝난다)
            SyncScheduler.enqueue(this);
            updateSyncBanner();
        }
    }

    // =====================================================================
    // 메뉴 (정비 기록, 차량 추가, 로그아웃)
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
        if (item.getItemId() == R.id.action_stats) {
            if (current == null) {
                Toast.makeText(this, "차량을 먼저 등록해 주세요.", Toast.LENGTH_SHORT).show();
            } else {
                startActivity(StatsActivity.intent(this, current.vehicleId, current.nickname));
            }
            return true;
        }
        if (item.getItemId() == R.id.action_notifications) {
            startActivity(new Intent(this, NotificationActivity.class));
            return true;
        }
        if (item.getItemId() == R.id.action_manage_vehicles) {
            // 차량 관리 (추가·삭제). 돌아오면 차량 목록을 다시 불러온다
            registerLauncher.launch(VehicleManageActivity.intent(this, current != null ? current.vehicleId : 0));
            return true;
        }
        if (item.getItemId() == R.id.action_logout) {
            confirmLogout();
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
            loadOffline(true);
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

                offlineMode = false;
                vehicles.clear();
                vehicles.addAll(response.body());
                final List<VehicleResponse> copy = new ArrayList<>(vehicles);
                OfflineRepo.async(() -> {
                    OfflineRepo.saveCache(MainActivity.this, OfflineRepo.KEY_VEHICLES, copy);
                    return null;
                }, null);
                cacheConsumables();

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
                loadOffline(false);   // 서버가 꺼져 있으면 보관한 정보라도 보여준다
            }
        });
    }

    /**
     * 휴대폰에 보관한 차량 목록으로 화면을 그린다.
     * @param noInternet true: 인터넷 없음, false: 인터넷은 되는데 서버에 연결 실패
     */
    private void loadOffline(boolean noInternet) {
        OfflineRepo.async(() -> OfflineRepo.cachedVehicles(this), cached -> {
            if (cached == null || cached.isEmpty()) {
                // 한 번도 서버에서 받아 온 적이 없으면 보여줄 것이 없다
                showMessage(noInternet
                        ? "인터넷에 연결되어 있지 않아요. 처음 한 번은 인터넷에 연결된 상태로 불러와야 해요."
                        : ApiError.connectionFailed());
                if (noInternet) UiUtil.showNetworkDialog(this, null);
                return;
            }
            offlineMode = true;
            vehicles.clear();
            vehicles.addAll(cached);
            showVehicles();
        });
    }

    /** 교체 주기 "기본값으로"를 오프라인에서도 계산하려고 소모품 기준표를 보관해 둔다 */
    private void cacheConsumables() {
        api.getConsumables(null).enqueue(new Callback<List<ConsumableResponse>>() {
            @Override
            public void onResponse(@NonNull Call<List<ConsumableResponse>> call, @NonNull Response<List<ConsumableResponse>> response) {
                if (!response.isSuccessful() || response.body() == null) return;
                final List<ConsumableResponse> list = response.body();
                OfflineRepo.async(() -> {
                    OfflineRepo.saveCache(MainActivity.this, OfflineRepo.KEY_CONSUMABLES, list);
                    return null;
                }, null);
            }

            @Override
            public void onFailure(@NonNull Call<List<ConsumableResponse>> call, @NonNull Throwable t) { }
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

        if (offlineMode || !NetworkUtil.isOnline(this)) {
            loadLocalStatus(vehicleId);
            return;
        }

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
                // 받은 상태를 보관하고, 아직 서버에 안 보낸 기록을 더해서 보여준다
                final VehicleStatusResponse fromServer = response.body();
                OfflineRepo.async(() -> OfflineRepo.saveAndMerge(MainActivity.this, fromServer), merged ->
                        showStatus(merged != null ? merged : fromServer));
            }

            @Override
            public void onFailure(@NonNull Call<VehicleStatusResponse> call, @NonNull Throwable t) {
                swipe.setRefreshing(false);
                offlineMode = true;
                loadLocalStatus(vehicleId);
            }
        });
    }

    /** 휴대폰에 보관한 상태 + 아직 안 보낸 기록 */
    private void loadLocalStatus(int vehicleId) {
        OfflineRepo.async(() -> OfflineRepo.localStatus(this, vehicleId), s -> {
            swipe.setRefreshing(false);
            if (s == null) {
                headerCard.setVisibility(View.GONE);
                adapter.submit(null);
                current = null;
                showMessage("이 차량은 저장된 정보가 없어요. 인터넷에 연결되면 아래로 당겨 새로고침해 주세요.");
                updateSyncBanner();
                return;
            }
            showStatus(s);
        });
    }

    private void showStatus(VehicleStatusResponse s) {
        current = s;
        headerCard.setVisibility(View.VISIBLE);
        messageText.setVisibility(View.GONE);
        bindHeader(s);
        adapter.submit(s.items);
        updateSyncBanner();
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

        int hidden = s.hiddenItems == null ? 0 : s.hiddenItems.size();
        hiddenText.setText("관리 안 함 소모품 " + hidden + "개 ›");
        hiddenText.setVisibility(hidden > 0 ? View.VISIBLE : View.GONE);
    }

    // =====================================================================
    // 관리 안 함 소모품 → 다시 관리
    // =====================================================================

    private void showHiddenItemsDialog() {
        if (current == null || current.hiddenItems == null || current.hiddenItems.isEmpty()) return;
        final List<HiddenItemResponse> hidden = new ArrayList<>(current.hiddenItems);
        String[] names = new String[hidden.size()];
        for (int i = 0; i < hidden.size(); i++) names[i] = hidden.get(i).name;

        new MaterialAlertDialogBuilder(this)
                .setTitle("관리 안 함 소모품 (눌러서 다시 관리)")
                .setItems(names, (d, which) -> confirmRestore(hidden.get(which)))
                .setNegativeButton("닫기", null)
                .show();
    }

    private void confirmRestore(HiddenItemResponse h) {
        if (!NetworkUtil.isOnline(this)) {
            UiUtil.showNetworkDialog(this, null);
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setMessage("'" + h.name + "'을(를) 다시 관리할까요? 이전 교체·점검 기록이 그대로 이어져요.")
                .setPositiveButton("다시 관리", (d, w) -> restoreItem(h))
                .setNegativeButton("취소", null)
                .show();
    }

    private void restoreItem(HiddenItemResponse h) {
        if (current == null) return;
        final int vehicleId = current.vehicleId;
        swipe.setRefreshing(true);
        api.setItemActive(vehicleId, h.vehicleItemId, new ItemActiveRequest(true)).enqueue(new Callback<Void>() {
            @Override
            public void onResponse(@NonNull Call<Void> call, @NonNull Response<Void> response) {
                if (response.code() == 401) { logoutExpired(); return; }
                if (!response.isSuccessful()) {
                    swipe.setRefreshing(false);
                    Toast.makeText(MainActivity.this, ApiError.message(response), Toast.LENGTH_LONG).show();
                    return;
                }
                Toast.makeText(MainActivity.this, "'" + h.name + "'을(를) 다시 관리해요.", Toast.LENGTH_SHORT).show();
                loadStatus(vehicleId);
            }

            @Override
            public void onFailure(@NonNull Call<Void> call, @NonNull Throwable t) {
                swipe.setRefreshing(false);
                Toast.makeText(MainActivity.this, ApiError.connectionFailed(), Toast.LENGTH_LONG).show();
            }
        });
    }

    // =====================================================================
    // 오프라인·동기화 안내
    // =====================================================================

    /** 화면 위 안내줄: 오프라인 여부, 보낼 기록 수, 보내지 못한 기록 수 */
    private void updateSyncBanner() {
        final int vehicleId = current != null ? current.vehicleId : loadingVehicleId;
        OfflineRepo.async(() -> new long[]{
                OfflineRepo.waitingCount(this),
                OfflineRepo.failedCount(this),
                OfflineRepo.cacheTime(this, OfflineRepo.statusKey(vehicleId))
        }, n -> {
            if (n == null) return;
            long waiting = n[0], failed = n[1], savedAt = n[2];

            List<String> parts = new ArrayList<>();
            if (offlineMode) {
                parts.add(savedAt > 0 ? "오프라인 · " + Format.dateTime(savedAt) + " 기준 정보" : "오프라인");
            }
            if (waiting > 0) {
                parts.add("보낼 기록 " + waiting + "건" + (offlineMode ? " (연결되면 자동으로 보내요)" : ""));
            }
            if (failed > 0) parts.add("보내지 못한 기록 " + failed + "건 - 눌러서 확인");

            if (parts.isEmpty()) {
                syncText.setVisibility(View.GONE);
            } else {
                syncText.setText(android.text.TextUtils.join(" · ", parts));
                syncText.setVisibility(View.VISIBLE);
            }
        });
    }

    /** 안내줄을 누르면: 보낼 기록 목록, [지금 보내기], [실패한 기록 삭제] */
    private void showPendingDialog() {
        OfflineRepo.async(() -> OfflineRepo.allPending(this), ops -> {
            if (ops == null || ops.isEmpty()) {
                new MaterialAlertDialogBuilder(this)
                        .setTitle("동기화")
                        .setMessage(offlineMode
                                ? "보낼 기록이 없어요. 인터넷에 연결되면 아래로 당겨 새로고침해 주세요."
                                : "보낼 기록이 없어요.")
                        .setPositiveButton("확인", null)
                        .show();
                return;
            }

            int failed = 0;
            StringBuilder text = new StringBuilder();
            for (PendingOp op : ops) {
                if (text.length() > 0) text.append("\n\n");
                text.append("• ").append(op.summary);
                if (op.state == PendingOp.FAILED) {
                    failed++;
                    text.append("\n   보내지 못함: ").append(op.error);
                } else {
                    text.append("\n   보내기 대기");
                }
            }

            MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this)
                    .setTitle("보낼 기록 " + ops.size() + "건")
                    .setMessage(text)
                    .setPositiveButton("지금 보내기", (d, w) -> sendNow())
                    .setNegativeButton("닫기", null);
            if (failed > 0) {
                builder.setNeutralButton("실패한 기록 삭제", (d, w) -> confirmDeleteFailed());
            }
            builder.show();
        });
    }

    private void sendNow() {
        if (!NetworkUtil.isOnline(this)) {
            UiUtil.showNetworkDialog(this, null);
            return;
        }
        OfflineRepo.async(() -> {
            OfflineRepo.retryFailed(this);
            return null;
        }, x -> {
            SyncScheduler.enqueue(this);
            Toast.makeText(this, "서버로 보내는 중이에요.", Toast.LENGTH_SHORT).show();
            updateSyncBanner();
        });
    }

    private void confirmDeleteFailed() {
        new MaterialAlertDialogBuilder(this)
                .setMessage("보내지 못한 기록을 삭제할까요? 삭제한 기록은 서버에 저장되지 않아요.")
                .setPositiveButton("삭제", (d, w) -> OfflineRepo.async(() -> {
                    OfflineRepo.deleteFailed(this);
                    return null;
                }, x -> {
                    if (current != null) loadStatus(current.vehicleId);
                    else updateSyncBanner();
                }))
                .setNegativeButton("취소", null)
                .show();
    }

    /** 동기화가 끝나면(실제로 보낸 기록이 있을 때) 서버의 최신 상태로 새로고침 */
    private void observeSync() {
        WorkManager.getInstance(this)
                .getWorkInfosForUniqueWorkLiveData(SyncScheduler.WORK_NAME)
                .observe(this, infos -> {
                    if (infos == null) return;
                    boolean reload = false;
                    for (WorkInfo info : infos) {
                        if (!info.getState().isFinished() || handledSyncWork.contains(info.getId())) continue;
                        handledSyncWork.add(info.getId());
                        // 앱을 열 때 이미 끝나 있던 작업은 무시
                        if (!firstSyncObserve && info.getOutputData().getInt(SyncWorker.OUTPUT_SENT, 0) > 0) {
                            reload = true;
                        }
                    }
                    firstSyncObserve = false;

                    if (reload) {
                        Toast.makeText(this, "오프라인 기록을 서버에 보냈어요.", Toast.LENGTH_SHORT).show();
                        loadVehicles();
                    } else {
                        updateSyncBanner();
                    }
                });
    }

    // =====================================================================
    // 주행거리 입력 (+ 실수 방지: 큰 증가 확인, 마지막 입력 취소)
    // =====================================================================

    /** 오프라인에서는 서버가 확인해 줄 수 없으므로, 이만큼 넘게 늘면 앱이 직접 한 번 더 묻는다 */
    private static final int OFFLINE_CONFIRM_KM = 5000;

    private void showMileageDialog() {
        showMileageDialog(null);
    }

    /** @param prefill [다시 입력]으로 돌아왔을 때 이전에 입력한 값 */
    private void showMileageDialog(Integer prefill) {
        if (current == null) return;

        View view = LayoutInflater.from(this).inflate(R.layout.dialog_mileage, null);
        TextInputLayout layout = view.findViewById(R.id.mileageLayout);
        TextInputEditText input = view.findViewById(R.id.mileageInput);
        layout.setHelperText("마지막 입력 " + Format.km(current.currentMileage));
        if (prefill != null) {
            input.setText(String.valueOf(prefill));
            input.setSelection(input.getText() != null ? input.getText().length() : 0);
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("주행거리 입력")
                .setView(view)
                .setPositiveButton("저장", null)   // 아래에서 직접 처리 (잘못 입력하면 창을 닫지 않기 위해)
                .setNegativeButton("닫기", null)
                .setNeutralButton("마지막 입력 취소", (d, w) -> undoLastMileageFlow())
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
                if (value > 2_000_000) {
                    layout.setError("주행거리가 올바르지 않습니다.");
                    return;
                }
                final int vehicleId = current.vehicleId;
                final int previous = current.currentMileage;
                dialog.dismiss();

                if (NetworkUtil.isOnline(this)) {
                    // 온라인: 크게 늘었는지는 서버가 판단해서 409로 알려준다
                    saveMileage(vehicleId, value, false);
                } else {
                    // 오프라인: 앱이 직접 확인한 뒤 네트워크 연결 요청 창
                    Runnable askNetwork = () -> UiUtil.showNetworkDialog(this,
                            () -> saveMileageOffline(vehicleId, value));
                    if (value - previous > OFFLINE_CONFIRM_KM) {
                        confirmBigIncrease("직전 기록(" + Format.km(previous) + ")보다 "
                                + Format.km(value - previous) + " 늘어난 값이에요. 입력한 값이 맞나요?",
                                value, askNetwork);
                    } else {
                        askNetwork.run();
                    }
                }
            });
        });
        dialog.show();
    }

    /** "입력한 값이 맞나요?" 창: [맞아요, 저장] / [다시 입력] */
    private void confirmBigIncrease(String message, int value, Runnable onConfirm) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(Format.km(value) + "가 맞나요?")
                .setMessage(message + "\n\n0을 하나 더 입력하지 않았는지 확인해 주세요.")
                .setPositiveButton("맞아요, 저장", (d, w) -> onConfirm.run())
                .setNegativeButton("다시 입력", (d, w) -> showMileageDialog(value))
                .setCancelable(false)
                .show();
    }

    private void saveMileage(int vehicleId, int mileage, boolean confirmUnusual) {
        swipe.setRefreshing(true);
        api.addMileage(vehicleId, new MileageRequest(mileage, confirmUnusual)).enqueue(new Callback<MileageResultResponse>() {
            @Override
            public void onResponse(@NonNull Call<MileageResultResponse> call, @NonNull Response<MileageResultResponse> response) {
                if (response.code() == 401) { logoutExpired(); return; }

                if (response.code() == 409) {
                    // 크게 늘어난 값 → 저장하지 않았음. 사용자에게 확인
                    swipe.setRefreshing(false);
                    String message = "직전 기록보다 하루 1,000km 넘게 늘어난 값이에요. 입력한 값이 맞나요?";
                    try (okhttp3.ResponseBody body = response.errorBody()) {
                        if (body != null) {
                            UnusualMileageResponse u = new Gson().fromJson(body.string(), UnusualMileageResponse.class);
                            if (u != null && u.message != null) message = u.message;
                        }
                    } catch (Exception ignored) {
                        // 기본 문장 사용
                    }
                    confirmBigIncrease(message, mileage, () -> saveMileage(vehicleId, mileage, true));
                    return;
                }

                if (!response.isSuccessful() || response.body() == null) {
                    swipe.setRefreshing(false);
                    Toast.makeText(MainActivity.this, ApiError.message(response), Toast.LENGTH_LONG).show();
                    return;
                }

                // 저장 완료 + 바로 취소할 수 있는 안내
                showUndoSnackbar("주행거리 " + Format.km(mileage) + "를 저장했어요.",
                        () -> undoServerMileage(vehicleId, true));
                loadStatus(vehicleId);
            }

            @Override
            public void onFailure(@NonNull Call<MileageResultResponse> call, @NonNull Throwable t) {
                swipe.setRefreshing(false);
                // 인터넷은 되는데 서버가 꺼져 있을 때도 오프라인으로 저장할 수 있다
                UiUtil.showServerDownDialog(MainActivity.this, () -> saveMileageOffline(vehicleId, mileage));
            }
        });
    }

    private void saveMileageOffline(int vehicleId, int mileage) {
        OfflineRepo.async(() -> {
            long id = OfflineRepo.queueMileage(this, vehicleId, mileage);
            return new Object[]{id, OfflineRepo.localStatus(this, vehicleId)};
        }, r -> {
            if (r == null) return;
            final long pendingId = (Long) r[0];
            VehicleStatusResponse s = (VehicleStatusResponse) r[1];
            if (s != null) showStatus(s);
            else updateSyncBanner();
            showUndoSnackbar(OfflineRepo.SAVED_OFFLINE, () -> undoPendingMileage(vehicleId, pendingId));
        });
    }

    /** 화면 아래 안내 + [입력 취소] 버튼 (몇 초 뒤 사라진다) */
    private void showUndoSnackbar(String message, Runnable undo) {
        Snackbar.make(findViewById(R.id.root), message, 6000)
                .setAction("입력 취소", v -> undo.run())
                .show();
    }

    // ---------- 마지막 입력 취소 ----------

    /**
     * 주행거리 창의 [마지막 입력 취소].
     * 아직 서버에 안 보낸 입력이 있으면 그것을, 없으면 서버의 마지막 기록을 지운다.
     */
    private void undoLastMileageFlow() {
        if (current == null) return;
        final int vehicleId = current.vehicleId;

        OfflineRepo.async(() -> OfflineRepo.latestWaitingMileage(this, vehicleId), pending -> {
            if (pending != null) {
                new MaterialAlertDialogBuilder(this)
                        .setTitle("마지막 입력 취소")
                        .setMessage("아직 서버에 보내지 않은 \"" + pending.summary + "\" 입력을 취소할까요?")
                        .setPositiveButton("입력 취소", (d, w) -> undoPendingMileage(vehicleId, pending.id))
                        .setNegativeButton("닫기", null)
                        .show();
                return;
            }
            if (!NetworkUtil.isOnline(this)) {
                UiUtil.showNetworkDialog(this, null);   // 서버의 기록을 지우려면 인터넷이 필요하다
                return;
            }
            confirmServerUndo(vehicleId);
        });
    }

    /** 서버의 마지막 기록을 확인시켜 주고 지운다 */
    private void confirmServerUndo(int vehicleId) {
        api.getMileageLogs(vehicleId, 1).enqueue(new Callback<List<MileageLogResponse>>() {
            @Override
            public void onResponse(@NonNull Call<List<MileageLogResponse>> call, @NonNull Response<List<MileageLogResponse>> response) {
                if (!response.isSuccessful() || response.body() == null || response.body().isEmpty()) {
                    Toast.makeText(MainActivity.this, "지울 주행거리 기록이 없어요.", Toast.LENGTH_SHORT).show();
                    return;
                }
                MileageLogResponse last = response.body().get(0);
                new MaterialAlertDialogBuilder(MainActivity.this)
                        .setTitle("마지막 입력 취소")
                        .setMessage(Format.dateFromUtc(last.recordedAt) + "에 입력한 " + Format.km(last.mileage)
                                + "를 지울까요?\n현재 주행거리는 그 전 기록으로 돌아가요.")
                        .setPositiveButton("지우기", (d, w) -> undoServerMileage(vehicleId, false))
                        .setNegativeButton("닫기", null)
                        .show();
            }

            @Override
            public void onFailure(@NonNull Call<List<MileageLogResponse>> call, @NonNull Throwable t) {
                Toast.makeText(MainActivity.this, ApiError.connectionFailed(), Toast.LENGTH_LONG).show();
            }
        });
    }

    /** @param fromSnackbar 방금 저장한 것을 바로 취소하는 경우 (확인 창 없이) */
    private void undoServerMileage(int vehicleId, boolean fromSnackbar) {
        swipe.setRefreshing(true);
        api.undoLastMileage(vehicleId).enqueue(new Callback<MileageUndoResponse>() {
            @Override
            public void onResponse(@NonNull Call<MileageUndoResponse> call, @NonNull Response<MileageUndoResponse> response) {
                if (response.code() == 401) { logoutExpired(); return; }
                if (!response.isSuccessful() || response.body() == null) {
                    swipe.setRefreshing(false);
                    Toast.makeText(MainActivity.this, ApiError.message(response), Toast.LENGTH_LONG).show();
                    return;
                }
                MileageUndoResponse r = response.body();
                Toast.makeText(MainActivity.this, Format.km(r.deletedMileage) + " 입력을 취소했어요. 현재 주행거리 "
                        + Format.km(r.currentMileage), Toast.LENGTH_LONG).show();
                loadStatus(vehicleId);
            }

            @Override
            public void onFailure(@NonNull Call<MileageUndoResponse> call, @NonNull Throwable t) {
                swipe.setRefreshing(false);
                Toast.makeText(MainActivity.this, ApiError.connectionFailed(), Toast.LENGTH_LONG).show();
            }
        });
    }

    /** 아직 안 보낸 주행거리 입력 취소 */
    private void undoPendingMileage(int vehicleId, long pendingId) {
        OfflineRepo.async(() -> {
            OfflineRepo.deletePending(this, pendingId);
            return OfflineRepo.localStatus(this, vehicleId);
        }, s -> {
            Toast.makeText(this, "입력을 취소했어요.", Toast.LENGTH_SHORT).show();
            if (offlineMode || !NetworkUtil.isOnline(this)) {
                if (s != null) showStatus(s);
                else updateSyncBanner();
            } else {
                loadStatus(vehicleId);   // 온라인이면 서버 상태 + 남은 대기 기록으로 다시
            }
        });
    }

    // =====================================================================
    // 로그아웃, 로컬 DB 주인 확인
    // =====================================================================

    private void confirmLogout() {
        OfflineRepo.async(() -> OfflineRepo.waitingCount(this) + OfflineRepo.failedCount(this), count -> {
            String message = count != null && count > 0
                    ? "아직 서버에 보내지 않은 기록 " + count + "건이 지워져요. 로그아웃하시겠습니까?"
                    : "로그아웃하시겠습니까?";
            new MaterialAlertDialogBuilder(this)
                    .setMessage(message)
                    .setPositiveButton("로그아웃", (d, w) -> {
                        SyncScheduler.cancel(this);
                        ReminderScheduler.cancel(this);
                        NotificationHelper.clear(this);
                        OfflineRepo.async(() -> {
                            OfflineRepo.clearAll(this);
                            return null;
                        }, x -> {
                            tokenStore.clear();
                            goToLogin();
                        });
                    })
                    .setNegativeButton("취소", null)
                    .show();
        });
    }

    /**
     * 다른 계정으로 로그인했으면 휴대폰에 남아 있는 이전 계정의 정보를 지운다.
     * (로그인이 만료돼서 같은 계정으로 다시 로그인한 경우에는 보낼 기록을 그대로 둔다)
     */
    private void checkLocalDbOwner() {
        SharedPreferences prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int owner = prefs.getInt(KEY_DB_USER, 0);
        int userId = tokenStore.getUserId();
        if (owner != userId) {
            OfflineRepo.async(() -> {
                OfflineRepo.clearAll(this);
                return null;
            }, null);
            SharedPreferences.Editor edit = prefs.edit().putInt(KEY_DB_USER, userId);
            if (owner != 0) {
                edit.putInt(KEY_VEHICLE, 0);          // 이전 계정이 고른 차량은 잊는다
                NotificationHelper.clear(this);       // 이전 계정의 알림 설정·기록도 지운다
            }
            edit.apply();
        }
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

    /** 토큰이 만료되었거나 서버의 키가 바뀐 경우 (보낼 기록은 남겨 둔다) */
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
