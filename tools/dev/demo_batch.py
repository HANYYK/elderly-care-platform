"""Add a named, repeatable batch of synthetic data. Requires PyMySQL and bcrypt."""
import argparse
import csv
import hashlib
import json
import os
import secrets
from datetime import datetime, timedelta
from pathlib import Path

import bcrypt
import pymysql

BATCH = 'HLV16'
NAMES = ['阳光社区', '翠湖社区', '西双湖社区']
COUNTS = dict(PENDING_REVIEW=5, REVIEW_REJECTED=2, PENDING_DISPATCH=5, DISPATCHED=4,
              ACCEPTED=4, IN_SERVICE=3, PENDING_CONFIRM=4, COMPLETED=6, EVALUATED=14, CANCELLED=3)
TASKS = {'MEAL': '确认取餐、配送到达、确认接收', 'CLEANING': '地面清洁、家具擦拭',
         'ESCORT': '陪同挂号、陪同候诊、协助取药'}
ROLES = {'ELDER': '老人', 'FAMILY': '家属', 'WORKER': '护理员'}
MIN = timedelta(minutes=1)
DAY = timedelta(days=1)


def check(condition, message):
    if not condition:
        raise ValueError(message)


def encode(obj):
    return json.dumps(obj, ensure_ascii=False, default=str, sort_keys=True)


