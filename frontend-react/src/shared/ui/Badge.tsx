/**
 * [공용 UI] 상태/심각도를 색상 배지로 보여주는 컴포넌트. 서버 값(예: CRITICAL, ESCALATED)을 한글 라벨과 색으로 매핑한다.
 *   COLORS : 값 → CSS 색상 클래스 (green/amber/red/blue/gray)    LABELS : 값 → 화면에 보일 한글
 * 알람/시료/냉동고 상태 어디서나 <Badge value="..."/> 한 줄로 일관된 표시를 한다.
 */
const COLORS: Record<string, string> = {
  NORMAL: 'green', STORED: 'green', RESOLVED: 'green',
  WARNING: 'amber', OPEN: 'amber', CHECKED_OUT: 'amber', ACKNOWLEDGED: 'blue',
  CRITICAL: 'red', ESCALATED: 'red', DISCARDED: 'gray',
}
const LABELS: Record<string, string> = {
  NORMAL: '정상', WARNING: '주의', CRITICAL: '위험',
  STORED: '보관중', CHECKED_OUT: '출고', DISCARDED: '폐기',
  OPEN: '미확인', ESCALATED: '격상됨', ACKNOWLEDGED: '확인됨', RESOLVED: '해결',
}

export function Badge({ value }: { value: string }) {
  return <span className={`badge ${COLORS[value] ?? 'gray'}`}>{LABELS[value] ?? value}</span>
}
