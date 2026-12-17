package com.coldchain.user.domain;

/**
 * 사용자 한 명. role: OPERATOR(담당자) / MANAGER(팀장) / DIRECTOR(책임자) / SYSTEM(자동). 에스컬레이션 대상 선정에 role 을 사용한다.
 */
public record AppUser(long id, String username, String displayName, String role, String email) {}
