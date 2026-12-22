package com.carcare.app.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.carcare.app.R;
import com.carcare.app.data.OfflineRepo;
import com.carcare.app.net.ApiClient;
import com.carcare.app.net.ApiError;
import com.carcare.app.net.ApiModels.ConsumableCost;
import com.carcare.app.net.ApiModels.StatsResponse;
import com.carcare.app.net.CarCareApi;
import com.carcare.app.net.NetworkUtil;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * 정비 비용 통계 화면 (기획서: 정비 비용 통계, 보고서 Usecase "통계 조회").
 * 기간별 총 비용·정비 횟수·월평균, 월별 막대그래프, 소모품별 비용.
 * 인터넷이 없으면 마지막으로 받은 통계를 보여준다.
 */
public class StatsActivity extends AppCompatActivity {

    private static final String EXTRA_VEHICLE_ID = "vehicleId";
    private static final String EXTRA_NICKNAME = "nickname";

    private static final int[] PERIODS = {3, 6, 12, 24};
    private static final String[] PERIOD_NAMES = {"최근 3개월", "최근 6개월", "최근 1년", "최근 2년"};
    private static final int DEFAULT_PERIOD_INDEX = 2;   // 1년

    public static Intent intent(Context context, int vehicleId, String nickname) {
        return new Intent(context, StatsActivity.class)
                .putExtra(EXTRA_VEHICLE_ID, vehicleId)
                .putExtra(EXTRA_NICKNAME, nickname);
    }

    private CarCareApi api;
    private int vehicleId;
    private int months = PERIODS[DEFAULT_PERIOD_INDEX];

