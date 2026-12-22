package com.carcare.app.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.carcare.app.R;
import com.carcare.app.net.ApiModels.MaintenanceItemResponse;
import com.carcare.app.net.ApiModels.MaintenanceResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 정비 기록 목록 (정비 기록 화면, 소모품 상세 화면에서 같이 쓴다) */
public class MaintenanceAdapter extends RecyclerView.Adapter<MaintenanceAdapter.Holder> {

    public interface OnClick {
        void onClick(MaintenanceResponse log);
    }

    private final List<MaintenanceResponse> logs = new ArrayList<>();
    private final OnClick onClick;

    public MaintenanceAdapter(OnClick onClick) {
        this.onClick = onClick;
    }

    public void submit(List<MaintenanceResponse> newLogs) {
        logs.clear();
        if (newLogs != null) logs.addAll(newLogs);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_maintenance, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        MaintenanceResponse log = logs.get(position);
        h.title.setText(titleOf(log));
        h.items.setText(itemsOf(log));
        h.extra.setText(extraOf(log));
        h.extra.setVisibility(h.extra.getText().length() == 0 ? View.GONE : View.VISIBLE);
        h.itemView.setOnClickListener(v -> {
            if (onClick != null) onClick.onClick(log);
        });
    }

    @Override
    public int getItemCount() {
        return logs.size();
    }

    /** "2026년 12월 20일 · 52,800 km · 70,000원" */
    public static String titleOf(MaintenanceResponse log) {
        String s = Format.date(log.date) + " · " + Format.km(log.mileage);
        if (log.cost != null) s += " · " + String.format(Locale.KOREA, "%,d원", log.cost);
        return s;
    }

    /** "엔진오일 + 오일필터, 에어컨 필터" */
    public static String itemsOf(MaintenanceResponse log) {
        List<String> names = new ArrayList<>();
        if (log.items != null) for (MaintenanceItemResponse i : log.items) names.add(i.name);
        return android.text.TextUtils.join(", ", names);
    }

    /** "양산 카센터 · 합성유" */
    public static String extraOf(MaintenanceResponse log) {
        List<String> parts = new ArrayList<>();
        if (log.shopName != null) parts.add(log.shopName);
        if (log.memo != null) parts.add(log.memo);
        return android.text.TextUtils.join(" · ", parts);
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView title, items, extra;

        Holder(@NonNull View v) {
            super(v);
            title = v.findViewById(R.id.titleText);
            items = v.findViewById(R.id.itemsText);
            extra = v.findViewById(R.id.extraText);
        }
    }
}
