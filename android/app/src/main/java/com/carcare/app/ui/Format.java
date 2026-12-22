package com.carcare.app.ui;

import android.graphics.Color;

import java.time.LocalDate;
import java.util.Locale;

/** 화면에 보여줄 글자·색 모음 */
public final class Format {

    private Format() { }

    /** 52800 → "52,800 km" */
    public static String km(int value) {
        return String.format(Locale.KOREA, "%,d km", value);
    }

    /** "2027-01-05" → "2027년 1월 5일" */
    public static String date(String iso) {
        if (iso == null || iso.length() < 10) return null;
        try {
            LocalDate d = LocalDate.parse(iso.substring(0, 10));
            return d.getYear() + "년 " + d.getMonthValue() + "월 " + d.getDayOfMonth() + "일";
        } catch (Exception e) {
            return iso;
        }
    }

    /** 상태별 색 (기획서: 정상 초록, 주의 노랑, 교체 필요 빨강) */
    public static int statusColor(String status) {
        if (status == null) return Color.parseColor("#757575");
        switch (status) {
            case "정상":      return Color.parseColor("#2E7D32");
            case "주의":      return Color.parseColor("#F9A825");
            case "교체 필요": return Color.parseColor("#C62828");
            case "점검 필요": return Color.parseColor("#1565C0");
            default:          return Color.parseColor("#757575");   // 정보 없음
        }
    }

    /** 문자열 → 정수. 비었거나 숫자가 아니면 null */
    public static Integer parseIntOrNull(CharSequence text) {
        if (text == null) return null;
        String s = text.toString().replace(",", "").trim();
        if (s.isEmpty()) return null;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
