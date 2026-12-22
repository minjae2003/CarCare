package com.carcare.app.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

@Dao
public interface CacheDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void put(CacheEntry entry);

    @Query("SELECT * FROM cache WHERE cacheKey = :cacheKey")
    CacheEntry get(String cacheKey);

    @Query("DELETE FROM cache")
    void clear();

    /** 키 하나 또는 앞부분이 같은 키들 지우기 (예: "stats_3_%") */
    @Query("DELETE FROM cache WHERE cacheKey = :key OR cacheKey LIKE :prefixPattern")
    void delete(String key, String prefixPattern);
}
