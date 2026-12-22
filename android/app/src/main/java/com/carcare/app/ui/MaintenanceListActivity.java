package com.carcare.app.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.carcare.app.R;
import com.carcare.app.net.ApiClient;
import com.carcare.app.net.ApiError;
import com.carcare.app.net.ApiModels.ItemStatusResponse;
import com.carcare.app.net.ApiModels.MaintenanceResponse;
import com.carcare.app.net.ApiModels.VehicleStatusResponse;
import com.carcare.app.net.CarCareApi;
import com.carcare.app.net.NetworkUtil;
import com.google.android.material.appbar.MaterialToolbar;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * 정비 기록 목록 (보고서 화면 UI 설계: 정비 기록 목록).
 * 최신순으로 보여주고, 소모품·기간으로 거를 수 있다. 기록을 누르면 수정 화면.
 */
public class MaintenanceListActivity extends AppCompatActivity {

    private static final String EXTRA_VEHICLE_ID = "vehicleId";
    private static final String EXTRA_NICKNAME = "nickname";

    public static Intent intent(Context context, int vehicleId, String nickname) {
        return new Intent(context, MaintenanceListActivity.class)
                .putExtra(EXTRA_VEHICLE_ID, vehicleId)
                .putExtra(EXTRA_NICKNAME, nickname);
    }

    /** 기간 필터: 표시 이름, 몇 개월 전부터 (0 = 전체) */
    private static final String[] PERIOD_NAMES = {"전체 기간", "최근 3개월", "최근 6개월", "최근 1년"};
    private static final int[] PERIOD_MONTHS = {0, 3, 6, 12};

    private CarCareApi api;
    private int vehicleId;
    private int currentMileage;

    private SwipeRefreshLayout swipe;
    private Spinner consumableSpinner, periodSpinner;
    private TextView emptyText;
    private MaintenanceAdapter adapter;

    /** 소모품 필터 목록: 0번은 "전체 소모품"(null) */
    private final List<Integer> consumableIds = new ArrayList<>();

    private final ActivityResultLauncher<Intent> editLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    setResult(RESULT_OK);   // 홈 화면도 다시 불러오게
                    loadLogs();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_maintenance_list);
        UiUtil.applySystemBarInsets(findViewById(R.id.root));

        api = ApiClient.get(this);
        vehicleId = getIntent().getIntExtra(EXTRA_VEHICLE_ID, 0);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setSubtitle(getIntent().getStringExtra(EXTRA_NICKNAME));
        toolbar.setNavigationOnClickListener(v -> finish());

        swipe = findViewById(R.id.swipe);
        consumableSpinner = findViewById(R.id.consumableSpinner);
        periodSpinner = findViewById(R.id.periodSpinner);
        emptyText = findViewById(R.id.emptyText);

        RecyclerView list = findViewById(R.id.logList);
        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new MaintenanceAdapter(log ->
                editLauncher.launch(MaintenanceEditActivity.forEdit(this, vehicleId, currentMileage, log.logId)));
        list.setAdapter(adapter);

        findViewById(R.id.addButton).setOnClickListener(v ->
                editLauncher.launch(MaintenanceEditActivity.forNew(this, vehicleId, currentMileage, 0)));
        swipe.setOnRefreshListener(this::loadLogs);

        ArrayAdapter<String> periodAdapter =
                new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, PERIOD_NAMES);
        periodAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        periodSpinner.setAdapter(periodAdapter);

        AdapterView.OnItemSelectedListener reload = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                loadLogs();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        };
        periodSpinner.setOnItemSelectedListener(reload);
        consumableSpinner.setOnItemSelectedListener(reload);

        loadConsumableFilter();
    }

    /** 소모품 필터 목록을 이 차량의 소모품으로 채운다 */
    private void loadConsumableFilter() {
        consumableIds.clear();
        consumableIds.add(null);
        List<String> names = new ArrayList<>();
        names.add("전체 소모품");

        if (!NetworkUtil.isOnline(this)) {
            setConsumableAdapter(names);
            return;
        }

        api.getStatus(vehicleId).enqueue(new Callback<VehicleStatusResponse>() {
            @Override
            public void onResponse(@NonNull Call<VehicleStatusResponse> call, @NonNull Response<VehicleStatusResponse> response) {
                if (response.isSuccessful() && response.body() != null && response.body().items != null) {
                    currentMileage = response.body().currentMileage;
                    List<ItemStatusResponse> items = new ArrayList<>(response.body().items);
                    items.sort((a, b) -> Integer.compare(a.consumableId, b.consumableId));
                    for (ItemStatusResponse i : items) {
                        consumableIds.add(i.consumableId);
                        names.add(i.name);
                    }
                }
                setConsumableAdapter(names);
            }

            @Override
            public void onFailure(@NonNull Call<VehicleStatusResponse> call, @NonNull Throwable t) {
                setConsumableAdapter(names);
            }
        });
    }

    private void setConsumableAdapter(List<String> names) {
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, names);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        consumableSpinner.setAdapter(a);   // 선택 이벤트가 불리면서 loadLogs()가 실행된다
    }

    private void loadLogs() {
        if (!NetworkUtil.isOnline(this)) {
            swipe.setRefreshing(false);
            emptyText.setText("인터넷에 연결되어 있지 않습니다.");
            emptyText.setVisibility(View.VISIBLE);
            return;
        }

        int cPos = Math.max(consumableSpinner.getSelectedItemPosition(), 0);
        Integer consumableId = cPos < consumableIds.size() ? consumableIds.get(cPos) : null;

        int pPos = Math.max(periodSpinner.getSelectedItemPosition(), 0);
        String from = PERIOD_MONTHS[pPos] == 0 ? null : LocalDate.now().minusMonths(PERIOD_MONTHS[pPos]).toString();

        swipe.setRefreshing(true);
        api.getMaintenanceLogs(vehicleId, consumableId, from, null).enqueue(new Callback<List<MaintenanceResponse>>() {
            @Override
            public void onResponse(@NonNull Call<List<MaintenanceResponse>> call, @NonNull Response<List<MaintenanceResponse>> response) {
                swipe.setRefreshing(false);
                if (!response.isSuccessful()) {
                    adapter.submit(null);
                    emptyText.setText(ApiError.message(response));
                    emptyText.setVisibility(View.VISIBLE);
                    return;
                }
                List<MaintenanceResponse> logs = response.body();
                adapter.submit(logs);
                emptyText.setText("정비 기록이 없어요. [기록 추가]로 입력해 보세요.");
                emptyText.setVisibility(logs == null || logs.isEmpty() ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onFailure(@NonNull Call<List<MaintenanceResponse>> call, @NonNull Throwable t) {
                swipe.setRefreshing(false);
                emptyText.setText(ApiError.connectionFailed());
                emptyText.setVisibility(View.VISIBLE);
            }
        });
    }
}
