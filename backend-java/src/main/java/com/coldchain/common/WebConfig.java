package com.coldchain.common;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 웹 계층 공통 설정: ① CORS 허용 ② 내부 전용 API 보호 인터셉터 등록.
 *
 * ■ 클래스 관계
 *   WebConfig ─ 등록 ─▶ InternalApiKeyInterceptor ─ 읽음 ─▶ ColdChainProperties(internalApiKey)
 *   요청 흐름:  브라우저/Python ─▶ [인터셉터: /api/internal/** 만 검사] ─▶ Controller
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final ColdChainProperties props;
    private final InternalApiKeyInterceptor internalApiKeyInterceptor;

    public WebConfig(ColdChainProperties props, InternalApiKeyInterceptor internalApiKeyInterceptor) {
        this.props = props;
        this.internalApiKeyInterceptor = internalApiKeyInterceptor;
    }

    /**
     * CORS: 허용한 출처(기본 http://localhost:5173)의 브라우저 요청만 /api/** 에 접근 가능. (Vite 프록시를 쓰면 사실상 불필요하지만 직접 호출 대비)
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(props.corsOrigins().toArray(new String[0]))
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*");
    }

    /**
     * /api/internal/** 요청에만 내부 키 검사 인터셉터를 적용한다. (일반 사용자 API 는 영향 없음)
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(internalApiKeyInterceptor).addPathPatterns("/api/internal/**");
    }

    /** Python 분석 엔진 등 내부 서비스 전용 API 보호 (X-Internal-Key 헤더). */
    /**
     * Python 분석 엔진 등 내부 서비스 전용 API 보호 (X-Internal-Key 헤더).
     * 핵심: preHandle 이 false 를 돌려주면 컨트롤러까지 가지 않고 요청이 끝난다.
     */
    @Component
    static class InternalApiKeyInterceptor implements HandlerInterceptor {
        private final ColdChainProperties props;

        InternalApiKeyInterceptor(ColdChainProperties props) { this.props = props; }

        /**
         * 헤더 값이 설정된 키와 같으면 통과, 다르면 401 응답 후 차단.
         */
        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
            if (props.internalApiKey().equals(request.getHeader("X-Internal-Key"))) {
                return true;
            }
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "invalid internal key");
            return false;
        }
    }
}
