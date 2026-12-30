-- Warehouse > Build Box from Transfer (menu id nav_build_box_transfer; BoxFromTransferRepository.kt).
-- Uses the existing tables (USA.dbo.UPCBoxHead / UPCBoxDet, the shops' TransferHeader / TransferDetail), and in BFLDATA:
--   BuildBoxTransferLog  the transfers to box (read only; status 'N' = open). Filled outside this app, NOT created here:
--                        without it the screen refuses every scan.
-- Run on EACH warehouse SQL Server that will use the screen. Safe to run again: every step checks first.
USE BFLDATA;
GO

-- Speeds up the "already boxed" check, which searches UPCBoxHead.OldBoxNo at every scan and save (the KSA server has this
-- index already). Works without it, but reads the whole table. Creating it blocks the table for a while: run it outside
-- working hours.
-- IF NOT EXISTS (SELECT 1 FROM USA.sys.index_columns k JOIN USA.sys.columns c ON c.object_id = k.object_id AND c.column_id = k.column_id
--                WHERE k.object_id = OBJECT_ID('USA.dbo.UPCBoxHead') AND k.key_ordinal = 1 AND c.name = 'OldBoxNo')
--     CREATE NONCLUSTERED INDEX oldboxno ON USA.dbo.UPCBoxHead (OldBoxNo);
-- GO

-- Menu permission (role-based security). The menu shows only for users with MenuId 'nav_build_box_transfer'
-- and Access = 'Y' in both PdaMenuMaster and PdaMenuAccess. The app checks it again on the server for every call.
IF NOT EXISTS (SELECT 1 FROM dbo.PdaMenuMaster WHERE MenuId = 'nav_build_box_transfer')
    INSERT INTO dbo.PdaMenuMaster (MenuId, MenuName, Access) VALUES ('nav_build_box_transfer', 'Build Box from Transfer', 'Y');
GO

-- Grant the menu to users (set the user names; they log in again to see it):
-- INSERT INTO dbo.PdaMenuAccess (UserId, MenuId, MenuName, Access)
-- SELECT u.userid, 'nav_build_box_transfer', 'Build Box from Transfer', 'Y'
-- FROM dbo.pdausers u
-- WHERE u.username IN ('<username>')
--   AND NOT EXISTS (SELECT 1 FROM dbo.PdaMenuAccess b WHERE b.UserId = u.userid AND b.MenuId = 'nav_build_box_transfer');
