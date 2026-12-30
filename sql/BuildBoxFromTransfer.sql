-- Warehouse > Build Box from Transfer (menu id nav_build_box_transfer; BoxFromTransferRepository.kt).
-- Uses the existing tables (USA.dbo.UPCBoxHead / UPCBoxDet, the shops' TransferHeader / TransferDetail): no schema change.
-- This script only adds the menu permission.
-- Run on EACH warehouse SQL Server that will use the screen. Safe to run again: every step checks first.
USE BFLDATA;
GO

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
