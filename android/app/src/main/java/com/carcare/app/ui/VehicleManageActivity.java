package com.carcare.app.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.carcare.app.R;
import com.carcare.app.data.OfflineRepo;
import com.carcare.app.net.ApiClient;
import com.carcare.app.net.ApiError;
import com.carcare.app.net.ApiModels.VehicleResponse;
import com.carcare.app.net.CarCareApi;
import com.carcare.app.net.NetworkUtil;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * 차량 관리 화면 (보고서 Usecase: 차량 등록 / 차량 삭제).
 * 내 차량 목록을 보여주고, [차량 추가]로 차량 등록 화면을 열고, [삭제]로 차량을 지운다.
 * 차량을 누르거나 [이 차 관리]를 누르면 그 차량으로 홈 화면에 돌아간다 (관리할 차량 바꾸기).
 * 추가·삭제는 서버의 기록을 바꾸므로 인터넷이 필요하다.
 * 무언가 바뀌었으면 RESULT_OK로 돌아가서 홈 화면이 다시 불러오게 한다.
 */
public class VehicleManageActivity extends AppCompatActivity {

    /** 홈 화면에서 지금 관리 중인 차량 (목록에 "관리 중" 표시) */
    public static final String EXTRA_CURRENT_VEHICLE_ID = "currentVehicleId";

    public static Intent intent(Context context, int currentVehicleId) {
        return new Intent(context, VehicleManageActivity.class)
                .putExtra(EXTRA_CURRENT_VEHICLE_ID, currentVehicleId);
    }

    private int currentVehicleId;

    private CarCareApi api;
    private SwipeRefreshLayout swipe;
    private TextView noticeText, emptyText;
    private MaterialButton addButton;
    private final List<VehicleResponse> vehicles = new ArrayList<>();
    private final VehicleAdapter adapter = new VehicleAdapter();

    /** 홈 화면에 돌려줄 결과 (새로 추가한 차량이 있으면 그 번호) */
    private Intent result = null;

