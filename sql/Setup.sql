-- BFLWH setup on the AWS / cloud SQL Server (BFLDATA).
USE BFLDATA;
GO

-- 1. App version control (VersionCheck.kt). One row per app; BFLWH has its own row,
--    separate from the old 'BFLWarehouse' app.
--      no row            -> no version control, login allowed
--      active <> 'Y'     -> control off, login allowed
--      active = 'Y'      -> installed version (versionName in app\build.gradle.kts) must be >= version
--    Versions are dotted numbers compared part by part (1.10 > 1.9). Raise version here after
--    publishing a new APK to force PDAs to update.
--    Check the column list against the existing row first: SELECT * FROM appversion WHERE app = 'BFLWarehouse'
IF NOT EXISTS (SELECT 1 FROM dbo.appversion WHERE app = 'BFLWH')
    INSERT INTO dbo.appversion (app, version, active) VALUES ('BFLWH', '1.00', 'Y');
GO
