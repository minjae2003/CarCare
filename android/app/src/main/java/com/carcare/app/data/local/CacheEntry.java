package com.carcare.app.data.local;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * 서버에서 마지막으로 받은 응답을 JSON 그대로 보관한다 (오프라인일 때 보여주기 위해).
 * cacheKey 예) "vehicles", "status_3", "consumables"
 */
@Entity(tableName = "cache")
public class CacheEntry {

    @PrimaryKey
    @NonNull
    public String cacheKey = "";

    public String json;

    public long savedAt;
}
