package com.carcare.app.ui;

import android.app.DatePickerDialog;
import android.content.Context;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.function.Consumer;

/** 날짜 선택 창 (오늘 이후는 고를 수 없음). 결과는 "2026-12-21" 형식 문자열. */
public final class DatePick {

    private DatePick() { }

    public static void show(Context context, String currentIso, Consumer<String> onPicked) {
        LocalDate initial;
        try {
            initial = currentIso != null ? LocalDate.parse(currentIso.substring(0, 10)) : LocalDate.now();
        } catch (Exception e) {
            initial = LocalDate.now();
        }

        DatePickerDialog dialog = new DatePickerDialog(context,
                (picker, y, m, d) -> onPicked.accept(LocalDate.of(y, m + 1, d).toString()),
                initial.getYear(), initial.getMonthValue() - 1, initial.getDayOfMonth());

        dialog.getDatePicker().setMaxDate(
                LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + 86_399_999L);
        dialog.show();
    }

    public static String today() {
        return LocalDate.now().toString();
    }
}
