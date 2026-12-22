package com.carcare.app.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface PendingDao {

    @Insert
    long insert(PendingOp op);

    @Query("SELECT * FROM pending_op ORDER BY createdAt, id")
    List<PendingOp> all();

    @Query("SELECT * FROM pending_op WHERE state = 0 ORDER BY createdAt, id")
    List<PendingOp> waiting();

    @Query("SELECT * FROM pending_op WHERE state = 0 AND vehicleId = :vehicleId ORDER BY createdAt, id")
    List<PendingOp> waitingFor(int vehicleId);

    /** 이 차량에서 아직 안 보낸 가장 최근 주행거리 입력 (마지막 입력 취소용) */
    @Query("SELECT * FROM pending_op WHERE state = 0 AND type = 'mileage' AND vehicleId = :vehicleId "
            + "ORDER BY createdAt DESC, id DESC LIMIT 1")
    PendingOp latestWaitingMileage(int vehicleId);

    @Query("SELECT COUNT(*) FROM pending_op WHERE state = :state")
    int count(int state);

    @Query("DELETE FROM pending_op WHERE id = :id")
    void delete(long id);

    @Query("UPDATE pending_op SET state = 1, error = :message WHERE id = :id")
    void markFailed(long id, String message);

    /** 실패한 기록을 다시 보내기 대기로 */
    @Query("UPDATE pending_op SET state = 0, error = NULL WHERE state = 1")
    void retryFailed();

    @Query("DELETE FROM pending_op WHERE state = 1")
    void deleteFailed();

    @Query("DELETE FROM pending_op")
    void clear();

    /** 차량을 지웠을 때 그 차량의 안 보낸 기록도 지운다 */
    @Query("DELETE FROM pending_op WHERE vehicleId = :vehicleId")
    void deleteForVehicle(int vehicleId);

    @Query("SELECT COUNT(*) FROM pending_op WHERE vehicleId = :vehicleId")
    int countForVehicle(int vehicleId);
}
