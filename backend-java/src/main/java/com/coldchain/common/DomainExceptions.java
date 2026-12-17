package com.coldchain.common;

/**
 * 업무 규칙 위반을 표현하는 예외 모음. 서비스 계층이 던지면 GlobalExceptionHandler 가 HTTP 상태코드로 바꿔 응답한다.
 *   NotFoundException → 404 (대상이 없음)   ConflictException → 409 (현재 상태에서 불가능한 작업/중복)
 * (final + private 생성자: 인스턴스를 만들 수 없는 '네임스페이스용' 클래스)
 */
public final class DomainExceptions {
    private DomainExceptions() {}

    public static class NotFoundException extends RuntimeException {
        public NotFoundException(String message) { super(message); }
    }

    public static class ConflictException extends RuntimeException {
        public ConflictException(String message) { super(message); }
    }
}
