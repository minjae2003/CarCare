package com.carcare.app.data;

import com.carcare.app.net.ApiModels.ItemStatusResponse;
import com.carcare.app.net.ApiModels.VehicleStatusResponse;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 소모품 상태 계산 - 서버 ItemStatusCalculator.cs 와 같은 규칙 (오프라인에서 쓴다).
 *
 *   거리 기준 남은 수명 = 1 - (현재 주행거리 - 마지막 교체 주행거리) / 거리 주기
 *   기간 기준 남은 수명 = 1 - 경과 일수 / (기간 주기 개월 x 30.4)
 *   표시 남은 수명     = 둘 중 작은 값
 *   상태              = 30% 초과 정상, 10~30% 주의, 10% 이하 교체 필요
 */
public final class LocalStatus {

    public static final double DAYS_PER_MONTH = 30.4;
    public static final double WARNING_RATIO = 0.30;
    public static final double REPLACE_RATIO = 0.10;
    public static final int INSPECTION_INTERVAL_MONTHS = 3;

    public static final String NORMAL = "정상";
    public static final String WARNING = "주의";
    public static final String REPLACE = "교체 필요";
    public static final String NO_INFO = "정보 없음";
    public static final String INSPECT_NEEDED = "점검 필요";

    private LocalStatus() { }

    /** 모든 소모품의 상태를 다시 계산하고, 급한 것부터 정렬하고, 개수를 센다 */
    public static void recalculate(VehicleStatusResponse s, LocalDate today) {
        if (s.items == null) s.items = new ArrayList<>();
        for (ItemStatusResponse item : s.items) {
            calculate(item, s.currentMileage, s.monthlyAvgKm, today);
        }

        // 서버와 같은 순서: 교체 필요 → 주의 → 점검 필요 → 정보 없음 → 정상, 그다음 남은 수명, 소모품 번호
        Collections.sort(s.items, (a, b) -> {
            int c = Integer.compare(sortOrder(a.status), sortOrder(b.status));
            if (c != 0) return c;
            double ra = a.remainingPercent != null ? a.remainingPercent : Double.MAX_VALUE;
            double rb = b.remainingPercent != null ? b.remainingPercent : Double.MAX_VALUE;
            c = Double.compare(ra, rb);
            return c != 0 ? c : Integer.compare(a.consumableId, b.consumableId);
        });

        s.replaceCount = 0;
        s.warningCount = 0;
        for (ItemStatusResponse item : s.items) {
            if (REPLACE.equals(item.status)) s.replaceCount++;
            if (WARNING.equals(item.status)) s.warningCount++;
        }
    }

    public static void calculate(ItemStatusResponse item, int currentMileage, Integer monthlyAvgKm, LocalDate today) {
        // ---------- 상태로 판단하는 소모품 (브레이크 패드, 타이어 등) ----------
        if ("상태".equals(item.manageType)) {
            // 점검 뒤에(또는 점검 기록 없이) 교체했으면 새 부품이므로 "정상"으로 본다.
            // 같은 날 점검하고 교체한 경우도 교체가 나중이라고 본다.
            LocalDate replaced = parse(item.lastReplacedDate);
            LocalDate inspected = parse(item.lastInspectionDate);
            boolean replacedLast = replaced != null && (inspected == null || !replaced.isBefore(inspected));

            // 다음 점검 시기는 마지막 점검일과 마지막 교체일 중 늦은 날부터 3개월
            LocalDate lastCheck = replacedLast ? replaced : inspected;
            item.needsInspection = lastCheck == null
                    || !lastCheck.plusMonths(INSPECTION_INTERVAL_MONTHS).isAfter(today);

            if (replacedLast) {
                item.status = NORMAL;
            } else {
                String r = item.lastInspectionResult;
                item.status = "양호".equals(r) ? NORMAL
                        : "주의".equals(r) ? WARNING
                        : "교체 필요".equals(r) ? REPLACE
                        : INSPECT_NEEDED;
            }
            item.overdue = REPLACE.equals(item.status);
            item.remainingPercent = null;
            item.expectedDate = null;
            return;
        }

        // ---------- 거리·기간으로 계산하는 소모품 ----------
        Double kmRatio = null;
        LocalDate expectedByKm = null;
        if (item.cycleKm != null && item.cycleKm > 0 && item.lastReplacedKm != null) {
            int used = currentMileage - item.lastReplacedKm;
            kmRatio = 1.0 - (double) used / item.cycleKm;

            if (monthlyAvgKm != null && monthlyAvgKm > 0) {
                int remainingKm = item.lastReplacedKm + item.cycleKm - currentMileage;
                double days = remainingKm / (double) monthlyAvgKm * DAYS_PER_MONTH;
                expectedByKm = today.plusDays(Math.round(days));
            }
        }

        Double monthRatio = null;
        LocalDate expectedByMonth = null;
        LocalDate lastDate = parse(item.lastReplacedDate);
        if (item.cycleMonths != null && item.cycleMonths > 0 && lastDate != null) {
            long elapsedDays = ChronoUnit.DAYS.between(lastDate, today);
            monthRatio = 1.0 - elapsedDays / (item.cycleMonths * DAYS_PER_MONTH);
            expectedByMonth = lastDate.plusMonths(item.cycleMonths);
        }

        // (삼항 연산자로 쓰면 Double이 double로 바뀌면서 null 때문에 오류가 나서 if로 쓴다)
        Double remaining;
        if (kmRatio == null) remaining = monthRatio;
        else if (monthRatio == null) remaining = kmRatio;
        else remaining = Math.min(kmRatio, monthRatio);

        LocalDate expected = expectedByKm == null ? expectedByMonth
                : expectedByMonth == null ? expectedByKm
                : (expectedByKm.isBefore(expectedByMonth) ? expectedByKm : expectedByMonth);

        if (remaining == null) item.status = NO_INFO;
        else if (remaining <= REPLACE_RATIO) item.status = REPLACE;
        else if (remaining <= WARNING_RATIO) item.status = WARNING;
        else item.status = NORMAL;

        item.overdue = (remaining != null && remaining <= 0.0) || (expected != null && expected.isBefore(today));
        item.remainingPercent = remaining == null ? null : Math.round(remaining * 1000) / 10.0;
        item.expectedDate = expected == null ? null : expected.toString();
        item.needsInspection = false;
    }

    private static int sortOrder(String status) {
        if (REPLACE.equals(status)) return 0;
        if (WARNING.equals(status)) return 1;
        if (INSPECT_NEEDED.equals(status)) return 2;
        if (NO_INFO.equals(status)) return 3;
        return 4;
    }

    /** "2026-08-10" → LocalDate (없거나 형식이 틀리면 null) */
    public static LocalDate parse(String iso) {
        if (iso == null || iso.length() < 10) return null;
        try {
            return LocalDate.parse(iso.substring(0, 10));
        } catch (Exception e) {
            return null;
        }
    }

    /** 리스트에서 같은 소모품 찾기 */
    public static ItemStatusResponse find(List<ItemStatusResponse> items, int vehicleItemId) {
        if (items == null) return null;
        for (ItemStatusResponse i : items) {
            if (i.vehicleItemId == vehicleItemId) return i;
        }
        return null;
    }
}
