package com.carcare.app.ui;

import android.app.Activity;
import android.content.Intent;
import android.provider.Settings;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public final class UiUtil {

    private UiUtil() { }

    /**
     * Android 15부터 화면이 상태 표시줄 아래까지 그려진다(edge-to-edge).
     * 최상위 레이아웃에 시스템 막대 높이만큼 여백을 줘서 내용이 가려지지 않게 한다.
     */
    public static void applySystemBarInsets(View root) {
        final int left = root.getPaddingLeft(), top = root.getPaddingTop(),
                right = root.getPaddingRight(), bottom = root.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(left + bars.left, top + bars.top, right + bars.right, bottom + bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    /**
     * 네트워크 연결 요청 창 (보고서 화면 UI 설계의 "네트워크 연결 요청 창").
     * @param offlineSave 오프라인 저장이 가능한 화면이면 [오프라인으로 저장]을 눌렀을 때 할 일. 불가능하면 null.
     */
    public static void showNetworkDialog(Activity activity, @Nullable Runnable offlineSave) {
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity)
                .setTitle("인터넷 연결 없음")
                .setMessage("인터넷에 연결되어 있지 않습니다. 네트워크를 연결해 주세요.")
                .setPositiveButton("네트워크 설정", (d, w) ->
                        activity.startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS)));

        if (offlineSave != null) {
            builder.setNeutralButton("오프라인으로 저장", (d, w) -> offlineSave.run());
            builder.setNegativeButton("취소", null);
        } else {
            builder.setNegativeButton("닫기", null);
        }
        builder.show();
    }

    /**
     * 인터넷은 되는데 서버에 연결하지 못했을 때 (서버가 꺼져 있음 등).
     * 오프라인으로 저장해 두면 SyncWorker가 서버에 연결될 때까지 다시 시도한다.
     */
    public static void showServerDownDialog(Activity activity, Runnable offlineSave) {
        new MaterialAlertDialogBuilder(activity)
                .setTitle("서버에 연결할 수 없음")
                .setMessage("지금은 서버에 연결할 수 없어요. 오프라인으로 저장해 두면 서버에 연결될 때 자동으로 보내요.")
                .setPositiveButton("오프라인으로 저장", (d, w) -> offlineSave.run())
                .setNegativeButton("취소", null)
                .show();
    }
}