class Batch:
    def __init__(self, db):
        self.cur = db.cursor(pymysql.cursors.DictCursor)
        self.ids = {}
        self.accounts = []
        self.now = self.rows('SELECT NOW() AS t')[0]['t']

    def rows(self, sql, args=()):
        self.cur.execute(sql, args)
        return self.cur.fetchall()

    def add(self, table, **fields):
        columns = ','.join(fields)
        values = ','.join(['%s'] * len(fields))
        self.cur.execute(f'INSERT INTO {table} ({columns}) VALUES ({values})', tuple(fields.values()))
        key = self.cur.lastrowid
        self.ids.setdefault(table, []).append(key)
        return key

    def digest(self):
        # Refuse automatic removal after edits to any imported business row.
        digest = hashlib.sha256()
        for table, ids in self.ids.items():
            check(table.isidentifier() and table.isascii(), 'Invalid table')
            rows = self.rows(f'SELECT * FROM {table} WHERE id IN %s ORDER BY id FOR UPDATE', (ids,))
            check(len(rows) == len(ids), 'Missing batch rows: ' + table)
            for row in rows:
                if table == 'sys_user':
                    row.pop('last_login_time')
                    row.pop('update_time')
                digest.update(encode(row).encode())
        return digest.hexdigest()

    def rollback(self, manifest):
        self.ids = manifest['ids']
        check(self.digest() == manifest['digest'], 'Batch changed. Review before rollback.')
        for table, ids in reversed(list(self.ids.items())):
            self.cur.execute(f'DELETE FROM {table} WHERE id IN %s', (ids,))

    def populate(self, number, name):
        communities = self.rows('SELECT id FROM community_info WHERE community_name=%s AND deleted=0 AND status=1 FOR UPDATE', (name,))
        check(len(communities) == 1, 'Missing or ambiguous community: ' + name)
        cid = communities[0]['id']
        prefix = f'{BATCH}{number}'
        roles = {r['role_code']: r['id'] for r in self.rows('SELECT id, role_code FROM sys_role WHERE deleted=0 AND status=1')}
        items = {r['category']: r for r in self.rows(
            "SELECT * FROM service_item WHERE community_id IS NULL AND deleted=0 AND status=1 ORDER BY id")}
        skills = {r['skill_code']: r['id'] for r in self.rows('SELECT id,skill_code FROM service_skill WHERE status=1 AND deleted=0')}
        surnames = ['沈顾许何周林唐季曹夏高陶', '陆徐谢苏胡秦魏邵马朱韩冯', '郑李杨陈钱吴罗江赵宋丁叶'][number-1]
        created = self.now - 60*DAY

        def user(role, i, person, gender):
            login = f'{prefix.lower()}{role[0].lower()}{i+1:02}'
            password = 'Hn7!' + secrets.token_hex(7)
            phone = f'199{number:02}{"EFWD".index(role[0])}{i+1:05}'
            check(not self.rows('SELECT id FROM sys_user WHERE phone=%s', (phone,)), 'Phone conflict')
            enabled = role in ROLES
            uid = self.add('sys_user', username=login, real_name=person, gender=gender,
                           password_hash=bcrypt.hashpw(password.encode(), bcrypt.gensalt(10)).decode(),
                           phone=phone, community_id=cid, user_type=role, status=int(enabled), create_time=created)
            self.add('sys_user_role', user_id=uid, role_id=roles[role], create_time=created)
            if enabled:
                self.accounts.append([name, ROLES[role], person, login, password, 'https://'+role.lower()+'.truse.cn/'])
            return uid, phone

        # Keep simulated reviews separate from real operators' activity.
        actor = user('DISPATCHER', 0, '社区调度', 0)[0]
        family = []
        for i, given in enumerate('晨阳 佳宁 建华 晓芸 文博 静雅 明远 小雨'.split()):
            person = surnames[i] + given
            family.append((*user('FAMILY', i, person, 1+i%2), person))
        elders = []
        for i, given in enumerate('志远 秀兰 国栋 桂芳 永康 玉梅 立新 慧珍 建国 秋月 德安 淑琴'.split()):
            person = surnames[i] + given
            uid, phone = user('ELDER', i, person, 1+i%2)
            address = f'{name}和悦里{1+i//4}栋{(i%4+1)*100+number}室'
            contact, contact_phone, contact_name = family[i%8]
            eid = self.add('elder_profile', community_id=cid, elder_code=f'{prefix}E{i+1:02}',
                           user_id=uid, name=person, gender=1+i%2, phone=phone, address=address,
                           birth_date=f'{self.now.year-66-i*2}-{i+1:02}-12',
                           living_status=['ALONE','COUPLE','WITH_FAMILY'][i%3],
                           care_level=['SELF_CARE','MILD','MODERATE','SEVERE'][i%4],
                           health_tags=['日常陪伴','饮食照护','行动辅助','居家照护'][i%4],
                           emergency_contact_name=contact_name, emergency_contact_phone=contact_phone,
                           create_time=created)
            if i < 8:
                status = 'APPROVED' if i < 6 else ('PENDING' if i == 6 else 'REJECTED')
                self.add('family_relation', elder_id=eid, family_user_id=contact,
                         relation_type=['SON','DAUGHTER','SPOUSE','OTHER'][i%4],
                         is_primary=int(status=='APPROVED'), bind_status=status,
                         reviewer_id=None if status=='PENDING' else actor,
                         review_remark={'APPROVED':'资料已核对','PENDING':None,'REJECTED':'资料待补齐'}[status],
                         create_time=created+DAY)
            elders.append((eid, uid, contact if i<6 else None, phone, address))

        workers, shifts = [], {}
        def shift(w, date, slot):
            key = w, date, slot
            if key not in shifts:
                shifts[key] = self.add('staff_schedule', community_id=cid, staff_id=workers[w],
                    work_date=date, shift_slot=slot, max_orders=3, create_time=created,
                    schedule_status='OFF' if date < self.now.date() else 'AVAILABLE')
            return shifts[key]

        for w, given in enumerate('晓楠 海涛 丽萍 志刚 燕玲'.split()):
            person = surnames[11-w] + given
            uid, phone = user('WORKER', w, person, 2-w%2)
            staff = self.add('service_staff', community_id=cid, staff_code=f'{prefix}W{w+1:02}',
                             user_id=uid, staff_name=person, gender=2-w%2, phone=phone, work_years=3+w*2,
                             job_title=['送餐护理员','保洁护理员','陪诊护理员','陪伴护理员','综合护理员'][w],
                             create_time=created)
            workers.append(staff)
            for code in [['MEAL','CLEAN'],['CLEAN','BATH'],['ESCORT','REHAB'],['REHAB','MEAL'],['CLEAN','ESCORT','MEAL']][w]:
                self.add('staff_skill_rel', staff_id=staff, skill_id=skills['SKILL_'+code],
                         cert_level=['STANDARD','SENIOR','EXPERT'][w%3], create_time=created)
            for day in range(1,8):
                for slot in ('MORNING','AFTERNOON'):
                    shift(w, (self.now+day*DAY).date(), slot)

        for n, status in enumerate(s for s, count in COUNTS.items() for _ in range(count)):
            eid, owner, relative, phone, address = elders[n%12]
            requester = relative if relative and (n//12)%2 else owner
            w = n%5
            category = ['MEAL','CLEANING','ESCORT','COMPANION','CLEANING'][w]
            slot = 'MORNING' if w%2==0 else 'AFTERNOON'
            if status=='IN_SERVICE':
                slot = 'MORNING' if self.now.hour<12 else ('AFTERNOON' if self.now.hour<18 else 'EVENING')
                if w==0 and slot!='MORNING':
                    category='CLEANING'
            item = items[category]
            tasks = TASKS.get(category)
            requirements = {
                'MEAL': dict(period='午餐',receiver='本人接收'),
                'CLEANING': dict(areas='客厅、卧室',supplies='需要携带'),
                'ESCORT': dict(hospital='社区卫生服务中心',time={'MORNING':'09:30','AFTERNOON':'14:30','EVENING':'18:30'}[slot],
                               meeting='小区门口',contact=phone),
            }.get(category)
            if requirements:
                requirements['tasks'] = tasks
            past = status in ('PENDING_CONFIRM','COMPLETED','EVALUATED','CANCELLED','REVIEW_REJECTED')
            day = -(n-22) if n>=23 else (-(n+1) if past else (1+n%7))
            start = (self.now+day*DAY).replace(hour=10 if slot=='MORNING' else 14, minute=0, second=0)
            if status=='IN_SERVICE':
                start = self.now-5*MIN
            made = start-12*60*MIN if past else self.now-(90+n)*MIN
            if status == 'DISPATCHED':
                made = self.now-25*MIN
            reviewed = status not in ('PENDING_REVIEW','CANCELLED')
            oid = self.add('service_order', order_no=f'{prefix}O{n+1:03}', community_id=cid, elder_id=eid,
                requester_user_id=requester, service_item_id=item['id'], appointment_date=start.date(),
                appointment_slot=slot, service_address=address, contact_phone=phone, remark='仅限线上处理，请勿致电或上门',
                total_amount=item['price'], duration_snapshot=item['duration_minutes'], category_snapshot=category,
                service_details=encode(requirements) if requirements else None, order_status=status,
                reviewer_id=actor if reviewed else None, reviewed_at=made+10*MIN if reviewed else None,
                review_remark=('资料不完整' if status=='REVIEW_REJECTED' else '审核通过') if reviewed else None,
                cancel_reason='行程调整' if status=='CANCELLED' else None, create_time=made,
                depart_time=start-15*MIN if status in ('IN_SERVICE','PENDING_CONFIRM','COMPLETED','EVALUATED') else None)
            if status in ('PENDING_REVIEW','REVIEW_REJECTED','PENDING_DISPATCH','CANCELLED'):
                continue
            sid = shift(w, start.date(), slot)
            self.cur.execute('UPDATE staff_schedule SET booked_orders=booked_orders+1 WHERE id=%s AND booked_orders<max_orders',(sid,))
            check(self.cur.rowcount==1,'Over capacity')
            pending = status=='DISPATCHED'
            self.add('order_dispatch', order_id=oid, staff_id=workers[w], schedule_id=sid, dispatcher_user_id=actor,
                     dispatch_status='PENDING_ACCEPT' if pending else 'ACCEPTED', dispatched_at=made+20*MIN,
                     responded_at=None if pending else made+30*MIN, create_time=made+20*MIN)
            if status in ('DISPATCHED','ACCEPTED'):
                continue
            done = status in ('COMPLETED','EVALUATED')
            end = start+item['duration_minutes']*MIN if status!='IN_SERVICE' else None
            self.add('service_execution_record', order_id=oid, staff_id=workers[w], check_in_time=start,
                     arrival_confirmed=1, check_out_time=end, service_summary=(tasks or '完成陪伴交流') if end else None,
                     task_results=encode(tasks.split('、')) if end and tasks else None,
                     exec_status='CONFIRMED' if done else ('SUBMITTED' if end else 'IN_PROGRESS'),
                     confirmed_by_user_id=requester if done else None, confirmed_at=end+15*MIN if done else None,
                     create_time=start)
            if status=='EVALUATED':
                score = 2 if n in (34,41) else (4 if n%3==0 else 5)
                at = end+40*MIN
                evaluation = self.add('service_evaluation', order_id=oid, staff_id=workers[w], elder_id=eid,
                    evaluator_user_id=requester, overall_score=score, punctuality_score=score, attitude_score=min(5,score+1),
                    comment_text={2:'到达较晚，希望提前联系',4:'服务细致',5:'准时到达，沟通耐心'}[score], create_time=at)
                if score<3:
                    closed = n==41
                    follow = self.add('service_follow_up', evaluation_id=evaluation, state='CLOSED' if closed else 'PENDING',
                                      created_at=at, closed_at=at+DAY if closed else None)
                    if closed:
                        self.add('service_follow_up_record', follow_id=follow, actor_id=actor,
                                 note='下次服务前请提前联系', created_at=at+DAY)
        for staff in workers:
            self.cur.execute('UPDATE service_staff SET avg_rating=(SELECT AVG(overall_score) FROM service_evaluation WHERE staff_id=%s) WHERE id=%s',(staff,staff))


def run(db, mode, folder):
    folder.mkdir(mode=0o700, parents=True, exist_ok=True)
    state = folder/'batch.json'
    accounts = folder/'accounts.csv'
    batch = Batch(db)
    if mode == 'rollback':
        batch.rollback(json.loads(state.read_text(encoding='utf8')))
        db.commit()
        state.rename(folder/'rolled-back.json')
        return
    existing = batch.rows('SELECT order_no FROM service_order WHERE order_no LIKE %s', (BATCH+'%',))
    if existing:
        expected = {f'{BATCH}{j}O{i:03}' for j in range(1,4) for i in range(1,51)}
        check({r['order_no'] for r in existing} == expected and state.exists(), 'Unrecognized or partial batch')
        print('Already applied, no changes')
        return
    check(not state.exists() and not accounts.exists(), 'Use a fresh, private output directory')
    for i, name in enumerate(NAMES,1):
        batch.populate(i,name)
    totals = {table:len(ids) for table,ids in batch.ids.items()}
    check(totals['service_order']==150 and totals['elder_profile']==36 and totals['family_relation']==24
          and totals['service_staff']==15 and len(batch.accounts)==75, 'Unexpected counts')
    print(totals)
    manifest = {'ids':batch.ids, 'digest':batch.digest()}
    if mode == 'preview':
        db.rollback()
        return
    with accounts.open('x', encoding='utf-8-sig', newline='') as f:
        writer = csv.writer(f)
        writer.writerow(['社区','角色','姓名','账号','密码','登录入口'])
        writer.writerows(batch.accounts)
    with state.open('x', encoding='utf8') as f:
        json.dump(manifest,f)
    db.commit()


if __name__ == '__main__':
    os.umask(0o077)
    parser = argparse.ArgumentParser()
    parser.add_argument('mode', choices=['preview','apply','rollback'])
    parser.add_argument('private_dir', type=Path)
    parser.add_argument('--socket')
    args = parser.parse_args()
    with pymysql.connect(unix_socket=args.socket, host='127.0.0.1', port=int(os.getenv('DB_PORT','3306')),
                         user=os.getenv('DB_USERNAME','root'), password=os.getenv('DB_PASSWORD',''),
                         database='elderly_care_db', charset='utf8mb4', autocommit=False) as connection:
        run(connection, args.mode, args.private_dir)
