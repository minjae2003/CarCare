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

    /** 1766367060000 → "12월 22일 10:31" */
    public static String dateTime(long millis) {
        java.time.LocalDateTime t = java.time.LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(millis), java.time.ZoneId.systemDefault());
        return t.getMonthValue() + "월 " + t.getDayOfMonth() + "일 "
                + String.format(Locale.KOREA, "%02d:%02d", t.getHour(), t.getMinute());
    }

    /** 125000 → "125,000원" */
    public static String won(long value) {
        return String.format(Locale.KOREA, "%,d원", value);
    }

    /**
     * 서버 시각(UTC) → 휴대폰 시간대의 날짜 "2026년 12월 22일".
     * 서버는 "2026-12-22T03:06:39.123Z" 또는 끝에 Z가 없는 UTC 시각을 보낸다.
     */
    public static String dateFromUtc(String iso) {
        if (iso == null) return null;
        try {
            java.time.Instant instant;
            try {
                instant = java.time.OffsetDateTime.parse(iso).toInstant();
            } catch (Exception noOffset) {
                instant = java.time.LocalDateTime.parse(iso).toInstant(java.time.ZoneOffset.UTC);
            }
            LocalDate d = instant.atZone(java.time.ZoneId.systemDefault()).toLocalDate();
            return d.getYear() + "년 " + d.getMonthValue() + "월 " + d.getDayOfMonth() + "일";
        } catch (Exception e) {
            return date(iso);
        }
    }
}