    private final ActivityResultLauncher<Intent> registerLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK) {
                    // 새 차량을 홈 화면에서 바로 선택하도록 번호를 넘긴다
                    result = r.getData() != null ? r.getData() : new Intent();
                    setResult(RESULT_OK, result);
                    load();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_vehicle_manage);
        UiUtil.applySystemBarInsets(findViewById(R.id.root));

        api = ApiClient.get(this);
        currentVehicleId = getIntent().getIntExtra(EXTRA_CURRENT_VEHICLE_ID, 0);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        swipe = findViewById(R.id.swipe);
        noticeText = findViewById(R.id.noticeText);
        emptyText = findViewById(R.id.emptyText);
        addButton = findViewById(R.id.addButton);

        RecyclerView list = findViewById(R.id.vehicleList);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);

        swipe.setOnRefreshListener(this::load);
        addButton.setOnClickListener(v -> {
            if (!NetworkUtil.isOnline(this)) {
                UiUtil.showNetworkDialog(this, null);   // 차량 등록은 인터넷이 필요하다
                return;
            }
            registerLauncher.launch(new Intent(this, VehicleRegisterActivity.class));
        });

        load();
    }

    // =====================================================================
    // 목록 불러오기
    // =====================================================================

    private void load() {
        if (!NetworkUtil.isOnline(this)) {
            loadCached("오프라인이에요. 차량 추가·삭제는 인터넷에 연결된 뒤에 할 수 있어요.");
            return;
        }
        swipe.setRefreshing(true);
        api.getVehicles().enqueue(new Callback<List<VehicleResponse>>() {
            @Override
            public void onResponse(@NonNull Call<List<VehicleResponse>> call, @NonNull Response<List<VehicleResponse>> response) {
                swipe.setRefreshing(false);
                if (!response.isSuccessful() || response.body() == null) {
                    loadCached(ApiError.message(response));
                    return;
                }
                noticeText.setVisibility(View.GONE);
                final List<VehicleResponse> list = response.body();
                OfflineRepo.async(() -> {
                    OfflineRepo.saveCache(VehicleManageActivity.this, OfflineRepo.KEY_VEHICLES, list);
                    return null;
                }, null);
                show(list);
            }

            @Override
            public void onFailure(@NonNull Call<List<VehicleResponse>> call, @NonNull Throwable t) {
                swipe.setRefreshing(false);
                loadCached(ApiError.connectionFailed());
            }
        });
    }

    private void loadCached(String notice) {
        swipe.setRefreshing(false);
        noticeText.setText(notice);
        noticeText.setVisibility(View.VISIBLE);
        OfflineRepo.async(() -> OfflineRepo.cachedVehicles(this), this::show);
    }

    private void show(List<VehicleResponse> list) {
        vehicles.clear();
        if (list != null) vehicles.addAll(list);
        adapter.notifyDataSetChanged();
        emptyText.setVisibility(vehicles.isEmpty() ? View.VISIBLE : View.GONE);
    }

    // =====================================================================
    // 관리할 차량 바꾸기
    // =====================================================================

    /** 고른 차량 번호를 홈 화면에 돌려주고 닫는다 (오프라인이어도 보관한 정보로 열린다) */
    private void selectVehicle(VehicleResponse v) {
        Intent data = result != null ? result : new Intent();
        data.putExtra(VehicleRegisterActivity.EXTRA_VEHICLE_ID, v.vehicleId);
        setResult(RESULT_OK, data);
        if (v.vehicleId != currentVehicleId) {
            Toast.makeText(this, "'" + v.nickname + "' 차량을 관리해요.", Toast.LENGTH_SHORT).show();
        }
        finish();
    }

    // =====================================================================
    // 삭제
    // =====================================================================

    private void confirmDelete(VehicleResponse v) {
        if (!NetworkUtil.isOnline(this)) {
            UiUtil.showNetworkDialog(this, null);
            return;
        }
        // 안 보낸 오프라인 기록이 있으면 함께 알려준다
        OfflineRepo.async(() -> OfflineRepo.pendingCountFor(this, v.vehicleId), pending -> {
            String message = "'" + v.nickname + "' 차량을 삭제할까요?\n\n"
                    + "이 차량의 소모품 상태, 정비 기록, 주행거리 기록이 모두 지워지고 되돌릴 수 없어요.";
            if (pending != null && pending > 0) {
                message += "\n\n아직 서버에 보내지 않은 기록 " + pending + "건도 함께 지워져요.";
            }
            new MaterialAlertDialogBuilder(this)
                    .setTitle("차량 삭제")
                    .setMessage(message)
                    .setPositiveButton("삭제", (d, w) -> delete(v))
                    .setNegativeButton("취소", null)
                    .show();
        });
    }

    private void delete(VehicleResponse v) {
        swipe.setRefreshing(true);
        api.deleteVehicle(v.vehicleId).enqueue(new Callback<Void>() {
            @Override
            public void onResponse(@NonNull Call<Void> call, @NonNull Response<Void> response) {
                // 404: 이미 다른 곳에서 지운 차량 → 지운 것으로 본다
                if (!response.isSuccessful() && response.code() != 404) {
                    swipe.setRefreshing(false);
                    Toast.makeText(VehicleManageActivity.this, ApiError.message(response), Toast.LENGTH_LONG).show();
                    return;
                }
                OfflineRepo.async(() -> {
                    OfflineRepo.forgetVehicle(VehicleManageActivity.this, v.vehicleId);
                    return null;
                }, x -> {
                    Toast.makeText(VehicleManageActivity.this, "'" + v.nickname + "' 차량을 삭제했어요.", Toast.LENGTH_SHORT).show();
                    if (result == null) {
                        result = new Intent();
                        setResult(RESULT_OK, result);
                    }
                    if (v.vehicleId == currentVehicleId) currentVehicleId = 0;
                    load();
                });
            }

            @Override
            public void onFailure(@NonNull Call<Void> call, @NonNull Throwable t) {
                swipe.setRefreshing(false);
                Toast.makeText(VehicleManageActivity.this, ApiError.connectionFailed(), Toast.LENGTH_LONG).show();
            }
        });
    }

    // =====================================================================
    // 목록 어댑터
    // =====================================================================

    private class VehicleAdapter extends RecyclerView.Adapter<VehicleAdapter.Holder> {

        class Holder extends RecyclerView.ViewHolder {
            final View card;
            final TextView nickname, info, mileage, currentBadge;
            final MaterialButton select, delete;

            Holder(View v) {
                super(v);
                card = v.findViewById(R.id.card);
                currentBadge = v.findViewById(R.id.currentText);
                select = v.findViewById(R.id.selectButton);
                nickname = v.findViewById(R.id.nicknameText);
                info = v.findViewById(R.id.infoText);
                mileage = v.findViewById(R.id.mileageText);
                delete = v.findViewById(R.id.deleteButton);
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_vehicle_manage, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            VehicleResponse v = vehicles.get(position);
            h.nickname.setText(v.nickname);
            h.info.setText(v.model + " · " + v.year + "년식 · " + v.fuelType);
            h.mileage.setText("현재 " + Format.km(v.currentMileage) + " · 소모품 " + v.itemCount + "개");
            boolean isCurrent = v.vehicleId == currentVehicleId;
            h.currentBadge.setVisibility(isCurrent ? View.VISIBLE : View.GONE);
            h.select.setVisibility(isCurrent ? View.GONE : View.VISIBLE);   // 지금 차량은 버튼 대신 "관리 중"
            h.select.setOnClickListener(x -> selectVehicle(v));
            h.card.setOnClickListener(x -> selectVehicle(v));
            h.delete.setOnClickListener(x -> confirmDelete(v));
        }

        @Override
        public int getItemCount() {
            return vehicles.size();
        }
    }
}
