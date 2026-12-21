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

-- 5. Pallets (app 1.09+). Each Save is one pallet: the pallet is also written to USA.dbo.UsaPallets and every box
--    to USA.dbo.KNBBoxes, in the same transaction as the header / detail rows below.
--    Pallet No = <ContNo>-<PO>/<seq> (or <ContNo>/<seq> without PO); seq is per container across all POs.
--    Additive only: existing rows keep NULL in the new columns.
IF COL_LENGTH('dbo.OffloadingBoxDetail', 'PalletNo') IS NULL
    ALTER TABLE dbo.OffloadingBoxDetail ADD PalletNo VARCHAR(100) NULL;
GO
IF COL_LENGTH('dbo.OffloadingBoxHeader', 'PalletNo') IS NULL
    ALTER TABLE dbo.OffloadingBoxHeader ADD
        PalletNo      VARCHAR(100) NULL,                   -- = USA.dbo.UsaPallets.PalletNo
        GroupName     VARCHAR(100) NULL,                   -- = UsaPallets.GroupName (hodata itemgroup, see the app)
        Remarks       VARCHAR(250) NULL,                   -- = UsaPallets.Remarks / KNBBoxes.Remarks
        SaveKey       VARCHAR(36)  NULL,                   -- PDA request id: a retried Save returns the first result
        MainUserId    INT          NULL,                   -- fabsmain user id written to UsaPallets / KNBBoxes.userid
        PrintCount    INT          NOT NULL CONSTRAINT DF_OffloadingBoxHeader_PrintCount DEFAULT (0),
        LastPrintedOn DATETIME     NULL;
GO
-- Plain (not filtered / unique) indexes: filtered indexes would make every insert depend on the session's SET options.
-- Pallet No uniqueness is enforced by the primary key of USA.dbo.UsaPallets, written in the same transaction;
-- SaveKey is checked while the app holds the container's pallet lock (sp_getapplock), see OffloadingRepository.
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'IX_OffloadingBoxHeader_PalletNo' AND object_id = OBJECT_ID('dbo.OffloadingBoxHeader'))
    CREATE INDEX IX_OffloadingBoxHeader_PalletNo ON dbo.OffloadingBoxHeader (PalletNo);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'IX_OffloadingBoxHeader_SaveKey' AND object_id = OBJECT_ID('dbo.OffloadingBoxHeader'))
    CREATE INDEX IX_OffloadingBoxHeader_SaveKey ON dbo.OffloadingBoxHeader (SaveKey);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'IX_OffloadingBoxDetail_PalletNo' AND object_id = OBJECT_ID('dbo.OffloadingBoxDetail'))
    CREATE INDEX IX_OffloadingBoxDetail_PalletNo ON dbo.OffloadingBoxDetail (PalletNo);
GO

