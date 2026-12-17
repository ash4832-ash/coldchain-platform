package com.coldchain.common;

import com.coldchain.common.DomainExceptions.ConflictException;
import com.coldchain.common.DomainExceptions.NotFoundException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 전역 예외 처리기. 컨트롤러/서비스에서 발생한 예외를 한곳에서 잡아 일관된 오류 응답(ProblemDetail, RFC 7807)으로 변환한다.
 * 프론트의 http.ts 는 이 응답의 `detail` 필드를 읽어 사용자에게 메시지를 보여준다.
 *
 *   예외                              HTTP   발생 상황
 *   NotFoundException                 404    시료/알람/슬롯/냉동고 ID 가 없음
 *   ConflictException                 409    이미 사용 중인 슬롯, 이미 확인된 알람, 불가능한 상태 전이
 *   MethodArgumentNotValidException   400    @Valid 검증 실패 (@NotBlank, @NotNull, @Min ...)
 *   DataIntegrityViolationException   400    DB 제약 위반 (존재하지 않는 FK 등)
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(NotFoundException.class)
    ProblemDetail notFound(NotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(ConflictException.class)
    ProblemDetail conflict(ConflictException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalid(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + ": " + f.getDefaultMessage())
                .findFirst().orElse("잘못된 요청입니다.");
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, msg);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail integrity(DataIntegrityViolationException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "데이터 무결성 오류: 존재하지 않는 참조이거나 중복 값입니다.");
    }
}
