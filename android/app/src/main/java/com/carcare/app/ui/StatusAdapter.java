package com.carcare.app.ui;

import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.carcare.app.R;
import com.carcare.app.net.ApiModels.ItemStatusResponse;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.ArrayList;
import java.util.List;

/** 홈 화면의 소모품 상태 카드 목록 */
public class StatusAdapter extends RecyclerView.Adapter<StatusAdapter.Holder> {

    public interface OnItemClick {
        void onClick(ItemStatusResponse item);
    }

    private final List<ItemStatusResponse> items = new ArrayList<>();
    private final OnItemClick onItemClick;

    public StatusAdapter(OnItemClick onItemClick) {
        this.onItemClick = onItemClick;
    }

    public void submit(List<ItemStatusResponse> newItems) {
        items.clear();
        if (newItems != null) items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_status, parent, false);
        return new Holder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        ItemStatusResponse item = items.get(position);
        int color = Format.statusColor(item.status);

        h.name.setText(item.name);

        // 상태 표시 (둥근 색 배경)
        h.status.setText(item.overdue && "교체 필요".equals(item.status) ? "기한 지남" : item.status);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(40f);
        bg.setColor(color);
        h.status.setBackground(bg);

        if ("상태".equals(item.manageType)) {
            bindInspectionItem(h, item);
        } else {
            bindCycleItem(h, item, color);
        }

        h.itemView.setOnClickListener(v -> {
            if (onItemClick != null) onItemClick.onClick(item);
        });
    }

    /** 거리·기간으로 계산하는 소모품 */
    private void bindCycleItem(Holder h, ItemStatusResponse item, int color) {
        if (item.remainingPercent == null) {
            h.progress.setVisibility(View.GONE);
            h.detail.setText("마지막 교체 시점을 몰라서 계산할 수 없어요.");
            h.info.setText("정비 기록을 입력하면 남은 수명이 계산됩니다.");
            return;
        }

        int percent = (int) Math.round(item.remainingPercent);
        h.progress.setVisibility(View.VISIBLE);
        h.progress.setIndicatorColor(color);
        h.progress.setProgress(Math.max(0, Math.min(100, percent)));

        StringBuilder detail = new StringBuilder("남은 수명 ").append(Math.max(percent, 0)).append("%");
        String expected = Format.date(item.expectedDate);
        if (item.overdue) {
            detail.append(" · 교체 시기가 지났어요");
        } else if (expected != null) {
            detail.append(" · 예상 교체일 ").append(expected);
        }
        h.detail.setText(detail);

        StringBuilder info = new StringBuilder("마지막 교체 ");
        String last = Format.date(item.lastReplacedDate);
        if (last != null) info.append(last);
        if (item.lastReplacedKm != null) info.append(last != null ? " · " : "").append(Format.km(item.lastReplacedKm));
        info.append(cycleText(item));
        h.info.setText(info);
    }

    /** 점검 결과로 판단하는 소모품 (브레이크 패드, 타이어 등) */
    private void bindInspectionItem(Holder h, ItemStatusResponse item) {
        h.progress.setVisibility(View.GONE);

        String date = Format.date(item.lastInspectionDate);
        if (date == null) {
            h.detail.setText("아직 점검 기록이 없어요.");
        } else {
            h.detail.setText("마지막 점검 " + date + " · " + item.lastInspectionResult);
        }
        h.info.setText(item.replaceRule != null ? "교체 기준: " + item.replaceRule : "");
    }

    private static String cycleText(ItemStatusResponse item) {
        StringBuilder s = new StringBuilder();
        if (item.cycleKm != null) s.append(Format.km(item.cycleKm));
        if (item.cycleMonths != null) {
            if (s.length() > 0) s.append(" / ");
            s.append(item.cycleMonths).append("개월");
        }
        return s.length() == 0 ? "" : "\n교체 주기 " + s;
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView name, status, detail, info;
        final LinearProgressIndicator progress;

        Holder(@NonNull View v) {
            super(v);
            name = v.findViewById(R.id.nameText);
            status = v.findViewById(R.id.statusText);
            detail = v.findViewById(R.id.detailText);
            info = v.findViewById(R.id.infoText);
            progress = v.findViewById(R.id.progress);
        }
    }
}
