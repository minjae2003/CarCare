package com.carcare.app.notify;

import com.carcare.app.data.LocalStatus;
import com.carcare.app.net.ApiModels.ItemStatusResponse;

import java.time.LocalDate;

/**
 * 알림을 보낼 소모품 고르기 - 서버 NotificationService.DescribeIfNeeded 와 같은 규칙.
 *  - 상태로 판단하는 소모품: 점검 결과 "교체 필요" 또는 점검 시기(3개월)가 됨
 *  - 주기 소모품: 교체 시기 지남 / 남은 수명 10% 이하 / 예상 교체일 14일 이내
 *  - 마지막 교체 시점을 모르는 소모품("정보 없음")은 알리지 않는다
 */
public final class ReminderRules {

    public static final int NOTICE_PERCENT = 10;
    public static final int NOTICE_DAYS_BEFORE = 14;

    private ReminderRules() { }

    /** 알려야 하면 알림 문장, 아니면 null. item은 LocalStatus로 계산된 상태여야 한다 */
    public static String describe(ItemStatusResponse item, LocalDate today) {
        String name = item.name;

        if ("상태".equals(item.manageType)) {
            if (LocalStatus.REPLACE.equals(item.status)) return name + " 교체 필요";
            if (item.needsInspection) return name + " 점검 필요";
            return null;
        }

        if (item.remainingPercent == null) return null;

        if (item.overdue) return name + " 교체 시기 지남";

        long percent = Math.round(item.remainingPercent);
        LocalDate expected = LocalStatus.parse(item.expectedDate);
        boolean lowLife = item.remainingPercent <= NOTICE_PERCENT;
        boolean soon = expected != null && !expected.isAfter(today.plusDays(NOTICE_DAYS_BEFORE));
        if (!lowLife && !soon) return null;

        return expected != null
                ? name + " " + expected.getMonthValue() + "월 " + expected.getDayOfMonth()
                    + "일 교체 예정 (남은 수명 " + percent + "%)"
                : name + " 교체 필요 (남은 수명 " + percent + "%)";
    }
}
