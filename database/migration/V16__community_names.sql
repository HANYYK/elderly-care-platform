-- 仅处理名称开头的旧品牌，保留社区编码、绑定关系以及其他名称。
USE elderly_care_db;
SET NAMES utf8mb4;
UPDATE community_info
SET community_name = TRIM(SUBSTRING(community_name, 4))
WHERE LEFT(community_name, 3) = '颐邻·'
  AND CHAR_LENGTH(TRIM(SUBSTRING(community_name, 4))) >= 2;
