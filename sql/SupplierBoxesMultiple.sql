-- Robo > Supplier Boxes Multiple (menu id nav_supplier_boxes_multiple; SupplierBoxesMultipleRepository.kt).
-- Saves to the SAME tables as Supplier Boxes (BFLDATA.dbo.OffloadingBoxHeader / OffloadingBoxDetail):
-- run sql/OffloadingBoxes.sql first if they are not set up. This script only adds the menu permission.
-- Run on EACH warehouse SQL Server that will use the screen. Safe to run again: every step checks first.
USE BFLDATA;
GO

-- Menu permission (role-based security). The menu shows only for users with MenuId 'nav_supplier_boxes_multiple'
-- and Access = 'Y' in both PdaMenuMaster and PdaMenuAccess. Independent of Supplier Boxes (nav_offloading_boxes).
IF NOT EXISTS (SELECT 1 FROM dbo.PdaMenuMaster WHERE MenuId = 'nav_supplier_boxes_multiple')
    INSERT INTO dbo.PdaMenuMaster (MenuId, MenuName, Access) VALUES ('nav_supplier_boxes_multiple', 'Supplier Boxes Multiple', 'Y');
GO

-- Grant the menu to the users who already have Supplier Boxes (adjust the user list as needed):
-- INSERT INTO dbo.PdaMenuAccess (UserId, MenuId, MenuName, Access)
-- SELECT a.UserId, 'nav_supplier_boxes_multiple', 'Supplier Boxes Multiple', 'Y'
-- FROM dbo.PdaMenuAccess a
-- WHERE a.MenuId = 'nav_offloading_boxes' AND a.Access = 'Y'
--   AND NOT EXISTS (SELECT 1 FROM dbo.PdaMenuAccess b WHERE b.UserId = a.UserId AND b.MenuId = 'nav_supplier_boxes_multiple');
