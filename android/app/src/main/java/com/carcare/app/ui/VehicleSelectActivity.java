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

import com.carcare.app.MainActivity;
import com.carcare.app.R;
import com.carcare.app.data.TokenStore;
import com.carcare.app.net.ApiClient;
import com.carcare.app.net.ApiError;
import com.carcare.app.net.ApiModels.VehicleResponse;
import com.carcare.app.net.CarCareApi;
import com.google.android.material.appbar.MaterialToolbar;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * 차량 선택 화면 - 로그인 직후에 나온다.
 * 차량을 누르면 그 차량으로 홈 화면(MainActivity)을 연다.
 * 차량이 없으면 [새 차량 등록]으로 등록하고, 등록한 차량으로 바로 홈 화면을 연다.
 * (앱을 다시 켤 때는 로그인이 유지되어 있으므로 마지막에 고른 차량으로 홈 화면이 바로 열린다)
 */
public class VehicleSelectActivity extends AppCompatActivity {

    /** 홈 화면과 같은 저장소 (마지막에 고른 차량 표시용) */
    private static final String PREFS = "carcare_ui";
    private static final String KEY_VEHICLE = "selectedVehicleId";

    private TokenStore tokenStore;
    private CarCareApi api;
    private SwipeRefreshLayout swipe;
    private TextView emptyText;
    private final List<VehicleResponse> vehicles = new ArrayList<>();
    private final Adapter adapter = new Adapter();
    private int lastSelectedId;

    private final ActivityResultLauncher<Intent> registerLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK && r.getData() != null) {
                    int id = r.getData().getIntExtra(VehicleRegisterActivity.EXTRA_VEHICLE_ID, 0);
                    if (id > 0) {
                        openHome(id);   // 방금 등록한 차량으로 바로 시작
                        return;
                    }
                }
                load();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        tokenStore = new TokenStore(this);
        if (!tokenStore.isLoggedIn()) {
            goToLogin();
            return;
        }

        setContentView(R.layout.activity_vehicle_select);
        UiUtil.applySystemBarInsets(findViewById(R.id.root));

        api = ApiClient.get(this);
        lastSelectedId = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_VEHICLE, 0);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setSubtitle(tokenStore.getName() + "님, 반가워요");

        swipe = findViewById(R.id.swipe);
        emptyText = findViewById(R.id.emptyText);

        RecyclerView list = findViewById(R.id.vehicleList);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);

        swipe.setOnRefreshListener(this::load);
        findViewById(R.id.addButton).setOnClickListener(v ->
                registerLauncher.launch(new Intent(this, VehicleRegisterActivity.class)));

        load();
    }

    private void load() {
        swipe.setRefreshing(true);
        api.getVehicles().enqueue(new Callback<List<VehicleResponse>>() {
            @Override
            public void onResponse(@NonNull Call<List<VehicleResponse>> call, @NonNull Response<List<VehicleResponse>> response) {
                swipe.setRefreshing(false);
                if (response.code() == 401) {
                    Toast.makeText(VehicleSelectActivity.this, "로그인이 만료되었습니다. 다시 로그인해 주세요.", Toast.LENGTH_LONG).show();
                    tokenStore.clear();
                    goToLogin();
                    return;
                }
                if (!response.isSuccessful() || response.body() == null) {
                    showEmpty(ApiError.message(response));
                    return;
                }
                vehicles.clear();
                vehicles.addAll(response.body());
                adapter.notifyDataSetChanged();
                if (vehicles.isEmpty()) {
                    showEmpty("등록된 차량이 없어요.\n아래 [새 차량 등록]으로 첫 차량을 등록해 주세요.");
                } else {
                    emptyText.setVisibility(View.GONE);
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<VehicleResponse>> call, @NonNull Throwable t) {
                swipe.setRefreshing(false);
                // 서버에 연결할 수 없어도 홈 화면은 보관한 정보로 열 수 있다
                showEmpty(ApiError.connectionFailed() + "\n아래로 당겨 다시 시도하거나, 마지막 차량으로 계속할 수 있어요.");
                if (lastSelectedId > 0) {
                    emptyText.setOnClickListener(v -> openHome(lastSelectedId));
                    emptyText.append("\n\n[여기를 눌러 마지막 차량으로 계속]");
                }
            }
        });
    }

    private void showEmpty(String message) {
        vehicles.clear();
        adapter.notifyDataSetChanged();
        emptyText.setOnClickListener(null);
        emptyText.setText(message);
        emptyText.setVisibility(View.VISIBLE);
    }

    /** 고른 차량으로 홈 화면을 열고, 이 화면은 닫는다 (뒤로 가기로 돌아오지 않게) */
    private void openHome(int vehicleId) {
        Intent intent = new Intent(this, MainActivity.class)
                .putExtra(MainActivity.EXTRA_VEHICLE_ID, vehicleId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void goToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    // =====================================================================
    // 목록
    // =====================================================================

    private class Adapter extends RecyclerView.Adapter<Adapter.Holder> {

        class Holder extends RecyclerView.ViewHolder {
            final View card;
            final TextView nickname, info, mileage, lastUsed;

            Holder(View v) {
                super(v);
                card = v.findViewById(R.id.card);
                nickname = v.findViewById(R.id.nicknameText);
                info = v.findViewById(R.id.infoText);
                mileage = v.findViewById(R.id.mileageText);
                lastUsed = v.findViewById(R.id.lastUsedText);
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_vehicle_select, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            VehicleResponse v = vehicles.get(position);
            h.nickname.setText(v.nickname);
            h.info.setText(v.model + " · " + v.year + "년식 · " + v.fuelType);
            h.mileage.setText("현재 " + Format.km(v.currentMileage));
            h.lastUsed.setVisibility(v.vehicleId == lastSelectedId ? View.VISIBLE : View.GONE);
            h.card.setOnClickListener(x -> openHome(v.vehicleId));
        }

        @Override
        public int getItemCount() {
            return vehicles.size();
        }
    }
}
