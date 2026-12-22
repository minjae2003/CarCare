package com.carcare.app.data.local;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * 동기화 대기 기록 (보고서 9. 동기화).
 * 오프라인에서 [오프라인으로 저장]을 누르면 여기에 쌓이고, 인터넷에 연결되면 SyncWorker가 서버로 보낸다.
 * payload에는 서버 POST /api/sync 에 보낼 JSON(SyncMileageItem 등)을 그대로 넣어 둔다.
 */
@Entity(tableName = "pending_op")
public class PendingOp {

    public static final String MILEAGE = "mileage";
    public static final String MAINTENANCE = "maintenance";
    public static final String INSPECTION = "inspection";
    public static final String CYCLE = "cycle";

    public static final int WAITING = 0;   // 보내기 대기
    public static final int FAILED = 1;    // 서버가 거절함 (error 참고)

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String type = "";

    /** 서버가 같은 기록을 두 번 저장하지 않게 하는 UUID (교체 주기는 없음) */
    public String clientId;

    public int vehicleId;
    public int vehicleItemId;

    @NonNull
    public String payload = "";

    /** 화면에 보여줄 한 줄 설명. 예) "주행거리 52,800 km" */
    public String summary;

    public long createdAt;
    public int state;
    public String error;
}
