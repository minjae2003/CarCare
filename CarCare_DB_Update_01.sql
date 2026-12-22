/* =====================================================================
   CarCare DB 업데이트 01 (기존 CarCareDB에 한 번만 실행)
     1) 미션오일 두 항목을 "미션오일" 하나로 합치기
     2) 차량 소모품 "관리 안 함" 기능용 컬럼 추가 (VehicleItem.IsActive)

   실행 (MySQL 8.0 Command Line Client):
     charset utf8mb4
     source C:/Users/user/Desktop/CMJ_Study/CarCare/CarCare_DB_Update_01.sql
   ===================================================================== */

USE CarCareDB;

SET @keep = (SELECT ConsumableId FROM Consumable WHERE Name = '미션오일');
SET @drop = (SELECT ConsumableId FROM Consumable WHERE Name = '미션오일(4단 자동·CVT·DCT)');
SELECT @keep AS 남길_소모품번호, @drop AS 합칠_소모품번호;

START TRANSACTION;

/* 1-1. 기준표: 미션오일 하나로. 기본 주기는 짧은 쪽(50,000km), 차에 맞게 교체 주기를 수정해서 쓴다 */
UPDATE Consumable
SET DefaultKm = 50000,
    ReplaceRule = '50,000~80,000km (4단 자동·CVT·DCT는 약 50,000km, 6단 이상 자동은 60,000~80,000km)'
WHERE ConsumableId = @keep;

/* 1-2. 차량별: 없어질 항목에 더 최근 교체 기록이 있으면 미션오일로 옮긴다 */
UPDATE VehicleItem k
JOIN VehicleItem d ON d.VehicleId = k.VehicleId AND d.ConsumableId = @drop
SET k.LastReplacedKm   = d.LastReplacedKm,
    k.LastReplacedDate = d.LastReplacedDate,
    k.UpdatedAt        = UTC_TIMESTAMP(3)
WHERE k.ConsumableId = @keep
  AND (d.LastReplacedKm IS NOT NULL OR d.LastReplacedDate IS NOT NULL)
  AND (   (k.LastReplacedKm IS NULL AND k.LastReplacedDate IS NULL)
       OR d.LastReplacedKm   > k.LastReplacedKm
       OR d.LastReplacedDate > k.LastReplacedDate);

/* 1-3. 정비 기록: 같은 정비에 두 미션오일이 다 있으면 하나만 남기고, 나머지는 미션오일로 바꾼다 */
DELETE mi FROM MaintenanceItem mi
JOIN MaintenanceItem k ON k.LogId = mi.LogId AND k.ConsumableId = @keep
WHERE mi.ConsumableId = @drop;

UPDATE MaintenanceItem SET ConsumableId = @keep, UpdatedAt = UTC_TIMESTAMP(3)
WHERE ConsumableId = @drop;

/* 1-4. 차량의 합칠 항목 삭제 (점검·알림 기록도 함께 지워진다) */
DELETE FROM VehicleItem WHERE ConsumableId = @drop;

/* 1-5. 기준표에서 빼기 (새 차량에는 더 이상 만들지 않는다) */
UPDATE Consumable SET IsActive = 0 WHERE ConsumableId = @drop;

COMMIT;

/* 2. "관리 안 함" (0이면 상태 목록·알림에서 빠진다. 기록은 지우지 않는다) */
ALTER TABLE VehicleItem
    ADD COLUMN IsActive TINYINT(1) NOT NULL DEFAULT 1 AFTER LastReplacedDate;

/* 확인 */
SELECT ConsumableId, Name, DefaultKm, IsActive FROM Consumable;
SELECT VehicleItemId, VehicleId, ConsumableId, LastReplacedKm, IsActive FROM VehicleItem ORDER BY VehicleId, ConsumableId;