    private SwipeRefreshLayout swipe;
    private TextView noticeText, totalText, countText, avgCostText, avgKmText, selectedText, consumableEmpty;
    private MonthlyBarChartView chart;
    private LinearLayout consumableContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_stats);
        UiUtil.applySystemBarInsets(findViewById(R.id.root));

        api = ApiClient.get(this);
        vehicleId = getIntent().getIntExtra(EXTRA_VEHICLE_ID, 0);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setSubtitle(getIntent().getStringExtra(EXTRA_NICKNAME));
        toolbar.setNavigationOnClickListener(v -> finish());

        swipe = findViewById(R.id.swipe);
        noticeText = findViewById(R.id.noticeText);
        totalText = findViewById(R.id.totalText);
        countText = findViewById(R.id.countText);
        avgCostText = findViewById(R.id.avgCostText);
        avgKmText = findViewById(R.id.avgKmText);
        selectedText = findViewById(R.id.selectedText);
        consumableEmpty = findViewById(R.id.consumableEmpty);
        chart = findViewById(R.id.chart);
        consumableContainer = findViewById(R.id.consumableContainer);

        chart.setOnBarSelected(m -> selectedText.setText(m == null
                ? "막대를 누르면 그 달의 금액이 보여요."
                : monthName(m.month) + " 정비 비용 " + Format.won(m.total)));

        Spinner periodSpinner = findViewById(R.id.periodSpinner);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, PERIOD_NAMES);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        periodSpinner.setAdapter(adapter);
        periodSpinner.setSelection(DEFAULT_PERIOD_INDEX, false);
        periodSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (PERIODS[position] == months) return;
                months = PERIODS[position];
                load();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });

        swipe.setOnRefreshListener(this::load);
        load();
    }

    // =====================================================================
    // 불러오기 (서버 → 실패하면 보관한 통계)
    // =====================================================================

    private String cacheKey() {
        return "stats_" + vehicleId + "_" + months;
    }

    private void load() {
        if (!NetworkUtil.isOnline(this)) {
            loadCached("오프라인이에요. 마지막으로 불러온 통계를 보여드려요.");
            return;
        }

        swipe.setRefreshing(true);
        final int requested = months;
        api.getStats(vehicleId, requested).enqueue(new Callback<StatsResponse>() {
            @Override
            public void onResponse(@NonNull Call<StatsResponse> call, @NonNull Response<StatsResponse> response) {
                swipe.setRefreshing(false);
                if (requested != months) return;   // 그사이 기간을 바꿨으면 무시
                if (!response.isSuccessful() || response.body() == null) {
                    loadCached(ApiError.message(response));
                    return;
                }
                final StatsResponse stats = response.body();
                final String key = cacheKey();
                OfflineRepo.async(() -> {
                    OfflineRepo.saveCache(StatsActivity.this, key, stats);
                    return null;
                }, null);

                // 아직 서버에 안 보낸 정비 기록이 있으면 알려준다
                OfflineRepo.async(() -> OfflineRepo.waitingCount(StatsActivity.this), waiting -> {
                    if (waiting != null && waiting > 0) {
                        showNotice("아직 서버에 보내지 않은 기록 " + waiting + "건은 동기화된 뒤에 통계에 들어가요.");
                    } else {
                        noticeText.setVisibility(View.GONE);
                    }
                });
                bind(stats);
            }

            @Override
            public void onFailure(@NonNull Call<StatsResponse> call, @NonNull Throwable t) {
                swipe.setRefreshing(false);
                if (requested != months) return;
                loadCached(ApiError.connectionFailed() + " 마지막으로 불러온 통계를 보여드려요.");
            }
        });
    }

    private void loadCached(String notice) {
        swipe.setRefreshing(false);
        final String key = cacheKey();
        OfflineRepo.async(() -> new Object[]{
                OfflineRepo.cached(this, key, StatsResponse.class),
                OfflineRepo.cacheTime(this, key)
        }, r -> {
            StatsResponse stats = r == null ? null : (StatsResponse) r[0];
            if (stats == null) {
                showNotice("이 기간의 통계를 불러온 적이 없어요. 인터넷에 연결된 상태에서 열어 주세요.");
                bind(null);
                return;
            }
            showNotice(notice + " (" + Format.dateTime((Long) r[1]) + " 기준)");
            bind(stats);
        });
    }

    private void showNotice(String text) {
        noticeText.setText(text);
        noticeText.setVisibility(View.VISIBLE);
    }

    // =====================================================================
    // 화면 채우기
    // =====================================================================

    private void bind(StatsResponse s) {
        if (s == null) {
            totalText.setText("-");
            countText.setText("-");
            avgCostText.setText("-");
            avgKmText.setText("-");
            chart.setData(null);
            consumableContainer.removeAllViews();
            consumableEmpty.setVisibility(View.VISIBLE);
            return;
        }

        totalText.setText(Format.won(s.totalCost));
        countText.setText(s.logCount + "회");
        avgCostText.setText(Format.won(Math.round(s.totalCost / (double) months)));
        avgKmText.setText(s.monthlyAvgKm != null ? Format.km(s.monthlyAvgKm) : "계산 전");

        chart.setData(s.byMonth);
        selectedText.setText(s.totalCost > 0
                ? "막대를 누르면 그 달의 금액이 보여요."
                : "이 기간에 비용을 입력한 정비 기록이 없어요.");

        // 소모품별 비용: 가장 많이 쓴 소모품 대비 비율 막대
        consumableContainer.removeAllViews();
        boolean empty = s.byConsumable == null || s.byConsumable.isEmpty();
        consumableEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) return;

        int max = 0;
        for (ConsumableCost c : s.byConsumable) max = Math.max(max, c.total);

        LayoutInflater inflater = LayoutInflater.from(this);
        for (ConsumableCost c : s.byConsumable) {
            View row = inflater.inflate(R.layout.item_consumable_cost, consumableContainer, false);
            ((TextView) row.findViewById(R.id.nameText)).setText(c.name);

            int percent = s.totalCost > 0 ? (int) Math.round(c.total * 100.0 / s.totalCost) : 0;
            ((TextView) row.findViewById(R.id.amountText)).setText(Format.won(c.total) + " (" + percent + "%)");

            LinearProgressIndicator bar = row.findViewById(R.id.ratioBar);
            bar.setMax(100);
            bar.setProgress(max > 0 ? Math.max(1, Math.round(c.total * 100f / max)) : 0);
            consumableContainer.addView(row);
        }
    }

    /** "2026-08" → "2026년 8월" */
    private static String monthName(String month) {
        try {
            return month.substring(0, 4) + "년 " + Integer.parseInt(month.substring(5, 7)) + "월";
        } catch (Exception e) {
            return month;
        }
    }
}