-- 5b. Pallet sticker print / reprint audit: one row per print attempt from the PDA.
IF OBJECT_ID('dbo.OffloadingPalletPrintLog', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.OffloadingPalletPrintLog (
        LogId      INT IDENTITY(1, 1) NOT NULL CONSTRAINT PK_OffloadingPalletPrintLog PRIMARY KEY,
        OffloadId  INT          NOT NULL
            CONSTRAINT FK_OffloadingPalletPrintLog_Header REFERENCES dbo.OffloadingBoxHeader (OffloadId),
        PalletNo   VARCHAR(100) NOT NULL,
        PrintedOn  DATETIME     NOT NULL CONSTRAINT DF_OffloadingPalletPrintLog_PrintedOn DEFAULT (GETDATE()),
        UserId     INT          NOT NULL,                  -- pdausers.userid
        UserName   VARCHAR(50)  NOT NULL,
        Printer    VARCHAR(100) NOT NULL,                  -- Bluetooth printer name (address)
        IsReprint  BIT          NOT NULL,
        Status     VARCHAR(10)  NOT NULL,                  -- SENT = label data sent to the printer, FAILED = not sent
        Error      VARCHAR(500) NULL,
        DeviceId   VARCHAR(64)  NOT NULL
    );
    CREATE INDEX IX_OffloadingPalletPrintLog_PalletNo ON dbo.OffloadingPalletPrintLog (PalletNo);
END
GO
GRANT SELECT, UPDATE ON dbo.OffloadingBoxHeader TO BFLPDA;
GRANT SELECT, INSERT ON dbo.OffloadingPalletPrintLog TO BFLPDA;
GO

-- 5c. Reprint permission: a pallet sticker can be printed once after Save by any Supplier Boxes user;
--     printing it again needs 'perm_supplier_boxes_reprint' (Access = 'Y' in PdaMenuMaster and PdaMenuAccess).
--     Not a menu: the PDA drawer ignores it.
IF NOT EXISTS (SELECT 1 FROM dbo.PdaMenuMaster WHERE MenuId = 'perm_supplier_boxes_reprint')
    INSERT INTO dbo.PdaMenuMaster (MenuId, MenuName, Access) VALUES ('perm_supplier_boxes_reprint', 'Supplier Boxes - Reprint Pallet', 'Y');
GO
-- INSERT INTO dbo.PdaMenuAccess (UserId, MenuId, MenuName, Access)
-- VALUES (<userid>, 'perm_supplier_boxes_reprint', 'Supplier Boxes - Reprint Pallet', 'Y');

-- 5d. The PDA login also writes USA.dbo.UsaPallets / KNBBoxes and reads HODATA (group name).
--     BFLPDA already has these on 192.168.5.51; on another server check with
--       SELECT HAS_PERMS_BY_NAME('USA.dbo.UsaPallets', 'OBJECT', 'INSERT'), HAS_PERMS_BY_NAME('USA.dbo.KNBBoxes', 'OBJECT', 'INSERT'),
--              HAS_PERMS_BY_NAME('HODATA.dbo.itemgroup', 'OBJECT', 'SELECT'), HAS_PERMS_BY_NAME('HODATA.dbo.vUSAOrder', 'OBJECT', 'SELECT');

-- 6. Box labels (app 1.10+): the print icon on a saved box prints that box's label (its saved Box No as the barcode).
--    Box label prints are logged in the same print log, with the Box No; pallet sticker rows keep BoxNo NULL.
--    Additive only. Until this runs, the label still prints and the PDA shows that the print could not be recorded.
IF COL_LENGTH('dbo.OffloadingPalletPrintLog', 'BoxNo') IS NULL
    ALTER TABLE dbo.OffloadingPalletPrintLog ADD BoxNo VARCHAR(50) NULL;
GO
-- Rollback of step 6:  ALTER TABLE dbo.OffloadingPalletPrintLog DROP COLUMN BoxNo;

-- 7. Print and verify the pallet before Save, generated box stickers (app 1.11+).
--    Flow: Generate Pallet reserves the Pallet No -> its sticker is printed -> the printed sticker is scanned to verify
--    the pallet -> boxes are scanned; boxes without a sticker get generated Box Nos (<PalletNo>/001, /002 ...) that
--    are printed, stuck on and scanned -> Save. Generate, Print and Scan write ONLY to the reservation and print log
--    tables below: USA.dbo.UsaPallets, USA.dbo.KNBBoxes and OffloadingBoxHeader / Detail are written at Save only,
--    in one transaction that also marks the reservations SAVED.
--    A reserved number is never given out again, whatever its status (its sticker may be printed): the next number is
--    taken after the highest one in UsaPallets / KNBBoxes, the scan record AND these tables. Additive only.
--    Status: OPEN = in progress on a PDA, SAVED = saved by Save, CANCELLED = discarded (Clear, or pending box labels
--    cancelled at Save), EXPIRED = set by IT for abandoned OPEN rows (see the query at the end). Rows are kept.
IF OBJECT_ID('dbo.OffloadingPalletReservation', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.OffloadingPalletReservation (
        PalletNo      VARCHAR(30)  NOT NULL CONSTRAINT PK_OffloadingPalletReservation PRIMARY KEY,
        ContNo        VARCHAR(50)  NOT NULL,
        PONo          VARCHAR(50)  NOT NULL CONSTRAINT DF_OffloadingPalletReservation_PONo DEFAULT (''),
        Seq           INT          NOT NULL,
        GroupName     VARCHAR(100) NULL,
        Remarks       VARCHAR(250) NOT NULL,
        Status        VARCHAR(10)  NOT NULL CONSTRAINT DF_OffloadingPalletReservation_Status DEFAULT ('OPEN'),
        SessionKey    VARCHAR(36)  NOT NULL,               -- = OffloadingBoxHeader.SaveKey of the Save
        UserId        INT          NOT NULL,               -- pdausers.userid
        UserName      VARCHAR(50)  NOT NULL,
        MainUserId    INT          NULL,                   -- fabsmain user id (sticker "User")
        DeviceId      VARCHAR(64)  NOT NULL,
        ReservedOn    DATETIME     NOT NULL CONSTRAINT DF_OffloadingPalletReservation_ReservedOn DEFAULT (GETDATE()),
        PrintCount    INT          NOT NULL CONSTRAINT DF_OffloadingPalletReservation_PrintCount DEFAULT (0),
        LastPrintedOn DATETIME     NULL,
        VerifiedOn    DATETIME     NULL,                   -- printed sticker scanned back on the PDA
        OffloadId     INT          NULL
            CONSTRAINT FK_OffloadingPalletReservation_Header REFERENCES dbo.OffloadingBoxHeader (OffloadId),
        ClosedOn      DATETIME     NULL,                   -- SAVED / CANCELLED / EXPIRED time
        ClosedBy      VARCHAR(50)  NULL
    );
    CREATE INDEX IX_OffloadingPalletReservation_ContNo ON dbo.OffloadingPalletReservation (ContNo);
    CREATE INDEX IX_OffloadingPalletReservation_SessionKey ON dbo.OffloadingPalletReservation (SessionKey);
END
GO
IF OBJECT_ID('dbo.OffloadingBoxReservation', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.OffloadingBoxReservation (
        BoxNo         VARCHAR(35)  NOT NULL CONSTRAINT PK_OffloadingBoxReservation PRIMARY KEY,  -- = KNBBoxes.Boxno
        PalletNo      VARCHAR(30)  NOT NULL
            CONSTRAINT FK_OffloadingBoxReservation_Pallet REFERENCES dbo.OffloadingPalletReservation (PalletNo),
        ContNo        VARCHAR(50)  NOT NULL,
        Seq           INT          NOT NULL,
        BatchKey      VARCHAR(36)  NOT NULL,               -- PDA request id: a retried Generate returns the same boxes
        Status        VARCHAR(10)  NOT NULL CONSTRAINT DF_OffloadingBoxReservation_Status DEFAULT ('OPEN'),
        UserId        INT          NOT NULL,
        UserName      VARCHAR(50)  NOT NULL,
        DeviceId      VARCHAR(64)  NOT NULL,
        ReservedOn    DATETIME     NOT NULL CONSTRAINT DF_OffloadingBoxReservation_ReservedOn DEFAULT (GETDATE()),
        PrintCount    INT          NOT NULL CONSTRAINT DF_OffloadingBoxReservation_PrintCount DEFAULT (0),
        LastPrintedOn DATETIME     NULL,
        ClosedOn      DATETIME     NULL
    );
    CREATE INDEX IX_OffloadingBoxReservation_PalletNo ON dbo.OffloadingBoxReservation (PalletNo);
    CREATE INDEX IX_OffloadingBoxReservation_ContNo ON dbo.OffloadingBoxReservation (ContNo);
    CREATE INDEX IX_OffloadingBoxReservation_BatchKey ON dbo.OffloadingBoxReservation (BatchKey);
END
GO
-- Prints before Save (no OffloadId yet): pallet stickers and generated box labels, one row per attempt.
-- Prints of saved pallets keep going to OffloadingPalletPrintLog.
IF OBJECT_ID('dbo.OffloadingLabelPrintLog', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.OffloadingLabelPrintLog (
        LogId      INT IDENTITY(1, 1) NOT NULL CONSTRAINT PK_OffloadingLabelPrintLog PRIMARY KEY,
        LabelType  VARCHAR(10)  NOT NULL,                  -- PALLET / BOX
        PalletNo   VARCHAR(30)  NOT NULL,
        BoxNo      VARCHAR(35)  NULL,
        PrintedOn  DATETIME     NOT NULL CONSTRAINT DF_OffloadingLabelPrintLog_PrintedOn DEFAULT (GETDATE()),
        UserId     INT          NOT NULL,
        UserName   VARCHAR(50)  NOT NULL,
        Printer    VARCHAR(100) NOT NULL,
        IsReprint  BIT          NOT NULL,
        Status     VARCHAR(10)  NOT NULL,                  -- SENT = label data sent to the printer, FAILED = not sent
        Error      VARCHAR(500) NULL,
        DeviceId   VARCHAR(64)  NOT NULL
    );
    CREATE INDEX IX_OffloadingLabelPrintLog_PalletNo ON dbo.OffloadingLabelPrintLog (PalletNo);
END
GO
-- Box source in the scan record: EXISTING = supplier sticker, GENERATED = sticker generated on the PDA. NULL = before 1.11.
IF COL_LENGTH('dbo.OffloadingBoxDetail', 'BoxSource') IS NULL
    ALTER TABLE dbo.OffloadingBoxDetail ADD BoxSource VARCHAR(10) NULL;
GO
GRANT SELECT, INSERT, UPDATE ON dbo.OffloadingPalletReservation TO BFLPDA;
GRANT SELECT, INSERT, UPDATE ON dbo.OffloadingBoxReservation TO BFLPDA;
GRANT SELECT, INSERT ON dbo.OffloadingLabelPrintLog TO BFLPDA;
GO
-- Abandoned reservations (OPEN for more than 2 days: PDA reset, user left). Their numbers stay used; to close them:
--   UPDATE dbo.OffloadingBoxReservation SET Status = 'EXPIRED', ClosedOn = GETDATE()
--   WHERE Status = 'OPEN' AND PalletNo IN (SELECT PalletNo FROM dbo.OffloadingPalletReservation
--                                          WHERE Status = 'OPEN' AND ReservedOn < DATEADD(DAY, -2, GETDATE()));
--   UPDATE dbo.OffloadingPalletReservation SET Status = 'EXPIRED', ClosedOn = GETDATE(), ClosedBy = 'IT'
--   WHERE Status = 'OPEN' AND ReservedOn < DATEADD(DAY, -2, GETDATE());

-- 8. Reprint limit for the reserved pallet sticker, printer status in the print log (app 1.12+).
--    Any Supplier Boxes user may reprint a reserved pallet's sticker (before Save) up to PalletStickerMaxReprints
--    times after its first print (default 4, 0 to 20). Only prints sent to the printer count (reservation
--    PrintCount); a print refused because the printer reported a problem does not. The limit is checked on the
--    server. Saved pallets keep the old rule (reprint needs perm_supplier_boxes_reprint). Additive only.
IF OBJECT_ID('dbo.OffloadingSetting', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.OffloadingSetting (
        SettingName  VARCHAR(50)  NOT NULL CONSTRAINT PK_OffloadingSetting PRIMARY KEY,
        SettingValue VARCHAR(100) NOT NULL,
        UpdatedOn    DATETIME     NOT NULL CONSTRAINT DF_OffloadingSetting_UpdatedOn DEFAULT (GETDATE()),
        UpdatedBy    VARCHAR(50)  NULL
    );
END
GO
IF NOT EXISTS (SELECT 1 FROM dbo.OffloadingSetting WHERE SettingName = 'PalletStickerMaxReprints')
    INSERT INTO dbo.OffloadingSetting (SettingName, SettingValue, UpdatedBy) VALUES ('PalletStickerMaxReprints', '4', 'SETUP');
GO
-- One row per Print / Reprint Pallet Sticker request: RequestId (a retried log is written once), AttemptNo (1 = first
-- print), PrinterStatus (READY, UNKNOWN = printer did not report, OFFLINE, PAPER_OUT, HEAD_OPEN, PAUSED, RIBBON_OUT,
-- ERROR = send failed). Box label rows leave them NULL.
IF COL_LENGTH('dbo.OffloadingLabelPrintLog', 'RequestId') IS NULL
    ALTER TABLE dbo.OffloadingLabelPrintLog ADD RequestId VARCHAR(36) NULL;
IF COL_LENGTH('dbo.OffloadingLabelPrintLog', 'AttemptNo') IS NULL
    ALTER TABLE dbo.OffloadingLabelPrintLog ADD AttemptNo INT NULL;
IF COL_LENGTH('dbo.OffloadingLabelPrintLog', 'PrinterStatus') IS NULL
    ALTER TABLE dbo.OffloadingLabelPrintLog ADD PrinterStatus VARCHAR(20) NULL;
GO
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'IX_OffloadingLabelPrintLog_RequestId'
                                          AND object_id = OBJECT_ID('dbo.OffloadingLabelPrintLog'))
    CREATE INDEX IX_OffloadingLabelPrintLog_RequestId ON dbo.OffloadingLabelPrintLog (RequestId);
GO
GRANT SELECT ON dbo.OffloadingSetting TO BFLPDA;
GO
-- Change the limit for this warehouse (the PDA reads it at every print):
--   UPDATE dbo.OffloadingSetting SET SettingValue = '4', UpdatedOn = GETDATE(), UpdatedBy = '<your name>'
--   WHERE SettingName = 'PalletStickerMaxReprints';
-- Rollback of step 8 (the app then uses the default of 4; an app before 1.12 ignores all of it):
--   DROP INDEX IX_OffloadingLabelPrintLog_RequestId ON dbo.OffloadingLabelPrintLog;
--   ALTER TABLE dbo.OffloadingLabelPrintLog DROP COLUMN RequestId, AttemptNo, PrinterStatus;
--   DROP TABLE dbo.OffloadingSetting;

-- 9. Reuse of cancelled pallet numbers that were never printed (app 1.13+). Replaces the step 7 rule "a reserved
--    number is never given out again" for one case only: a CANCELLED reservation proven never printed. Generate Pallet
--    then gives out the lowest such sequence of the container (formatted with the current PO, e.g. AEINT7475-487828/002
--    for a cancelled AEINT7475-487827/002), else the next sequence after every saved pallet and every reservation.
--    Proof of "never printed": PrintTracked = 1 (row made by 1.13+, which records every print request BEFORE the
--    label can reach a printer) AND PrintRequestedOn IS NULL AND PrintCount = 0 AND no LastPrintedOn / VerifiedOn /
--    OffloadId AND no OffloadingLabelPrintLog or OffloadingBoxReservation row. Rows made by older apps (PrintTracked
--    = 0) cannot prove it and are never reused. The sequence must also be absent from USA.dbo.UsaPallets and the
--    Supplier Boxes scan record. All under the container lock (sp_getapplock), as Generate and Save already are.
--    Reuse reopens the same row (one row per container + sequence, unique index below); its earlier state is copied
--    to OffloadingPalletReservationHistory first. Additive only: an app before 1.13 ignores all of it.
IF COL_LENGTH('dbo.OffloadingPalletReservation', 'PrintTracked') IS NULL
    ALTER TABLE dbo.OffloadingPalletReservation
        ADD PrintTracked BIT NOT NULL CONSTRAINT DF_OffloadingPalletReservation_PrintTracked DEFAULT (0);
IF COL_LENGTH('dbo.OffloadingPalletReservation', 'PrintRequestedOn') IS NULL
    ALTER TABLE dbo.OffloadingPalletReservation ADD PrintRequestedOn DATETIME NULL;   -- first print request
IF COL_LENGTH('dbo.OffloadingPalletReservation', 'ReuseCount') IS NULL
    ALTER TABLE dbo.OffloadingPalletReservation
        ADD ReuseCount INT NOT NULL CONSTRAINT DF_OffloadingPalletReservation_ReuseCount DEFAULT (0);
GO
IF OBJECT_ID('dbo.OffloadingPalletReservationHistory', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.OffloadingPalletReservationHistory (
        HistoryId        INT IDENTITY(1, 1) NOT NULL CONSTRAINT PK_OffloadingPalletReservationHistory PRIMARY KEY,
        PalletNo         VARCHAR(30)  NOT NULL,            -- the cancelled reservation as it was before reuse
        ContNo           VARCHAR(50)  NOT NULL,
        PONo             VARCHAR(50)  NOT NULL,
        Seq              INT          NOT NULL,
        GroupName        VARCHAR(100) NULL,
        Remarks          VARCHAR(250) NOT NULL,
        Status           VARCHAR(10)  NOT NULL,
        SessionKey       VARCHAR(36)  NOT NULL,
        UserId           INT          NOT NULL,
        UserName         VARCHAR(50)  NOT NULL,
        MainUserId       INT          NULL,
        DeviceId         VARCHAR(64)  NOT NULL,
        ReservedOn       DATETIME     NOT NULL,
        PrintCount       INT          NOT NULL,
        ClosedOn         DATETIME     NULL,
        ClosedBy         VARCHAR(50)  NULL,
        ReusedAsPalletNo VARCHAR(30)  NOT NULL,            -- the number given out again (same sequence)
        ReusedSessionKey VARCHAR(36)  NOT NULL,
        ReusedBy         VARCHAR(50)  NOT NULL,
        ReusedOn         DATETIME     NOT NULL CONSTRAINT DF_OffloadingPalletReservationHistory_ReusedOn DEFAULT (GETDATE())
    );
    CREATE INDEX IX_OffloadingPalletReservationHistory_ContNo ON dbo.OffloadingPalletReservationHistory (ContNo, Seq);
END
GO
-- One reservation row per container + sequence (the sequence is shared by all POs of the container). Created only
-- when the existing rows allow it; otherwise the duplicates are listed and IT must resolve them first.
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'UX_OffloadingPalletReservation_ContSeq'
                                          AND object_id = OBJECT_ID('dbo.OffloadingPalletReservation'))
BEGIN
    IF EXISTS (SELECT 1 FROM dbo.OffloadingPalletReservation GROUP BY ContNo, Seq HAVING COUNT(*) > 1)
    BEGIN
        PRINT 'UX_OffloadingPalletReservation_ContSeq NOT created: duplicate ContNo + Seq rows:';
        SELECT ContNo, Seq, COUNT(*) AS Rows FROM dbo.OffloadingPalletReservation GROUP BY ContNo, Seq HAVING COUNT(*) > 1;
    END
    ELSE
        CREATE UNIQUE INDEX UX_OffloadingPalletReservation_ContSeq ON dbo.OffloadingPalletReservation (ContNo, Seq);
END
GO
GRANT SELECT, INSERT ON dbo.OffloadingPalletReservationHistory TO BFLPDA;
GO
-- Rows cancelled before 1.13 are never reused automatically (no record of their print requests). Only after checking
-- that NO sticker of a pallet exists, IT may release such a row (it must have no print log and no box labels):
--   UPDATE r SET PrintTracked = 1 FROM dbo.OffloadingPalletReservation r
--   WHERE r.PalletNo = '<PalletNo>' AND r.Status = 'CANCELLED' AND r.PrintCount = 0 AND r.LastPrintedOn IS NULL
--     AND r.VerifiedOn IS NULL AND r.OffloadId IS NULL AND r.PrintRequestedOn IS NULL
--     AND NOT EXISTS (SELECT 1 FROM dbo.OffloadingLabelPrintLog l WHERE l.PalletNo = r.PalletNo)
--     AND NOT EXISTS (SELECT 1 FROM dbo.OffloadingBoxReservation b WHERE b.PalletNo = r.PalletNo);
-- Reused numbers:
--   SELECT * FROM dbo.OffloadingPalletReservationHistory ORDER BY ReusedOn DESC;
-- Rollback of step 9 (the app then gives out the next number only, as 1.12; history is lost with the table):
--   DROP INDEX UX_OffloadingPalletReservation_ContSeq ON dbo.OffloadingPalletReservation;
--   DROP TABLE dbo.OffloadingPalletReservationHistory;
--   ALTER TABLE dbo.OffloadingPalletReservation DROP CONSTRAINT DF_OffloadingPalletReservation_PrintTracked;
--   ALTER TABLE dbo.OffloadingPalletReservation DROP CONSTRAINT DF_OffloadingPalletReservation_ReuseCount;
--   ALTER TABLE dbo.OffloadingPalletReservation DROP COLUMN PrintTracked, PrintRequestedOn, ReuseCount;

-- Rollback of step 7 (app back to 1.10; pallets saved meanwhile stay normal pallets):
--   DROP TABLE dbo.OffloadingBoxReservation; DROP TABLE dbo.OffloadingPalletReservation; DROP TABLE dbo.OffloadingLabelPrintLog;
--   ALTER TABLE dbo.OffloadingBoxDetail DROP COLUMN BoxSource;

-- Rollback of step 5 (only if the app is rolled back to 1.08 or older; pallets already written to
-- USA.dbo.UsaPallets / KNBBoxes stay, they are normal pallets):
--   DROP TABLE dbo.OffloadingPalletPrintLog;
--   DROP INDEX IX_OffloadingBoxHeader_PalletNo ON dbo.OffloadingBoxHeader;
--   DROP INDEX IX_OffloadingBoxHeader_SaveKey ON dbo.OffloadingBoxHeader;
--   DROP INDEX IX_OffloadingBoxDetail_PalletNo ON dbo.OffloadingBoxDetail;
--   ALTER TABLE dbo.OffloadingBoxHeader DROP CONSTRAINT DF_OffloadingBoxHeader_PrintCount;
--   ALTER TABLE dbo.OffloadingBoxHeader DROP COLUMN PalletNo, GroupName, Remarks, SaveKey, MainUserId, PrintCount, LastPrintedOn;
--   ALTER TABLE dbo.OffloadingBoxDetail DROP COLUMN PalletNo;
--   DELETE FROM dbo.PdaMenuAccess WHERE MenuId = 'perm_supplier_boxes_reprint';
--   DELETE FROM dbo.PdaMenuMaster WHERE MenuId = 'perm_supplier_boxes_reprint';
