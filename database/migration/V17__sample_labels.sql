-- 安颐云：只匹配预置编号与原始文案，保留用户自行修改的内容和所有批次标识。
USE elderly_care_db;
SET NAMES utf8mb4;
START TRANSACTION;

UPDATE sys_user SET real_name = REPLACE(real_name, '（演示）', ''), update_time=update_time
WHERE username REGEXP '^hlv16[123][efw][0-9]{2}$' AND RIGHT(real_name, 4)='（演示）';
UPDATE sys_user SET real_name='社区调度', update_time=update_time
WHERE username REGEXP '^hlv16[123]d01$' AND real_name='演示调度（停用）' AND status=0;
UPDATE service_staff SET staff_name=REPLACE(staff_name,'（演示）',''), update_time=update_time
WHERE staff_code REGEXP '^HLV16[123]W[0-9]{2}$' AND RIGHT(staff_name,4)='（演示）';
UPDATE elder_profile SET name=REPLACE(name,'（演示）',''),
    emergency_contact_name=REPLACE(emergency_contact_name,'（演示）',''),
    address=REPLACE(REPLACE(address,'演示苑','和悦里'),'（模拟地址）',''), update_time=update_time
WHERE elder_code REGEXP '^HLV16[123]E[0-9]{2}$';

UPDATE family_relation r JOIN elder_profile e ON e.id=r.elder_id JOIN sys_user u ON u.id=r.family_user_id
SET r.review_remark=REPLACE(r.review_remark,'演示资料','资料'), r.update_time=r.update_time
WHERE LEFT(e.elder_code,5)='HLV16' AND LEFT(u.username,5)='hlv16'
  AND r.review_remark IN ('演示资料已核对','演示资料待补齐');
UPDATE service_order SET
    service_address=REPLACE(REPLACE(service_address,'演示苑','和悦里'),'（模拟地址）',''),
    remark=IF(remark='演示订单，请勿实际上门','仅限线上处理，请勿致电或上门',remark),
    review_remark=IF(review_remark='演示审核通过','审核通过',review_remark),
    service_details=IF(service_details->>'$.hospital'='演示医院',
        JSON_SET(service_details,'$.hospital','社区卫生服务中心'),service_details),
    update_time=update_time
WHERE order_no REGEXP '^HLV16[123]O[0-9]{3}$';
UPDATE service_follow_up_record r JOIN service_follow_up f ON f.id=r.follow_id
JOIN service_evaluation v ON v.id=f.evaluation_id JOIN service_order o ON o.id=v.order_id
SET r.note='下次服务前请提前联系'
WHERE LEFT(o.order_no,5)='HLV16' AND r.note='演示回访，已确认下次提前联系';

UPDATE community_info SET address=REPLACE(address,'示范路','路'),
    remark=IF(remark='第一批示范智慧养老社区','社区居家养老服务',remark), update_time=update_time
WHERE community_code IN ('COMM_SUN','COMM_LAKE') AND address IN ('阳光示范路100号社区服务中心','翠湖示范路200号社区居家养老驿站');
UPDATE elder_profile SET address=REPLACE(address,'社区示范路','社区'), update_time=update_time
WHERE elder_code IN ('ELD20260001','ELD20260002','ELD20260003')
AND address IN ('阳光社区示范路阳光花园1号楼101室','阳光社区示范路阳光花园5号楼304室','翠湖社区示范路翠湖雅苑3号楼202室');
UPDATE service_order o JOIN elder_profile e ON o.elder_id=e.id
SET o.service_address=e.address, o.update_time=o.update_time
WHERE e.elder_code IN ('ELD20260001','ELD20260002','ELD20260003')
AND o.service_address IN ('阳光社区示范路阳光花园1号楼101室','阳光社区示范路阳光花园5号楼304室','翠湖社区示范路翠湖雅苑3号楼202室')
AND REPLACE(o.service_address,'社区示范路','社区')=e.address;
COMMIT;
