package com.carcare.app.ui;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.carcare.app.R;
import com.carcare.app.net.ApiModels.MonthlyCost;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 월별 정비 비용 막대그래프 (라이브러리 없이 직접 그린다).
 *  - 막대는 아래에서 위로, 윗부분만 4dp 둥글게, 폭은 최대 24dp
 *  - 금액은 가장 큰 달에만 표시하고, 막대를 누르면 그 달 금액을 표시한다
 *  - 글자는 글자 색(회색)으로, 막대만 파란색
 */
public class MonthlyBarChartView extends View {

    /** 막대를 눌렀을 때 알려준다 (화면 아래 안내 문장용) */
    public interface OnBarSelected {
        void onSelected(MonthlyCost month);
    }

    private final List<MonthlyCost> data = new ArrayList<>();
    private int selected = -1;
    private OnBarSelected listener;

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int barColor, selectedColor;
    private final float dp;

    public MonthlyBarChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        barColor = ContextCompat.getColor(context, R.color.chart_bar);
        selectedColor = ContextCompat.getColor(context, R.color.chart_bar_selected);

        // 테마의 보조 글자 색 (밝은/어두운 화면 모두 맞게)
        TypedArray a = context.obtainStyledAttributes(new int[]{android.R.attr.textColorSecondary});
        int textColor = a.getColor(0, 0xFF666666);
        a.recycle();

        basePaint.setColor(textColor);
        basePaint.setAlpha(90);
        basePaint.setStrokeWidth(1 * dp);

        labelPaint.setColor(textColor);
        labelPaint.setTextSize(11 * getResources().getDisplayMetrics().scaledDensity);
        labelPaint.setTextAlign(Paint.Align.CENTER);

        valuePaint.setColor(textColor);
        valuePaint.setTextSize(11 * getResources().getDisplayMetrics().scaledDensity);
        valuePaint.setTextAlign(Paint.Align.CENTER);
        valuePaint.setFakeBoldText(true);
    }

    public void setData(List<MonthlyCost> months) {
        data.clear();
        if (months != null) data.addAll(months);
        selected = -1;
        invalidate();
    }

    public void setOnBarSelected(OnBarSelected listener) {
        this.listener = listener;
    }

    // =====================================================================
    // 그리기
    // =====================================================================

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (data.isEmpty()) return;

        float left = getPaddingLeft(), right = getWidth() - getPaddingRight();
        float top = getPaddingTop() + 18 * dp;                       // 금액 글자 자리
        float labelHeight = 18 * dp;
        float baseline = getHeight() - getPaddingBottom() - labelHeight;
        float slot = (right - left) / data.size();
        float barWidth = Math.min(24 * dp, slot * 0.6f);
        float radius = Math.min(4 * dp, barWidth / 2);

        int max = 0, maxIndex = -1;
        for (int i = 0; i < data.size(); i++) {
            if (data.get(i).total > max) { max = data.get(i).total; maxIndex = i; }
        }

        // 달 이름: 12개 이하면 모두, 더 많으면 3개월마다
        int labelEvery = data.size() <= 12 ? 1 : 3;

        for (int i = 0; i < data.size(); i++) {
            MonthlyCost m = data.get(i);
            float cx = left + slot * i + slot / 2;

            if (m.total > 0 && max > 0) {
                float h = Math.max(2 * dp, (baseline - top) * m.total / max);
                barPaint.setColor(i == selected ? selectedColor : barColor);
                canvas.drawPath(topRoundedBar(cx - barWidth / 2, baseline - h, cx + barWidth / 2, baseline, radius), barPaint);
            }

            // 금액: 가장 큰 달과 누른 달만
            if ((i == maxIndex && selected < 0) || i == selected) {
                float h = max > 0 ? (baseline - top) * m.total / max : 0;
                canvas.drawText(shortWon(m.total), cx, baseline - h - 6 * dp, valuePaint);
            }

            if (i % labelEvery == 0 || i == data.size() - 1) {
                canvas.drawText(monthLabel(m.month, i), cx, baseline + 14 * dp, labelPaint);
            }
        }

        canvas.drawLine(left, baseline, right, baseline, basePaint);
    }

    /** 윗부분만 둥근 막대 (바닥은 각지게) */
    private static Path topRoundedBar(float l, float t, float r, float b, float radius) {
        Path p = new Path();
        float rr = Math.min(radius, (b - t));
        p.addRoundRect(new RectF(l, t, r, b), new float[]{rr, rr, rr, rr, 0, 0, 0, 0}, Path.Direction.CW);
        return p;
    }

    /** "2026-08" → "8월" (1월이거나 첫 막대면 "26.1월"처럼 연도도) */
    private String monthLabel(String month, int index) {
        try {
            int y = Integer.parseInt(month.substring(2, 4));
            int mo = Integer.parseInt(month.substring(5, 7));
            return (mo == 1 || index == 0) ? y + "." + mo + "월" : mo + "월";
        } catch (Exception e) {
            return month;
        }
    }

    /** 125000 → "12.5만" , 8000 → "8,000" */
    static String shortWon(int value) {
        if (value >= 10000) {
            double man = value / 10000.0;
            return (man == Math.floor(man) ? String.valueOf((long) man) : String.format(Locale.KOREA, "%.1f", man)) + "만";
        }
        return String.format(Locale.KOREA, "%,d", value);
    }

    // =====================================================================
    // 누르기: 막대가 얇아도 그 달 칸 전체를 누를 수 있다
    // =====================================================================

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (data.isEmpty()) return false;
        if (event.getAction() == MotionEvent.ACTION_DOWN) return true;
        if (event.getAction() == MotionEvent.ACTION_UP) {
            float left = getPaddingLeft(), right = getWidth() - getPaddingRight();
            int index = (int) ((event.getX() - left) / ((right - left) / data.size()));
            if (index >= 0 && index < data.size()) {
                selected = index == selected ? -1 : index;
                invalidate();
                if (listener != null) listener.onSelected(selected >= 0 ? data.get(selected) : null);
                performClick();
            }
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
