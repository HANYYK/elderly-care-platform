"""Exercise the community migration and demo lifecycle in the disposable test database."""
import tempfile
from pathlib import Path
import pymysql
from isolated_tests import ROOT, database
from demo_batch import run, COUNTS, NAMES


with database() as (env, _), tempfile.TemporaryDirectory() as tmp:
    with pymysql.connect(host='127.0.0.1', port=int(env['DB_PORT']), user='root', password=env['DB_PASSWORD'],
                         database='elderly_care_db', charset='utf8mb4') as db:
        cur = db.cursor()
        cur.execute("INSERT INTO community_info(community_name,community_code) VALUES('西双湖社区','DEMO_TEST')")
        cur.execute("UPDATE community_info SET community_name=concat('颐邻·',community_name) WHERE id in (1,2)")
        migration = (ROOT/'database/migration/V16__community_names.sql').read_text(encoding='utf8')
        for _ in range(2):
            for sql in migration.split(';'):
                if sql.strip():
                    cur.execute(sql)
        cur.execute('SELECT community_name FROM community_info ORDER BY id')
        assert [r[0] for r in cur.fetchall()] == NAMES
        db.commit()
        def counts():
            cur.execute('SHOW TABLES')
            return {t:cur.execute(f'SELECT id FROM {t}') for (t,) in cur.fetchall()}
        before = counts()
        run(db,'apply',Path(tmp))
        # Recreate legacy labels, then verify the migration restores the generated rows exactly.
        cur.execute("UPDATE sys_user SET real_name=concat(real_name,'（演示）'), update_time=update_time WHERE username='hlv161e01'")
        cur.execute("UPDATE service_order SET remark='演示订单，请勿实际上门', update_time=update_time WHERE order_no='HLV161O001'")
        cur.execute("""UPDATE service_order SET service_details=JSON_SET(service_details,'$.hospital','演示医院'),
                    update_time=update_time WHERE order_no='HLV161O003'""")
        v17 = (ROOT/'database/migration/V17__sample_labels.sql').read_text(encoding='utf8')
        for _ in range(2):
            for sql in v17.split(';'):
                if sql.strip():
                    cur.execute(sql)
        cur.execute("SELECT real_name FROM sys_user WHERE username='hlv161e01'")
        assert '演示' not in cur.fetchone()[0]
        cur.execute("SELECT remark FROM service_order WHERE order_no='HLV161O001'")
        assert cur.fetchone()[0] == '仅限线上处理，请勿致电或上门'
        cur.execute("SELECT service_details->>'$.hospital' FROM service_order WHERE order_no='HLV161O003'")
        assert cur.fetchone()[0] == '社区卫生服务中心'
        after = counts()
        run(db,'apply',Path(tmp))
        assert counts() == after
        for cid in (1,2,3):
            cur.execute("SELECT order_status,COUNT(*) FROM service_order WHERE community_id=%s AND order_no LIKE 'HLV16%%' GROUP BY order_status", (cid,))
            assert dict(cur.fetchall()) == COUNTS
        cur.execute("""SELECT COUNT(*) FROM service_order o JOIN elder_profile e ON e.id=o.elder_id
            JOIN sys_user u ON u.id=o.requester_user_id LEFT JOIN order_dispatch d ON d.order_id=o.id
            LEFT JOIN service_staff s ON s.id=d.staff_id
            WHERE o.order_no LIKE 'HLV16%' AND (o.community_id<>e.community_id OR u.community_id<>o.community_id
            OR s.community_id<>o.community_id OR (e.user_id<>u.id AND NOT EXISTS
            (SELECT 1 FROM family_relation r WHERE r.elder_id=e.id AND r.family_user_id=u.id AND r.bind_status='APPROVED')))""")
        assert cur.fetchone()[0]==0
        run(db,'rollback',Path(tmp))
        assert counts() == before
        print('Migration, repeat import, order distribution, community scope, family authorization and rollback passed')
