-- 03_seed.sql  (실행: psql -U postgres -d coldchain -f 03_seed.sql)
-- 가상 데이터: 사용자 5명, 냉동고 4대, 슬롯 800개, 시료 약 440개, 과거 6시간 센서 이력, 샘플 알람/감사로그

-- 사용자 (id 1 = SYSTEM 고정)
INSERT INTO app_user (username, display_name, role, email) VALUES
 ('system',   '시스템(자동)',   'SYSTEM',   NULL),
 ('kim.op',   '김연구원',       'OPERATOR', 'kim.op@example.com'),
 ('lee.op',   '이연구원',       'OPERATOR', 'lee.op@example.com'),
 ('park.mgr', '박팀장',         'MANAGER',  'park.mgr@example.com'),
 ('choi.dir', '최책임자',       'DIRECTOR', 'choi.dir@example.com');

-- 냉동고 4대 (owner: 1차 알람 담당자)
INSERT INTO freezer (code, name, location, target_temp_c, alarm_threshold_c, owner_user_id) VALUES
 ('ULT-01', '초저온 냉동고 #1', 'B동 2층 냉동실 A', -80, -70, 2),
 ('ULT-02', '초저온 냉동고 #2', 'B동 2층 냉동실 A', -80, -70, 2),
 ('ULT-03', '초저온 냉동고 #3', 'B동 2층 냉동실 B', -80, -70, 3),
 ('ULT-04', '초저온 냉동고 #4', 'C동 1층 세포주 보관실', -80, -70, 3);

-- 슬롯: 냉동고당 랙 5 x 선반 4 x 위치 10 = 200칸
INSERT INTO rack_slot (freezer_id, rack_no, shelf_no, position_no)
SELECT f.id, r, s, p
FROM freezer f, generate_series(1,5) r, generate_series(1,4) s, generate_series(1,10) p
ORDER BY f.id, r, s, p;

-- 시료: 슬롯의 약 55% 를 채운다
INSERT INTO sample (sample_code, name, cell_line, passage, status, slot_id, notes)
SELECT 'SMP-' || lpad(nextval('sample_code_seq')::text, 5, '0'),
       cl || (ARRAY[' MCB',' WCB',' 작업용 바이알',' 실험군'])[1 + floor(random()*4)::int] || ' #' || lpad(rn::text, 3, '0'),
       cl,
       1 + floor(random()*30)::int,
       'STORED',
       slot_id,
       (ARRAY['2026-Q3 배치','외부 기증','CMC 이관분','품질검사 대기','일반 보관'])[1 + floor(random()*5)::int]
FROM (
    SELECT slot_id, rn,
           (ARRAY['HEK293','CHO-K1','HeLa','Jurkat','NIH3T3','Vero','A549','MCF-7'])[1 + floor(random()*8)::int] AS cl
    FROM (SELECT id AS slot_id, row_number() OVER (ORDER BY id) AS rn FROM rack_slot WHERE random() < 0.55) picked
    ORDER BY rn
) q;

-- 일부는 출고 / 폐기 상태
UPDATE sample SET status = 'CHECKED_OUT', slot_id = NULL
 WHERE id IN (SELECT id FROM sample ORDER BY id LIMIT 6);
UPDATE sample SET status = 'DISCARDED', slot_id = NULL, notes = '생존율 저하로 폐기'
 WHERE id IN (SELECT id FROM sample ORDER BY id OFFSET 6 LIMIT 3);

-- 입고/출고/폐기 감사로그 (해시 체인은 트리거가 생성)
INSERT INTO audit_log (actor_id, action, entity_type, entity_id, detail)
SELECT 2 + (id % 2),
       CASE status WHEN 'STORED' THEN 'SAMPLE_CHECK_IN' WHEN 'CHECKED_OUT' THEN 'SAMPLE_CHECK_OUT' ELSE 'SAMPLE_DISCARD' END,
       'SAMPLE', id::text,
       jsonb_build_object('sampleCode', sample_code, 'slotId', slot_id, 'seed', true)
FROM sample ORDER BY id;

-- 과거 해결된 알람 2건 (UI 이력 확인용)
INSERT INTO alarm (freezer_id, type, severity, message, temperature_c, status, escalation_level, assignee_id,
                   detected_at, last_escalated_at, acknowledged_by, acknowledged_at, recovered_at, resolved_at, comment)
VALUES
 (1, 'DOOR_OPEN_LONG', 'WARNING', '문이 35초 이상 열려 있습니다.', -73.4, 'RESOLVED', 0, 2,
  now() - interval '3 hours', now() - interval '3 hours', 2, now() - interval '2 hours 58 minutes',
  now() - interval '2 hours 57 minutes', now() - interval '2 hours 57 minutes', '시료 반출 작업 중 문 열림 확인'),
 (3, 'PRECURSOR_DRIFT', 'WARNING', '온도가 서서히 상승 중입니다. (1.1℃/분, 임계치 도달 예상 9분)', -76.2, 'RESOLVED', 1, 4,
  now() - interval '5 hours', now() - interval '4 hours 58 minutes', 4, now() - interval '4 hours 55 minutes',
  now() - interval '4 hours 50 minutes', now() - interval '4 hours 50 minutes', '냉매 라인 점검 후 정상화');

-- 센서 이력: 최근 6시간, 1분 간격 (이후 Python 시뮬레이터가 5초 간격으로 이어서 적재)
INSERT INTO sensor_telemetry (freezer_id, recorded_at, temperature_c, door_open, compressor_current_a)
SELECT f.id, ts,
       round((f.target_temp_c + sin(extract(epoch FROM ts) / 900.0) * 0.3 + (random() - 0.5) * 0.6)::numeric, 2),
       false,
       round((5.0 + (random() - 0.5) * 0.5)::numeric, 2)
FROM freezer f,
     generate_series(date_trunc('minute', now()) - interval '6 hours', date_trunc('minute', now()) - interval '1 minute', interval '1 minute') ts;

ANALYZE;

-- 확인용
SELECT 'users' AS t, count(*) FROM app_user
UNION ALL SELECT 'freezers', count(*) FROM freezer
UNION ALL SELECT 'slots', count(*) FROM rack_slot
UNION ALL SELECT 'samples', count(*) FROM sample
UNION ALL SELECT 'audit_log', count(*) FROM audit_log
UNION ALL SELECT 'telemetry', count(*) FROM sensor_telemetry;
SELECT verify_audit_chain() AS audit_chain_valid;
