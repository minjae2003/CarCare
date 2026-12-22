`/* =====================================================================
   카케어(CarCare) - 자동차 소모품 교체 주기 알림 앱 DB 생성 스크립트
   DBMS : MySQL 8.0.16 이상 (CHECK 제약, UUID() 기본값 사용)
   실행 : VS Code(Database Client 확장) / MySQL Workbench / 터미널에서 전체 실행
   구성 : 1) DB 생성  2) 테이블 9개  3) 인덱스  4) 상태 계산 뷰  5) 소모품 기준 데이터 14건
   ===================================================================== */

/* ---------- 1. 데이터베이스 생성 ---------- */
CREATE DATABASE IF NOT EXISTS CarCareDB
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;
USE CarCareDB;

/* 다시 실행할 때를 위해 기존 객체 삭제 */
DROP VIEW IF EXISTS vw_VehicleItemStatus;
SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS NotificationLog;
DROP TABLE IF EXISTS InspectionLog;
DROP TABLE IF EXISTS MileageLog;
DROP TABLE IF EXISTS MaintenanceItem;`
DROP TABLE IF EXISTS MaintenanceLog;
DROP TABLE IF EXISTS VehicleItem;
DROP TABLE IF EXISTS Consumable;
DROP TABLE IF EXISTS Vehicle;
DROP TABLE IF EXISTS `User`;
SET FOREIGN_KEY_CHECKS = 1;
`
/* ---------- 2. 테이블 ---------- */

/* 2-1. 회원 */
CREATE TABLE `User` (
    UserId          INT           NOT NULL AUTO_INCREMENT,
    Email           VARCHAR(100)  NOT NULL,
    PasswordHash    VARCHAR(255)  NOT NULL,                 -- BCrypt 등으로 해시한 값만 저장
    Name            VARCHAR(30)   NOT NULL,
    Role            VARCHAR(10)   NOT NULL DEFAULT 'USER',
    FcmToken        VARCHAR(255)  NULL,
    NotifyEnabled   TINYINT(1)    NOT NULL DEFAULT 1,
    CreatedAt       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (UserId),
    UNIQUE KEY UQ_User_Email (Email),
    CONSTRAINT CK_User_Role CHECK (Role IN ('USER', 'ADMIN'))
) ENGINE = InnoDB;

/* 2-2. 차량 */
CREATE TABLE Vehicle (
    VehicleId       INT           NOT NULL AUTO_INCREMENT,
    UserId          INT           NOT NULL,
    Nickname        VARCHAR(30)   NOT NULL,
    Model           VARCHAR(50)   NOT NULL,
    `Year`          INT           NOT NULL,
    FuelType        VARCHAR(10)   NOT NULL,
    CurrentMileage  INT           NOT NULL,
    MonthlyAvgKm    INT           NULL,
    CreatedAt       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    ClientId        CHAR(36)      NOT NULL DEFAULT (UUID()),
    UpdatedAt       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (VehicleId),
    UNIQUE KEY UQ_Vehicle_ClientId (ClientId),
    CONSTRAINT FK_Vehicle_User FOREIGN KEY (UserId)
        REFERENCES `User`(UserId) ON DELETE CASCADE,
    CONSTRAINT CK_Vehicle_FuelType CHECK (FuelType IN ('가솔린', '디젤', 'LPG', '전기')),
    CONSTRAINT CK_Vehicle_Year CHECK (`Year` BETWEEN 1980 AND 2100),
    CONSTRAINT CK_Vehicle_Mileage CHECK (CurrentMileage >= 0),
    CONSTRAINT CK_Vehicle_MonthlyAvg CHECK (MonthlyAvgKm IS NULL OR MonthlyAvgKm >= 0)
) ENGINE = InnoDB;

/* 2-3. 소모품 기준 (관리자가 관리하는 기준표) */
CREATE TABLE Consumable (
    ConsumableId    INT           NOT NULL AUTO_INCREMENT,
    Name            VARCHAR(50)   NOT NULL,
    ManageType      VARCHAR(10)   NOT NULL,                 -- 주기: 거리·기간으로 계산 / 상태: 점검 결과로 판단
    DefaultKm       INT           NULL,
    DefaultMonths   INT           NULL,
    FuelTypes       VARCHAR(50)   NOT NULL,                 -- 적용 연료 종류, 쉼표 구분 (예: 가솔린,디젤,LPG)
    ReplaceRule     VARCHAR(100)  NULL,                     -- 교체 기준 설명
    IsActive        TINYINT(1)    NOT NULL DEFAULT 1,
    PRIMARY KEY (ConsumableId),
    UNIQUE KEY UQ_Consumable_Name (Name),
    CONSTRAINT CK_Consumable_ManageType CHECK (ManageType IN ('주기', '상태')),
    CONSTRAINT CK_Consumable_Cycle CHECK (
        ManageType = '상태' OR DefaultKm IS NOT NULL OR DefaultMonths IS NOT NULL),
    CONSTRAINT CK_Consumable_Positive CHECK (
        (DefaultKm IS NULL OR DefaultKm > 0) AND (DefaultMonths IS NULL OR DefaultMonths > 0))
) ENGINE = InnoDB;

/* 2-4. 차량 소모품 (차량별 소모품 상태와 사용자 설정 주기) */
CREATE TABLE VehicleItem (
    VehicleItemId     INT          NOT NULL AUTO_INCREMENT,
    VehicleId         INT          NOT NULL,
    ConsumableId      INT          NOT NULL,
    CycleKm           INT          NULL,                    -- NULL이면 소모품 기준의 기본값 사용
    CycleMonths       INT          NULL,
    LastReplacedKm    INT          NULL,
    LastReplacedDate  DATE         NULL,
    IsActive          TINYINT(1)   NOT NULL DEFAULT 1,      -- 0이면 사용자가 "관리 안 함"으로 숨김
    ClientId          CHAR(36)     NOT NULL DEFAULT (UUID()),
    UpdatedAt         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (VehicleItemId),
    UNIQUE KEY UQ_VehicleItem_ClientId (ClientId),
    UNIQUE KEY UQ_VehicleItem_Vehicle_Consumable (VehicleId, ConsumableId),
    CONSTRAINT FK_VehicleItem_Vehicle FOREIGN KEY (VehicleId)
        REFERENCES Vehicle(VehicleId) ON DELETE CASCADE,
    CONSTRAINT FK_VehicleItem_Consumable FOREIGN KEY (ConsumableId)
        REFERENCES Consumable(ConsumableId),
    CONSTRAINT CK_VehicleItem_Positive CHECK (
        (CycleKm IS NULL OR CycleKm > 0) AND (CycleMonths IS NULL OR CycleMonths > 0)
        AND (LastReplacedKm IS NULL OR LastReplacedKm >= 0))
) ENGINE = InnoDB;

/* 2-5. 정비 기록 */
CREATE TABLE MaintenanceLog (
    LogId           INT           NOT NULL AUTO_INCREMENT,
    VehicleId       INT           NOT NULL,
    `Date`          DATE          NOT NULL,
    Mileage         INT           NOT NULL,
    Cost            INT           NULL,
    ShopName        VARCHAR(50)   NULL,
    Memo            VARCHAR(255)  NULL,
    ReceiptUrl      VARCHAR(255)  NULL,
    ClientId        CHAR(36)      NOT NULL DEFAULT (UUID()),
    UpdatedAt       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (LogId),
    UNIQUE KEY UQ_MaintenanceLog_ClientId (ClientId),
    KEY IX_MaintenanceLog_Vehicle_Date (VehicleId, `Date` DESC),
    CONSTRAINT FK_MaintenanceLog_Vehicle FOREIGN KEY (VehicleId)
        REFERENCES Vehicle(VehicleId) ON DELETE CASCADE,
    CONSTRAINT CK_MaintenanceLog_Mileage CHECK (Mileage >= 0),
    CONSTRAINT CK_MaintenanceLog_Cost CHECK (Cost IS NULL OR Cost >= 0)
) ENGINE = InnoDB;

/* 2-6. 정비 항목 (정비 기록 1건에 교체한 소모품 여러 개) */
CREATE TABLE MaintenanceItem (
    MaintenanceItemId INT          NOT NULL AUTO_INCREMENT,
    LogId             INT          NOT NULL,
    ConsumableId      INT          NOT NULL,
    ClientId          CHAR(36)     NOT NULL DEFAULT (UUID()),
    UpdatedAt         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (MaintenanceItemId),
    UNIQUE KEY UQ_MaintenanceItem_ClientId (ClientId),
    UNIQUE KEY UQ_MaintenanceItem_Log_Consumable (LogId, ConsumableId),
    CONSTRAINT FK_MaintenanceItem_Log FOREIGN KEY (LogId)
        REFERENCES MaintenanceLog(LogId) ON DELETE CASCADE,
    CONSTRAINT FK_MaintenanceItem_Consumable FOREIGN KEY (ConsumableId)
        REFERENCES Consumable(ConsumableId)
) ENGINE = InnoDB;

/* 2-7. 주행거리 기록 */
CREATE TABLE MileageLog (
    MileageLogId    INT          NOT NULL AUTO_INCREMENT,
    VehicleId       INT          NOT NULL,
    RecordedAt      DATETIME(3)  NOT NULL,
    Mileage         INT          NOT NULL,
    ClientId        CHAR(36)     NOT NULL DEFAULT (UUID()),
    UpdatedAt       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (MileageLogId),
    UNIQUE KEY UQ_MileageLog_ClientId (ClientId),
    KEY IX_MileageLog_Vehicle_Recorded (VehicleId, RecordedAt DESC),
    CONSTRAINT FK_MileageLog_Vehicle FOREIGN KEY (VehicleId)
        REFERENCES Vehicle(VehicleId) ON DELETE CASCADE,
    CONSTRAINT CK_MileageLog_Mileage CHECK (Mileage >= 0)
) ENGINE = InnoDB;

/* 2-8. 점검 기록 (브레이크 패드·타이어 등 상태로 판단하는 소모품) */
CREATE TABLE InspectionLog (
    InspectionId    INT           NOT NULL AUTO_INCREMENT,
    VehicleItemId   INT           NOT NULL,
    `Date`          DATE          NOT NULL,
    Result          VARCHAR(10)   NOT NULL,
    Memo            VARCHAR(255)  NULL,
    ClientId        CHAR(36)      NOT NULL DEFAULT (UUID()),
    UpdatedAt       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (InspectionId),
    UNIQUE KEY UQ_InspectionLog_ClientId (ClientId),
    KEY IX_InspectionLog_Item_Date (VehicleItemId, `Date` DESC),
    CONSTRAINT FK_InspectionLog_VehicleItem FOREIGN KEY (VehicleItemId)
        REFERENCES VehicleItem(VehicleItemId) ON DELETE CASCADE,
    CONSTRAINT CK_InspectionLog_Result CHECK (Result IN ('양호', '주의', '교체 필요'))
) ENGINE = InnoDB;

/* 2-9. 알림 기록 (MySQL은 CASCADE 경로가 여러 개여도 되므로 둘 다 CASCADE) */
CREATE TABLE NotificationLog (
    NotificationId  INT           NOT NULL AUTO_INCREMENT,
    UserId          INT           NOT NULL,
    VehicleItemId   INT           NOT NULL,
    SentAt          DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `Message`       VARCHAR(255)  NOT NULL,
    `Status`        VARCHAR(10)   NOT NULL,
    PRIMARY KEY (NotificationId),
    KEY IX_NotificationLog_Item_Sent (VehicleItemId, SentAt DESC),   -- 하루 1회 중복 알림 방지 확인용
    CONSTRAINT FK_NotificationLog_User FOREIGN KEY (UserId)
        REFERENCES `User`(UserId) ON DELETE CASCADE,
    CONSTRAINT FK_NotificationLog_VehicleItem FOREIGN KEY (VehicleItemId)
        REFERENCES VehicleItem(VehicleItemId) ON DELETE CASCADE,
    CONSTRAINT CK_NotificationLog_Status CHECK (`Status` IN ('SENT', 'FAILED'))
) ENGINE = InnoDB;

/* ---------- 3. 동기화(GET /api/sync?since=)용 인덱스 ---------- */
CREATE INDEX IX_Vehicle_UpdatedAt        ON Vehicle(UpdatedAt);
CREATE INDEX IX_VehicleItem_UpdatedAt    ON VehicleItem(UpdatedAt);
CREATE INDEX IX_MaintenanceLog_UpdatedAt ON MaintenanceLog(UpdatedAt);
CREATE INDEX IX_MileageLog_UpdatedAt     ON MileageLog(UpdatedAt);
CREATE INDEX IX_InspectionLog_UpdatedAt  ON InspectionLog(UpdatedAt);

/* ---------- 4. 소모품 상태 계산 뷰 ----------
   거리 기준 남은 수명 = 1 - (현재 주행거리 - 마지막 교체 주행거리) / 거리 주기
   기간 기준 남은 수명 = 1 - 경과 일수 / (기간 주기 개월 x 30.4)
   표시 남은 수명     = 둘 중 작은 값
   상태              = 30% 초과 정상, 10~30% 주의, 10% 이하 교체 필요
   (상태로 판단하는 소모품은 남은 수명이 NULL이고 최근 점검 결과를 보여준다) */
CREATE VIEW vw_VehicleItemStatus AS
SELECT
    l.VehicleItemId, l.VehicleId, l.UserId, l.Nickname,
    l.ConsumableId, l.ConsumableName, l.ManageType,
    l.CycleKm, l.CycleMonths, l.LastReplacedKm, l.LastReplacedDate,
    ROUND(l.RemainingLife * 100, 1) AS RemainingPercent,
    CASE WHEN l.ExpectedDateByKm IS NULL THEN l.ExpectedDateByMonth
         WHEN l.ExpectedDateByMonth IS NULL THEN l.ExpectedDateByKm
         WHEN l.ExpectedDateByKm < l.ExpectedDateByMonth THEN l.ExpectedDateByKm
         ELSE l.ExpectedDateByMonth END AS ExpectedDate,
    CASE WHEN l.ManageType = '상태' THEN
              (SELECT i.Result FROM InspectionLog i
                WHERE i.VehicleItemId = l.VehicleItemId
                ORDER BY i.`Date` DESC, i.InspectionId DESC LIMIT 1)
         WHEN l.RemainingLife IS NULL THEN '정보 없음'
         WHEN l.RemainingLife <= 0.10 THEN '교체 필요'
         WHEN l.RemainingLife <= 0.30 THEN '주의'
         ELSE '정상' END AS `Status`,
    (SELECT MAX(i2.`Date`) FROM InspectionLog i2
      WHERE i2.VehicleItemId = l.VehicleItemId) AS LastInspectionDate
FROM (
    SELECT
        r.*,
        CASE WHEN r.KmRatio IS NULL THEN r.MonthRatio
             WHEN r.MonthRatio IS NULL THEN r.KmRatio
             WHEN r.KmRatio < r.MonthRatio THEN r.KmRatio
             ELSE r.MonthRatio END AS RemainingLife,
        /* 거리 기준 예상 교체일: 남은 거리 / 월평균 주행거리 */
        CASE WHEN r.KmRatio IS NOT NULL AND r.MonthlyAvgKm > 0
             THEN DATE_ADD(CURDATE(), INTERVAL
                    CAST((r.LastReplacedKm + r.CycleKm - r.CurrentMileage) * 30.4 / r.MonthlyAvgKm AS SIGNED) DAY)
             END AS ExpectedDateByKm,
        CASE WHEN r.MonthRatio IS NOT NULL
             THEN DATE_ADD(r.LastReplacedDate, INTERVAL r.CycleMonths MONTH) END AS ExpectedDateByMonth
    FROM (
        SELECT
            b.*,
            CASE WHEN b.ManageType = '주기' AND b.CycleKm IS NOT NULL AND b.LastReplacedKm IS NOT NULL
                 THEN 1.0 - (b.CurrentMileage - b.LastReplacedKm) / b.CycleKm END AS KmRatio,
            CASE WHEN b.ManageType = '주기' AND b.CycleMonths IS NOT NULL AND b.LastReplacedDate IS NOT NULL
                 THEN 1.0 - DATEDIFF(CURDATE(), b.LastReplacedDate) / (b.CycleMonths * 30.4) END AS MonthRatio
        FROM (
            SELECT
                vi.VehicleItemId,
                v.VehicleId,
                v.UserId,
                v.Nickname,
                c.ConsumableId,
                c.Name AS ConsumableName,
                c.ManageType,
                v.CurrentMileage,
                v.MonthlyAvgKm,
                COALESCE(vi.CycleKm, c.DefaultKm)         AS CycleKm,
                COALESCE(vi.CycleMonths, c.DefaultMonths) AS CycleMonths,
                vi.LastReplacedKm,
                vi.LastReplacedDate
            FROM VehicleItem vi
            JOIN Vehicle    v ON v.VehicleId = vi.VehicleId
            JOIN Consumable c ON c.ConsumableId = vi.ConsumableId
            WHERE vi.IsActive = 1 AND c.IsActive = 1
        ) b
    ) r
) l;

/* ---------- 5. 소모품 기준 데이터 (사용자 제공 항목 14개) ----------
   거리·기간이 범위로 주어진 항목은 짧은 쪽 값을 기본값으로 넣었다. */
INSERT INTO Consumable (Name, ManageType, DefaultKm, DefaultMonths, FuelTypes, ReplaceRule) VALUES
 ('엔진오일 + 오일필터',        '주기',   5000,   12, '가솔린,디젤,LPG',      '5,000~8,000km 또는 1년 중 먼저 도달'),
 ('미션오일',                   '주기',  50000, NULL, '가솔린,디젤,LPG',      '50,000~80,000km (4단 자동·CVT·DCT는 약 50,000km, 6단 이상 자동은 60,000~80,000km)'),
 ('점화플러그 + 점화코일',      '주기',  80000, NULL, '가솔린,LPG',           '80,000km'),
 ('연료 필터',                  '주기', 100000, NULL, '가솔린,디젤,LPG',      '100,000km'),
 ('타이밍 벨트',                '주기',  80000,   60, '가솔린,디젤,LPG',      '80,000~120,000km 또는 5~7년'),
 ('브레이크액',                 '주기',  40000,   24, '가솔린,디젤,LPG,전기', '40,000~60,000km 또는 2~3년, 수분 3% 이상이면 즉시 교체'),
 ('부동액',                     '주기', 100000,   60, '가솔린,디젤,LPG,전기', '100,000km 또는 5년'),
 ('에어컨 필터',                '주기',   NULL,   12, '가솔린,디젤,LPG,전기', '연 1회'),
 ('배터리',                     '주기',   NULL,   60, '가솔린,디젤,LPG,전기', '평균 5년, 점프 시동 2회 이후 교체'),
 ('브레이크 패드',              '상태',   NULL, NULL, '가솔린,디젤,LPG,전기', '잔량 30% 남았을 때'),
 ('타이어',                     '상태',   NULL, NULL, '가솔린,디젤,LPG,전기', '마모도 점검'),
 ('와이퍼',                     '상태',   NULL, NULL, '가솔린,디젤,LPG,전기', '잘 닦이지 않을 때'),
 ('산소 센서',                  '상태',   NULL, NULL, '가솔린,디젤,LPG',      '고장 시');

/* 확인 */
SELECT ConsumableId, Name, ManageType, DefaultKm, DefaultMonths FROM Consumable;

/* ---------- 6. 사용 예시 (필요할 때 주석을 풀고 실행) ----------

-- (1) 차량 등록 시 연료 종류에 맞는 차량 소모품 자동 생성
SET @VehicleId = 1;
INSERT INTO VehicleItem (VehicleId, ConsumableId)
SELECT v.VehicleId, c.ConsumableId
FROM Vehicle v
JOIN Consumable c ON c.IsActive = 1 AND FIND_IN_SET(v.FuelType, c.FuelTypes) > 0
WHERE v.VehicleId = @VehicleId;

-- (2) 알림 대상 조회 (남은 수명 10% 이하 또는 예상 교체일 14일 이내, 오늘 이미 보낸 알림 제외)
SELECT s.*, u.FcmToken
FROM vw_VehicleItemStatus s
JOIN `User` u ON u.UserId = s.UserId
WHERE u.NotifyEnabled = 1
  AND u.FcmToken IS NOT NULL
  AND (s.RemainingPercent <= 10 OR s.ExpectedDate <= DATE_ADD(CURDATE(), INTERVAL 14 DAY))
  AND NOT EXISTS (
        SELECT 1 FROM NotificationLog n
        WHERE n.VehicleItemId = s.VehicleItemId
          AND n.`Status` = 'SENT'
          AND n.SentAt >= CURDATE());

-- (3) 회원 삭제 (차량·정비 기록·알림 기록까지 CASCADE로 함께 삭제)
DELETE FROM `User` WHERE UserId = 1;
*/
