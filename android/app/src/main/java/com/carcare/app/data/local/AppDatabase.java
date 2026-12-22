package com.carcare.app.data.local;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

/**
 * 휴대폰 안 로컬 DB (Room, 파일 이름 carcare_local.db).
 *  - pending_op : 오프라인에서 저장한 동기화 대기 기록
 *  - cache      : 서버에서 받은 차량·소모품 상태 (오프라인 표시용)
 */
@Database(entities = {PendingOp.class, CacheEntry.class}, version = 1, exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {

    public abstract PendingDao pending();

    public abstract CacheDao cache();

    private static volatile AppDatabase instance;

    public static AppDatabase get(Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(context.getApplicationContext(),
                            AppDatabase.class, "carcare_local.db").build();
                }
            }
        }
        return instance;
    }
}
