package com.coldchain.user.application;

import com.coldchain.user.domain.AppUser;
import java.util.List;
import java.util.Optional;

/** Outbound Port */
/**
 * [Outbound Port] 사용자 저장소 인터페이스. 서비스는 이 인터페이스만 알고, 실제 SQL 은 JdbcUserRepository 가 구현한다.
 *   findAll         → 화면의 "작업자" 드롭다운 (SYSTEM 계정은 제외)
 *   findById        → 알림 대상자 조회
 *   findFirstByRole → 에스컬레이션 대상(팀장/책임자) 조회
 */
public interface UserRepository {
    List<AppUser> findAll();
    Optional<AppUser> findById(long id);
    Optional<AppUser> findFirstByRole(String role);
}
