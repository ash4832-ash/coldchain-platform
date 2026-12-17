package com.coldchain.common;

/**
 * 시스템(자동) 작업의 행위자 ID. 사람이 아닌 자동 처리(알람 자동 발생/격상/복구)도 감사 로그에는 '누가' 했는지 남겨야 하므로
 * SYSTEM 계정을 하나 둔다. 값 1 은 db/03_seed.sql 의 첫 번째 사용자(system)와 반드시 일치해야 한다.
 */
public final class SystemUser {
    /** 03_seed.sql 에서 id=1 로 생성되는 SYSTEM 계정 (자동 작업의 행위자). */
    public static final long ID = 1L;
    private SystemUser() {}
}
