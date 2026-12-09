-- Robo > Supplier Boxes (menu id nav_offloading_boxes; OffloadingRepository.kt).
-- Run on EACH warehouse SQL Server that will use the screen (the app saves on the logged-in warehouse server,
-- the same server it reads USA..USAORGFILE from). Safe to run again: every step checks first.
USE BFLDATA;
GO

-- 1. Transaction header: one row per Save.
IF OBJECT_ID('dbo.OffloadingBoxHeader', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.OffloadingBoxHeader (
        OffloadId   INT IDENTITY(1, 1) NOT NULL CONSTRAINT PK_OffloadingBoxHeader PRIMARY KEY,
        ContNo      VARCHAR(50)  NOT NULL,
        PONo        VARCHAR(50)  NOT NULL CONSTRAINT DF_OffloadingBoxHeader_PONo DEFAULT (''),
        EntryDate   DATE         NOT NULL,                 -- date shown on the PDA (read-only, today)
        ContFound   CHAR(1)      NOT NULL,                 -- Y = container in USA..USAORGFILE, N = PO typed manually
        BoxCount    INT          NOT NULL,
        UserId      INT          NOT NULL,                 -- pdausers.userid
        UserName    VARCHAR(50)  NOT NULL,
        Warehouse   VARCHAR(20)  NOT NULL,                 -- getClientlocdetails('Warehouse')
        DeviceId    VARCHAR(64)  NOT NULL,                 -- ANDROID_ID, as LoginUserPda
        AppVersion  VARCHAR(20)  NOT NULL,
        CreatedOn   DATETIME     NOT NULL CONSTRAINT DF_OffloadingBoxHeader_CreatedOn DEFAULT (GETDATE())
    );
    CREATE INDEX IX_OffloadingBoxHeader_ContNo ON dbo.OffloadingBoxHeader (ContNo);
    CREATE INDEX IX_OffloadingBoxHeader_EntryDate ON dbo.OffloadingBoxHeader (EntryDate);
END
GO

-- 2. Scanned boxes: one row per box. A box appears once per transaction (duplicates are also refused on the PDA).
IF OBJECT_ID('dbo.OffloadingBoxDetail', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.OffloadingBoxDetail (
        OffloadId   INT          NOT NULL
            CONSTRAINT FK_OffloadingBoxDetail_Header REFERENCES dbo.OffloadingBoxHeader (OffloadId),
        SeqNo       INT          NOT NULL,                 -- scan order, 1..BoxCount
        BoxNo       VARCHAR(50)  NOT NULL,
        ScanTime    DATETIME     NOT NULL,                 -- PDA time of the scan
        CONSTRAINT PK_OffloadingBoxDetail PRIMARY KEY (OffloadId, SeqNo),
        CONSTRAINT UQ_OffloadingBoxDetail_Box UNIQUE (OffloadId, BoxNo)
    );
    CREATE INDEX IX_OffloadingBoxDetail_BoxNo ON dbo.OffloadingBoxDetail (BoxNo);
END
GO

-- 2b. Excess Box handling (app 1.05+). Box type per box, with audit of excess boxes, and the counts per type.
--     A box is NORMAL when it is under the selected PO in USA..USAOrgFile (BOL), else EXCESS after the user confirms.
IF COL_LENGTH('dbo.OffloadingBoxDetail', 'BoxType') IS NULL
    ALTER TABLE dbo.OffloadingBoxDetail ADD
        BoxType      VARCHAR(20)  NOT NULL CONSTRAINT DF_OffloadingBoxDetail_BoxType DEFAULT ('NORMAL'),  -- NORMAL / EXCESS
        IsExcess     BIT          NOT NULL CONSTRAINT DF_OffloadingBoxDetail_IsExcess DEFAULT (0),
        ExcessReason VARCHAR(500) NULL,                    -- optional reason typed by the user
        ExcessBy     VARCHAR(50)  NULL;                    -- user who added the excess box (time = ScanTime)
GO
IF COL_LENGTH('dbo.OffloadingBoxHeader', 'NormalCount') IS NULL
    ALTER TABLE dbo.OffloadingBoxHeader ADD
        NormalCount  INT NOT NULL CONSTRAINT DF_OffloadingBoxHeader_NormalCount DEFAULT (0),
        ExcessCount  INT NOT NULL CONSTRAINT DF_OffloadingBoxHeader_ExcessCount DEFAULT (0);
GO

-- 3. The PDA login (BFLPDA) needs to read and write the tables. Skip if BFLPDA already has
--    db_datareader / db_datawriter (or db_owner) on BFLDATA; use the database user name if it differs.
GRANT SELECT, INSERT ON dbo.OffloadingBoxHeader TO BFLPDA;
GRANT SELECT, INSERT ON dbo.OffloadingBoxDetail TO BFLPDA;
GO

-- 4. Menu permission (role-based security). The menu shows only for users with MenuId 'nav_offloading_boxes'
--    and Access = 'Y' in both PdaMenuMaster and PdaMenuAccess.
--    Check the column lists against an existing menu first:
--      SELECT * FROM dbo.PdaMenuMaster WHERE MenuId = 'nav_auto_building';
--      SELECT TOP 5 * FROM dbo.PdaMenuAccess WHERE MenuId = 'nav_auto_building';
IF NOT EXISTS (SELECT 1 FROM dbo.PdaMenuMaster WHERE MenuId = 'nav_offloading_boxes')
    INSERT INTO dbo.PdaMenuMaster (MenuId, MenuName, Access) VALUES ('nav_offloading_boxes', 'Supplier Boxes', 'Y');
GO

-- Grant the menu to the users who already have Auto Building (adjust the user list as needed):
-- INSERT INTO dbo.PdaMenuAccess (UserId, MenuId, MenuName, Access)
-- SELECT a.UserId, 'nav_offloading_boxes', 'Supplier Boxes', 'Y'
-- FROM dbo.PdaMenuAccess a
-- WHERE a.MenuId = 'nav_auto_building' AND a.Access = 'Y'
--   AND NOT EXISTS (SELECT 1 FROM dbo.PdaMenuAccess b WHERE b.UserId = a.UserId AND b.MenuId = 'nav_offloading_boxes');
